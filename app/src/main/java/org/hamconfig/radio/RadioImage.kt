package org.hamconfig.radio

import java.security.MessageDigest
import java.util.Locale

class RadioImage(
    val model: RadioModel,
    val identity: RadioIdentity,
    val bytes: ByteArray,
) {
    val size: Int = bytes.size

    val sha256: String = sha256Hex(bytes)

    fun copyBytes(): ByteArray = bytes.copyOf()
}

private fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return buildString(digest.size * 2) {
        digest.forEach { byte ->
            append(String.format(Locale.ROOT, "%02x", byte.toInt() and 0xFF))
        }
    }
}
