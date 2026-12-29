package org.hamconfig.transport

object Hex {
    private const val DIGITS = "0123456789ABCDEF"

    fun format(bytes: ByteArray): String = buildString(bytes.size * 3) {
        bytes.forEachIndexed { index, byte ->
            if (index > 0) append(' ')
            val value = byte.toInt() and 0xFF
            append(DIGITS[value ushr 4])
            append(DIGITS[value and 0x0F])
        }
    }
}
