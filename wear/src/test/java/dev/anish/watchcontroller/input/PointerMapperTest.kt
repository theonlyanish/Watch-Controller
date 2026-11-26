package dev.anish.watchcontroller.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PointerMapperTest {
    private val dt = 0.01f // 100 Hz

    /** Fixed gain, no deadband: the original behaviour. */
    private fun flat(gain: Float = 1500f, xSign: Float = 1f, ySign: Float = 1f) =
        PointerMapper(gain, gain, 0.3f, 2f, 0f, xSign, ySign)

    /** The shipped curve shape. */
    private fun curved() = PointerMapper(1600f, 4000f, 0.3f, 2f, 0.06f, 1f, 1f)

    /** Counts produced by holding [rate] rad/s on x for [seconds]. */
    private fun countsAt(m: PointerMapper, rate: Float, seconds: Float): Int {
        var x = 0
        repeat((seconds / dt).toInt()) { m.update(dt, rate, 0f)?.let { x += it[0] } }
        return x
    }

    @Test
    fun constantRateGivesGainTimesAngle() {
        val m = flat()
        var x = 0; var y = 0
        repeat(100) { m.update(dt, 0.5f, -0.2f)?.let { x += it[0]; y += it[1] } } // 1 s
        assertEquals(750.0, x.toDouble(), 1.0)  // 0.5 rad * 1500
        assertEquals(-300.0, y.toDouble(), 1.0) // -0.2 rad * 1500
    }

    @Test
    fun slowMotionStillAddsUp() {
        val m = flat()
        assertNull(m.update(dt, 0.02f, 0f)) // 0.3 counts: nothing yet
        assertEquals(30.0, countsAt(m, 0.02f, 0.99f).toDouble(), 1.0)
    }

    @Test
    fun fastMotionCarriesPastOneReport() {
        val m = flat()
        val first = m.update(dt, 20f, 0f)!! // 300 counts in one sample
        assertEquals(127, first[0])
        val second = m.update(dt, 0f, 0f)!!
        assertEquals(127, second[0])
        val third = m.update(dt, 0f, 0f)!!
        assertEquals(300.0, (first[0] + second[0] + third[0]).toDouble(), 1.0)
    }

    @Test
    fun signsFlipAxes() {
        val d = flat(xSign = -1f).update(dt, 1f, 1f)!!
        assertEquals(-15, d[0])
        assertEquals(15, d[1])
    }

    @Test
    fun restingHandHoldsStill() {
        // Tremor-level rates under the deadband, both signs, for two seconds: no motion at all.
        val m = curved()
        var moved = 0
        repeat(200) { i -> m.update(dt, if (i % 2 == 0) 0.05f else -0.04f, 0.03f)?.let { moved += abs(it[0]) + abs(it[1]) } }
        assertEquals(0, moved)
    }

    @Test
    fun motionStartsSmoothlyAboveTheDeadband() {
        // Just above the deadband gives a trickle, not a jump.
        val trickle = countsAt(curved(), 0.08f, 1f)
        assertTrue("trickle $trickle", trickle in 20..40) // (0.08 - 0.06) * 1600 = 32
    }

    @Test
    fun fastMovesGetMoreCountsPerRadian() {
        val slow = countsAt(curved(), 0.2f, 1f) / 0.2f
        val fast = countsAt(curved(), 3f, 1f) / 3f
        assertTrue("slow $slow fast $fast", fast > 2 * slow)
    }

    @Test
    fun gainCurveIsMonotonic() {
        val m = curved()
        var prev = 0f
        for (i in 0..50) {
            val g = m.gainAt(i * 0.06f)
            assertTrue(g >= prev)
            prev = g
        }
        assertEquals(1600f, m.gainAt(0.1f), 0f)
        assertEquals(4000f, m.gainAt(5f), 0f)
    }
}
