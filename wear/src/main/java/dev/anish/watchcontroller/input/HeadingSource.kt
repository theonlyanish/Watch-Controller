package dev.anish.watchcontroller.input

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dev.anish.watchcontroller.config.Tunables
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Smoothed forearm heading, or null when the arm isn't level enough to have one. */
data class HeadingReading(val degrees: Float?, val needsCalibration: Boolean)

/**
 * Compass heading of the forearm from the rotation vector (gyro + accelerometer + magnetometer),
 * at UI rate on the main thread. Runs only between [start] and [stop]: the host picker holds
 * it while it is on screen.
 */
class HeadingSource(ctx: Context) {
    private val manager = ctx.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val smoother = HeadingSmoother(Tunables.AIM_SMOOTHING)
    private val r = FloatArray(9)
    private var unreliable = false

    private val _reading = MutableStateFlow(HeadingReading(null, false))
    val reading: StateFlow<HeadingReading> = _reading

    val available get() = sensor != null

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            SensorManager.getRotationMatrixFromVector(r, e.values)
            val raw = Aim.forearmHeading(r, Tunables.AIM_MAX_TILT_DEG)
            if (raw == null) smoother.reset()
            _reading.value = HeadingReading(raw?.let(smoother::update), unreliable)
        }

        override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {
            unreliable = accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
        }
    }

    fun start() {
        val s = sensor ?: return
        smoother.reset()
        manager.registerListener(listener, s, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        manager.unregisterListener(listener)
        _reading.value = HeadingReading(null, false)
    }
}
