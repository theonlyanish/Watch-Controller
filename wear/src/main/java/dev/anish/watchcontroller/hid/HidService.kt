package dev.anish.watchcontroller.hid

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import dev.anish.watchcontroller.ui.ControllerTile
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.anish.watchcontroller.R
import dev.anish.watchcontroller.config.Tunables
import dev.anish.watchcontroller.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sign

sealed interface LinkState {
    data object Off : LinkState
    data object NoPermission : LinkState
    data object BluetoothOff : LinkState
    data object Starting : LinkState
    data class Failed(val reason: String) : LinkState
    /** Registered as a HID device, no computer connected. */
    data object Ready : LinkState
    data class Connecting(val host: Host) : LinkState
    data class Connected(val host: Host) : LinkState
}

/**
 * The watch's single HID Device registration and its link to one computer.
 *
 * Threading: registration state is confined to [io] (framework callbacks are hopped onto it).
 * Reports go out on [sender], which may sleep between press and release without stalling
 * callbacks. [hid] and [connected] are volatile so the sender can read them.
 */
@SuppressLint("MissingPermission") // start() checks BLUETOOTH_CONNECT before touching anything
object HidLink {
    private const val TAG = "HidLink"

    private val _state = MutableStateFlow<LinkState>(LinkState.Off)
    val state: StateFlow<LinkState> = _state

    private val io = Executors.newSingleThreadScheduledExecutor()
    private val sender = Executors.newSingleThreadExecutor()

    private lateinit var app: Context
    private var adapter: BluetoothAdapter? = null
    private var started = false
    private var registered = false
    @Volatile private var hid: BluetoothHidDevice? = null
    @Volatile private var connected: BluetoothDevice? = null

    val isConnected get() = connected != null

    /** True while the app's activity is on screen (set by MainActivity). */
    @Volatile var uiVisible = false

    /** Last time anything was sent (or the UI left the screen), for the idle auto-off. */
    @Volatile var lastActivity = SystemClock.elapsedRealtime()
        private set

    fun touch() {
        lastActivity = SystemClock.elapsedRealtime()
    }

    // ---- lifecycle --------------------------------------------------------------------------

    fun start(ctx: Context) {
        app = ctx.applicationContext
        io.execute(::startOnIo)
    }

    fun stop() = io.execute {
        connected?.let { hid?.disconnect(it) }
        hid?.unregisterApp()
        hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        hid = null; connected = null; registered = false; started = false
        _state.value = LinkState.Off
    }

    /** Called when the UI comes back: reconnect to the last computer if the link dropped. */
    fun ensureConnected() = io.execute {
        if (registered && connected == null) lastHostDevice()?.let(::connectOnIo)
    }

    fun connect(address: String) = io.execute {
        adapter?.getRemoteDevice(address)?.let(::connectOnIo)
    }

    fun disconnect() = io.execute { connected?.let { hid?.disconnect(it) } }

    private fun startOnIo() {
        if (started) return
        if (!hasConnectPermission(app)) { _state.value = LinkState.NoPermission; return }
        val a = app.getSystemService(BluetoothManager::class.java)?.adapter
        if (a == null || !a.isEnabled) { _state.value = LinkState.BluetoothOff; return }
        adapter = a
        started = true
        _state.value = LinkState.Starting
        if (!a.getProfileProxy(app, proxyListener, BluetoothProfile.HID_DEVICE)) {
            started = false
            _state.value = LinkState.Failed("This watch has no Bluetooth HID Device profile")
        }
    }

    private fun connectOnIo(device: BluetoothDevice) {
        val h = hid ?: return
        val current = connected
        if (current?.address == device.address) return
        if (current != null) {
            // One host at a time: drop the current one, then try the new one shortly after.
            h.disconnect(current)
            io.schedule({ connectOnIo(device) }, 600, TimeUnit.MILLISECONDS)
            return
        }
        _state.value = LinkState.Connecting(device.toHost())
        if (!h.connect(device)) _state.value = LinkState.Ready
    }

    private fun lastHostDevice(): BluetoothDevice? {
        val a = adapter ?: return null
        val address = HostStore.last(app) ?: return null
        return a.bondedDevices.firstOrNull { it.address == address }
    }

    private val proxyListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) = io.execute {
            if (!started) {
                // stop() raced the proxy; release it
                adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy)
                return@execute
            }
            val h = proxy as BluetoothHidDevice
            hid = h
            if (!h.registerApp(HidDescriptor.sdp, null, HidDescriptor.qosOut, io, callback)) {
                _state.value = LinkState.Failed("Registration refused. Is another HID app running?")
            }
        }

        override fun onServiceDisconnected(profile: Int) = io.execute {
            hid = null; connected = null; registered = false; started = false
            _state.value = if (adapter?.isEnabled == true) LinkState.Failed("HID service stopped")
            else LinkState.BluetoothOff
        }
    }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            if (!started) return
            this@HidLink.registered = registered
            if (!registered) {
                connected = null
                _state.value = LinkState.Failed("Unregistered by the system")
                return
            }
            Log.i(TAG, "registered, plugged=${pluggedDevice?.address}")
            _state.value = LinkState.Ready
            (pluggedDevice ?: lastHostDevice())?.let(::connectOnIo)
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            Log.i(TAG, "${device.address} state=$state")
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connected = device
                    HostStore.setLast(app, device.address)
                    _state.value = LinkState.Connected(device.toHost())
                }
                BluetoothProfile.STATE_CONNECTING ->
                    if (connected == null) _state.value = LinkState.Connecting(device.toHost())
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (connected?.address == device.address) connected = null
                    if (connected == null && registered) _state.value = LinkState.Ready
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            val report = HidDescriptor.idleReport(id.toInt())
            if (report != null) hid?.replyReport(device, type, id, report)
            else hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID)
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            hid?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }
    }

    // ---- reports ----------------------------------------------------------------------------

    private val volLock = Any()
    private var volPending = 0 // +n up, -n down; guarded by volLock
    private var volDraining = false

    /** Press and release one consumer key. False when no computer is connected. */
    fun tap(usage: Int): Boolean {
        if (connected == null) return false
        touch()
        sender.execute { tapNow(usage) }
        return true
    }

    /**
     * Queue one volume step. False when it was not accepted: no computer, or the queue is full.
     * Reversing direction discards steps still queued the other way.
     */
    fun volumeStep(up: Boolean): Boolean {
        if (connected == null) return false
        touch()
        val dir = if (up) 1 else -1
        synchronized(volLock) {
            if (volPending * dir < 0) volPending = 0
            if (abs(volPending) >= Tunables.MAX_QUEUED_VOLUME_STEPS) return false
            volPending += dir
            if (!volDraining) {
                volDraining = true
                sender.execute(::drainVolume)
            }
        }
        return true
    }

    private fun drainVolume() {
        while (true) {
            val dir = synchronized(volLock) {
                if (volPending == 0) { volDraining = false; return }
                volPending.sign.also { volPending -= it }
            }
            tapNow(if (dir > 0) Consumer.VOLUME_UP else Consumer.VOLUME_DOWN)
        }
    }

    /**
     * One relative mouse report, sent immediately on the caller's thread (the gyro thread for
     * the pointer). Bypasses [sender] so cursor motion never waits behind a key's hold time.
     */
    fun mouse(buttons: Int, dx: Int, dy: Int, wheel: Int = 0): Boolean {
        val d = connected ?: return false
        val h = hid ?: return false
        lastActivity = SystemClock.elapsedRealtime()
        return h.sendReport(d, HidDescriptor.ID_MOUSE, HidDescriptor.mouse(buttons, dx, dy, wheel))
    }

    /** Left click(s): press, hold, release, gap. False when no computer is connected. */
    fun click(times: Int = 1): Boolean {
        if (connected == null) return false
        touch()
        sender.execute {
            repeat(times) {
                mouse(BUTTON_LEFT, 0, 0)
                Thread.sleep(Tunables.KEY_HOLD_MS)
                mouse(0, 0, 0)
                Thread.sleep(Tunables.KEY_GAP_MS)
            }
        }
        return true
    }

    const val BUTTON_LEFT = 0x01

    private fun tapNow(usage: Int) {
        val d = connected ?: return
        val h = hid ?: return
        val down = h.sendReport(d, HidDescriptor.ID_CONSUMER, HidDescriptor.consumer(usage))
        Thread.sleep(Tunables.KEY_HOLD_MS)
        val up = h.sendReport(d, HidDescriptor.ID_CONSUMER, HidDescriptor.consumer(0))
        Log.d(TAG, "consumer 0x%X down=%b up=%b".format(usage, down, up))
        Thread.sleep(Tunables.KEY_GAP_MS)
    }

    private fun BluetoothDevice.toHost() = Host(address, name ?: address)

    fun hasConnectPermission(ctx: Context) =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
}

/**
 * Foreground service that holds the HID registration and host link while the app is open, and
 * for a short grace period after it closes (a glance at a notification or a screen timeout
 * shouldn't force a reconnect). No ongoing activity: nothing about the link shows on the watch
 * face, and the notification Android requires is minimum priority.
 */
class HidService : Service() {
    companion object {
        private const val CHANNEL = "link_quiet"
        private const val OLD_CHANNEL = "link" // low priority, from before; removed on start
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "dev.anish.watchcontroller.STOP"

        fun start(ctx: Context) {
            if (!HidLink.hasConnectPermission(ctx)) return
            ctx.startForegroundService(Intent(ctx, HidService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, HidService::class.java).setAction(ACTION_STOP))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Re-register after Bluetooth is toggled back on.
    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON) {
                HidLink.start(ctx)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).apply {
            deleteNotificationChannel(OLD_CHANNEL)
            createNotificationChannel(
                NotificationChannel(CHANNEL, "Computer link", NotificationManager.IMPORTANCE_MIN)
            )
        }
        startForeground(
            NOTIFICATION_ID, notification(HidLink.state.value),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        ContextCompat.registerReceiver(
            this, btReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch {
            HidLink.state.collect {
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(it))
                ControllerTile.requestRefresh(this@HidService)
            }
        }

        // The link lives only while the app is in use: it stops APP_CLOSED_GRACE_MS after the
        // app leaves the screen (nothing can be sent from outside the app, so lastActivity is
        // when it left), or once the watch is off the wrist. Stopping disconnects and
        // unregisters; opening the app (or tapping the tile) reconnects.
        HidLink.touch()
        BatterySession.start(this)
        scope.launch {
            var ticks = 0
            while (true) {
                delay(5_000)
                val away = SystemClock.elapsedRealtime() - HidLink.lastActivity
                if (!HidLink.uiVisible && away >= Tunables.APP_CLOSED_GRACE_MS) {
                    autoOff("app closed ${away / 1000} s")
                    return@launch
                }
                if (++ticks % 60 == 0) BatterySession.update(this@HidService) // every 5 minutes
            }
        }
        val sm = getSystemService(SensorManager::class.java)
        val offBody = sm.getDefaultSensor(Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT, true)
            ?: sm.getDefaultSensor(Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT)
        if (offBody != null) sm.registerListener(offBodyListener, offBody, SensorManager.SENSOR_DELAY_NORMAL)
    }

    private var offWristJob: Job? = null

    // 1.0 = on the wrist, 0.0 = off. A short grace period covers adjusting the strap.
    private val offBodyListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val onWrist = e.values[0] != 0f
            offWristJob?.cancel()
            offWristJob = if (onWrist) null else scope.launch {
                delay(Tunables.OFF_WRIST_GRACE_MS)
                autoOff("off the wrist")
            }
        }
        override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
    }

    private fun autoOff(reason: String) {
        Log.i("HidService", "auto-off: $reason")
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        HidLink.start(this)
        // Not sticky: a restart from the background may not be allowed to go foreground.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        BatterySession.update(this)
        getSystemService(SensorManager::class.java).unregisterListener(offBodyListener)
        scope.cancel()
        unregisterReceiver(btReceiver)
        HidLink.stop()
        ControllerTile.requestRefresh(this)
        super.onDestroy()
    }

    private fun notification(state: LinkState): android.app.Notification {
        val text = when (state) {
            is LinkState.Connected -> "Connected to ${state.host.name}"
            is LinkState.Connecting -> "Connecting to ${state.host.name}"
            LinkState.Ready -> "Waiting for a computer"
            LinkState.BluetoothOff -> "Bluetooth is off"
            is LinkState.Failed -> state.reason
            else -> "Starting"
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, HidService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_bluetooth)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .addAction(0, "Stop", stop)
        return builder.build()
    }
}

/**
 * Battery use while the link is up, for judging what a session costs. Starts when the service
 * starts, updates every 5 minutes and when it stops; shown on the Computers screen and logged
 * under "Battery".
 */
object BatterySession {
    private var startMs = 0L
    private var startPct = -1
    private val _summary = MutableStateFlow<String?>(null)
    val summary: StateFlow<String?> = _summary

    fun start(ctx: Context) {
        startMs = SystemClock.elapsedRealtime()
        startPct = level(ctx)
        update(ctx)
    }

    fun update(ctx: Context) {
        if (startMs == 0L) return
        val mins = (SystemClock.elapsedRealtime() - startMs) / 60_000
        val pct = level(ctx)
        val charging = ctx.getSystemService(BatteryManager::class.java).isCharging
        val text = "$mins min: $startPct% → $pct%" + if (charging) " (charging)" else ""
        _summary.value = text
        Log.i("Battery", "session $text")
    }

    private fun level(ctx: Context) =
        ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
}
