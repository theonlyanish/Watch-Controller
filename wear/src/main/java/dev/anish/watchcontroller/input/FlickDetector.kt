package dev.anish.watchcontroller.input

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sign

/**
 * Wrist flick left/right -> previous/next, from the gyro's yaw rate (rotation about the axis out
 * of the watch face, so it is a different motion from the system's wrist-turn roll).
 *
 * Fires when, all at once:
 *  - the yaw rate crosses [thresholdRad],
 *  - yaw dominates the other two axes by [dominance] (a roll or a reach isn't a flick),
 *  - the yaw swept in the last [windowNanos] is at least [minSweepRad] in the same direction
 *    (a single spiky sample isn't a flick).
 *
 * Then one shot per flick: it re-arms only after the rate drops below [rearmRad]. Nothing fires
 * for [cooldownNanos], and the opposite direction is locked for [lockNanos], so the return
 * stroke never counter-fires.
 *
 * [sign] makes a flick to the right positive. Returns +1 (right/next), -1 (left/previous), 0.
 */
class FlickDetector(
    private val thresholdRad: Float,
    private val rearmRad: Float,
    private val minSweepRad: Float,
    private val dominance: Float,
    private val windowNanos: Long,
    private val cooldownNanos: Long,
    private val lockNanos: Long,
    private val sign: Float = 1f,
    /**
     * Diagnostics when a motion ends: signed peak yaw rad/s, signed max sweep rad, the lowest
     * yaw/other-axis ratio seen while yaw was over threshold (0 if it never was), fired dir.
     */
    private val onEpisode: ((Float, Float, Float, Int) -> Unit)? = null,
) {
    private val times = LongArray(64)
    private val sweeps = FloatArray(64)
    private var head = 0
    private var count = 0

    private var lastT = 0L
    private var armed = true
    private var quietUntil = 0L
    private var lockedDir = 0
    private var lockUntil = 0L

    // Episode diagnostics: a motion is any stretch with yaw above the re-arm rate.
    private var episodePeak = 0f
    private var episodeSweep = 0f
    private var episodeFired = 0
    private var episodeRatio = 0f

    fun reset() {
        count = 0; lastT = 0L; armed = true
        episodePeak = 0f; episodeSweep = 0f; episodeFired = 0; episodeRatio = 0f
    }

    fun update(t: Long, x: Float, y: Float, zRaw: Float): Int {
        if (lastT == 0L) { lastT = t; return 0 }
        val dt = (t - lastT) / 1e9f
        lastT = t
        val z = zRaw * sign

        // Ring buffer of yaw swept per sample over the last window.
        val idx = (head + count) % times.size
        times[idx] = t; sweeps[idx] = z * dt
        if (count < times.size) count++ else head = (head + 1) % times.size
        while (count > 0 && t - times[head] > windowNanos) { head = (head + 1) % times.size; count-- }
        var sweep = 0f
        for (i in 0 until count) sweep += sweeps[(head + i) % times.size]

        val mag = abs(z)
        if (mag >= rearmRad) {
            if (mag > abs(episodePeak)) episodePeak = z // signed: + right, - left
            if (abs(sweep) > abs(episodeSweep)) episodeSweep = sweep
            if (mag >= thresholdRad) {
                val ratio = mag / max(max(abs(x), abs(y)), 1e-3f)
                episodeRatio = if (episodeRatio == 0f) ratio else max(episodeRatio, ratio)
            }
        }

        var fired = 0
        if (armed && t >= quietUntil &&
            mag >= thresholdRad &&
            mag >= dominance * max(abs(x), abs(y)) &&
            abs(sweep) >= minSweepRad && sweep.sign == z.sign
        ) {
            val dir = z.sign.toInt()
            if (!(dir == -lockedDir && t < lockUntil)) {
                fired = dir
                armed = false
                quietUntil = t + cooldownNanos
                lockedDir = dir
                lockUntil = t + lockNanos
                episodeFired = dir
            }
        }
        if (!armed && mag < rearmRad) armed = true

        if (mag < rearmRad && episodePeak != 0f) {
            onEpisode?.invoke(episodePeak, episodeSweep, episodeRatio, episodeFired)
            episodePeak = 0f; episodeSweep = 0f; episodeFired = 0; episodeRatio = 0f
        }
        return fired
    }
}
