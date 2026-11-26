package dev.anish.watchcontroller.hid

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class HidDescriptorTest {

    /** Walks the short items so a typo in a prefix byte shows up as a parse failure. */
    @Test
    fun descriptorParsesAndCollectionsBalance() {
        val d = HidDescriptor.BYTES
        var i = 0
        var depth = 0
        val reportIds = mutableListOf<Int>()
        while (i < d.size) {
            val prefix = d[i].toInt() and 0xFF
            val size = when (prefix and 0x03) { 3 -> 4; else -> prefix and 0x03 }
            when (prefix and 0xFC) {
                0xA0 -> depth++                                  // Collection
                0xC0 -> { depth--; check(depth >= 0) }           // End Collection
                0x84 -> reportIds += d[i + 1].toInt() and 0xFF   // Report ID
            }
            i += 1 + size
        }
        assertEquals("ran past the end", d.size, i)
        assertEquals("unbalanced collections", 0, depth)
        assertEquals(listOf(HidDescriptor.ID_MOUSE, HidDescriptor.ID_CONSUMER), reportIds)
    }

    @Test
    fun consumerReportIsLittleEndian() {
        assertArrayEquals(byteArrayOf(0xE9.toByte(), 0x00), HidDescriptor.consumer(Consumer.VOLUME_UP))
        assertArrayEquals(byteArrayOf(0x23, 0x02), HidDescriptor.consumer(0x223))
        assertEquals(HidDescriptor.CONSUMER_LEN, HidDescriptor.consumer(0).size)
    }

    @Test
    fun mouseReportClampsDeltas() {
        val r = HidDescriptor.mouse(buttons = 0x01, dx = 500, dy = -500, wheel = 3)
        assertArrayEquals(byteArrayOf(0x01, 127, -127, 3), r)
        assertEquals(HidDescriptor.MOUSE_LEN, r.size)
    }
}
