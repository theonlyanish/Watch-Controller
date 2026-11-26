package dev.anish.watchcontroller.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PointerMapperTest {
    private val dt = 0.01f // 100 Hz

    @Test
    fun constantRateGivesGainTimesAngle() {
        val m = PointerMapper(gain = 1500f, xSign = 1f, ySign = 1f)
        var x = 0; var y = 0
        repeat(100) { m.update(dt, 0.5f, -0.2f)?.let { x += it[0]; y += it[1] } } // 1 s
        assertEquals(750, x)  // 0.5 rad * 1500
        assertEquals(-300, y) // -0.2 rad * 1500
    }

    @Test
    fun slowMotionStillAddsUp() {
        // 0.02 rad/s is 0.3 counts per sample: nothing per sample, but it accumulates.
        val m = PointerMapper(1500f, 1f, 1f)
        assertNull(m.update(dt, 0.02f, 0f))
        var x = 0
        repeat(99) { m.update(dt, 0.02f, 0f)?.let { x += it[0] } }
        assertEquals(29, x) // 30 counts total minus the remainder still carried
    }

    @Test
    fun fastMotionCarriesPastOneReport() {
        val m = PointerMapper(1500f, 1f, 1f)
        val first = m.update(dt, 20f, 0f)!! // 300 counts in one sample
        assertEquals(127, first[0])
        val second = m.update(dt, 0f, 0f)!!
        assertEquals(127, second[0])
        val third = m.update(dt, 0f, 0f)!!
        // 300 counts less float rounding: nothing is lost beyond the sub-count remainder.
        assertEquals(300.0, (first[0] + second[0] + third[0]).toDouble(), 1.0)
    }

    @Test
    fun signsFlipAxes() {
        val m = PointerMapper(1500f, xSign = -1f, ySign = 1f)
        val d = m.update(dt, 1f, 1f)!!
        assertEquals(-15, d[0])
        assertEquals(15, d[1])
    }
}
