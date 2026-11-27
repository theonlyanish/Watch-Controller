package dev.anish.watchcontroller.input

import android.os.SystemClock
import android.util.Log
import dev.anish.watchcontroller.config.Settings
import dev.anish.watchcontroller.config.Tunables

/**
 * Clutched air pointer. [engage] starts the gyro on touch-down so it is warm, but the cursor
 * only follows the wrist after [startMoving] (once the touch has outlasted a tap). Motion before
 * that, including the jolt of the finger landing, is discarded. [release] stops at once.
 *
 * Pipeline per gyro sample: room-frame yaw/pitch (WorldRates) -> One Euro per axis ->
 * PointerMapper (deadband, acceleration) -> [send].
 *
 * [buttons] is held down in every report while dragging. [send] runs on the sensor thread
 * with (buttons, dx, dy); the final button-up after a drag is posted there too, so it can never
 * be overtaken by a late move report.
 */
class AirPointer(
    private val sensors: SensorSource,
    private val send: (buttons: Int, dx: Int, dy: Int) -> Unit,
) {
    private var mapper = newMapper()

    // Gains and deadband come from Settings (calibrated / tuned), read fresh on every startMoving.
    private fun newMapper() = Settings.current.let { s ->
        PointerMapper(
            s.pointerGainSlow, s.pointerGainFast,
            Tunables.POINTER_ACCEL_START, Tunables.POINTER_ACCEL_FULL,
            s.pointerDeadband, Tunables.POINTER_X_SIGN, Tunables.POINTER_Y_SIGN,
        )
    }
    private val yawFilter = OneEuro(Tunables.POINTER_MIN_CUTOFF_HZ, Tunables.POINTER_BETA)
    private val pitchFilter = OneEuro(Tunables.POINTER_MIN_CUTOFF_HZ, Tunables.POINTER_BETA)
    private val listener = SensorSource.GyroListener(::onGyro)

    @Volatile private var engaged = false
    @Volatile private var moving = false
    @Volatile private var buttons = 0

    // Sensor-thread state
    private var lastT = 0L
    private var totalX = 0
    private var totalY = 0
    private var reports = 0
    private val w = FloatArray(3)
    private val yawPitch = FloatArray(2)

    // One-handed click
    private val history = MotionHistory()
    private var dwell = newDwell()
    private fun newDwell() = DwellClicker(Settings.current.dwellMs * 1_000_000, Tunables.DWELL_MIN_MOVE)
    private var frozenUntil = 0L
    private var dwellNeedsReset = false
    private var clockLogged = false

    /** When set, holding the cursor still after moving calls this (on the sensor thread). */
    @Volatile var onDwellClick: (() -> Unit)? = null

    /**
     * Double-pinch click: undo the cursor motion of the last PINCH_REWIND_MS (the wrist moves
     * while pinching), hold the cursor still for PINCH_FREEZE_MS, then run [click].
     *
     * All timing is on the gyro's own clock (the latest sample's timestamp). Using
     * SystemClock here froze the cursor for good after the first pinch: the sensor clock
     * doesn't advance while the watch sleeps, so "now + 150 ms" on the wall-ish clock was far
     * in the sensor clock's future, and the rewind window never matched any history.
     */
    fun pinchClick(click: () -> Unit) = sensors.post {
        val now = lastT
        if (!clockLogged) {
            clockLogged = true
            Log.i(TAG, "clocks: sensor=${now / 1_000_000} ms, elapsedRealtime=${SystemClock.elapsedRealtime()} ms")
        }
        val back = if (now == 0L) intArrayOf(0, 0) else history.sumSince(now - Tunables.PINCH_REWIND_MS * 1_000_000)
        var rx = -back[0]; var ry = -back[1]
        while (rx != 0 || ry != 0) {
            val sx = rx.coerceIn(-127, 127); val sy = ry.coerceIn(-127, 127)
            send(buttons, sx, sy)
            rx -= sx; ry -= sy
        }
        history.clear()
        if (now != 0L) {
            frozenUntil = now + Tunables.PINCH_FREEZE_MS * 1_000_000
            dwell.reset(now)
        }
        click()
        Log.i(TAG, "pinch click: rewound ${back[0]},${back[1]}")
    }

    fun engage(): Boolean {
        moving = false
        engaged = true
        return sensors.add(listener)
    }

    /** Start following the wrist, optionally holding [withButtons] down (a drag). */
    fun startMoving(withButtons: Int = 0) {
        // Flip to moving on the sensor thread, after the reset, so no queued sample can run
        // against the previous gesture's timestamp.
        sensors.post {
            if (!engaged) return@post
            lastT = 0L; mapper = newMapper(); dwell = newDwell(); yawFilter.reset(); pitchFilter.reset()
            totalX = 0; totalY = 0; reports = 0
            history.clear(); frozenUntil = 0L
            dwellNeedsReset = true // on the first sample, in the sensor clock
            buttons = withButtons
            if (withButtons != 0) send(withButtons, 0, 0) // press before any move
            moving = true
        }
    }

    fun release() {
        if (!engaged) return
        engaged = false
        sensors.remove(listener)
        // On the sensor thread: after any in-flight move, and after a pending startMoving.
        sensors.post {
            val held = buttons
            val wasMoving = moving
            moving = false
            buttons = 0
            if (held != 0) send(0, 0, 0)
            if (wasMoving) Log.i(TAG, "pointer release: moved dx=$totalX dy=$totalY in $reports reports, drag=${held != 0}")
        }
    }

    private fun onGyro(t: Long, x: Float, y: Float, z: Float) {
        if (!engaged || !moving) return
        if (lastT == 0L) {
            lastT = t
            if (dwellNeedsReset) { dwell.reset(t); dwellNeedsReset = false }
            return
        }
        val dt = (t - lastT) / 1e9f
        lastT = t
        if (t < frozenUntil) return
        onDwellClick?.let { if (dwell.onTick(t)) { Log.i(TAG, "dwell click"); it() } }
        // Room-frame rates when gravity is known, so wrist roll doesn't skew the direction.
        w[0] = x; w[1] = y; w[2] = z
        val up = sensors.gravity
        if (up != null) WorldRates.project(w, up, yawPitch) else { yawPitch[0] = z; yawPitch[1] = y }
        val yaw = yawFilter.filter(t, yawPitch[0].toDouble()).toFloat()
        val pitch = pitchFilter.filter(t, yawPitch[1].toDouble()).toFloat()
        val d = mapper.update(dt, yaw, pitch) ?: return
        totalX += d[0]; totalY += d[1]; reports++
        history.add(t, d[0], d[1])
        dwell.onMove(t, d[0], d[1])
        send(buttons, d[0], d[1])
    }

    private companion object { const val TAG = "Pointer" }
}
