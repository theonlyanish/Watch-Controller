package dev.anish.watchcontroller.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalibrationTest {
    @Test
    fun deadbandIsTheRestNoiseP95() {
        // 300 samples of sway mostly 0.02-0.026 rad/s, 5% up at 0.06.
        val rest = FloatArray(300) { i -> if (i % 20 == 0) 0.06f else 0.02f + (i % 7) * 0.001f }
        assertEquals(0.06f, Calibration.deadband(rest)!!, 0.001f)
    }

    @Test
    fun deadbandStaysNearTheHandTunedValue() {
        // Third wizard run on the wrist: p95 0.018 -> 0.04, not a jittery 0.02.
        assertEquals(0.04f, Calibration.deadband(FloatArray(100) { 0.018f })!!, 0f)
        assertEquals(0.08f, Calibration.deadband(FloatArray(100) { 1f })!!, 0f)
    }

    @Test
    fun deadbandNeedsEnoughSamples() {
        assertNull(Calibration.deadband(FloatArray(10) { 0.02f }))
    }

    @Test
    fun knobStepSplitsTheComfortableRange() {
        assertEquals(15f, Calibration.knobDegPerStep(120f)!!, 0f)
        assertEquals(10f, Calibration.knobDegPerStep(80f)!!, 0f)  // first wizard run on the wrist
        assertEquals(8f, Calibration.knobDegPerStep(51f)!!, 0f)   // second run, clamped
        assertEquals(30f, Calibration.knobDegPerStep(400f)!!, 0f)
        assertNull(Calibration.knobDegPerStep(10f))
    }

    @Test
    fun flickThresholdStaysAboveArmMovement() {
        // Second wizard run's real peaks: median 6.64 -> 4.65 (60% gave 3.99, inside arm movement).
        val t = Calibration.flickThreshold(listOf(6.64f, 7.41f, 6.39f, 7.58f, 5.95f))!!
        assertEquals(6.64f * 0.7f, t, 0.01f)
        assertNull(Calibration.flickThreshold(listOf(8f, 9f)))
        assertEquals(4.0f, Calibration.flickThreshold(listOf(3f, 3f, 3f))!!, 0f)
    }
}
