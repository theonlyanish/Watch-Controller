package dev.anish.watchcontroller.input

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import dev.anish.watchcontroller.config.Tunables
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Gyroscope samples on a dedicated thread, fanned out to any number of listeners. The sensor
 * only runs while at least one listener is attached, and listeners only attach while the
 * media screen is in front, so there is no background battery cost.
 */
class SensorSource(ctx: Context) {
    fun interface GyroListener {
        /** Angular rate in rad/s about the device x, y, z axes; [tNanos] is the event clock. */
        fun onGyro(tNanos: Long, x: Float, y: Float, z: Float)
    }

    private val manager = ctx.getSystemService(SensorManager::class.java)
    private val gyro: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val thread = HandlerThread("sensors").apply { start() }
    private val handler = Handler(thread.looper)
    private val gravitySensor: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val listeners = CopyOnWriteArraySet<GyroListener>()
    private var registered = false

    /**
     * Latest gravity reading in device coordinates, pointing up (a face-up watch reads +z), or
     * null until the first sample / on a watch without a gravity sensor. Read on the sensor
     * thread, where gyro samples arrive, so it is always the freshest value for that sample.
     */
    var gravity: FloatArray? = null
        private set

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (e.sensor.type == Sensor.TYPE_GRAVITY) {
                gravity = floatArrayOf(e.values[0], e.values[1], e.values[2])
                return
            }
            val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
            for (l in listeners) l.onGyro(e.timestamp, x, y, z)
        }
        override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
    }

    val hasGyro get() = gyro != null

    /** Runs [block] on the sensor thread, ordered with sample delivery. */
    fun post(block: () -> Unit) = handler.post(block)

    @Synchronized
    fun add(l: GyroListener): Boolean {
        val g = gyro ?: return false
        listeners += l
        if (!registered) {
            registered = manager.registerListener(sensorListener, g, Tunables.GYRO_PERIOD_US, handler)
            gravitySensor?.let { manager.registerListener(sensorListener, it, Tunables.GYRO_PERIOD_US, handler) }
        }
        return registered
    }

    @Synchronized
    fun remove(l: GyroListener) {
        listeners -= l
        if (listeners.isEmpty() && registered) {
            manager.unregisterListener(sensorListener)
            registered = false
            gravity = null
        }
    }

    @Synchronized
    fun close() {
        listeners.clear()
        if (registered) manager.unregisterListener(sensorListener)
        registered = false
        gravity = null
        thread.quitSafely()
    }
}
