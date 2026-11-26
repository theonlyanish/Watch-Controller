package dev.anish.watchcontroller.input

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class FlickDetectorTest {
    private val ms = 1_000_000L
    private val det = FlickDetector(
        thresholdRad = 5f, rearmRad = 1.5f, minSweepRad = Math.toRadians(20.0).toFloat(),
        dominance = 1.3f, windowNanos = 200 * ms, cooldownNanos = 500 * ms, lockNanos = 900 * ms,
    )

    /** A motion: yaw (and optional roll) as a function of ms since start, at 100 Hz. */
    private class Seg(val durMs: Long, val yaw: (Long) -> Float, val roll: (Long) -> Float = { 0f })

    private fun pulse(peak: Float, durMs: Long) =
        Seg(durMs, { t -> (peak * sin(PI * t / durMs)).toFloat() })

    private fun still(durMs: Long) = Seg(durMs, { 0f })

    /** A flick and its return stroke: out at [peak], back at 0.8x the speed. */
    private fun flick(peak: Float) = listOf(pulse(peak, 150), pulse(-0.8f * peak, 180))

    private fun play(segs: List<Seg>): List<Int> {
        val out = mutableListOf<Int>()
        var t0 = 1L
        for (s in segs) {
            for (t in 0 until s.durMs step 10) {
                val r = det.update((t0 + t) * ms, s.roll(t), 0f, s.yaw(t))
                if (r != 0) out += r
            }
            t0 += s.durMs
        }
        return out
    }

    @Test
    fun oneFlickFiresOnceAndTheReturnStrokeDoesNot() {
        assertEquals(listOf(1), play(listOf(still(100)) + flick(8f) + still(500)))
    }

    @Test
    fun tenFlicksGiveTenSkipsAndNoCounterFires() {
        val segs = listOf(still(100)) + (1..10).flatMap { flick(8f) + still(900) }
        assertEquals(List(10) { 1 }, play(segs))
    }

    @Test
    fun leftFlickIsNegative() {
        assertEquals(listOf(-1), play(listOf(still(100)) + flick(-8f) + still(500)))
    }

    @Test
    fun oppositeFlickWorksOnceTheLockExpires() {
        val segs = listOf(still(100)) + flick(8f) + still(1200) + flick(-8f) + still(500)
        assertEquals(listOf(1, -1), play(segs))
    }

    @Test
    fun slowMovementIsIgnored() {
        assertEquals(emptyList<Int>(), play(listOf(still(100), pulse(2.5f, 800), pulse(-2.5f, 800))))
    }

    @Test
    fun rollDominatedMotionIsIgnored() {
        // A wrist turn: big roll with some yaw mixed in.
        val turn = Seg(200, { t -> (6f * sin(PI * t / 200)).toFloat() }, { t -> (10f * sin(PI * t / 200)).toFloat() })
        assertEquals(emptyList<Int>(), play(listOf(still(100), turn, still(500))))
    }

    @Test
    fun aSingleSpikeIsNotAFlick() {
        val spike = Seg(10, { 12f })
        assertEquals(emptyList<Int>(), play(listOf(still(100), spike, still(500))))
    }

    @Test
    fun aLongFlickFiresOnlyOnce() {
        assertEquals(listOf(1), play(listOf(still(100), pulse(9f, 450), still(500))))
    }
}
