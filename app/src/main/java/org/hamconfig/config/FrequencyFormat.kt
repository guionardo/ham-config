package org.hamconfig.config

import java.text.DecimalFormatSymbols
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
        return checkedCombineMhz(mhz, hz)
    }

    internal fun checkedCombineMhz(mhz: Long, fractionHz: Long): Long? {
        if (mhz < 0L || fractionHz < 0L || fractionHz >= 1_000_000L) return null
        val maxMhz = (Long.MAX_VALUE - fractionHz) / 1_000_000L
        if (mhz > maxMhz) return null
        return mhz * 1_000_000L + fractionHz
    }
}

/**
 * Localized decimal presentation/parsing for editor inputs. The canonical
 * CHIRP CSV and codec formatting stay dot-decimal in [FrequencyFormat].
 */
object LocalizedDecimal {
    fun separator(locale: Locale = Locale.getDefault()): Char =
        DecimalFormatSymbols.getInstance(locale).decimalSeparator

    fun formatFixed(
        value: Double,
        decimals: Int,
        locale: Locale = Locale.getDefault(),
    ): String {
        val canonical = String.format(Locale.ROOT, "%.${decimals}f", value)
        val separator = separator(locale)
        return if (separator == '.') canonical else canonical.replace('.', separator)
    }

    fun formatMhz(
        hz: Long,
        locale: Locale = Locale.getDefault(),
    ): String {
        val canonical = FrequencyFormat.formatMhz(hz)
        val separator = separator(locale)
        return if (separator == '.') canonical else canonical.replace('.', separator)
    }

    fun parseMhz(
        text: String,
        locale: Locale = Locale.getDefault(),
    ): Long? {
        val raw = text.trim()
        if (raw.isEmpty()) return 0L
        val separator = separator(locale)
        val normalized = when {
            separator == '.' -> raw
            raw.contains(separator) && raw.contains('.') -> return null
            raw.contains(separator) -> raw.replace(separator, '.')
            else -> raw
        }
        return FrequencyFormat.parseMhz(normalized)
    }
}
