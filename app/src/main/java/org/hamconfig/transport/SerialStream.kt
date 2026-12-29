package org.hamconfig.transport

import java.io.IOException

class SerialTimeoutException(message: String) : IOException(message)

/**
 * Exact-length reader over [SerialTransport]. Transports may return more bytes
 * than requested in a single call, so excess bytes are buffered for the next
 * read rather than discarded.
 */
internal class SerialStream(
    private val transport: SerialTransport,
) {
    private val pending = ArrayDeque<Byte>()

    fun write(bytes: ByteArray) {
        transport.write(bytes)
    }

    fun readExact(count: Int, timeoutMs: Int, label: String): ByteArray {
        require(count >= 0) { "count must not be negative" }
        val result = ByteArray(count)
        var offset = 0
        val deadlineNanos = System.nanoTime() + timeoutMs.toLong() * 1_000_000L

        while (offset < count) {
            while (offset < count && pending.isNotEmpty()) {
                result[offset++] = pending.removeFirst()
            }
            if (offset == count) break

            val remainingMs = ((deadlineNanos - System.nanoTime()) / 1_000_000L).toInt()
            if (remainingMs <= 0) {
                throw SerialTimeoutException(
                    "Timed out reading $count bytes ($label): got $offset bytes",
                )
            }
            val chunk = transport.read(remainingMs)
            if (chunk.isEmpty()) {
                throw SerialTimeoutException(
                    "Timed out reading $count bytes ($label): got $offset bytes",
                )
            }
            chunk.forEach { pending.addLast(it) }
        }
        return result
    }

    fun clearPending() {
        pending.clear()
    }
}
