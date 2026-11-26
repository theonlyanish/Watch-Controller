package dev.anish.watchcontroller.input

/**
 * Angular rate -> relative cursor counts. Rate-based: nothing is integrated into an absolute
 * position, so there is no drift and re-engaging never jumps.
 *
 * Fractions carry over between samples, so slow motion still moves the cursor, and anything
 * beyond one report's +-127 carries into the next report instead of being lost.
 *
 * Fixed gain for now. Deadband, One Euro smoothing and an acceleration curve come later.
 */
class PointerMapper(
    private val gain: Float,
    private val xSign: Float,
    private val ySign: Float,
) {
    private var fx = 0f
    private var fy = 0f

    fun reset() {
        fx = 0f; fy = 0f
    }

    /**
     * [dt] seconds since the last sample; rates in rad/s. Returns (dx, dy) to send, or null
     * when the motion hasn't yet added up to a whole count.
     */
    fun update(dt: Float, xRate: Float, yRate: Float): IntArray? {
        fx += xSign * xRate * dt * gain
        fy += ySign * yRate * dt * gain
        val dx = fx.toInt().coerceIn(-127, 127)
        val dy = fy.toInt().coerceIn(-127, 127)
        fx -= dx; fy -= dy
        return if (dx == 0 && dy == 0) null else intArrayOf(dx, dy)
    }
}
