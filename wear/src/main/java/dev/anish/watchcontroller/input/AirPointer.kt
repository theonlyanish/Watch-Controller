package dev.anish.watchcontroller.input

import android.util.Log
import dev.anish.watchcontroller.config.Tunables

/**
 * Clutched air pointer. [engage] starts the gyro on touch-down so it is warm, but the cursor
 * only follows the wrist after [startMoving] (once the touch has outlasted a tap). Motion before
 * that, including the jolt of the finger landing, is discarded. [release] stops at once.
 *
 * [onMove] runs on the sensor thread with each report's (dx, dy).
 */
class AirPointer(private val sensors: SensorSource, private val onMove: (Int, Int) -> Unit) {
    private val mapper = PointerMapper(Tunables.POINTER_GAIN, Tunables.POINTER_X_SIGN, Tunables.POINTER_Y_SIGN)
    private val listener = SensorSource.GyroListener(::onGyro)

    @Volatile private var engaged = false
    @Volatile private var moving = false

    // Sensor-thread state
    private var lastT = 0L
    private var totalX = 0
    private var totalY = 0
    private var reports = 0
    private val w = FloatArray(3)
    private val yawPitch = FloatArray(2)

    fun engage(): Boolean {
        moving = false
        engaged = true
        return sensors.add(listener)
    }

    fun startMoving() {
        sensors.post {
            lastT = 0L; mapper.reset()
            totalX = 0; totalY = 0; reports = 0
        }
        moving = true
    }

    fun release() {
        if (!engaged) return
        val wasMoving = moving
        engaged = false
        moving = false
        sensors.remove(listener)
        if (wasMoving) sensors.post {
            Log.i(TAG, "pointer release: moved dx=$totalX dy=$totalY in $reports reports")
        }
    }

    private fun onGyro(t: Long, x: Float, y: Float, z: Float) {
        if (!engaged || !moving) return
        if (lastT == 0L) { lastT = t; return }
        val dt = (t - lastT) / 1e9f
        lastT = t
        // Room-frame rates when gravity is known, so wrist roll doesn't skew the direction.
        w[0] = x; w[1] = y; w[2] = z
        val up = sensors.gravity
        if (up != null) WorldRates.project(w, up, yawPitch) else { yawPitch[0] = z; yawPitch[1] = y }
        val d = mapper.update(dt, yawPitch[0], yawPitch[1]) ?: return
        totalX += d[0]; totalY += d[1]; reports++
        onMove(d[0], d[1])
    }

    private companion object { const val TAG = "Pointer" }
}
