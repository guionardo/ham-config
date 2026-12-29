package org.hamconfig.radio.uv5r

import org.hamconfig.radio.RadioDriver
import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioIdentity
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.RadioWritePhase
import org.hamconfig.radio.RadioWriteProgress
import org.hamconfig.transport.Hex
import org.hamconfig.transport.SerialStream
import org.hamconfig.transport.SerialTimeoutException
import org.hamconfig.transport.SerialTransport
import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * Baofeng UV-5R clone driver following the CHIRP protocol.
 *
 * The driver owns the transport lifecycle. Writes first verify that the image
 * and connected radio have matching identity, firmware, and auxiliary memory,
 * then send the CHIRP write ranges and verify the result by reading it back.
 */
class Uv5rDriver(
    private val identTimeoutMs: Int = 1_000,
    private val blockTimeoutMs: Int = 1_000,
    private val magicByteDelayMs: Long = 10,
    private val magicRetryDelayMs: Long = 1_500,
    private val postBlockDelayMs: Long = 50,
    private val writeVerifyDelayMs: Long = 150,
) : RadioDriver {
    override val model: RadioModel = RadioModel.BAOFENG_UV5R
    override val baudRate: Int = Uv5rProtocol.BAUD_RATE

    override fun read(transport: SerialTransport): RadioImage {
        try {
            transport.open()
            return readOnOpenTransport(transport)
        } catch (error: RadioException) {
            throw error
        } catch (error: Exception) {
            val detail = error.message ?: error.javaClass.simpleName
            throw RadioException("Baofeng UV-5R read failed: $detail", error)
        } finally {
            runCatching { transport.close() }
        }
    }

    override fun write(
        transport: SerialTransport,
        image: RadioImage,
        onProgress: (RadioWriteProgress) -> Unit,
    ): RadioImage {
        val expectedIdentity = validateImageForWrite(image)
        try {
            onProgress(RadioWriteProgress(RadioWritePhase.PREPARING))
            transport.open()
            val stream = SerialStream(transport)
            val radioIdent = identify(transport, stream)
            val imageIdent = image.bytes.copyOfRange(0, IDENT_SIZE)
            if (!radioIdent.contentEquals(imageIdent)) {
                throw RadioException(
                    "The backup identity does not match the connected radio. " +
                        "Read the connected radio and save a new backup before writing.",
                )
            }

            val probe = readAuxProbe(stream)
            val imageFirmware = Uv5rProtocol.firmwareVersionFromImage(image.bytes)
            if (!probe.firmware.contentEquals(imageFirmware)) {
                throw RadioException(
                    "Radio firmware ${firmwareLabel(probe.firmware)} does not match " +
                        "backup firmware ${expectedIdentity.firmwareLabel}. Refusing to write.",
                )
            }
            val radioIsOriginal = originalFlag(probe.firmware)
            val imageIsOriginal = originalFlag(imageFirmware)
            if (radioIsOriginal != imageIsOriginal) {
                throw RadioException(
                    "Backup firmware generation does not match the connected radio. Refusing to write.",
                )
            }
            if (!auxiliaryMemoryMatches(image.bytes, probe)) {
                throw RadioException(
                    "Radio auxiliary memory does not match the backup. " +
                        "Read the connected radio and save a new backup before writing.",
                )
            }

            val auxRanges = if (imageIsOriginal) ORIGINAL_AUX_WRITE_RANGES else FULL_AUX_WRITE_RANGES
            val totalBlocks = countWriteBlocks(MAIN_WRITE_RANGES) + countWriteBlocks(auxRanges)
            var completedBlocks = 0
            onProgress(RadioWriteProgress(RadioWritePhase.WRITING, 0, totalBlocks))

            try {
                for ((start, end) in MAIN_WRITE_RANGES) {
                    var imageOffset = start
                    while (imageOffset < end) {
                        val radioAddress = imageOffset - IDENT_SIZE
                        sendBlock(
                            stream = stream,
                            address = radioAddress,
                            data = image.bytes.copyOfRange(imageOffset, imageOffset + WRITE_BLOCK_SIZE),
                        )
                        completedBlocks++
                        onProgress(RadioWriteProgress(RadioWritePhase.WRITING, completedBlocks, totalBlocks))
                        imageOffset += WRITE_BLOCK_SIZE
                    }
                }

                for ((start, end) in auxRanges) {
                    var radioAddress = start
                    while (radioAddress < end) {
                        val imageOffset = AUX_IMAGE_OFFSET + (radioAddress - Uv5rProtocol.AUX_START)
                        sendBlock(
                            stream = stream,
                            address = radioAddress,
                            data = image.bytes.copyOfRange(imageOffset, imageOffset + WRITE_BLOCK_SIZE),
                        )
                        completedBlocks++
                        onProgress(RadioWriteProgress(RadioWritePhase.WRITING, completedBlocks, totalBlocks))
                        radioAddress += WRITE_BLOCK_SIZE
                    }
                }
            } catch (error: Exception) {
                val detail = error.message ?: error.javaClass.simpleName
                throw RadioException(
                    "Radio write stopped partway through: $detail. " +
                        "Do not retry blindly; restore the known-good backup before relying on the radio.",
                    error,
                )
            }

            onProgress(RadioWriteProgress(RadioWritePhase.VERIFYING))
            val verified = try {
                sleep(writeVerifyDelayMs)
                verifyWrittenImage(stream, image, probe.droppedByte, expectedIdentity)
            } catch (error: Exception) {
                val detail = error.message ?: error.javaClass.simpleName
                throw RadioException(
                    "Write completed, but read-back verification failed: $detail. " +
                        "Restore the known-good backup before relying on the radio.",
                    error,
                )
            }
            if (!verified.bytes.contentEquals(image.bytes)) {
                val mismatch = firstMismatchOffset(image.bytes, verified.bytes)
                val expected = image.bytes[mismatch].toInt() and 0xFF
                val actual = verified.bytes[mismatch].toInt() and 0xFF
                throw RadioException(
                    String.format(
                        Locale.ROOT,
                        "Read-back verification failed at image offset 0x%04X " +
                            "(expected 0x%02X, read 0x%02X). Restore the known-good backup.",
                        mismatch,
                        expected,
                        actual,
                    ),
                )
            }

            onProgress(RadioWriteProgress(RadioWritePhase.DONE, totalBlocks, totalBlocks))
            return verified
        } catch (error: RadioException) {
            throw error
        } catch (error: Exception) {
            val detail = error.message ?: error.javaClass.simpleName
            throw RadioException("Baofeng UV-5R write failed: $detail", error)
        } finally {
            runCatching { transport.close() }
        }
    }

    private fun verifyWrittenImage(
        stream: SerialStream,
        image: RadioImage,
        droppedByte: Boolean,
        identity: RadioIdentity,
    ): RadioImage {
        val main = readMainMemory(stream, tolerantAck = true)
        val aux = readAuxMemory(stream, droppedByte, tolerantAck = true)
        val bytes = ByteArray(Uv5rProtocol.IMAGE_SIZE)
        image.bytes.copyOfRange(0, IDENT_SIZE).copyInto(bytes, destinationOffset = 0)
        main.copyInto(bytes, destinationOffset = IDENT_SIZE)
        aux.copyInto(bytes, destinationOffset = IDENT_SIZE + Uv5rProtocol.MAIN_SIZE)
        return RadioImage(model = model, identity = identity, bytes = bytes)
    }

    private fun readOnOpenTransport(transport: SerialTransport): RadioImage {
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
    }

    private fun validateImageForWrite(image: RadioImage): RadioIdentity {
        if (image.model != model) {
            throw RadioException("Only Baofeng UV-5R images can be written by this driver.")
        }
        if (image.size != Uv5rProtocol.IMAGE_SIZE) {
            throw RadioException(
                "UV-5R image must be ${Uv5rProtocol.IMAGE_SIZE} bytes; got ${image.size}.",
            )
        }
        val ident = image.bytes.copyOfRange(0, IDENT_SIZE)
        val firmware = Uv5rProtocol.firmwareVersionFromImage(image.bytes)
        val parsed = decodeIdentity(ident, firmware)
        if (image.identity.model != model ||
            image.identity.identHex != parsed.identHex ||
            image.identity.firmwareLabel != parsed.firmwareLabel ||
            image.identity.firmwareHex != parsed.firmwareHex ||
            image.identity.baseType != parsed.baseType ||
            image.identity.isOriginalFirmware != parsed.isOriginalFirmware
        ) {
            throw RadioException(
                "Image metadata does not match the image contents. " +
                    "Read the radio again and save a fresh backup.",
            )
        }
        return parsed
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

    private fun readAuxProbe(stream: SerialStream): AuxProbe {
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
        val block2 = readBlock(
            stream = stream,
            address = 0x1F00,
            size = Uv5rProtocol.FIRMWARE_PROBE_BLOCK_SIZE,
            firstCommand = false,
        )
        val block3 = readBlock(
            stream = stream,
            address = 0x1F40,
            size = Uv5rProtocol.FIRMWARE_PROBE_BLOCK_SIZE,
            firstCommand = false,
        )
        val block4 = readBlock(
            stream = stream,
            address = 0x1F80,
            size = Uv5rProtocol.FIRMWARE_PROBE_BLOCK_SIZE,
            firstCommand = false,
        )
        val block5 = readBlock(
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
        val area1 = block2 + block3.copyOfRange(0, 32)
        val area2 = block3.copyOfRange(48, 64)
        val area3 = block4.copyOfRange(16, 64)
        return AuxProbe(
            firmware = firmware,
            area1 = area1,
            area2 = area2,
            area3 = area3,
            droppedByte = block5[Uv5rProtocol.DROPPED_BYTE_PROBE_OFFSET] == DROPPED_BYTE_MARKER,
        )
    }

    private fun auxiliaryMemoryMatches(image: ByteArray, probe: AuxProbe): Boolean {
        val imageArea1 = image.copyOfRange(0x1848, 0x18A8)
        val imageArea2 = image.copyOfRange(0x18B8, 0x18C8)
        val imageArea3 = image.copyOfRange(0x18D8, 0x1908)
        return imageArea1.contentEquals(probe.area1) &&
            imageArea2.contentEquals(probe.area2) &&
            imageArea3.contentEquals(probe.area3)
    }

    private fun sendBlock(stream: SerialStream, address: Int, data: ByteArray) {
        val packet = ByteArray(4 + data.size)
        packet[0] = 'X'.code.toByte()
        packet[1] = ((address ushr 8) and 0xFF).toByte()
        packet[2] = (address and 0xFF).toByte()
        packet[3] = data.size.toByte()
        data.copyInto(packet, destinationOffset = 4)

        stream.write(packet)
        sleep(postBlockDelayMs)
        val blockName = String.format(Locale.ROOT, "write block 0x%04X", address)
        val ack = stream.readExact(1, blockTimeoutMs, "ACK for $blockName")
        if (ack[0] != ACK) {
            throw RadioException(
                "Radio refused $blockName with response 0x${hexByte(ack[0])}.",
            )
        }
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

    private fun readMainMemory(
        stream: SerialStream,
        tolerantAck: Boolean = false,
    ): ByteArray {
        val image = ByteArray(Uv5rProtocol.MAIN_SIZE)
        var offset = 0
        for (address in 0 until Uv5rProtocol.MAIN_SIZE step Uv5rProtocol.MAIN_BLOCK_SIZE) {
            val block = readBlock(
                stream = stream,
                address = address,
                size = Uv5rProtocol.MAIN_BLOCK_SIZE,
                firstCommand = false,
                tolerantAck = tolerantAck,
            )
            block.copyInto(image, destinationOffset = offset)
            offset += block.size
        }
        return image
    }

    private fun readAuxMemory(
        stream: SerialStream,
        droppedByte: Boolean,
        tolerantAck: Boolean = false,
    ): ByteArray {
        val image = ByteArray(Uv5rProtocol.AUX_SIZE)
        var offset = 0

        if (droppedByte) {
            for (address in Uv5rProtocol.AUX_START until Uv5rProtocol.AUX_DROPPED_START step Uv5rProtocol.AUX_BLOCK_SIZE) {
                val block = readBlock(
                    stream = stream,
                    address = address,
                    size = Uv5rProtocol.AUX_BLOCK_SIZE,
                    firstCommand = false,
                    tolerantAck = tolerantAck,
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
                    tolerantAck = tolerantAck,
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
                    tolerantAck = tolerantAck,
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
        tolerantAck: Boolean = false,
    ): ByteArray {
        val blockName = String.format(Locale.ROOT, "block 0x%04X", address)
        stream.write(Uv5rProtocol.readBlockCommand(address, size))

        val headerBytes = if (tolerantAck) {
            var first = stream.readExact(1, blockTimeoutMs, "response for $blockName")[0]
            var leadingAcks = 0
            while (first == ACK && leadingAcks < 2) {
                first = stream.readExact(1, blockTimeoutMs, "header for $blockName")[0]
                leadingAcks++
            }
            if (first != 'X'.code.toByte()) {
                throw RadioException(
                    "Unexpected response for $blockName: expected header 0x58, got 0x${hexByte(first)}.",
                )
            }
            val remainder = stream.readExact(3, blockTimeoutMs, "header for $blockName")
            byteArrayOf(first) + remainder
        } else {
            if (!firstCommand) {
                val ack = stream.readExact(1, blockTimeoutMs, "ACK for $blockName")
                if (ack[0] != ACK) {
                    throw RadioException(
                        "Radio rejected $blockName: expected ACK 0x06, got 0x${hexByte(ack[0])}.",
                    )
                }
            }
            stream.readExact(4, blockTimeoutMs, "header for $blockName")
        }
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
        val index = firmware.indexOfSubarray(BFB_MARKER)
        if (index < 0 || index + BFB_MARKER.size + 3 > firmware.size) return null
        val version = firmware
            .copyOfRange(index + BFB_MARKER.size, index + BFB_MARKER.size + 3)
            .toString(Charsets.US_ASCII)
            .toIntOrNull()
            ?: return null
        return version < ORIGINAL_FIRMWARE_CUTOFF
    }

    private fun originalFlag(firmware: ByteArray): Boolean {
        val parsed = parseOriginalFirmware(firmware)
        if (parsed != null) return parsed
        if (firmware.containsSubarray(BFB_MARKER)) {
            throw RadioException(
                "Unable to parse radio firmware version '${firmwareLabel(firmware)}'.",
            )
        }
        return false
    }

    private fun firmwareLabel(firmware: ByteArray): String = buildString(firmware.size) {
        firmware.forEach { byte ->
            val value = byte.toInt() and 0xFF
            append(if (value in 0x20..0x7E) value.toChar() else ' ')
        }
    }.trim()

    private fun firstMismatchOffset(expected: ByteArray, actual: ByteArray): Int {
        for (index in expected.indices) {
            if (expected[index] != actual[index]) return index
        }
        return 0
    }

    private fun countWriteBlocks(ranges: List<Pair<Int, Int>>): Int =
        ranges.sumOf { (start, end) -> (end - start) / WRITE_BLOCK_SIZE }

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

    private data class AuxProbe(
        val firmware: ByteArray,
        val area1: ByteArray,
        val area2: ByteArray,
        val area3: ByteArray,
        val droppedByte: Boolean,
    )

    private class IdentRejected(message: String) : Exception(message)

    companion object {
        private const val IDENT_SIZE = Uv5rProtocol.IDENT_SIZE
        private const val ACK: Byte = 0x06
        private const val ENTER_CLONE: Byte = 0x02
        private const val END_OF_IDENT: Byte = 0xDD.toByte()
        private const val DROPPED_BYTE_MARKER: Byte = 0xFF.toByte()
        private const val ORIGINAL_FIRMWARE_CUTOFF = 291
        private const val DRAIN_TIMEOUT_MS = 25
        private const val WRITE_BLOCK_SIZE = 0x10
        private const val AUX_IMAGE_OFFSET = IDENT_SIZE + Uv5rProtocol.MAIN_SIZE
        private val BFB_MARKER = "BFB".encodeToByteArray()

        private val MAIN_WRITE_RANGES = listOf(
            0x0008 to 0x0CF8,
            0x0D08 to 0x0DF8,
            0x0E08 to 0x1808,
        )
        private val FULL_AUX_WRITE_RANGES = listOf(
            0x1EC0 to 0x2000,
        )
        private val ORIGINAL_AUX_WRITE_RANGES = listOf(
            0x1EE0 to 0x1EF0,
            0x1FC0 to 0x1FE0,
        )
    }
}
