package org.hamconfig.config

import org.hamconfig.radio.RadioIdentity
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import org.hamconfig.transport.Hex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioConfigurationCodecTest {
    @Test
    fun `settings edits follow decoded fields and reject unsupported values before creating a draft`() {
        val uv = RadioConfigurationCodecs.forModel(RadioModel.BAOFENG_UV5R).decode(blankUv5rImage())
        val rt = RadioConfigurationCodecs.forModel(RadioModel.RETE_VIS_RT85).decode(blankRt85Image())
        for (configuration in listOf(uv, rt)) {
            for (field in configuration.settings) {
                assertNull(configuration.withSettingValue(field.id, field.minValue - 1))
                assertNull(configuration.withSettingValue(field.id, field.maxValue + 1))
                assertNull(configuration.withSettingValue(field.id, field.value))
                val next = if (field.value == field.minValue) field.maxValue else field.minValue
                val edited = checkNotNull(configuration.withSettingValue(field.id, next))
                assertEquals(configuration.channels, edited.channels)
                assertEquals(
                    configuration.settings.map { if (it.id == field.id) it.copy(value = next) else it },
                    edited.settings,
                )
            }
        }
        assertNull(rt.withSettingValue(ConfigSettingIds.BACKLIGHT_TIMEOUT, 5))
        assertNull(uv.withSettingValue("unknown", 1))
        assertEquals(24, uv.settings.single { it.id == ConfigSettingIds.BACKLIGHT_TIMEOUT }.maxValue)
    }

    @Test
    fun `UV-5R channels and settings round trip while preserving unknown bytes`() {
        val codec = RadioConfigurationCodecs.forModel(RadioModel.BAOFENG_UV5R)
        val base = blankUv5rImage()
        val configuration = sampleUv5rConfiguration(codec.capabilities)
        val encoded = codec.encode(base, configuration)

        val decoded = codec.decode(encoded)

        assertEquals(configuration.channels.sortedBy { it.location }, decoded.channels)
        assertEquals(configuration.settings, decoded.settings)
        assertEquals(0xAB.toByte(), encoded.bytes[0x0B08])

        val reopened = codec.encode(encoded, decoded)
        assertArrayEquals(encoded.bytes, reopened.bytes)
    }

    @Test
    fun `UV-5R existing channel unknown bits are preserved when encoding edits`() {
        val codec = RadioConfigurationCodecs.forModel(RadioModel.BAOFENG_UV5R)
        val encoded = codec.encode(blankUv5rImage(), sampleUv5rConfiguration(codec.capabilities))
        val bytes = encoded.bytes.copyOf()
        val channelOffset = 0x0008
        bytes[channelOffset + 14] = (bytes[channelOffset + 14].toInt() or 0x80).toByte()
        bytes[channelOffset + 15] = (bytes[channelOffset + 15].toInt() or 0x80).toByte()
        val marked = RadioImage(encoded.model, encoded.identity, bytes)
        val decoded = codec.decode(marked)
        val edited = decoded.copy(
            channels = decoded.channels.map { channel ->
                if (channel.location == 0) channel.copy(name = "EDITED") else channel
            },
        )
        val reencoded = codec.encode(marked, edited)

        assertTrue((reencoded.bytes[channelOffset + 14].toInt() and 0x80) != 0)
        assertTrue((reencoded.bytes[channelOffset + 15].toInt() and 0x80) != 0)
        assertEquals("EDITED", codec.decode(reencoded).channels.first { it.location == 0 }.name)
    }

    @Test
    fun `UV-5R encoder clears removed channel slot`() {
        val codec = RadioConfigurationCodecs.forModel(RadioModel.BAOFENG_UV5R)
        val configuration = sampleUv5rConfiguration(codec.capabilities)
        val encoded = codec.encode(blankUv5rImage(), configuration)

        val reduced = configuration.copy(
            channels = configuration.channels.filterNot { it.location == 1 },
        )
        val reencoded = codec.encode(encoded, reduced)

        assertNull(codec.decode(reencoded).channelByLocation[1])
        assertEquals(0xFF, reencoded.bytes[0x0008 + 16].toInt() and 0xFF)
    }

    @Test
    fun `RT-85 channels and settings round trip with bitmaps and unknown bits`() {
        val codec = RadioConfigurationCodecs.forModel(RadioModel.RETE_VIS_RT85)
        val base = blankRt85Image()
        val configuration = sampleRt85Configuration(codec.capabilities)
        val encoded = codec.encode(base, configuration)

        val decoded = codec.decode(encoded)

        assertEquals(configuration.channels.sortedBy { it.location }, decoded.channels)
        assertEquals(listOf(3, 1), decoded.settings.map { it.value })
        assertEquals(
            "94 25 C1 02 94 25 C1 02 B5 02 B5 02 10 04 04 54 41 4C 4B 30 31",
            Hex.format(encoded.bytes.copyOfRange(0, 21)),
        )
        assertEquals(0x07, encoded.bytes[0x1180].toInt() and 0xFF)
        assertEquals(0x80, encoded.bytes[0x1180 + 24].toInt() and 0xFF)
        assertEquals(0x05, encoded.bytes[0x11A0].toInt() and 0xFF)
        assertEquals(0x80, encoded.bytes[0x11A0 + 24].toInt() and 0xFF)

        val reopened = codec.encode(encoded, decoded)
        assertArrayEquals(encoded.bytes, reopened.bytes)
    }

    @Test
    fun `RT-85 settings edits preserve unknown bits`() {
        val codec = RadioConfigurationCodecs.forModel(RadioModel.RETE_VIS_RT85)
        val base = blankRt85Image()
        val decoded = codec.decode(base)
        val edited = decoded.copy(
            settings = decoded.settings.map { setting ->
                when (setting.id) {
                    ConfigSettingIds.SQUELCH -> setting.copy(value = 7)
                    ConfigSettingIds.BEEP -> setting.copy(value = 0)
                    else -> setting
                }
            },
        )
        val encoded = codec.encode(base, edited)

        assertEquals(0x27, encoded.bytes[0x116C].toInt() and 0xFF)
        assertEquals(0x11, encoded.bytes[0x116D].toInt() and 0xFF)
    }

    @Test
    fun `RT-85 encoder clears availability bit when channel removed`() {
        val codec = RadioConfigurationCodecs.forModel(RadioModel.RETE_VIS_RT85)
        val configuration = sampleRt85Configuration(codec.capabilities)
        val encoded = codec.encode(blankRt85Image(), configuration)
        val reduced = configuration.copy(
            channels = configuration.channels.filterNot { it.location == 2 },
        )
        val reencoded = codec.encode(encoded, reduced)

        assertNull(codec.decode(reencoded).channelByLocation[2])
        assertEquals(0x05, reencoded.bytes[0x1180].toInt() and 0xFF)
    }

    @Test
    fun `validator rejects invalid channels and settings`() {
        val capabilities = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R)
        val channels = listOf(
            RadioChannel(
                location = 200,
                name = "TOO-LONG-NAME",
                rxFrequencyHz = 50_000_000L,
                duplex = Duplex.PLUS,
                offsetHz = 0L,
                toneMode = ToneMode.TSQL,
                txToneHz = 88.5,
                rxToneHz = 100.0,
                mode = ChannelMode.WFM,
                tuningStepKhz = 3.0,
                power = PowerLevel.MEDIUM,
            ),
        )
        val issues = RadioConfigurationValidator.validateChannels(capabilities, channels)
        val message = issues.joinToString("\n") { it.toString() }
        assertTrue(message.contains("location must be between"))
        assertTrue(message.contains("maximum is 7"))
        assertTrue(message.contains("outside the radio's bands"))
        assertTrue(message.contains("offset must be a positive 10 Hz step"))
        assertTrue(message.contains("TSQL requires matching TX and RX tones"))
        assertTrue(message.contains("mode WFM is not supported"))
        assertTrue(message.contains("tuning step 3.0 kHz is not supported"))
        assertTrue(message.contains("power Mid is not supported"))

        val settings = listOf(
            RadioSettingField("squelch", "Squelch", 12, 0, 9),
            RadioSettingField("beep", "Beep", 1, 0, 1),
        )
        assertTrue(
            RadioConfigurationValidator.validateSettings(settings)
                .joinToString().contains("Squelch must be between"),
        )
    }

    @Test
    fun `codec rejects wrong model image before editing`() {
        val codec = RadioConfigurationCodecs.forModel(RadioModel.RETE_VIS_RT85)
        val configuration = sampleRt85Configuration(codec.capabilities)
        val error = assertThrows(RadioConfigurationException::class.java) {
            codec.encode(blankUv5rImage(), configuration)
        }
        assertTrue(error.message.orEmpty().contains("only Retevis RT-85"))
    }

    private fun sampleUv5rConfiguration(capabilities: RadioCapabilities): RadioConfiguration =
        RadioConfiguration(
            model = RadioModel.BAOFENG_UV5R,
            capabilities = capabilities,
            channels = listOf(
                RadioChannel(
                    location = 0,
                    name = "CALL",
                    rxFrequencyHz = 146_520_000L,
                    mode = ChannelMode.FM,
                    tuningStepKhz = 5.0,
                    power = PowerLevel.HIGH,
                ),
                RadioChannel(
                    location = 1,
                    name = "RPT",
                    rxFrequencyHz = 147_000_000L,
                    duplex = Duplex.PLUS,
                    offsetHz = 600_000L,
                    toneMode = ToneMode.TSQL,
                    txToneHz = 100.0,
                    rxToneHz = 100.0,
                    mode = ChannelMode.NFM,
                    tuningStepKhz = 5.0,
                    skip = true,
                    power = PowerLevel.LOW,
                ),
                RadioChannel(
                    location = 2,
                    name = "UHF",
                    rxFrequencyHz = 446_000_000L,
                    duplex = Duplex.MINUS,
                    offsetHz = 5_000_000L,
                    toneMode = ToneMode.DTCS,
                    dtcsCode = 23,
                    rxDtcsCode = 23,
                    dtcsPolarity = "NR",
                    mode = ChannelMode.FM,
                    tuningStepKhz = 5.0,
                    power = PowerLevel.HIGH,
                ),
                RadioChannel(
                    location = 3,
                    name = "SPLIT",
                    rxFrequencyHz = 145_500_000L,
                    duplex = Duplex.SPLIT,
                    offsetHz = 445_500_000L,
                    toneMode = ToneMode.CROSS,
                    crossMode = "Tone->DTCS",
                    txToneHz = 88.5,
                    rxDtcsCode = 25,
                    dtcsPolarity = "NN",
                    mode = ChannelMode.FM,
                    tuningStepKhz = 5.0,
                    power = PowerLevel.HIGH,
                ),
                RadioChannel(
                    location = 127,
                    name = "END",
                    rxFrequencyHz = 439_000_000L,
                    duplex = Duplex.OFF,
                    mode = ChannelMode.NFM,
                    tuningStepKhz = 5.0,
                    power = PowerLevel.LOW,
                ),
            ),
            settings = listOf(
                RadioSettingField(ConfigSettingIds.SQUELCH, "Squelch", 3, 0, 9),
                RadioSettingField(
                    ConfigSettingIds.BACKLIGHT_TIMEOUT,
                    "Backlight timeout",
                    5,
                    0,
                    24,
                    "s",
                ),
                RadioSettingField(ConfigSettingIds.BEEP, "Keypad beep", 1, 0, 1),
            ),
        )

    private fun sampleRt85Configuration(capabilities: RadioCapabilities): RadioConfiguration =
        RadioConfiguration(
            model = RadioModel.RETE_VIS_RT85,
            capabilities = capabilities,
            channels = listOf(
                RadioChannel(
                    location = 1,
                    name = "TALK01",
                    rxFrequencyHz = 462_125_000L,
                    toneMode = ToneMode.TSQL,
                    txToneHz = 69.3,
                    rxToneHz = 69.3,
                    mode = ChannelMode.FM,
                    tuningStepKhz = 12.5,
                    power = PowerLevel.HIGH,
                ),
                RadioChannel(
                    location = 2,
                    name = "RPT",
                    rxFrequencyHz = 146_520_000L,
                    duplex = Duplex.PLUS,
                    offsetHz = 600_000L,
                    toneMode = ToneMode.TONE,
                    txToneHz = 100.0,
                    rxToneHz = 88.5,
                    mode = ChannelMode.NFM,
                    tuningStepKhz = 5.0,
                    skip = true,
                    power = PowerLevel.MEDIUM,
                ),
                RadioChannel(
                    location = 3,
                    name = "DTCS",
                    rxFrequencyHz = 147_180_000L,
                    duplex = Duplex.MINUS,
                    offsetHz = 600_000L,
                    toneMode = ToneMode.DTCS,
                    dtcsCode = 23,
                    rxDtcsCode = 23,
                    dtcsPolarity = "RN",
                    mode = ChannelMode.WFM,
                    tuningStepKhz = 25.0,
                    power = PowerLevel.LOW,
                ),
                RadioChannel(
                    location = 200,
                    name = "SPLIT",
                    rxFrequencyHz = 439_000_000L,
                    duplex = Duplex.SPLIT,
                    offsetHz = 400_000_000L,
                    toneMode = ToneMode.CROSS,
                    crossMode = "->Tone",
                    rxToneHz = 123.0,
                    mode = ChannelMode.FM,
                    tuningStepKhz = 10.0,
                    power = PowerLevel.HIGH,
                ),
            ),
            settings = listOf(
                RadioSettingField(ConfigSettingIds.SQUELCH, "Squelch", 3, 0, 9),
                RadioSettingField(ConfigSettingIds.BEEP, "Keypad beep", 1, 0, 1),
            ),
        )

    private fun blankUv5rImage(): RadioImage {
        val bytes = ByteArray(0x1948) { 0xFF.toByte() }
        bytes[0x0E28] = 3
        bytes[0x0E2E] = 5
        bytes[0x0E30] = 1
        bytes[0x0B08] = 0xAB.toByte()
        return RadioImage(
            model = RadioModel.BAOFENG_UV5R,
            identity = RadioIdentity(
                model = RadioModel.BAOFENG_UV5R,
                identHex = "AA 42 46 42 32 39 31 DD",
                firmwareLabel = "Ver  BFB291",
                firmwareHex = "20 20 56 65 72 20 20 42 46 42 32 39 31 20",
                baseType = "BFB",
                isOriginalFirmware = false,
            ),
            bytes = bytes,
        )
    }

    private fun blankRt85Image(): RadioImage {
        val bytes = ByteArray(0x22A0)
        bytes[0x116C] = 0x23
        bytes[0x116D] = 0x91.toByte()
        val identity = RadioIdentity(
            model = RadioModel.RETE_VIS_RT85,
            identHex = "00",
            firmwareLabel = "UV88",
            firmwareHex = "55 56 38 38",
            baseType = "UV88",
            isOriginalFirmware = null,
        )
        return RadioImage(
            model = RadioModel.RETE_VIS_RT85,
            identity = identity,
            bytes = bytes,
        )
    }
}
