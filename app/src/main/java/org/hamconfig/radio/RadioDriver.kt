package org.hamconfig.radio

import org.hamconfig.transport.SerialTransport

/**
 * Boundary between radio-specific protocols and the rest of the app.
 * Implementations own the transport lifecycle: they open it, run the
 * transaction, and always close it before returning.
 */
interface RadioDriver {
    val model: RadioModel

    fun read(transport: SerialTransport): RadioImage
}
