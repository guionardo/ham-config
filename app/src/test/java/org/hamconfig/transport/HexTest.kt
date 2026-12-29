package org.hamconfig.transport

import org.junit.Assert.assertEquals
import org.junit.Test

class HexTest {
    @Test
    fun `formats unsigned bytes with spaces and leading zeroes`() {
        val bytes = byteArrayOf(0x00, 0x0A, 0x7F, 0xFF.toByte())
        assertEquals("00 0A 7F FF", Hex.format(bytes))
    }

    @Test
    fun `formats empty array as empty string`() {
        assertEquals("", Hex.format(ByteArray(0)))
    }
}
