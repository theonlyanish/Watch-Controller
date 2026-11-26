package dev.anish.watchcontroller.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class OneEuroTest {
    private val ms = 1_000_000L

    @Test
    fun firstSampleIsPassedThrough() {
        assertEquals(5.0, OneEuro(1.0, 0.02).filter(0, 5.0), 1e-9)
    }

    @Test
    fun settlesOnAConstant() {
        val f = OneEuro(1.0, 0.02)
        f.filter(0, 0.0)
        var y = 0.0
        for (t in 10..3000 step 10) y = f.filter(t * ms, 10.0)
        assertEquals(10.0, y, 0.01)
    }

    @Test
    fun tremorIsDampedAtRest() {
        // +-1 deg at 8 Hz around 0: output swing should be a fraction of the input's.
        val f = OneEuro(1.0, 0.02)
        val out = (0..2000 step 10).map { t -> f.filter(t * ms, sin(2 * Math.PI * 8 * t / 1000.0)) }
        val swing = out.drop(50).maxOf { abs(it) }
        assertTrue("swing $swing", swing < 0.4)
    }

    @Test
    fun fastMovesLagLessThanSlowOnes() {
        fun lagAt(speedDegPerS: Double): Double {
            val f = OneEuro(1.0, 0.02)
            var y = 0.0
            for (t in 0..500 step 10) y = f.filter(t * ms, speedDegPerS * t / 1000.0)
            return (speedDegPerS * 0.5 - y) / speedDegPerS // lag in seconds
        }
        assertTrue(lagAt(300.0) < lagAt(10.0))
    }
}
