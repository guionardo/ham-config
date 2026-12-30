package org.hamconfig.radio.uv5r

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class Uv5rProtocolTest {
    @Test
    fun `read block command encodes address and size big endian`() {
        assertArrayEquals(
            byteArrayOf('S'.code.toByte(), 0x1E.toByte(), 0xC0.toByte(), 0x40),
            Uv5rProtocol.readBlockCommand(0x1EC0, 0x40),
        )
    }

    @Test
    fun `block header parses command address and length`() {
        val header = Uv5rProtocol.parseBlockHeader(
            byteArrayOf('X'.code.toByte(), 0x12.toByte(), 0x34.toByte(), 0x40),
        )

        assertEquals(0x1234, header.address)
        assertEquals(0x40, header.length)
    }

    @Test
    fun `block header rejects unexpected response command`() {
        assertThrows(IllegalArgumentException::class.java) {
            Uv5rProtocol.parseBlockHeader(byteArrayOf('S'.code.toByte(), 0, 0, 0x40))
        }
    }

    @Test
    fun `eight byte ident is preserved as radio image prefix`() {
        val raw = byteArrayOf(
            0xAA.toByte(), 0x42, 0x46, 0x46, 0x32, 0x39, 0x31, 0xDD.toByte(),
        )

        assertArrayEquals(raw, Uv5rProtocol.parseIdentResponse(raw))
    }

    @Test
    fun `twelve byte ident is normalized to eight bytes`() {
        val raw = byteArrayOf(
            0xAA.toByte(), 0x01, 0x02, 0x42, 0x03, 0x46, 0x04,
            0x42, 0x33, 0x31, 0x32, 0xDD.toByte(),
        )

        assertArrayEquals(
            byteArrayOf(0xAA.toByte(), 0x42, 0x46, 0x42, 0x33, 0x31, 0x32, 0xDD.toByte()),
            Uv5rProtocol.parseIdentResponse(raw),
        )
    }

    @Test
    fun `unexpected ident length is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            Uv5rProtocol.parseIdentResponse(ByteArray(9))
        }
    }

    @Test
    fun `classifies firmware markers with explicit HN5RV precedence`() {
        fun firmware(text: String): ByteArray {
            val bytes = ByteArray(14) { 0xFF.toByte() }
            text.encodeToByteArray().copyInto(bytes)
            return bytes
        }

        val validatedUv5r = Uv5rProtocol.classifyFirmware(firmware("HN5RV011"))
        assertEquals("N5RV", validatedUv5r.acceptedBaseType)
        assertEquals(null, validatedUv5r.rejectedModel)

        val uv82x3 = Uv5rProtocol.classifyFirmware(firmware("HN5RV01"))
        assertEquals(null, uv82x3.acceptedBaseType)
        assertTrue(uv82x3.rejectedModel.orEmpty().contains("UV-82X3"))

        val ambiguous = Uv5rProtocol.classifyFirmware(firmware("HN5RV012"))
        assertEquals(null, ambiguous.acceptedBaseType)
        assertTrue(ambiguous.detail.orEmpty().contains("not the validated"))

        val bfF8hp = Uv5rProtocol.classifyFirmware(firmware("  Ver BFP3V3 F"))
        assertEquals(null, bfF8hp.acceptedBaseType)
        assertTrue(bfF8hp.rejectedModel.orEmpty().contains("BF-F8HP"))

        val standardUv5r = Uv5rProtocol.classifyFirmware(firmware("  Ver  BFB291 "))
        assertEquals("BFB", standardUv5r.acceptedBaseType)
    }

    @Test
    fun `image size matches ident main and auxiliary memory`() {
        assertEquals(0x1948, Uv5rProtocol.IMAGE_SIZE)
        assertEquals(0x140, Uv5rProtocol.AUX_SIZE)
    }
}
