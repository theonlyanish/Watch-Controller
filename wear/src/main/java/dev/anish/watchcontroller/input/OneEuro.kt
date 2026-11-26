package dev.anish.watchcontroller.input

import kotlin.math.PI
import kotlin.math.abs

/**
 * One Euro filter (Casiez, Roussel, Vogel 2012).
 *
 * The cutoff rises with speed: heavy smoothing when the signal is slow (kills tremor), almost
 * none when it is fast (kills lag).
 *
 * @param minCutoff Hz, cutoff at rest. Lower = smoother and laggier when slow.
 * @param beta how fast the cutoff rises with speed (per unit/s of the signal).
 * @param dCutoff Hz, cutoff for the speed estimate itself.
 */
class OneEuro(
    private val minCutoff: Double,
    private val beta: Double,
    private val dCutoff: Double = 1.0,
) {
    private var tPrev = -1L
    private var xPrev = 0.0
    private var dxPrev = 0.0

    fun reset() {
        tPrev = -1L
    }

    fun filter(tNanos: Long, x: Double): Double {
        if (tPrev < 0) {
            tPrev = tNanos; xPrev = x; dxPrev = 0.0
            return x
        }
        val dt = (tNanos - tPrev) / 1e9
        if (dt <= 0) return xPrev
        val dx = (x - xPrev) / dt
        val dxHat = lerp(dxPrev, dx, alpha(dt, dCutoff))
        val cutoff = minCutoff + beta * abs(dxHat)
        val xHat = lerp(xPrev, x, alpha(dt, cutoff))
        tPrev = tNanos; xPrev = xHat; dxPrev = dxHat
        return xHat
    }

    private fun alpha(dt: Double, cutoff: Double): Double {
        val tau = 1.0 / (2 * PI * cutoff)
        return 1.0 / (1.0 + tau / dt)
    }

    private fun lerp(from: Double, to: Double, a: Double) = from + a * (to - from)
}
