package dev.anish.watchcontroller.input

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import dev.anish.watchcontroller.config.Tunables

/**
 * Gyroscope samples on a dedicated thread, only while something is listening. Sensors never run
 * in the background, so battery cost is limited to the moments a gesture is held.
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
    private var listener: SensorEventListener? = null

    val hasGyro get() = gyro != null

    /** Runs [block] on the sensor thread, ordered with sample delivery. */
    fun post(block: () -> Unit) = handler.post(block)

    fun startGyro(l: GyroListener): Boolean {
        val g = gyro ?: return false
        stopGyro()
        val sel = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) = l.onGyro(e.timestamp, e.values[0], e.values[1], e.values[2])
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        listener = sel
        return manager.registerListener(sel, g, Tunables.GYRO_PERIOD_US, handler)
    }

    fun stopGyro() {
        listener?.let { manager.unregisterListener(it) }
        listener = null
    }

    fun close() {
        stopGyro()
        thread.quitSafely()
    }
}
