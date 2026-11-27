package dev.anish.watchcontroller.input

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OneHandClickTest {
    private val ms = 1_000_000L

    @Test
    fun historySumsOnlyTheRecentWindow() {
        val h = MotionHistory()
        h.add(0 * ms, 50, 50)    // old: aimed
        h.add(900 * ms, 3, -4)   // the pinch wobble
        h.add(950 * ms, 2, -6)
        assertArrayEquals(intArrayOf(5, -10), h.sumSince(700 * ms))
        assertArrayEquals(intArrayOf(55, 40), h.sumSince(0))
    }

    @Test
    fun historyKeepsOnlyTheLatestReportsWhenFull() {
        val h = MotionHistory(capacity = 4)
        for (i in 1..10) h.add(i * ms, 1, 0)
        assertArrayEquals(intArrayOf(4, 0), h.sumSince(0))
        h.clear()
        assertArrayEquals(intArrayOf(0, 0), h.sumSince(0))
    }

    @Test
    fun dwellClicksAfterMovingThenHoldingStill() {
        val d = DwellClicker(dwellNanos = 800 * ms, minMove = 40)
        d.reset(0)
        for (t in 10L..200L step 10) d.onMove(t * ms, 3, 0) // 60 counts of motion
        assertFalse(d.onTick(700 * ms))  // still for 500 ms: not yet
        assertTrue(d.onTick(1001 * ms))  // still for 800 ms: click
        assertFalse(d.onTick(1500 * ms)) // resting longer never clicks twice
        assertFalse(d.onTick(5000 * ms))
    }

    @Test
    fun dwellNeedsRealMotionFirst() {
        val d = DwellClicker(800 * ms, 40)
        d.reset(0)
        d.onMove(100 * ms, 2, 1) // a twitch, not an aim
        assertFalse(d.onTick(2000 * ms))
    }

    @Test
    fun wobblingInPlaceDoesNotRearm() {
        val d = DwellClicker(800 * ms, 40)
        d.reset(0)
        d.onMove(100 * ms, 50, 0)
        assertTrue(d.onTick(1000 * ms))
        // 60 counts of path, but back and forth: still within a few counts of the click.
        for (i in 0 until 20) d.onMove((1100 + i * 10) * ms, if (i % 2 == 0) 3 else -3, 0)
        assertFalse(d.onTick(3000 * ms))
    }

    @Test
    fun dwellRearmsAfterMovingAgain() {
        val d = DwellClicker(800 * ms, 40)
        d.reset(0)
        d.onMove(100 * ms, 50, 0)
        assertTrue(d.onTick(1000 * ms))
        d.onMove(1100 * ms, 0, 45)
        assertEquals(false, d.onTick(1500 * ms))
        assertTrue(d.onTick(1950 * ms))
    }
}
