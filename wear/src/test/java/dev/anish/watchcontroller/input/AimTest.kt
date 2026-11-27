package dev.anish.watchcontroller.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Test

class AimTest {
    /** Rotation matrix for a level watch whose forearm (device x) points at [headingDeg]. */
    private fun level(headingDeg: Double): FloatArray {
        val h = Math.toRadians(headingDeg)
        // Columns: device x -> (sin h, cos h, 0), device y -> (-cos h, sin h, 0), device z -> up.
        return floatArrayOf(
            sin(h).toFloat(), -cos(h).toFloat(), 0f,
            cos(h).toFloat(), sin(h).toFloat(), 0f,
            0f, 0f, 1f,
        )
    }

    /** Forearm at [headingDeg], tipped up by [tiltDeg]. Only the first column matters. */
    private fun tilted(headingDeg: Double, tiltDeg: Double): FloatArray {
        val h = Math.toRadians(headingDeg); val t = Math.toRadians(tiltDeg)
        return floatArrayOf(
            (sin(h) * cos(t)).toFloat(), 0f, 0f,
            (cos(h) * cos(t)).toFloat(), 0f, 0f,
            sin(t).toFloat(), 0f, 0f,
        )
    }

    @Test fun headingOfLevelForearm() {
        for (h in listOf(0.0, 45.0, 90.0, 180.0, 270.0, 359.0)) {
            assertEquals(h, Aim.forearmHeading(level(h), 45f)!!.toDouble(), 0.01)
        }
    }

    @Test fun moderateTiltKeepsHeading() {
        assertEquals(120.0, Aim.forearmHeading(tilted(120.0, 30.0), 45f)!!.toDouble(), 0.01)
    }

    @Test fun steepTiltHasNoHeading() {
        assertNull(Aim.forearmHeading(tilted(120.0, 60.0), 45f))
        assertNull(Aim.forearmHeading(tilted(120.0, -60.0), 45f))
    }

    @Test fun diffWrapsAroundNorth() {
        assertEquals(2f, Aim.diff(359f, 1f), 1e-4f)
        assertEquals(180f, Aim.diff(0f, 180f), 1e-4f)
        assertEquals(90f, Aim.diff(315f, 45f), 1e-4f)
    }

    @Test fun nearestPicksClosestWithinTolerance() {
        val targets = mapOf("desk" to 10f, "tv" to 100f, "laptop" to 250f)
        assertEquals("desk", Aim.nearest(355f, targets, 25f))
        assertEquals("tv", Aim.nearest(115f, targets, 25f))
        assertNull(Aim.nearest(175f, targets, 25f))
        assertNull(Aim.nearest(0f, emptyMap<String, Float>(), 25f))
    }

    @Test fun smootherCrossesNorthTheShortWay() {
        val s = HeadingSmoother(0.5f)
        s.update(350f)
        val h = s.update(10f)
        assertEquals(0f, Aim.diff(h, 0f), 0.5f)
    }

    @Test fun smootherConvergesOnSteadyInput() {
        val s = HeadingSmoother(0.3f)
        s.update(0f)
        var h = 0f
        repeat(40) { h = s.update(90f) }
        assertEquals(90f, h, 0.5f)
    }
}
