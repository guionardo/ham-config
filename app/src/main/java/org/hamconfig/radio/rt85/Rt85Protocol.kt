package org.hamconfig.radio.rt85

import java.util.Locale

/**
 * Retevis RT-85 / TYT UV88 clone protocol constants and frame helpers,
 * derived from CHIRP's th_uv88 driver.
 */
internal object Rt85Protocol {
    const val BAUD_RATE = 57_600

    const val BLOCK_SIZE = 0x20
    const val MEMORY_SIZE = 0x22A0
    const val TOTAL_BLOCKS = MEMORY_SIZE / BLOCK_SIZE

    const val WRITE_SKIP_START = 0x1680
    const val WRITE_SKIP_END = 0x1940
    const val WRITABLE_BLOCKS = TOTAL_BLOCKS - (WRITE_SKIP_END - WRITE_SKIP_START) / BLOCK_SIZE

    const val HANDSHAKE_SIZE = 36
    val MODEL_TAG: ByteArray = "UV88".encodeToByteArray()
    val OTHER_FAMILY_TAGS: Map<String, String> = mapOf(
        "UV99" to "Retevis RA89",
        "UV78" to "Explorer QRZ-1",
        "UV29" to "Retevis P2",
        "UV98" to "TYT TH-98",
    )

    private const val COMMAND_IDENT_REQUEST = 0xE0
    private const val COMMAND_READ_MODE = 0xE2
    private const val COMMAND_WRITE_MODE = 0xE3
    private const val COMMAND_WRITE_BLOCK = 0xE4
    private const val COMMAND_EXIT = 0xE5
    private const val COMMAND_READ_BLOCK = 0xEB

    private val REQUEST_PREFIX = bytes(0xFE, 0xFE, 0xEE, 0xEF)
    private val RESPONSE_PREFIX = bytes(0xFE, 0xFE, 0xEF, 0xEE)
    private val HANDSHAKE_PREFIX = RESPONSE_PREFIX + bytes(0xE1)
    private val READ_BLOCK_PREFIX = RESPONSE_PREFIX + bytes(0xE4)
    private const val FRAME_END: Byte = 0xFD.toByte()
    private val READY_ACK = bytes(0xFE, 0xFE, 0xEF, 0xEE, 0xE6, 0x00, 0xFD)

    fun identRequest(): ByteArray = commandFrame(COMMAND_IDENT_REQUEST)
    fun enterReadRequest(): ByteArray = commandFrame(COMMAND_READ_MODE)
    fun enterWriteRequest(): ByteArray = commandFrame(COMMAND_WRITE_MODE)
    fun exitRequest(): ByteArray = commandFrame(COMMAND_EXIT)
    fun readyAck(): ByteArray = READY_ACK.copyOf()

    fun readBlockRequest(address: Int, length: Int): ByteArray {
        require(address >= 0 && length in 1..0xFF) { "Invalid read request" }
        return REQUEST_PREFIX +
            bytes(COMMAND_READ_BLOCK) +
            addressBytes(address) +
            lengthBytes(length) +
            bytes(FRAME_END.toInt() and 0xFF)
    }

    fun writeBlockRequest(address: Int, data: ByteArray): ByteArray {
        require(address >= 0) { "Invalid write address" }
        require(data.isNotEmpty() && data.size <= 0xFF) { "Invalid write length" }
        val body = addressBytes(address) + lengthBytes(data.size) + data
        return REQUEST_PREFIX +
            bytes(COMMAND_WRITE_BLOCK) +
            body +
            bytes(checksum(body).toInt() and 0xFF) +
            bytes(FRAME_END.toInt() and 0xFF)
    }

    fun checksum(data: ByteArray): Byte {
        var sum = 0
        data.forEach { sum = (sum + (it.toInt() and 0xFF)) and 0xFF }
        return (if (sum == 0) 0 else 256 - sum).toByte()
    }

    fun parseHandshakeResponse(raw: ByteArray): HandshakeResponse {
        require(raw.size == HANDSHAKE_SIZE) {
            "handshake response must be $HANDSHAKE_SIZE bytes; got ${raw.size}"
        }
        require(raw.startsWith(HANDSHAKE_PREFIX)) {
            "unexpected handshake response header"
        }
        require(raw.last() == FRAME_END) {
            "handshake response did not end with 0xFD"
        }
        val tag = raw.copyOfRange(HANDSHAKE_PREFIX.size, HANDSHAKE_PREFIX.size + MODEL_TAG.size)
        return HandshakeResponse(
            tag = tag.decodeToString(),
            tagBytes = tag,
            raw = raw.copyOf(),
        )
    }

    fun parseReadBlockResponse(
        raw: ByteArray,
        expectedAddress: Int,
        expectedLength: Int,
    ): ByteArray {
        require(raw.size == expectedLength + 13) {
            "block response length ${raw.size} does not match expected ${expectedLength + 13}"
        }
        require(raw.startsWith(READ_BLOCK_PREFIX)) {
            "unexpected block response header"
        }
        val address = readUnsignedInt(raw, 5)
        require(address == expectedAddress) {
            String.format(
                Locale.ROOT,
                "block response address 0x%04X does not match requested 0x%04X",
                address,
                expectedAddress,
            )
        }
        val length = ((raw[9].toInt() and 0xFF) shl 8) or (raw[10].toInt() and 0xFF)
        require(length == expectedLength) {
            "block response length $length does not match requested $expectedLength"
        }
        val dataStart = 11
        val dataEnd = dataStart + expectedLength
        val checksumByte = raw[dataEnd]
        require(raw[dataEnd + 1] == FRAME_END) {
            "block response did not end with 0xFD"
        }
        val body = raw.copyOfRange(5, dataEnd)
        val expectedChecksum = checksum(body)
        require(checksumByte == expectedChecksum) {
            String.format(
                Locale.ROOT,
                "block checksum mismatch (expected 0x%02X, got 0x%02X)",
                expectedChecksum.toInt() and 0xFF,
                checksumByte.toInt() and 0xFF,
            )
        }
        return raw.copyOfRange(dataStart, dataEnd)
    }

    fun readUnsignedInt(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    fun readUnsignedShort(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 8) or
            (bytes[offset + 1].toInt() and 0xFF)
    }

    data class HandshakeResponse(
        val tag: String,
        val tagBytes: ByteArray,
        val raw: ByteArray,
    )

    private fun commandFrame(command: Int): ByteArray =
        REQUEST_PREFIX + bytes(command) + MODEL_TAG + bytes(FRAME_END.toInt() and 0xFF)

    private fun addressBytes(address: Int): ByteArray = byteArrayOf(
        ((address ushr 24) and 0xFF).toByte(),
        ((address ushr 16) and 0xFF).toByte(),
        ((address ushr 8) and 0xFF).toByte(),
        (address and 0xFF).toByte(),
    )

    private fun lengthBytes(length: Int): ByteArray = byteArrayOf(
        ((length ushr 8) and 0xFF).toByte(),
        (length and 0xFF).toByte(),
    )

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean {
        if (size < prefix.size) return false
        for (index in prefix.indices) {
            if (this[index] != prefix[index]) return false
        }
        return true
    }

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { index ->
        values[index].toByte()
    }
}
