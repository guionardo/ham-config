package org.hamconfig.transport

import java.io.ByteArrayOutputStream

sealed interface ProbeOutcome {
    data class LoopbackVerified(val payloadHex: String) : ProbeOutcome
    data class LoopbackMismatch(val expectedHex: String, val actualHex: String) : ProbeOutcome
    data class NoResponse(val expectedHex: String) : ProbeOutcome
    data class Failed(val message: String) : ProbeOutcome
}

/**
 * Safe transport sanity check. The caller is expected to loop TX back to RX
 * with the radio disconnected; no radio protocol bytes are sent here.
 */
class TransportProbe(
    private val payload: ByteArray = "HAMCONFIG\n".encodeToByteArray(),
    private val readAttempts: Int = 6,
    private val readTimeoutMs: Int = 150,
) {
    fun runLoopback(transport: SerialTransport): ProbeOutcome {
        return try {
            transport.open()
            transport.write(payload)

            val received = ByteArrayOutputStream(payload.size)
            var attempts = 0
            while (received.size() < payload.size && attempts < readAttempts) {
                val chunk = transport.read(readTimeoutMs)
                if (chunk.isNotEmpty()) {
                    received.write(chunk)
                }
                attempts++
            }

            val actual = received.toByteArray()
            val expectedHex = Hex.format(payload)
            when {
                actual.isEmpty() -> ProbeOutcome.NoResponse(expectedHex)
                actual.contentEquals(payload) -> ProbeOutcome.LoopbackVerified(expectedHex)
                else -> ProbeOutcome.LoopbackMismatch(expectedHex, Hex.format(actual))
            }
        } catch (error: Exception) {
            ProbeOutcome.Failed(error.message ?: error.javaClass.simpleName)
        } finally {
            runCatching { transport.close() }
        }
    }
}
