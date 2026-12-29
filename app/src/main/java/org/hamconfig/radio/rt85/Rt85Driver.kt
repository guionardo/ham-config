package org.hamconfig.radio.rt85

import org.hamconfig.radio.RadioDriver
import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioIdentity
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.RadioWritePhase
import org.hamconfig.radio.RadioWriteProgress
import org.hamconfig.transport.Hex
import org.hamconfig.transport.SerialStream
import org.hamconfig.transport.SerialTransport
import java.util.Locale

/**
 * Retevis RT-85 clone driver following CHIRP's th_uv88 protocol.
 *
 * The RT-85 shares its protocol and image layout with the TYT UV88 family. The
 * driver requires the UV88 handshake fingerprint so other UV88-protocol
 * radios (UV99/UV78/UV29/UV98) are not treated as an RT-85. Writes skip the
 * protected 0x1680-0x193F region and verify the complete image after exiting
 * write mode and starting a fresh read session.
 */
class Rt85Driver(
    private val identTimeoutMs: Int = 2_000,
    private val blockTimeoutMs: Int = 2_000,
    private val postBlockDelayMs: Long = 2,
    private val writeVerifyDelayMs: Long = 500,
    private val verificationAttempts: Int = 3,
    private val drainTimeoutMs: Int = 25,
) : RadioDriver {
    override val model: RadioModel = RadioModel.RETE_VIS_RT85
    override val baudRate: Int = Rt85Protocol.BAUD_RATE

    override fun read(transport: SerialTransport): RadioImage {
        try {
            transport.open()
            return readOnOpenTransport(transport)
        } catch (error: RadioException) {
            throw error
        } catch (error: Exception) {
            val detail = error.message ?: error.javaClass.simpleName
            throw RadioException("Retevis RT-85 read failed: $detail", error)
        } finally {
            runCatching { transport.close() }
        }
    }

    override fun write(
        transport: SerialTransport,
        image: RadioImage,
        onProgress: (RadioWriteProgress) -> Unit,
    ): RadioImage {
        validateImageForWrite(image)
        try {
            onProgress(RadioWriteProgress(RadioWritePhase.PREPARING))
            transport.open()
            drainInput(transport)
            val stream = SerialStream(transport)
            var inSession = false
            try {
                val handshake = identify(stream)
                inSession = true
                val expectedHandshake = parseHexBytes(image.identity.identHex)
                    ?: throw RadioException("Backup identity is not valid hex.")
                if (!handshake.raw.contentEquals(expectedHandshake)) {
                    throw RadioException(
                        "The backup identity does not match the connected radio. " +
                            "Read the connected radio and save a new backup before writing.",
                    )
                }

                enterSession(stream, Rt85Protocol.enterWriteRequest(), "write")
                val totalBlocks = Rt85Protocol.WRITABLE_BLOCKS
                var completedBlocks = 0
                var startedWriting = false
                onProgress(RadioWriteProgress(RadioWritePhase.WRITING, 0, totalBlocks))

                try {
                    for (address in 0 until Rt85Protocol.MEMORY_SIZE step Rt85Protocol.BLOCK_SIZE) {
                        if (address >= Rt85Protocol.WRITE_SKIP_START &&
                            address < Rt85Protocol.WRITE_SKIP_END
                        ) {
                            continue
                        }
                        startedWriting = true
                        sendWriteBlock(
                            stream = stream,
                            address = address,
                            data = image.bytes.copyOfRange(address, address + Rt85Protocol.BLOCK_SIZE),
                        )
                        completedBlocks++
                        onProgress(RadioWriteProgress(RadioWritePhase.WRITING, completedBlocks, totalBlocks))
                    }
                } catch (error: Exception) {
                    val detail = error.message ?: error.javaClass.simpleName
                    val prefix = if (startedWriting) {
                        "Radio write stopped partway through"
                    } else {
                        "Could not start radio write"
                    }
                    throw RadioException(
                        "$prefix: $detail. " +
                            "Do not retry blindly; restore the known-good backup before relying on the radio.",
                        error,
                    )
                }

                onProgress(RadioWriteProgress(RadioWritePhase.VERIFYING))
                val verified = try {
                    stream.write(Rt85Protocol.exitRequest())
                    inSession = false
                    stream.clearPending()
                    verifyAfterWrite(transport, expectedHandshake)
                } catch (error: Exception) {
                    val detail = error.message ?: error.javaClass.simpleName
                    throw RadioException(
                        "Write completed, but read-back verification failed: $detail. " +
                            "Restore the known-good backup before relying on the radio.",
                        error,
                    )
                }
                val mismatch = firstSignificantMismatchOffset(image.bytes, verified.bytes)
                if (mismatch >= 0) {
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
                if (inSession) {
                    runCatching { stream.write(Rt85Protocol.exitRequest()) }
                }
                throw error
            } catch (error: Exception) {
                if (inSession) {
                    runCatching { stream.write(Rt85Protocol.exitRequest()) }
                }
                val detail = error.message ?: error.javaClass.simpleName
                throw RadioException("Retevis RT-85 write failed: $detail", error)
            }
        } catch (error: RadioException) {
            throw error
        } catch (error: Exception) {
            val detail = error.message ?: error.javaClass.simpleName
            throw RadioException("Retevis RT-85 write failed: $detail", error)
        } finally {
            runCatching { transport.close() }
        }
    }

    private fun readOnOpenTransport(transport: SerialTransport): RadioImage {
        drainInput(transport)
        val stream = SerialStream(transport)
        var inSession = false
        try {
            val handshake = identify(stream)
            inSession = true
            enterSession(stream, Rt85Protocol.enterReadRequest(), "read")
            val bytes = readMemory(stream)
            runCatching { stream.write(Rt85Protocol.exitRequest()) }
            inSession = false
            return RadioImage(
                model = model,
                identity = identityFromHandshake(handshake),
                bytes = bytes,
            )
        } catch (error: Exception) {
            if (inSession) {
                runCatching { stream.write(Rt85Protocol.exitRequest()) }
            }
            throw error
        }
    }

    private fun verifyAfterWrite(
        transport: SerialTransport,
        expectedHandshake: ByteArray,
    ): RadioImage {
        var lastError: Exception? = null
        val attempts = verificationAttempts.coerceAtLeast(1)
        for (attempt in 1..attempts) {
            try {
                runCatching { transport.close() }
                sleep(writeVerifyDelayMs)
                transport.open()
                drainInput(transport)
                return verifyWrittenImage(SerialStream(transport), expectedHandshake)
            } catch (error: Exception) {
                runCatching { transport.close() }
                lastError = error
                if (attempt < attempts) {
                    sleep(writeVerifyDelayMs)
                }
            }
        }
        throw lastError ?: RadioException("Read-back verification did not run.")
    }

    private fun verifyWrittenImage(
        stream: SerialStream,
        expectedHandshake: ByteArray,
    ): RadioImage {
        val handshake = identify(stream)
        if (!handshake.raw.contentEquals(expectedHandshake)) {
            throw RadioException(
                "Connected radio identity changed after the write. " +
                    "Read the radio again and compare with the backup.",
            )
        }
        var inSession = false
        try {
            enterSession(stream, Rt85Protocol.enterReadRequest(), "read-back verification")
            inSession = true
            val bytes = readMemory(stream)
            runCatching { stream.write(Rt85Protocol.exitRequest()) }
            inSession = false
            return RadioImage(
                model = model,
                identity = identityFromHandshake(handshake),
                bytes = bytes,
            )
        } catch (error: Exception) {
            if (inSession) {
                runCatching { stream.write(Rt85Protocol.exitRequest()) }
            }
            throw error
        }
    }

    private fun identify(stream: SerialStream): Rt85Protocol.HandshakeResponse {
        stream.write(Rt85Protocol.identRequest())
        val response = try {
            stream.readExact(
                Rt85Protocol.HANDSHAKE_SIZE,
                identTimeoutMs,
                "RT-85 handshake response",
            )
        } catch (error: Exception) {
            val detail = error.message ?: error.javaClass.simpleName
            throw RadioException(
                "No response from Retevis RT-85. Check that the radio is powered on, " +
                    "the cable is fully seated, and the radio is on a working channel. Last error: $detail",
                error,
            )
        }
        val handshake = try {
            Rt85Protocol.parseHandshakeResponse(response)
        } catch (error: IllegalArgumentException) {
            throw RadioException(
                "Unexpected handshake response from the radio: ${error.message}. " +
                    "Response (${response.size} bytes): ${Hex.format(response)}",
                error,
            )
        }
        if (!handshake.tagBytes.contentEquals(Rt85Protocol.MODEL_TAG)) {
            val other = Rt85Protocol.OTHER_FAMILY_TAGS[handshake.tag]
            val detected = if (other != null) "Detected $other; " else ""
            throw RadioException(
                "${detected}unsupported radio protocol (${handshake.tag}). " +
                    "Expected a Retevis RT-85 with UV88 fingerprint.",
            )
        }
        return handshake
    }

    private fun identityFromHandshake(handshake: Rt85Protocol.HandshakeResponse): RadioIdentity =
        RadioIdentity(
            model = model,
            identHex = Hex.format(handshake.raw),
            firmwareLabel = handshake.tag,
            firmwareHex = Hex.format(handshake.tagBytes),
            baseType = handshake.tag,
            isOriginalFirmware = null,
        )

    private fun enterSession(stream: SerialStream, request: ByteArray, operation: String) {
        stream.write(request)
        val ack = try {
            stream.readExact(ACK_SIZE, blockTimeoutMs, "$operation mode ACK")
        } catch (error: Exception) {
            val detail = error.message ?: error.javaClass.simpleName
            throw RadioException(
                "Radio did not acknowledge $operation mode: $detail",
                error,
            )
        }
        if (!ack.contentEquals(Rt85Protocol.readyAck())) {
            throw RadioException(
                "Radio refused $operation mode with response ${Hex.format(ack)}.",
            )
        }
    }

    private fun readMemory(stream: SerialStream): ByteArray {
        val image = ByteArray(Rt85Protocol.MEMORY_SIZE)
        var offset = 0
        for (address in 0 until Rt85Protocol.MEMORY_SIZE step Rt85Protocol.BLOCK_SIZE) {
            val block = readBlock(stream, address, Rt85Protocol.BLOCK_SIZE)
            block.copyInto(image, destinationOffset = offset)
            offset += block.size
        }
        return image
    }

    private fun readBlock(stream: SerialStream, address: Int, length: Int): ByteArray {
        val blockName = String.format(Locale.ROOT, "block 0x%04X", address)
        stream.write(Rt85Protocol.readBlockRequest(address, length))
        val raw = stream.readExact(
            length + 13,
            blockTimeoutMs,
            "data for $blockName",
        )
        val data = try {
            Rt85Protocol.parseReadBlockResponse(raw, address, length)
        } catch (error: IllegalArgumentException) {
            throw RadioException("Invalid response for $blockName: ${error.message}", error)
        }
        sleep(postBlockDelayMs)
        return data
    }

    private fun sendWriteBlock(stream: SerialStream, address: Int, data: ByteArray) {
        val blockName = String.format(Locale.ROOT, "write block 0x%04X", address)
        stream.write(Rt85Protocol.writeBlockRequest(address, data))
        val ack = try {
            stream.readExact(ACK_SIZE, blockTimeoutMs, "ACK for $blockName")
        } catch (error: Exception) {
            val detail = error.message ?: error.javaClass.simpleName
            throw RadioException("No ACK for $blockName: $detail", error)
        }
        if (!ack.contentEquals(Rt85Protocol.readyAck())) {
            throw RadioException(
                "Radio refused $blockName with response ${Hex.format(ack)}.",
            )
        }
        sleep(postBlockDelayMs)
    }

    private fun validateImageForWrite(image: RadioImage) {
        if (image.model != model) {
            throw RadioException("Only Retevis RT-85 images can be written by this driver.")
        }
        if (image.size != Rt85Protocol.MEMORY_SIZE) {
            throw RadioException(
                "RT-85 image must be ${Rt85Protocol.MEMORY_SIZE} bytes; got ${image.size}.",
            )
        }
        val expectedHandshake = parseHexBytes(image.identity.identHex)
            ?: throw RadioException(
                "Image metadata does not match the image contents. " +
                    "Read the radio again and save a fresh backup.",
            )
        val parsedHandshake = try {
            Rt85Protocol.parseHandshakeResponse(expectedHandshake)
        } catch (error: IllegalArgumentException) {
            throw RadioException(
                "Image metadata does not match the image contents. " +
                    "Read the radio again and save a fresh backup.",
                error,
            )
        }
        val metadataMatches = parsedHandshake.tagBytes.contentEquals(Rt85Protocol.MODEL_TAG) &&
            image.identity.model == model &&
            image.identity.identHex == Hex.format(expectedHandshake) &&
            image.identity.firmwareLabel == parsedHandshake.tag &&
            image.identity.firmwareHex == Hex.format(parsedHandshake.tagBytes) &&
            image.identity.baseType == parsedHandshake.tag &&
            image.identity.isOriginalFirmware == null
        if (!metadataMatches) {
            throw RadioException(
                "Image metadata does not match the image contents. " +
                    "Read the radio again and save a fresh backup.",
            )
        }
    }

    private fun parseHexBytes(text: String): ByteArray? {
        val tokens = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        val result = ByteArray(tokens.size)
        tokens.forEachIndexed { index, token ->
            if (!token.matches(Regex("[0-9A-Fa-f]{2}"))) return null
            result[index] = token.toInt(16).toByte()
        }
        return result
    }

    private fun firstSignificantMismatchOffset(expected: ByteArray, actual: ByteArray): Int {
        for (index in expected.indices) {
            if (expected[index] == actual[index]) continue
            val ignoredBits = VOLATILE_VERIFY_MASKS[index] ?: 0
            val difference = (expected[index].toInt() xor actual[index].toInt()) and 0xFF
            if (ignoredBits != 0 && (difference and ignoredBits.inv() and 0xFF) == 0) {
                continue
            }
            return index
        }
        return -1
    }

    private fun drainInput(transport: SerialTransport) {
        try {
            var chunks = 0
            while (chunks < 8) {
                val chunk = transport.read(drainTimeoutMs)
                if (chunk.isEmpty()) break
                chunks++
            }
        } catch (_: Exception) {
            // Best-effort cleanup of the stale exit response before verification.
        }
    }

    private fun sleep(delayMs: Long) {
        if (delayMs > 0) {
            Thread.sleep(delayMs)
        }
    }

    companion object {
        private const val ACK_SIZE = 7

        // The RT-85 sets reserved work-mode bit 0x20 at 0x1140 when leaving
        // write mode; tolerate only that observed bit during read-back checks.
        private val VOLATILE_VERIFY_MASKS = mapOf(0x1140 to 0x20)
    }
}
