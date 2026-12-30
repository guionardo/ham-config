package org.hamconfig.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrequencyFormatTest {
    @Test
    fun `formats kHz-aligned frequencies and offsets with three decimals`() {
        assertEquals("146.940", FrequencyFormat.formatMhz(146_940_000L))
        assertEquals("147.180", FrequencyFormat.formatMhz(147_180_000L))
        assertEquals("0.600", FrequencyFormat.formatMhz(600_000L))
        assertEquals("5.000", FrequencyFormat.formatMhz(5_000_000L))
        assertEquals("0.000", FrequencyFormat.formatMhz(0L))
    }

    @Test
    fun `preserves finer channel spacing when needed`() {
        assertEquals("145.2125", FrequencyFormat.formatMhz(145_212_500L))
        assertEquals("144.00625", FrequencyFormat.formatMhz(144_006_250L))
        assertEquals("146.52001", FrequencyFormat.formatMhz(146_520_010L))
    }

    @Test
    fun `rejects signed and overflowing MHz input without wraparound`() {
        assertNull(FrequencyFormat.parseMhz("18446744073856.071616"))
        assertNull(FrequencyFormat.parseMhz("9223372036854775.807"))
        assertNull(FrequencyFormat.parseMhz("-146.520"))
        assertNull(FrequencyFormat.parseMhz("+146.520"))
        assertNull(FrequencyFormat.parseMhz("146.-5"))
        assertEquals(146_520_010L, FrequencyFormat.parseMhz("146.52001"))
        assertEquals(1L, FrequencyFormat.parseMhz("0.000001"))

        val ptBr = java.util.Locale.forLanguageTag("pt-BR")
        assertNull(LocalizedDecimal.parseMhz("18446744073856,071616", ptBr))
        assertNull(LocalizedDecimal.parseMhz("-146,520", ptBr))
        assertNull(LocalizedDecimal.parseMhz("+146,520", ptBr))
        assertEquals(146_520_010L, LocalizedDecimal.parseMhz("146,52001", ptBr))
        assertEquals(146_520_010L, LocalizedDecimal.parseMhz("146.52001", ptBr))
    }

    @Test
    fun `parses MHz text with up to six decimals`() {
        assertEquals(147_180_000L, FrequencyFormat.parseMhz("147.180"))
        assertEquals(0L, FrequencyFormat.parseMhz(""))
        assertEquals(145_212_500L, FrequencyFormat.parseMhz("145.2125"))
        assertNull(FrequencyFormat.parseMhz("not-a-number"))
    }
}
