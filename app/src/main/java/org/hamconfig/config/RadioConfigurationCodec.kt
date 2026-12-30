package org.hamconfig.config

import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import kotlin.math.abs
import kotlin.math.roundToInt

interface RadioConfigurationCodec {
    val model: RadioModel
    val capabilities: RadioCapabilities

    fun decode(image: RadioImage): RadioConfiguration

    fun encode(image: RadioImage, configuration: RadioConfiguration): RadioImage

    fun validate(configuration: RadioConfiguration): List<ConfigValidationIssue> =
        RadioConfigurationValidator.validate(configuration)
}

object RadioConfigurationCodecs {
    private val uv5r = Uv5rConfigurationCodec()
    private val rt85 = Rt85ConfigurationCodec()

    fun forModel(model: RadioModel): RadioConfigurationCodec = when (model) {
        RadioModel.BAOFENG_UV5R -> uv5r
        RadioModel.RETE_VIS_RT85 -> rt85
    }
}

internal class Uv5rConfigurationCodec : RadioConfigurationCodec {
    override val model: RadioModel = RadioModel.BAOFENG_UV5R
    override val capabilities: RadioCapabilities =
        RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R)

    override fun decode(image: RadioImage): RadioConfiguration {
        requireImage(image)
        val bytes = image.bytes
        val channels = buildList {
            for (slot in 0..127) {
                val offset = MEM_BASE + slot * MEM_STRIDE
                if ((bytes[offset].toInt() and 0xFF) == 0xFF) continue
                add(decodeChannel(slot, bytes, offset))
            }
        }
        val settings = listOf(
            RadioSettingField(
                id = ConfigSettingIds.SQUELCH,
                label = "Squelch",
                value = bytes[SETTINGS_BASE].toInt() and 0xFF,
                minValue = 0,
                maxValue = 9,
            ),
            RadioSettingField(
                id = ConfigSettingIds.BACKLIGHT_TIMEOUT,
                label = "Backlight timeout",
                value = bytes[SETTINGS_BASE + 6].toInt() and 0xFF,
                minValue = 0,
                maxValue = 24,
                unit = "s",
            ),
            RadioSettingField(
                id = ConfigSettingIds.BEEP,
                label = "Keypad beep",
                value = if ((bytes[SETTINGS_BASE + 8].toInt() and 0xFF) != 0) 1 else 0,
                minValue = 0,
                maxValue = 1,
            ),
        )
        return RadioConfiguration(
            model = model,
            capabilities = capabilities,
            channels = channels,
            settings = settings,
        )
    }

    override fun encode(image: RadioImage, configuration: RadioConfiguration): RadioImage {
        requireImage(image)
        val issues = validate(configuration) + validateSettingIds(configuration)
        if (issues.isNotEmpty()) throw RadioConfigurationException(issues)

        val result = image.bytes.copyOf()
        val byLocation = configuration.channelByLocation
        for (slot in capabilities.locationRange) {
            val offset = MEM_BASE + slot * MEM_STRIDE
            val channel = byLocation[slot]
            if (channel == null) {
                if ((result[offset].toInt() and 0xFF) != 0xFF) {
                    for (i in 0 until MEM_STRIDE) result[offset + i] = 0xFF.toByte()
                    val nameOffset = NAME_BASE + slot * NAME_STRIDE
                    for (i in 0 until NAME_STRIDE) result[nameOffset + i] = 0xFF.toByte()
                }
                continue
            }
            encodeChannel(result, slot, offset, channel)
        }
        val settingsById = configuration.settings.associateBy { it.id }
        result[SETTINGS_BASE] = settingsById.getValue(ConfigSettingIds.SQUELCH).value.toByte()
        result[SETTINGS_BASE + 6] =
            settingsById.getValue(ConfigSettingIds.BACKLIGHT_TIMEOUT).value.toByte()
        result[SETTINGS_BASE + 8] =
            if (settingsById.getValue(ConfigSettingIds.BEEP).value != 0) 1 else 0
        return RadioImage(model = image.model, identity = image.identity, bytes = result)
    }

    private fun validateSettingIds(configuration: RadioConfiguration): List<ConfigValidationIssue> {
        val required = setOf(
            ConfigSettingIds.SQUELCH,
            ConfigSettingIds.BACKLIGHT_TIMEOUT,
            ConfigSettingIds.BEEP,
        )
        val present = configuration.settings.map { it.id }.toSet()
        val issues = mutableListOf<ConfigValidationIssue>()
        (required - present).sorted().forEach {
            issues += ConfigValidationIssue("Settings", "missing setting $it")
        }
        (present - required).sorted().forEach {
            issues += ConfigValidationIssue("Settings", "unsupported setting $it")
        }
        return issues
    }

    private fun decodeChannel(slot: Int, bytes: ByteArray, offset: Int): RadioChannel {
        val scope = "Channel $slot"
        val rx = decodeBcdFrequency(bytes, offset, scope, "receive frequency")
        val txBytes = bytes.copyOfRange(offset + 4, offset + 8)
        val txInhibited = txBytes.all { it == 0xFF.toByte() } || txBytes.all { it == 0x00.toByte() }
        val txRaw = if (txInhibited) 0L else decodeBcdFrequency(bytes, offset + 4, scope, "transmit frequency")
        val (duplex, offsetHz) = when {
            txInhibited -> Duplex.OFF to 0L
            rx == txRaw -> Duplex.SIMPLEX to 0L
            abs(rx - txRaw) > 70_000_000L -> Duplex.SPLIT to txRaw
            rx > txRaw -> Duplex.MINUS to (rx - txRaw)
            else -> Duplex.PLUS to (txRaw - rx)
        }

        val rxtone = readLe16(bytes, offset + 8)
        val txtone = readLe16(bytes, offset + 10)
        val tx = decodeTone(txtone, scope, "TX tone")
        val rxTone = decodeTone(rxtone, scope, "RX tone")
        val (toneMode, txHz, rxHz, dtcs, rxDtcs, polarity, crossMode) = decodeToneMode(
            tx,
            rxTone,
        )

        val mode = if ((bytes[offset + 15].toInt() and 0x40) != 0) ChannelMode.FM else ChannelMode.NFM
        val power = if ((bytes[offset + 14].toInt() and 0x03) == 0) {
            PowerLevel.HIGH
        } else {
            PowerLevel.LOW
        }
        val skip = (bytes[offset + 15].toInt() and 0x04) == 0
        val name = decodeName(bytes, NAME_BASE + slot * NAME_STRIDE, 7, 0xFF.toByte()).trimEnd()
        return RadioChannel(
            location = slot,
            name = name,
            rxFrequencyHz = rx,
            duplex = duplex,
            offsetHz = offsetHz,
            toneMode = toneMode,
            txToneHz = txHz,
            rxToneHz = rxHz,
            dtcsCode = dtcs,
            rxDtcsCode = rxDtcs,
            dtcsPolarity = polarity,
            crossMode = crossMode,
            mode = mode,
            tuningStepKhz = 5.0,
            skip = skip,
            power = power,
        )
    }

    private fun encodeChannel(bytes: ByteArray, slot: Int, offset: Int, channel: RadioChannel) {
        val existed = (bytes[offset].toInt() and 0xFF) != 0xFF
        if (!existed) {
            for (i in 0 until MEM_STRIDE) bytes[offset + i] = 0
        }
        writeBcdFrequency(bytes, offset, channel.rxFrequencyHz, "Channel ${channel.location} receive frequency")
        when (channel.duplex) {
            Duplex.OFF -> for (i in 0 until 4) bytes[offset + 4 + i] = 0xFF.toByte()
            Duplex.SIMPLEX -> writeBcdFrequency(
                bytes, offset + 4, channel.rxFrequencyHz, "Channel ${channel.location} transmit frequency",
            )
            Duplex.PLUS -> writeBcdFrequency(
                bytes, offset + 4, channel.rxFrequencyHz + channel.offsetHz,
                "Channel ${channel.location} transmit frequency",
            )
            Duplex.MINUS -> writeBcdFrequency(
                bytes, offset + 4, channel.rxFrequencyHz - channel.offsetHz,
                "Channel ${channel.location} transmit frequency",
            )
            Duplex.SPLIT -> writeBcdFrequency(
                bytes, offset + 4, channel.offsetHz, "Channel ${channel.location} split frequency",
            )
        }

        val (txRaw, rxRaw) = encodeTonePair(channel)
        writeLe16(bytes, offset + 8, rxRaw)
        writeLe16(bytes, offset + 10, txRaw)

        val powerBits = if (channel.power == PowerLevel.HIGH) 0 else 1
        bytes[offset + 14] = ((bytes[offset + 14].toInt() and 0xFC) or powerBits).toByte()
        val current15 = bytes[offset + 15].toInt() and 0xFF
        var updated15 = current15 and 0x44.inv()
        if (channel.mode == ChannelMode.FM) updated15 = updated15 or 0x40
        if (!channel.skip) updated15 = updated15 or 0x04
        bytes[offset + 15] = updated15.toByte()

        val nameOffset = NAME_BASE + slot * NAME_STRIDE
        encodeName(bytes, nameOffset, channel.name, 7, 0xFF.toByte())
    }

    private fun encodeTonePair(channel: RadioChannel): Pair<Int, Int> {
        fun value(kind: String, hz: Double, code: Int, polarity: Char): Int = when (kind) {
            "" -> 0
            "Tone" -> (hz * 10.0).roundToInt()
            "DTCS" -> {
                val index = capabilities.dtcsCodes.indexOf(code)
                check(index >= 0) { "Unsupported DTCS code $code" }
                index + 1 + if (polarity == 'R') 0x69 else 0
            }
            else -> 0
        }

        return when (channel.toneMode) {
            ToneMode.NONE -> 0 to 0
            ToneMode.TONE -> value("Tone", channel.txToneHz, channel.dtcsCode, 'N') to 0
            ToneMode.TSQL -> {
                val tx = value("Tone", channel.txToneHz, channel.dtcsCode, 'N')
                tx to value("Tone", channel.rxToneHz, channel.rxDtcsCode, 'N')
            }
            ToneMode.DTCS -> {
                val tx = value("DTCS", channel.txToneHz, channel.dtcsCode, channel.dtcsPolarity[0])
                val rx = value("DTCS", channel.rxToneHz, channel.rxDtcsCode, channel.dtcsPolarity[1])
                tx to rx
            }
            ToneMode.CROSS -> {
                val parts = channel.crossMode.split("->", limit = 2)
                val txSide = parts.getOrElse(0) { "" }
                val rxSide = parts.getOrElse(1) { "" }
                val tx = value(txSide, channel.txToneHz, channel.dtcsCode, channel.dtcsPolarity[0])
                val rx = value(rxSide, channel.rxToneHz, channel.rxDtcsCode, channel.dtcsPolarity[1])
                tx to rx
            }
        }
    }

    private fun decodeTone(raw: Int, scope: String, label: String): ToneValue {
        if (raw == 0 || raw == 0xFFFF) return ToneValue(ToneKind.OFF)
        if (raw >= 0x0258) {
            return ToneValue(ToneKind.TONE, hz = raw / 10.0)
        }
        val reversed = raw > 0x69
        val index = if (reversed) raw - 0x6A else raw - 1
        val code = capabilities.dtcsCodes.getOrNull(index)
            ?: throw configError(scope, "$label DTCS value 0x${raw.toString(16)} is invalid")
        return ToneValue(
            kind = ToneKind.DTCS,
            dtcs = code,
            polarity = if (reversed) 'R' else 'N',
        )
    }

    private fun decodeToneMode(tx: ToneValue, rx: ToneValue): DecodedTone {
        if (tx.kind == ToneKind.OFF && rx.kind == ToneKind.OFF) {
            return DecodedTone(ToneMode.NONE, 88.5, 88.5, 23, 23, "NN", "Tone->Tone")
        }
        if (tx.kind == ToneKind.TONE && rx.kind == ToneKind.OFF) {
            return DecodedTone(ToneMode.TONE, tx.hz, DEFAULT_CTCSS_HZ, 23, 23, "NN", "Tone->Tone")
        }
        if (tx.kind == ToneKind.TONE && rx.kind == ToneKind.TONE &&
            abs(tx.hz - rx.hz) < 0.05
        ) {
            return DecodedTone(ToneMode.TSQL, tx.hz, rx.hz, 23, 23, "NN", "Tone->Tone")
        }
        if (tx.kind == ToneKind.DTCS && rx.kind == ToneKind.DTCS &&
            tx.dtcs == rx.dtcs
        ) {
            return DecodedTone(
                ToneMode.DTCS,
                88.5,
                88.5,
                tx.dtcs,
                rx.dtcs,
                "${tx.polarity}${rx.polarity}",
                "Tone->Tone",
            )
        }
        val txLabel = when (tx.kind) {
            ToneKind.TONE -> "Tone"
            ToneKind.DTCS -> "DTCS"
            ToneKind.OFF -> ""
        }
        val rxLabel = when (rx.kind) {
            ToneKind.TONE -> "Tone"
            ToneKind.DTCS -> "DTCS"
            ToneKind.OFF -> ""
        }
        return DecodedTone(
            ToneMode.CROSS,
            if (tx.kind == ToneKind.TONE) tx.hz else 88.5,
            if (rx.kind == ToneKind.TONE) rx.hz else 88.5,
            if (tx.kind == ToneKind.DTCS) tx.dtcs else 23,
            if (rx.kind == ToneKind.DTCS) rx.dtcs else 23,
            "${if (tx.kind == ToneKind.DTCS) tx.polarity else 'N'}" +
                "${if (rx.kind == ToneKind.DTCS) rx.polarity else 'N'}",
            "$txLabel->$rxLabel",
        )
    }

    private fun requireImage(image: RadioImage) {
        if (image.model != model) {
            throw configError("Configuration", "only Baofeng UV-5R images can be edited here")
        }
        if (image.size != UV5R_IMAGE_SIZE) {
            throw configError(
                "Configuration",
                "UV-5R image must be $UV5R_IMAGE_SIZE bytes; got ${image.size}",
            )
        }
    }

    private companion object {
        const val UV5R_IMAGE_SIZE = 0x1948
        const val MEM_BASE = 0x0008
        const val MEM_STRIDE = 16
        const val NAME_BASE = 0x1008
        const val NAME_STRIDE = 16
        const val SETTINGS_BASE = 0x0E28
    }
}

internal class Rt85ConfigurationCodec : RadioConfigurationCodec {
    override val model: RadioModel = RadioModel.RETE_VIS_RT85
    override val capabilities: RadioCapabilities =
        RadioCapabilitiesCatalog.forModel(RadioModel.RETE_VIS_RT85)

    override fun decode(image: RadioImage): RadioConfiguration {
        requireImage(image)
        val bytes = image.bytes
        val channels = buildList {
            for (location in 1..200) {
                if (!bitmapBit(bytes, AVAIL_BITMAP_OFFSET, location)) continue
                add(decodeChannel(location, bytes))
            }
        }
        val settings = listOf(
            RadioSettingField(
                id = ConfigSettingIds.SQUELCH,
                label = "Squelch",
                value = bytes[SETTINGS_BASE + 0x0C].toInt() and 0x0F,
                minValue = 0,
                maxValue = 9,
            ),
            RadioSettingField(
                id = ConfigSettingIds.BEEP,
                label = "Keypad beep",
                value = if ((bytes[SETTINGS_BASE + 0x0D].toInt() and 0x80) != 0) 1 else 0,
                minValue = 0,
                maxValue = 1,
            ),
        )
        return RadioConfiguration(
            model = model,
            capabilities = capabilities,
            channels = channels,
            settings = settings,
        )
    }

    override fun encode(image: RadioImage, configuration: RadioConfiguration): RadioImage {
        requireImage(image)
        val issues = validate(configuration) + validateSettingIds(configuration)
        if (issues.isNotEmpty()) throw RadioConfigurationException(issues)

        val result = image.bytes.copyOf()
        val byLocation = configuration.channelByLocation
        for (location in capabilities.locationRange) {
            val slot = location - 1
            val channel = byLocation[location]
            if (channel == null) {
                setBitmapBit(result, AVAIL_BITMAP_OFFSET, location, false)
                continue
            }
            encodeChannel(result, location, slot, channel)
            setBitmapBit(result, AVAIL_BITMAP_OFFSET, location, true)
            setBitmapBit(result, SKIP_BITMAP_OFFSET, location, !channel.skip)
        }
        val settingsById = configuration.settings.associateBy { it.id }
        val squelchOffset = SETTINGS_BASE + 0x0C
        result[squelchOffset] = (
            (result[squelchOffset].toInt() and 0xF0) or
                (settingsById.getValue(ConfigSettingIds.SQUELCH).value and 0x0F)
            ).toByte()
        val beepOffset = SETTINGS_BASE + 0x0D
        result[beepOffset] = if (settingsById.getValue(ConfigSettingIds.BEEP).value != 0) {
            (result[beepOffset].toInt() or 0x80).toByte()
        } else {
            (result[beepOffset].toInt() and 0x7F).toByte()
        }
        return RadioImage(model = image.model, identity = image.identity, bytes = result)
    }

    private fun validateSettingIds(configuration: RadioConfiguration): List<ConfigValidationIssue> {
        val required = setOf(ConfigSettingIds.SQUELCH, ConfigSettingIds.BEEP)
        val present = configuration.settings.map { it.id }.toSet()
        val issues = mutableListOf<ConfigValidationIssue>()
        (required - present).sorted().forEach {
            issues += ConfigValidationIssue("Settings", "missing setting $it")
        }
        (present - required).sorted().forEach {
            issues += ConfigValidationIssue("Settings", "unsupported setting $it")
        }
        return issues
    }

    private fun decodeChannel(location: Int, bytes: ByteArray): RadioChannel {
        val scope = "Channel $location"
        val offset = (location - 1) * CHANNEL_STRIDE
        val rx = readLe32(bytes, offset).toLong() * 10L
        val txRaw = readLe32(bytes, offset + 4).toLong() and 0xFFFFFFFFL
        val (duplex, offsetHz) = when (txRaw) {
            0xFFFFFFFFL -> Duplex.OFF to 0L
            else -> {
                val tx = txRaw * 10L
                when {
                    rx == tx -> Duplex.SIMPLEX to 0L
                    abs(rx - tx) > 25_000_000L -> Duplex.SPLIT to tx
                    rx > tx -> Duplex.MINUS to (rx - tx)
                    else -> Duplex.PLUS to (tx - rx)
                }
            }
        }
        val rxWord = readLe16(bytes, offset + 8)
        val txWord = readLe16(bytes, offset + 10)
        val tx = decodeTone(txWord and 0x0FFF, scope, "TX tone")
        val rxTone = decodeTone(rxWord and 0x0FFF, scope, "RX tone")
        val txPolarity = if ((txWord and 0x4000) != 0) 'R' else 'N'
        val rxPolarity = if ((txWord and 0x8000) != 0) 'R' else 'N'
        val decodedTone = decodeToneMode(
            ToneValue(tx.kind, tx.hz, tx.dtcs, txPolarity),
            ToneValue(rxTone.kind, rxTone.hz, rxTone.dtcs, rxPolarity),
        )

        val byte12 = bytes[offset + 12].toInt() and 0xFF
        val power = when ((byte12 ushr 6) and 0x03) {
            0 -> PowerLevel.HIGH
            1 -> PowerLevel.MEDIUM
            else -> PowerLevel.LOW
        }
        val mode = when ((byte12 ushr 4) and 0x03) {
            0 -> ChannelMode.WFM
            1 -> ChannelMode.FM
            else -> ChannelMode.NFM
        }
        val stepIndex = bytes[offset + 14].toInt() and 0x0F
        val step = capabilities.tuningStepsKhz.getOrNull(stepIndex) ?: capabilities.tuningStepsKhz.first()
        val name = (
            decodeName(bytes, offset + 15, 6, ' '.code.toByte()) +
                decodeName(bytes, CHANNEL_NAME_BASE + (location - 1) * 10, 10, ' '.code.toByte())
            ).trimEnd()
        val skip = !bitmapBit(bytes, SKIP_BITMAP_OFFSET, location)
        return RadioChannel(
            location = location,
            name = name,
            rxFrequencyHz = rx,
            duplex = duplex,
            offsetHz = offsetHz,
            toneMode = decodedTone.mode,
            txToneHz = decodedTone.txHz,
            rxToneHz = decodedTone.rxHz,
            dtcsCode = decodedTone.dtcs,
            rxDtcsCode = decodedTone.rxDtcs,
            dtcsPolarity = decodedTone.polarity,
            crossMode = decodedTone.crossMode,
            mode = mode,
            tuningStepKhz = step,
            skip = skip,
            power = power,
        )
    }

    private fun encodeChannel(bytes: ByteArray, location: Int, slot: Int, channel: RadioChannel) {
        val offset = slot * CHANNEL_STRIDE
        writeLe32(bytes, offset, (channel.rxFrequencyHz / 10L).toInt())
        val txRaw = when (channel.duplex) {
            Duplex.OFF -> 0xFFFFFFFFL
            Duplex.SIMPLEX -> channel.rxFrequencyHz / 10L
            Duplex.PLUS -> (channel.rxFrequencyHz + channel.offsetHz) / 10L
            Duplex.MINUS -> (channel.rxFrequencyHz - channel.offsetHz) / 10L
            Duplex.SPLIT -> channel.offsetHz / 10L
        }
        writeLe32(bytes, offset + 4, txRaw.toInt())

        val (txTone, rxTone) = encodeTonePair(channel)
        val rxWord = (readLe16(bytes, offset + 8) and 0xF000) or (rxTone and 0x0FFF)
        var txWord = readLe16(bytes, offset + 10) and 0x3000
        txWord = txWord or (txTone and 0x0FFF)
        if (channel.toneMode == ToneMode.DTCS || channel.toneMode == ToneMode.CROSS) {
            if (channel.dtcsPolarity[0] == 'R') txWord = txWord or 0x4000
            if (channel.dtcsPolarity[1] == 'R') txWord = txWord or 0x8000
        }
        writeLe16(bytes, offset + 8, rxWord)
        writeLe16(bytes, offset + 10, txWord)

        val powerBits = when (channel.power) {
            PowerLevel.HIGH -> 0
            PowerLevel.MEDIUM -> 1
            PowerLevel.LOW -> 2
        }
        val modeBits = when (channel.mode) {
            ChannelMode.WFM -> 0
            ChannelMode.FM -> 1
            ChannelMode.NFM -> 2
        }
        val old12 = bytes[offset + 12].toInt() and 0xFF
        bytes[offset + 12] = ((old12 and 0x0F) or (powerBits shl 6) or (modeBits shl 4)).toByte()

        val old13 = bytes[offset + 13].toInt() and 0xFF
        val displayBit = if (channel.name.isNotEmpty()) 0x04 else 0
        bytes[offset + 13] = ((old13 and 0xFB) or displayBit).toByte()

        val stepIndex = capabilities.tuningStepsKhz.indexOfFirst { abs(it - channel.tuningStepKhz) < 0.001 }
        check(stepIndex >= 0) { "Unsupported tuning step ${channel.tuningStepKhz}" }
        val old14 = bytes[offset + 14].toInt() and 0xFF
        bytes[offset + 14] = ((old14 and 0xF0) or (stepIndex and 0x0F)).toByte()

        encodeName(bytes, offset + 15, channel.name, 6, ' '.code.toByte())
        encodeName(bytes, CHANNEL_NAME_BASE + slot * 10, channel.name, 10, ' '.code.toByte(), sourceOffset = 6)
    }

    private fun encodeTonePair(channel: RadioChannel): Pair<Int, Int> {
        fun value(kind: String, hz: Double, code: Int): Int = when (kind) {
            "" -> 0x0FFF
            "Tone" -> (hz * 10.0).roundToInt() and 0x0FFF
            "DTCS" -> {
                val digits = code.toString().padStart(3, '0')
                digits.toInt(8) and 0x0FFF
            }
            else -> 0x0FFF
        }

        return when (channel.toneMode) {
            ToneMode.NONE -> 0x0FFF to 0x0FFF
            ToneMode.TONE -> value("Tone", channel.txToneHz, channel.dtcsCode) to 0x0FFF
            ToneMode.TSQL -> {
                val tx = value("Tone", channel.txToneHz, channel.dtcsCode)
                tx to value("Tone", channel.rxToneHz, channel.rxDtcsCode)
            }
            ToneMode.DTCS -> {
                val tx = value("DTCS", channel.txToneHz, channel.dtcsCode)
                val rx = value("DTCS", channel.rxToneHz, channel.rxDtcsCode)
                tx to rx
            }
            ToneMode.CROSS -> {
                val parts = channel.crossMode.split("->", limit = 2)
                val txSide = parts.getOrElse(0) { "" }
                val rxSide = parts.getOrElse(1) { "" }
                value(txSide, channel.txToneHz, channel.dtcsCode) to
                    value(rxSide, channel.rxToneHz, channel.rxDtcsCode)
            }
        }
    }

    private fun decodeTone(raw: Int, scope: String, label: String): ToneValue {
        if (raw > 2600) return ToneValue(ToneKind.OFF)
        if (raw > 511) return ToneValue(ToneKind.TONE, hz = raw / 10.0)
        val code = raw.toString(8).toIntOrNull()
            ?: throw configError(scope, "$label DTCS value $raw is invalid")
        if (code !in capabilities.dtcsCodes) {
            throw configError(scope, "$label DTCS code $code is not supported")
        }
        return ToneValue(ToneKind.DTCS, dtcs = code)
    }

    private fun decodeToneMode(tx: ToneValue, rx: ToneValue): DecodedTone {
        if (tx.kind == ToneKind.OFF && rx.kind == ToneKind.OFF) {
            return DecodedTone(ToneMode.NONE, 88.5, 88.5, 23, 23, "NN", "Tone->Tone")
        }
        if (tx.kind == ToneKind.TONE && rx.kind == ToneKind.OFF) {
            return DecodedTone(ToneMode.TONE, tx.hz, DEFAULT_CTCSS_HZ, 23, 23, "NN", "Tone->Tone")
        }
        if (tx.kind == ToneKind.TONE && rx.kind == ToneKind.TONE &&
            abs(tx.hz - rx.hz) < 0.05
        ) {
            return DecodedTone(ToneMode.TSQL, tx.hz, rx.hz, 23, 23, "NN", "Tone->Tone")
        }
        if (tx.kind == ToneKind.DTCS && rx.kind == ToneKind.DTCS &&
            tx.dtcs == rx.dtcs
        ) {
            return DecodedTone(
                ToneMode.DTCS,
                88.5,
                88.5,
                tx.dtcs,
                rx.dtcs,
                "${tx.polarity}${rx.polarity}",
                "Tone->Tone",
            )
        }
        val txLabel = when (tx.kind) {
            ToneKind.TONE -> "Tone"
            ToneKind.DTCS -> "DTCS"
            ToneKind.OFF -> ""
        }
        val rxLabel = when (rx.kind) {
            ToneKind.TONE -> "Tone"
            ToneKind.DTCS -> "DTCS"
            ToneKind.OFF -> ""
        }
        return DecodedTone(
            ToneMode.CROSS,
            if (tx.kind == ToneKind.TONE) tx.hz else 88.5,
            if (rx.kind == ToneKind.TONE) rx.hz else 88.5,
            if (tx.kind == ToneKind.DTCS) tx.dtcs else 23,
            if (rx.kind == ToneKind.DTCS) rx.dtcs else 23,
            "${if (tx.kind == ToneKind.DTCS) tx.polarity else 'N'}" +
                "${if (rx.kind == ToneKind.DTCS) rx.polarity else 'N'}",
            "$txLabel->$rxLabel",
        )
    }

    private fun requireImage(image: RadioImage) {
        if (image.model != model) {
            throw configError("Configuration", "only Retevis RT-85 images can be edited here")
        }
        if (image.size != RT85_IMAGE_SIZE) {
            throw configError(
                "Configuration",
                "RT-85 image must be $RT85_IMAGE_SIZE bytes; got ${image.size}",
            )
        }
    }

    private companion object {
        const val RT85_IMAGE_SIZE = 0x22A0
        const val CHANNEL_STRIDE = 21
        const val CHANNEL_NAME_BASE = 0x1960
        const val AVAIL_BITMAP_OFFSET = 0x1180
        const val SKIP_BITMAP_OFFSET = 0x11A0
        const val SETTINGS_BASE = 0x1160
    }
}

private const val DEFAULT_CTCSS_HZ = 88.5

private enum class ToneKind { OFF, TONE, DTCS }

private data class ToneValue(
    val kind: ToneKind,
    val hz: Double = 88.5,
    val dtcs: Int = 23,
    val polarity: Char = 'N',
)

private data class DecodedTone(
    val mode: ToneMode,
    val txHz: Double,
    val rxHz: Double,
    val dtcs: Int,
    val rxDtcs: Int,
    val polarity: String,
    val crossMode: String,
)

private fun configError(scope: String, message: String): RadioConfigurationException =
    RadioConfigurationException(listOf(ConfigValidationIssue(scope, message)))

private fun decodeBcdFrequency(
    bytes: ByteArray,
    offset: Int,
    scope: String,
    label: String,
): Long {
    var value = 0L
    for (index in 3 downTo 0) {
        val byte = bytes[offset + index].toInt() and 0xFF
        val high = byte ushr 4
        val low = byte and 0x0F
        if (high > 9 || low > 9) {
            throw configError(scope, "$label has invalid BCD digits")
        }
        value = value * 100L + high * 10 + low
    }
    return value * 10L
}

private fun writeBcdFrequency(
    bytes: ByteArray,
    offset: Int,
    hz: Long,
    label: String,
) {
    require(hz >= 0L && hz % 10L == 0L) { "$label must be a positive 10 Hz step" }
    val value = hz / 10L
    require(value <= 99_999_999L) { "$label is too large for BCD encoding" }
    val digits = value.toString().padStart(8, '0')
    for (index in 0..3) {
        val start = 6 - index * 2
        val pair = digits.substring(start, start + 2).toInt()
        bytes[offset + index] = (((pair / 10) shl 4) or (pair % 10)).toByte()
    }
}

private fun decodeName(
    bytes: ByteArray,
    offset: Int,
    length: Int,
    padding: Byte,
): String = buildString(length) {
    for (index in 0 until length) {
        val byte = bytes[offset + index]
        val value = byte.toInt() and 0xFF
        append(
            if (byte == padding || value !in 0x20..0x7E) {
                ' '
            } else {
                value.toChar()
            },
        )
    }
}

private fun encodeName(
    bytes: ByteArray,
    offset: Int,
    name: String,
    length: Int,
    padding: Byte,
    sourceOffset: Int = 0,
) {
    for (index in 0 until length) {
        val sourceIndex = sourceOffset + index
        bytes[offset + index] = if (sourceIndex < name.length) {
            name[sourceIndex].code.toByte()
        } else {
            padding
        }
    }
}

private fun readLe16(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

private fun writeLe16(bytes: ByteArray, offset: Int, value: Int) {
    bytes[offset] = (value and 0xFF).toByte()
    bytes[offset + 1] = ((value ushr 8) and 0xFF).toByte()
}

private fun readLe32(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or
        ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
        ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
        ((bytes[offset + 3].toInt() and 0xFF) shl 24)

private fun writeLe32(bytes: ByteArray, offset: Int, value: Int) {
    bytes[offset] = (value and 0xFF).toByte()
    bytes[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    bytes[offset + 2] = ((value ushr 16) and 0xFF).toByte()
    bytes[offset + 3] = ((value ushr 24) and 0xFF).toByte()
}

private fun bitmapBit(bytes: ByteArray, base: Int, location: Int): Boolean {
    val index = (location - 1) / 8
    val bit = (location - 1) % 8
    return ((bytes[base + index].toInt() ushr bit) and 1) != 0
}

private fun setBitmapBit(bytes: ByteArray, base: Int, location: Int, value: Boolean) {
    val index = (location - 1) / 8
    val bit = (location - 1) % 8
    val current = bytes[base + index].toInt() and 0xFF
    bytes[base + index] = if (value) {
        (current or (1 shl bit)).toByte()
    } else {
        (current and (1 shl bit).inv()).toByte()
    }
}
