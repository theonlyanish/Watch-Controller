package dev.anish.watchcontroller.input

import kotlin.math.hypot

/**
 * Angular rate -> relative cursor counts. Rate-based: nothing is integrated into an absolute
 * position, so there is no drift and re-engaging never jumps.
 *
 * - Deadband: speeds under [deadband] rad/s give nothing, so a resting hand holds the cursor
 *   still. It is a soft deadband (the threshold is subtracted), so there is no jump in speed
 *   where motion starts.
 * - Acceleration: the gain rises smoothly from [gainSlow] below [accelStart] to [gainFast]
 *   above [accelFull], so small moves are precise and big ones cross the screen.
 * - Fractions carry over between samples, and anything beyond one report's +-127 carries into
 *   the next report instead of being lost.
 */
class PointerMapper(
    private val gainSlow: Float,
    private val gainFast: Float,
    private val accelStart: Float,
    private val accelFull: Float,
    private val deadband: Float,
    private val xSign: Float,
    private val ySign: Float,
) {
    private var fx = 0f
    private var fy = 0f

    fun reset() {
        fx = 0f; fy = 0f
    }

    /** Counts per radian at [speed] rad/s. */
    fun gainAt(speed: Float): Float {
        if (speed <= accelStart) return gainSlow
        if (speed >= accelFull) return gainFast
        val t = (speed - accelStart) / (accelFull - accelStart)
        return gainSlow + (gainFast - gainSlow) * t * t * (3 - 2 * t) // smoothstep
    }

    /**
     * [dt] seconds since the last sample; rates in rad/s. Returns (dx, dy) to send, or null
     * when the motion hasn't yet added up to a whole count.
     */
    fun update(dt: Float, xRate: Float, yRate: Float): IntArray? {
        val speed = hypot(xRate, yRate)
        if (speed > deadband) {
            val k = (speed - deadband) / speed * gainAt(speed) * dt
            fx += xSign * xRate * k
            fy += ySign * yRate * k
        }
        val dx = fx.toInt().coerceIn(-127, 127)
        val dy = fy.toInt().coerceIn(-127, 127)
        fx -= dx; fy -= dy
        return if (dx == 0 && dy == 0) null else intArrayOf(dx, dy)
    }
}
