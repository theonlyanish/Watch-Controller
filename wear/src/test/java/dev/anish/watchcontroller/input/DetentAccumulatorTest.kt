package dev.anish.watchcontroller.input

import org.junit.Assert.assertEquals
import org.junit.Test

class DetentAccumulatorTest {
    private val acc = DetentAccumulator(size = 60f)

    @Test
    fun slowTravelAddsUp() {
        val steps = (1..12).sumOf { acc.add(10f) } // 120 px in small events
        assertEquals(2, steps)
    }

    @Test
    fun oneBigEventGivesSeveralSteps() {
        assertEquals(3, acc.add(200f))
        assertEquals(0, acc.add(19f)) // 20 left over + 19 = 39, still short of a detent
        assertEquals(1, acc.add(21f))
    }

    @Test
    fun reversalDiscardsRemainder() {
        acc.add(55f)                      // almost a detent up
        assertEquals(0, acc.add(-10f))    // turning back does not count against it...
        assertEquals(-1, acc.add(-50f))   // ...and a full detent down is exactly one step
    }

    @Test
    fun wobbleAtRestNeverFires() {
        repeat(100) {
            assertEquals(0, acc.add(if (it % 2 == 0) 30f else -30f))
        }
    }

    @Test
    fun downIsNegative() {
        assertEquals(-2, acc.add(-130f))
    }
}
