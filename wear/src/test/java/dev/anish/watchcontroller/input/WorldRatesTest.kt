package dev.anish.watchcontroller.input

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class WorldRatesTest {
    private val out = FloatArray(2)

    /** Device-frame vector of a room-frame vector, for a watch rolled [roll] rad about the forearm (x). */
    private fun rolled(roll: Double, wx: Float, wy: Float, wz: Float): FloatArray {
        // Rotating the watch by +roll about x means room vectors appear rotated by -roll in device coords.
        val c = cos(roll).toFloat(); val s = sin(roll).toFloat()
        return floatArrayOf(wx, c * wy + s * wz, -s * wy + c * wz)
    }

    @Test
    fun faceUpMatchesRawAxes() {
        WorldRates.project(floatArrayOf(0.1f, 0.4f, 0.7f), floatArrayOf(0f, 0f, 9.81f), out)
        assertEquals(0.7f, out[0], 1e-5f) // yaw = z
        assertEquals(0.4f, out[1], 1e-5f) // pitch = y
    }

    @Test
    fun levelSwingIsPureYawWhateverTheWristRoll() {
        // A swing about room vertical at 1 rad/s, watch rolled 0, 30, 60 and 90 degrees.
        for (deg in listOf(0.0, 30.0, 60.0, 90.0)) {
            val r = Math.toRadians(deg)
            val gyro = rolled(r, 0f, 0f, 1f)
            val up = rolled(r, 0f, 0f, 9.81f)
            WorldRates.project(gyro, up, out)
            assertEquals("yaw at $deg deg", 1f, out[0], 1e-4f)
            assertEquals("pitch at $deg deg", 0f, out[1], 1e-4f) // no diagonal drift
        }
    }

    @Test
    fun tippingIsPurePitchWhateverTheWristRoll() {
        for (deg in listOf(0.0, 30.0, 60.0)) {
            val r = Math.toRadians(deg)
            val gyro = rolled(r, 0f, 1f, 0f) // rotation about the room's level cross-forearm axis
            val up = rolled(r, 0f, 0f, 9.81f)
            WorldRates.project(gyro, up, out)
            assertEquals("yaw at $deg deg", 0f, out[0], 1e-4f)
            assertEquals("pitch at $deg deg", 1f, out[1], 1e-4f)
        }
    }

    @Test
    fun forearmPointingStraightUpFallsBackToRawAxes() {
        WorldRates.project(floatArrayOf(0.2f, 0.3f, 0.5f), floatArrayOf(9.81f, 0f, 0.1f), out)
        assertEquals(0.3f, out[1], 1e-5f)
    }
}
