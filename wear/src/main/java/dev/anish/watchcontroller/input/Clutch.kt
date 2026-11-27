package dev.anish.watchcontroller.input

import android.util.Log
import dev.anish.watchcontroller.config.Settings
import dev.anish.watchcontroller.config.Tunables
import kotlin.math.abs

/**
 * Touch-hold clutch for the volume knob: engage records a fresh baseline, roll since then is
 * filtered and cut into detents, release stops everything. Relative only, so releasing and
 * re-engaging never jumps.
 *
 * Roll is the gyro rate integrated from engage. Holds last seconds, so gyro drift doesn't
 * matter, and nothing absolute is ever needed.
 *
 * [onSteps] runs on the sensor thread.
 */
class Clutch(private val sensors: SensorSource, private val onSteps: (Int) -> Unit) {
    private val filter = OneEuro(Tunables.KNOB_MIN_CUTOFF_HZ, Tunables.KNOB_BETA)
    private var mapper = newMapper()

    // Detent size comes from Settings (calibrated / tuned), read fresh on every engage.
    private fun newMapper() = KnobMapper(
        Settings.current.knobDegPerStep, Tunables.KNOB_HYSTERESIS, Tunables.KNOB_SETTLE_MS * 1_000_000,
    )

    // Sensor-thread state
    private var lastT = 0L
    private val angleRad = DoubleArray(3)
    private var stepsSent = 0
    private var minRoll = 0.0
    private var maxRoll = 0.0
    private var samples = 0
    private var engagedAt = 0L

    @Volatile private var engaged = false

    /** True from touch-down to release; other gyro gestures stand down meanwhile. */
    val isEngaged get() = engaged

    private val listener = SensorSource.GyroListener(::onGyro)

    fun engage(): Boolean {
        if (!sensors.hasGyro) return false
        sensors.post {
            lastT = 0L; angleRad.fill(0.0); stepsSent = 0
            minRoll = 0.0; maxRoll = 0.0; samples = 0; engagedAt = 0L
            filter.reset(); mapper = newMapper()
        }
        engaged = true
        return sensors.add(listener)
    }

    fun release() {
        if (!engaged) return
        engaged = false
        sensors.remove(listener)
        sensors.post {
            val deg = angleRad.map { Math.toDegrees(it).toInt() }
            val ms = if (samples > 1) (lastT - engagedAt) / 1_000_000 else 0
            Log.i(
                TAG,
                "knob release: roll x/y/z=$deg deg, range=[${minRoll.toInt()}, ${maxRoll.toInt()}], " +
                    "steps=$stepsSent, samples=$samples in ${ms}ms",
            )
        }
    }

    private fun onGyro(t: Long, x: Float, y: Float, z: Float) {
        if (!engaged) return
        samples++
        if (lastT == 0L) { lastT = t; engagedAt = t; return }
        val dt = (t - lastT) / 1e9
        lastT = t
        angleRad[0] += x * dt; angleRad[1] += y * dt; angleRad[2] += z * dt

        val roll = Math.toDegrees(angleRad[Tunables.KNOB_AXIS]) * Tunables.KNOB_SIGN
        val smooth = filter.filter(t, roll)
        minRoll = minOf(minRoll, smooth); maxRoll = maxOf(maxRoll, smooth)
        val steps = mapper.update(t, smooth.toFloat())
        if (steps != 0) {
            stepsSent += abs(steps)
            Log.d(TAG, "step $steps at ${"%.1f".format(smooth)} deg (raw ${"%.1f".format(roll)}), +${(t - engagedAt) / 1_000_000}ms")
            onSteps(steps)
        }
    }

    private companion object { const val TAG = "Clutch" }
}
