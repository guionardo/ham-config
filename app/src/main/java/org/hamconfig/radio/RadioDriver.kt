package org.hamconfig.radio

import org.hamconfig.transport.SerialTransport

enum class RadioWritePhase {
    PREPARING,
    WRITING,
    VERIFYING,
    DONE,
}

data class RadioWriteProgress(
    val phase: RadioWritePhase,
    val completedBlocks: Int = 0,
    val totalBlocks: Int = 0,
)

/**
 * Boundary between radio-specific protocols and the rest of the app.
 * Implementations own the transport lifecycle: they open it, run the
 * transaction, and always close it before returning.
 */
interface RadioDriver {
    val model: RadioModel

    /** Serial baud rate required by this radio's clone protocol. */
    val baudRate: Int

    fun read(transport: SerialTransport): RadioImage

    /**
     * Writes [image] to the matching connected radio and verifies the written
     * image by reading it back. Returns the verified read-back image.
     */
    fun write(
        transport: SerialTransport,
        image: RadioImage,
        onProgress: (RadioWriteProgress) -> Unit = {},
    ): RadioImage
}
