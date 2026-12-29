package org.hamconfig.radio.uv5r

import org.hamconfig.radio.RadioDriver
import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioIdentity
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import org.hamconfig.transport.Hex
import org.hamconfig.transport.SerialStream
import org.hamconfig.transport.SerialTimeoutException
import org.hamconfig.transport.SerialTransport
import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * Baofeng UV-5R read driver following the CHIRP clone protocol.
 *
 * The driver owns the transport lifecycle and only reads from the radio. It
 * reads the firmware probe first so unsupported firmware is rejected before
 * downloading the full image.
 */
class Uv5rDriver(
    private val identTimeoutMs: Int = 1_000,
    private val blockTimeoutMs: Int = 1_000,
    private val magicByteDelayMs: Long = 10,
    private val magicRetryDelayMs: Long = 1_500,
    private val postBlockDelayMs: Long = 50,
) : RadioDriver {
    override val model: RadioModel = RadioModel.BAOFENG_UV5R

    override fun read(transport: SerialTransport): RadioImage {
        try {
            transport.open()
            val stream = SerialStream(transport)
            val ident = identify(transport, stream)
            val probe = readFirmwareProbe(stream)
            val identity = decodeIdentity(ident, probe.firmware)
            val main = readMainMemory(stream)
            val aux = readAuxMemory(stream, probe.droppedByte)

            val bytes = ByteArray(Uv5rProtocol.IMAGE_SIZE)
            ident.copyInto(bytes, destinationOffset = 0)
            main.copyInto(bytes, destinationOffset = IDENT_SIZE)
            aux.copyInto(bytes, destinationOffset = IDENT_SIZE + Uv5rProtocol.MAIN_SIZE)

            val assembledFirmware = Uv5rProtocol.firmwareVersionFromImage(bytes)
            if (!assembledFirmware.contentEquals(probe.firmware)) {
                throw RadioException(
                    "Downloaded image firmware does not match the radio's firmware probe.",
                )
            }
            return RadioImage(model = model, identity = identity, bytes = bytes)
        } catch (error: RadioException) {
            throw error
        } catch (error: Exception) {
            val detail = error.message ?: error.javaClass.simpleName
            throw RadioException("Baofeng UV-5R read failed: $detail", error)
        } finally {
            runCatching { transport.close() }
        }
    }

    private fun identify(transport: SerialTransport, stream: SerialStream): ByteArray {
        var lastFailure: String? = null
        Uv5rProtocol.IDENT_MAGICS.forEachIndexed { index, magic ->
            try {
                return attemptIdent(stream, magic)
            } catch (rejected: IdentRejected) {
                lastFailure = rejected.message
                if (index < Uv5rProtocol.IDENT_MAGICS.lastIndex) {
                    stream.clearPending()
                    drainInput(transport)
                    sleep(magicRetryDelayMs)
                }
            }
        }
        val suffix = lastFailure?.let { " Last error: $it" }.orEmpty()
        throw RadioException(
            "No response from Baofeng UV-5R. Check that the radio is powered on, " +
                "the cable is fully seated, and the radio is on a working channel.$suffix",
        )
    }

    private fun attemptIdent(stream: SerialStream, magic: ByteArray): ByteArray {
        try {
            for (byte in magic) {
                stream.write(byteArrayOf(byte))
                sleep(magicByteDelayMs)
            }
            val ack = stream.readExact(1, identTimeoutMs, "ident ACK")
            if (ack[0] != ACK) {
                throw IdentRejected("expected ident ACK 0x06, got 0x${hexByte(ack[0])}")
            }
            stream.write(byteArrayOf(ENTER_CLONE))
            val response = readIdentResponse(stream)
            val ident = try {
                Uv5rProtocol.parseIdentResponse(response)
            } catch (error: IllegalArgumentException) {
                throw IdentRejected(error.message ?: "invalid ident response")
            }

            stream.write(byteArrayOf(ACK))
            val cloneAck = try {
                stream.readExact(1, identTimeoutMs, "clone mode ACK")
            } catch (error: SerialTimeoutException) {
                throw RadioException(
                    "Radio did not confirm clone mode. Reconnect the cable and retry.",
                    error,
                )
            }
            if (cloneAck[0] != ACK) {
                throw RadioException(
                    "Radio refused clone mode with response 0x${hexByte(cloneAck[0])}.",
                )
            }
            return ident
        } catch (error: SerialTimeoutException) {
            throw IdentRejected(error.message ?: "ident handshake timed out")
        }
    }

    private fun readIdentResponse(stream: SerialStream): ByteArray {
        val response = ByteArrayOutputStream(12)
        repeat(12) {
            val byte = stream.readExact(1, identTimeoutMs, "ident response")[0]
            response.write(byte.toInt() and 0xFF)
            if (byte == END_OF_IDENT) {
                return response.toByteArray()
            }
        }
        throw IdentRejected("ident response did not end with 0xDD within 12 bytes")
    }

    private fun readFirmwareProbe(stream: SerialStream): FirmwareProbe {
        readBlock(
            stream = stream,
            address = Uv5rProtocol.FIRMWARE_PROBE_DISCARD_ADDRESS,
            size = Uv5rProtocol.FIRMWARE_PROBE_BLOCK_SIZE,
            firstCommand = true,
        )
        val firmwareBlock = readBlock(
            stream = stream,
            address = Uv5rProtocol.FIRMWARE_PROBE_BLOCK_ADDRESS,
            size = Uv5rProtocol.FIRMWARE_PROBE_BLOCK_SIZE,
            firstCommand = false,
        )
        val droppedProbe = readBlock(
            stream = stream,
            address = Uv5rProtocol.DROPPED_BYTE_PROBE_BLOCK_ADDRESS,
            size = Uv5rProtocol.FIRMWARE_PROBE_BLOCK_SIZE,
            firstCommand = false,
        )

        val firmwareStart = Uv5rProtocol.FIRMWARE_PROBE_OFFSET_IN_BLOCK
        val firmware = firmwareBlock.copyOfRange(
            firmwareStart,
            firmwareStart + Uv5rProtocol.FIRMWARE_LENGTH,
        )
        val droppedByte = droppedProbe[Uv5rProtocol.DROPPED_BYTE_PROBE_OFFSET]
        return FirmwareProbe(
            firmware = firmware,
            droppedByte = droppedByte == DROPPED_BYTE_MARKER,
        )
    }

    private fun decodeIdentity(ident: ByteArray, firmware: ByteArray): RadioIdentity {
        val label = firmwareLabel(firmware)
        val matchingBaseType = Uv5rProtocol.UV5R_BASE_TYPES.firstOrNull { marker ->
            firmware.containsSubarray(marker)
        }
        if (matchingBaseType == null) {
            val other = Uv5rProtocol.OTHER_BASE_TYPES.firstOrNull { (marker, _) ->
                firmware.containsSubarray(marker)
            }?.second
            val reported = label.ifBlank { Hex.format(firmware) }
            val detected = if (other != null) "Detected $other; " else ""
            throw RadioException(
                "${detected}unsupported radio firmware ($reported). " +
                    "Expected a Baofeng UV-5R.",
            )
        }

        return RadioIdentity(
            model = model,
            identHex = Hex.format(ident),
            firmwareLabel = label.ifBlank { Hex.format(firmware) },
            firmwareHex = Hex.format(firmware),
            baseType = matchingBaseType.decodeToString(),
            isOriginalFirmware = parseOriginalFirmware(firmware),
        )
    }

    private fun readMainMemory(stream: SerialStream): ByteArray {
        val image = ByteArray(Uv5rProtocol.MAIN_SIZE)
        var offset = 0
        for (address in 0 until Uv5rProtocol.MAIN_SIZE step Uv5rProtocol.MAIN_BLOCK_SIZE) {
            val block = readBlock(
                stream = stream,
                address = address,
                size = Uv5rProtocol.MAIN_BLOCK_SIZE,
                firstCommand = false,
            )
            block.copyInto(image, destinationOffset = offset)
            offset += block.size
        }
        return image
    }

    private fun readAuxMemory(stream: SerialStream, droppedByte: Boolean): ByteArray {
        val image = ByteArray(Uv5rProtocol.AUX_SIZE)
        var offset = 0

        if (droppedByte) {
            for (address in Uv5rProtocol.AUX_START until Uv5rProtocol.AUX_DROPPED_START step Uv5rProtocol.AUX_BLOCK_SIZE) {
                val block = readBlock(
                    stream = stream,
                    address = address,
                    size = Uv5rProtocol.AUX_BLOCK_SIZE,
                    firstCommand = false,
                )
                block.copyInto(image, destinationOffset = offset)
                offset += block.size
            }
            for (address in Uv5rProtocol.AUX_DROPPED_START until Uv5rProtocol.AUX_END step Uv5rProtocol.AUX_DROPPED_BLOCK_SIZE) {
                val block = readBlock(
                    stream = stream,
                    address = address,
                    size = Uv5rProtocol.AUX_DROPPED_BLOCK_SIZE,
                    firstCommand = false,
                )
                block.copyInto(image, destinationOffset = offset)
                offset += block.size
            }
        } else {
            for (address in Uv5rProtocol.AUX_START until Uv5rProtocol.AUX_END step Uv5rProtocol.AUX_BLOCK_SIZE) {
                val block = readBlock(
                    stream = stream,
                    address = address,
                    size = Uv5rProtocol.AUX_BLOCK_SIZE,
                    firstCommand = false,
                )
                block.copyInto(image, destinationOffset = offset)
                offset += block.size
            }
        }

        if (offset != image.size) {
            throw RadioException("Auxiliary memory download was incomplete ($offset/${image.size} bytes).")
        }
        return image
    }

    private fun readBlock(
        stream: SerialStream,
        address: Int,
        size: Int,
        firstCommand: Boolean,
    ): ByteArray {
        val blockName = String.format(Locale.ROOT, "block 0x%04X", address)
        stream.write(Uv5rProtocol.readBlockCommand(address, size))

        if (!firstCommand) {
            val ack = stream.readExact(1, blockTimeoutMs, "ACK for $blockName")
            if (ack[0] != ACK) {
                throw RadioException(
                    "Radio rejected $blockName: expected ACK 0x06, got 0x${hexByte(ack[0])}.",
                )
            }
        }

        val headerBytes = stream.readExact(4, blockTimeoutMs, "header for $blockName")
        val header = try {
            Uv5rProtocol.parseBlockHeader(headerBytes)
        } catch (error: IllegalArgumentException) {
            throw RadioException("Invalid header for $blockName: ${error.message}", error)
        }
        if (header.address != address || header.length != size) {
            throw RadioException(
                String.format(
                    Locale.ROOT,
                    "Radio replied for block 0x%04X with length %d while reading $blockName (%d bytes).",
                    header.address,
                    header.length,
                    size,
                ),
            )
        }

        val data = stream.readExact(size, blockTimeoutMs, "data for $blockName")
        stream.write(byteArrayOf(ACK))
        sleep(postBlockDelayMs)
        return data
    }

    private fun parseOriginalFirmware(firmware: ByteArray): Boolean? {
        val marker = BFB_MARKER
        val index = firmware.indexOfSubarray(marker)
        if (index < 0 || index + marker.size + 3 > firmware.size) return null
        val version = firmware
            .copyOfRange(index + marker.size, index + marker.size + 3)
            .toString(Charsets.US_ASCII)
            .toIntOrNull()
            ?: return null
        return version < ORIGINAL_FIRMWARE_CUTOFF
    }

    private fun firmwareLabel(firmware: ByteArray): String = buildString(firmware.size) {
        firmware.forEach { byte ->
            val value = byte.toInt() and 0xFF
            append(if (value in 0x20..0x7E) value.toChar() else ' ')
        }
    }.trim()

    private fun drainInput(transport: SerialTransport) {
        try {
            var chunks = 0
            while (chunks < 8) {
                val chunk = transport.read(DRAIN_TIMEOUT_MS)
                if (chunk.isEmpty()) break
                chunks++
            }
        } catch (_: Exception) {
            // Best-effort cleanup before retrying the alternate ident magic.
        }
    }

    private fun sleep(delayMs: Long) {
        if (delayMs > 0) {
            Thread.sleep(delayMs)
        }
    }

    private fun hexByte(byte: Byte): String =
        String.format(Locale.ROOT, "%02X", byte.toInt() and 0xFF)

    private fun ByteArray.containsSubarray(needle: ByteArray): Boolean =
        indexOfSubarray(needle) >= 0

    private fun ByteArray.indexOfSubarray(needle: ByteArray): Int {
        if (needle.isEmpty()) return 0
        if (needle.size > size) return -1
        for (start in 0..size - needle.size) {
            var matched = true
            for (index in needle.indices) {
                if (this[start + index] != needle[index]) {
                    matched = false
                    break
                }
            }
            if (matched) return start
        }
        return -1
    }

    private data class FirmwareProbe(
        val firmware: ByteArray,
        val droppedByte: Boolean,
    )

    private class IdentRejected(message: String) : Exception(message)

    companion object {
        private const val IDENT_SIZE = 8
        private const val ACK: Byte = 0x06
        private const val ENTER_CLONE: Byte = 0x02
        private const val END_OF_IDENT: Byte = 0xDD.toByte()
        private const val DROPPED_BYTE_MARKER: Byte = 0xFF.toByte()
        private const val ORIGINAL_FIRMWARE_CUTOFF = 291
        private const val DRAIN_TIMEOUT_MS = 25
        private val BFB_MARKER = "BFB".encodeToByteArray()
    }
}
