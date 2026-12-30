package org.hamconfig.config

import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeaterChannelBuilderTest {
    private val capabilities = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R)

    @Test
    fun `builds plus offset repeater with CTCSS tone`() {
        val base = RadioChannel(location = 5, name = "", rxFrequencyHz = 146_520_000L)

        val channel = RepeaterChannelBuilder.build(
            base = base,
            name = "RPT2M",
            outputFrequencyHz = 147_000_000L,
            direction = Duplex.PLUS,
            offsetHz = 600_000L,
            toneMode = ToneMode.TONE,
            ctcssToneHz = 100.0,
            mode = ChannelMode.FM,
            power = PowerLevel.HIGH,
            comment = "local repeater",
        )

        assertEquals(147_000_000L, channel.rxFrequencyHz)
        assertEquals(147_600_000L, channel.txFrequencyHz)
        assertEquals(Duplex.PLUS, channel.duplex)
        assertEquals(600_000L, channel.offsetHz)
        assertEquals(ToneMode.TONE, channel.toneMode)
        assertEquals(100.0, channel.txToneHz, 0.001)
        assertEquals(88.5, channel.rxToneHz, 0.001)
        assertEquals("RPT2M", channel.name)
        assertEquals("local repeater", channel.comment)
        assertTrue(channel.txFrequencyHz in capabilities.frequencyBandsHz[0])
        assertTrue(RadioConfigurationValidator.validateChannels(capabilities, listOf(channel)).isEmpty())
    }

    @Test
    fun `builds minus offset repeater with DTCS`() {
        val base = RadioChannel(location = 6, name = "", rxFrequencyHz = 146_520_000L)

        val channel = RepeaterChannelBuilder.build(
            base = base,
            name = "DCSRPT",
            outputFrequencyHz = 440_000_000L,
            direction = Duplex.MINUS,
            offsetHz = 5_000_000L,
            toneMode = ToneMode.DTCS,
            dtcsCode = 23,
            dtcsPolarity = "NR",
            mode = ChannelMode.NFM,
            power = PowerLevel.LOW,
        )

        assertEquals(435_000_000L, channel.txFrequencyHz)
        assertEquals(ToneMode.DTCS, channel.toneMode)
        assertEquals(23, channel.dtcsCode)
        assertEquals(23, channel.rxDtcsCode)
        assertEquals("NR", channel.dtcsPolarity)
        assertEquals(ChannelMode.NFM, channel.mode)
        assertEquals(PowerLevel.LOW, channel.power)
        assertTrue(RadioConfigurationValidator.validateChannels(capabilities, listOf(channel)).isEmpty())
    }


    @Test
    fun `infers IARU Region 2 shifts from output frequency`() {
        assertEquals(
            RepeaterChannelBuilder.ShiftSuggestion(Duplex.PLUS, 600_000L),
            RepeaterChannelBuilder.inferShift(147_180_000L),
        )
        assertEquals(
            RepeaterChannelBuilder.ShiftSuggestion(Duplex.PLUS, 600_000L),
            RepeaterChannelBuilder.inferShift(146_000_000L),
        )
        assertEquals(
            RepeaterChannelBuilder.ShiftSuggestion(Duplex.MINUS, 600_000L),
            RepeaterChannelBuilder.inferShift(146_600_000L),
        )
        assertEquals(
            RepeaterChannelBuilder.ShiftSuggestion(Duplex.MINUS, 600_000L),
            RepeaterChannelBuilder.inferShift(147_990_000L),
        )
        assertEquals(
            RepeaterChannelBuilder.ShiftSuggestion(Duplex.MINUS, 5_000_000L),
            RepeaterChannelBuilder.inferShift(439_100_000L),
        )
        assertEquals(
            RepeaterChannelBuilder.ShiftSuggestion(Duplex.SIMPLEX, 0L),
            RepeaterChannelBuilder.inferShift(146_520_000L),
        )
    }

    @Test
    fun `simplex suggestion clears offset and validates`() {
        val base = RadioChannel(location = 8, name = "", rxFrequencyHz = 146_520_000L)
        val channel = RepeaterChannelBuilder.build(
            base,
            "CALL",
            146_520_000L,
            Duplex.SIMPLEX,
            5_000_000L,
            ToneMode.NONE,
        )
        assertEquals(Duplex.SIMPLEX, channel.duplex)
        assertEquals(0L, channel.offsetHz)
        assertEquals(146_520_000L, channel.txFrequencyHz)
        assertTrue(RadioConfigurationValidator.validateChannels(capabilities, listOf(channel)).isEmpty())
    }

    @Test
    fun `repeater with TSQL sets both tones and no tone clears stored tone`() {
        val base = RadioChannel(location = 7, name = "", rxFrequencyHz = 146_520_000L)
        val tsql = RepeaterChannelBuilder.build(
            base,
            "TSQL",
            145_000_000L,
            Duplex.MINUS,
            600_000L,
            ToneMode.TSQL,
            ctcssToneHz = 123.0,
        )
        assertEquals(123.0, tsql.txToneHz, 0.001)
        assertEquals(123.0, tsql.rxToneHz, 0.001)

        val none = RepeaterChannelBuilder.build(
            base,
            "OPEN",
            145_000_000L,
            Duplex.MINUS,
            600_000L,
            ToneMode.NONE,
            ctcssToneHz = 123.0,
        )
        assertEquals(ToneMode.NONE, none.toneMode)
        assertEquals(88.5, none.txToneHz, 0.001)
    }
}
