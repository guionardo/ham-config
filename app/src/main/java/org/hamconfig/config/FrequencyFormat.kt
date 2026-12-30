package org.hamconfig.config

import java.util.Locale

/**
 * Formats frequencies for the editor UI using kHz (3 decimal places) when the
 * value is kHz-aligned, and enough extra digits (up to 6) to preserve finer
 * 10 Hz / 12.5 kHz channel spacing without losing precision.
 */
object FrequencyFormat {
    fun formatMhz(hz: Long): String {
        if (hz % 1_000L == 0L) {
            return String.format(Locale.ROOT, "%.3f", hz / 1_000_000.0)
        }
        return String.format(Locale.ROOT, "%.6f", hz / 1_000_000.0)
            .trimEnd('0')
            .trimEnd('.')
    }

    fun parseMhz(text: String): Long? {
        val value = text.trim()
        if (value.isEmpty()) return 0L
        val parts = value.split(".")
        if (parts.size > 2) return null
        val mhzText = parts[0].ifEmpty { "0" }
        if (!mhzText.all { it.isDigit() }) return null
        val mhz = mhzText.toLongOrNull() ?: return null
        val fraction = if (parts.size == 2) parts[1] else ""
        if (!fraction.all { it.isDigit() } || fraction.length > 6) return null
        val hz = fraction.padEnd(6, '0').toLongOrNull() ?: return null
        return mhz * 1_000_000L + hz
    }
}
