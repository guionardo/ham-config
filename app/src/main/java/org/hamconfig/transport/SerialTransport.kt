package org.hamconfig.transport

import java.io.Closeable

/**
 * Minimal byte-stream boundary between USB cable setup and radio protocols.
 * Radio drivers in later phases depend on this interface, not on Android USB classes.
 */
interface SerialTransport : Closeable {
    val description: String

    fun open()

    fun write(bytes: ByteArray)

    /**
     * Reads whatever bytes are available within [timeoutMs].
     * Returns an empty array when no data arrives before the timeout.
     */
    fun read(timeoutMs: Int): ByteArray
}
