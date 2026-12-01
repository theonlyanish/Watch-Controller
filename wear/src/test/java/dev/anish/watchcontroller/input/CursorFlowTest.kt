package dev.anish.watchcontroller.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CursorFlowTest {
    // Mac straight ahead, PC to its right, both across north for the wrap case below.
    private val mac = ScreenSpan(340f, 20f)  // 40 degrees wide, centred on north
    private val pc = ScreenSpan(40f, 90f)
    private val spans = mapOf("mac" to mac, "pc" to pc)

    private fun flow() = CursorFlow(exitMarginDeg = 8f, entrySlackDeg = 5f, cooldownMs = 1500)

    @Test fun spanAcrossNorth() {
        assertEquals(40f, mac.width, 1e-3f)
        assertEquals(0f, mac.center, 1e-3f)
        assertEquals(20f, mac.inset(0f), 1e-3f)
        assertEquals(5f, mac.inset(345f), 1e-3f)
        assertEquals(-10f, mac.inset(30f), 1e-3f)
    }

    @Test fun spanFromEdgesInEitherOrder() {
        assertEquals(pc, ScreenSpan.of(90f, 40f))
        assertEquals(mac, ScreenSpan.of(340f, 20f))
        assertEquals(mac, ScreenSpan.of(20f, 340f))
    }

    @Test fun staysWhileInsideOrJustPastTheEdge() {
        val f = flow()
        assertNull(f.check(10f, 0, "mac", spans))
        assertNull(f.check(25f, 0, "mac", spans)) // 5 past the edge, under the 8 margin
    }

    @Test fun hopsRightEnteringFromTheLeftEdge() {
        val hop = flow().check(45f, 0, "mac", spans)!!
        assertEquals("pc", hop.target)
        assertEquals(Edge.LEFT, hop.enterFrom)
    }

    @Test fun hopsBackLeftEnteringFromTheRightEdge() {
        val hop = flow().check(15f, 0, "pc", spans)!!
        assertEquals("mac", hop.target)
        assertEquals(Edge.RIGHT, hop.enterFrom)
    }

    @Test fun noHopWhenPointingAtNothing() {
        assertNull(flow().check(180f, 0, "mac", spans))
    }

    @Test fun cooldownBlocksAnImmediateSecondHop() {
        val f = flow()
        f.check(45f, 0, "mac", spans)!!
        assertNull(f.check(15f, 500, "pc", spans))
        assertEquals("mac", f.check(15f, 2000, "pc", spans)!!.target)
    }

    /** Spans saved on the watch: a narrow Mac on the left overlapping a wide desktop. */
    @Test fun narrowOverlappingScreensEnterOnTheSideFacingTheOldScreen() {
        val real = mapOf("mac" to ScreenSpan(142f, 158f), "desk" to ScreenSpan(155f, 201f))
        // Leaving the desktop leftwards lands at 146, past the Mac's middle (150), but the cursor
        // must still come in on the Mac's right edge, next to the desktop.
        val toMac = flow().check(146f, 0, "desk", real)!!
        assertEquals("mac", toMac.target)
        assertEquals(Edge.RIGHT, toMac.enterFrom)
        val toDesk = flow().check(166f, 0, "mac", real)!!
        assertEquals("desk", toDesk.target)
        assertEquals(Edge.LEFT, toDesk.enterFrom)
    }

    @Test fun cooldownRunsFromWhenTheHopFinished() {
        val f = flow()
        f.check(45f, 0, "mac", spans)!!
        f.finished(3000) // the switch took 3 s
        assertNull(f.check(15f, 3500, "pc", spans))
        assertEquals("mac", f.check(15f, 4600, "pc", spans)!!.target)
    }

    @Test fun noHopWithoutASpanForTheCurrentComputer() {
        assertNull(flow().check(45f, 0, "laptop", spans))
    }
}
