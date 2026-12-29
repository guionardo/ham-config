package org.hamconfig.radio.rt85

import org.hamconfig.transport.Hex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class Rt85ProtocolTest {
    @Test
    fun `builds UV88 session frames`() {
        assertEquals("FE FE EE EF E0 55 56 38 38 FD", Hex.format(Rt85Protocol.identRequest()))
        assertEquals("FE FE EE EF E2 55 56 38 38 FD", Hex.format(Rt85Protocol.enterReadRequest()))
        assertEquals("FE FE EE EF E3 55 56 38 38 FD", Hex.format(Rt85Protocol.enterWriteRequest()))
        assertEquals("FE FE EE EF E5 55 56 38 38 FD", Hex.format(Rt85Protocol.exitRequest()))
        assertEquals("FE FE EF EE E6 00 FD", Hex.format(Rt85Protocol.readyAck()))
    }

    @Test
    fun `builds big endian read and checksummed write frames`() {
        assertArrayEquals(
            HexBytes("FE FE EE EF EB 00 00 16 80 00 20 FD"),
            Rt85Protocol.readBlockRequest(0x1680, 0x20),
        )

        val data = ByteArray(0x20) { index -> (index + 1).toByte() }
        val write = Rt85Protocol.writeBlockRequest(0x0000, data)
        assertEquals(45, write.size)
        assertEquals("FE FE EE EF E4 00 00 00 00 00 20", Hex.format(write.copyOfRange(0, 11)))
        assertArrayEquals(data, write.copyOfRange(11, 43))
        assertEquals(0xFD.toByte(), write[44])

        val body = write.copyOfRange(5, 43)
        var sum = 0
        body.forEach { sum = (sum + (it.toInt() and 0xFF)) and 0xFF }
        sum = (sum + (write[43].toInt() and 0xFF)) and 0xFF
        assertEquals(0, sum)
    }

    @Test
    fun `checksum returns zero for an already zero byte sum`() {
        assertEquals(0, Rt85Protocol.checksum(byteArrayOf(0, 0)).toInt())
        assertEquals(0xFE.toByte(), Rt85Protocol.checksum(byteArrayOf(1, 1)))
    }

    @Test
    fun `parses handshake responses and rejects malformed frames`() {
        val raw = ByteArray(36) { index -> index.toByte() }
        byteArrayOf(
            0xFE.toByte(), 0xFE.toByte(), 0xEF.toByte(), 0xEE.toByte(), 0xE1.toByte(),
        ).copyInto(raw)
        "UV88".encodeToByteArray().copyInto(raw, destinationOffset = 5)
        raw[35] = 0xFD.toByte()

        val parsed = Rt85Protocol.parseHandshakeResponse(raw)
        assertEquals("UV88", parsed.tag)
        assertArrayEquals(raw, parsed.raw)

        assertThrows(IllegalArgumentException::class.java) {
            Rt85Protocol.parseHandshakeResponse(raw.copyOf(raw.size - 1))
        }
        val wrongPrefix = raw.copyOf()
        wrongPrefix[4] = 0xE2.toByte()
        assertThrows(IllegalArgumentException::class.java) {
            Rt85Protocol.parseHandshakeResponse(wrongPrefix)
        }
        val wrongEnd = raw.copyOf()
        wrongEnd[35] = 0xFC.toByte()
        assertThrows(IllegalArgumentException::class.java) {
            Rt85Protocol.parseHandshakeResponse(wrongEnd)
        }
    }

    @Test
    fun `parses read block responses and rejects invalid addresses lengths and checksums`() {
        val data = ByteArray(0x20) { index -> (index * 3).toByte() }
        val response = readResponse(0x0040, data)

        assertArrayEquals(data, Rt85Protocol.parseReadBlockResponse(response, 0x0040, 0x20))

        assertThrows(IllegalArgumentException::class.java) {
            Rt85Protocol.parseReadBlockResponse(response, 0x0060, 0x20)
        }
        val wrongLength = response.copyOf()
        wrongLength[10] = 0x21.toByte()
        assertThrows(IllegalArgumentException::class.java) {
            Rt85Protocol.parseReadBlockResponse(wrongLength, 0x0040, 0x20)
        }
        val badChecksum = response.copyOf()
        badChecksum[43] = (badChecksum[43].toInt() xor 0x01).toByte()
        assertThrows(IllegalArgumentException::class.java) {
            Rt85Protocol.parseReadBlockResponse(badChecksum, 0x0040, 0x20)
        }
        val badEnd = response.copyOf()
        badEnd[44] = 0xFC.toByte()
        assertThrows(IllegalArgumentException::class.java) {
            Rt85Protocol.parseReadBlockResponse(badEnd, 0x0040, 0x20)
        }
    }

    @Test
    fun `write block count excludes protected range`() {
        assertEquals(277, Rt85Protocol.TOTAL_BLOCKS)
        assertEquals(255, Rt85Protocol.WRITABLE_BLOCKS)
        assertEquals(0x22A0, Rt85Protocol.MEMORY_SIZE)
    }

    private fun readResponse(address: Int, data: ByteArray): ByteArray {
        val body = ByteArray(6 + data.size)
        body[0] = ((address ushr 24) and 0xFF).toByte()
        body[1] = ((address ushr 16) and 0xFF).toByte()
        body[2] = ((address ushr 8) and 0xFF).toByte()
        body[3] = (address and 0xFF).toByte()
        body[4] = 0
        body[5] = data.size.toByte()
        data.copyInto(body, destinationOffset = 6)
        return HexBytes("FE FE EF EE E4") +
            body +
            byteArrayOf(Rt85Protocol.checksum(body)) +
            byteArrayOf(0xFD.toByte())
    }

    private companion object {
        fun HexBytes(text: String): ByteArray =
            text.split(' ').map { it.toInt(16).toByte() }.toByteArray()
    }
}
