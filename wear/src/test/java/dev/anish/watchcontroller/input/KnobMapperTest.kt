package dev.anish.watchcontroller.input

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sin

class KnobMapperTest {
    private val ms = 1_000_000L
    private val knob = KnobMapper(size = 15f, hysteresis = 0.15f, settleNanos = 60 * ms)

    /** Feeds angle(tMs) at 100 Hz from [fromMs] to [toMs]; returns the steps emitted. */
    private fun run(fromMs: Long, toMs: Long, angle: (Long) -> Float): List<Int> =
        (fromMs..toMs step 10).map { knob.update(it * ms, angle(it)) }.filter { it != 0 }

    @Test
    fun smoothTurnGivesOneStepPerDetent() {
        // 60 deg over 600 ms, then hold: exactly 4 steps up, all positive.
        val steps = run(0, 1000) { t -> (minOf(t, 600) / 10f) }
        assertEquals(4, steps.sum())
        assertEquals(listOf(1, 1, 1, 1), steps)
    }

    @Test
    fun turningDownIsNegative() {
        val steps = run(0, 1000) { t -> -(minOf(t, 300) / 10f) } // -30 deg
        assertEquals(-2, steps.sum())
    }

    @Test
    fun jitterAtABoundaryNeverFires() {
        // Sit right on the first boundary (7.5 deg) with +-2 deg of tremor.
        val steps = run(0, 2000) { t -> 7.5f + 2f * sin(t / 30.0).toFloat() }
        assertEquals(0, steps.size)
    }

    @Test
    fun crossingIsHeldBackUntilItSettles() {
        // Cross the first boundary (9.75 deg incl. hysteresis) at t=100 and stay there.
        assertEquals(emptyList<Int>(), run(0, 150) { t -> if (t < 100) 0f else 12f })
        assertEquals(listOf(1), run(160, 300) { 12f })
    }

    @Test
    fun twitchOnReleaseIsDropped() {
        // Settle at 2 detents, then a quick extra crossing just before the finger lifts.
        val settled = run(0, 500) { t -> if (t < 100) 0f else 30f }
        assertEquals(2, settled.sum())
        val twitch = run(510, 540) { 42f } // released at 540, within the 60 ms settle window
        assertEquals(emptyList<Int>(), twitch)
    }

    @Test
    fun fastTurnIsNotHeldBack() {
        // 90 deg in 150 ms: earlier crossings go out while the turn is still moving.
        val during = run(0, 150) { t -> t * 0.6f }
        assertEquals(true, during.sum() >= 4)
        val after = run(160, 400) { 90f }
        assertEquals(6, during.sum() + after.sum())
    }

    @Test
    fun resetStartsFromZero() {
        run(0, 500) { 30f }
        knob.reset()
        assertEquals(emptyList<Int>(), run(1000, 1500) { 0f })
    }
}
