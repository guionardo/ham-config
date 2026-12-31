package org.hamconfig.config

import java.util.Locale
import kotlin.math.abs

object ChirpCsv {
    val header: List<String> = listOf(
        "Location",
        "Name",
        "Frequency",
        "Duplex",
        "Offset",
        "Tone",
        "rToneFreq",
        "cToneFreq",
        "DtcsCode",
        "DtcsPolarity",
        "RxDtcsCode",
        "CrossMode",
        "Mode",
        "TStep",
        "Skip",
        "Power",
        "Comment",
        "URCALL",
        "RPT1CALL",
        "RPT2CALL",
        "DVCODE",
    )

    fun export(configuration: RadioConfiguration): String {
        val channels = configuration.channels.sortedBy { it.location }
        return buildString {
            append(csvRow(header))
            append('\n')
            for (channel in channels) {
                append(csvRow(channelToRow(configuration.capabilities, channel)))
                append('\n')
            }
        }
    }

    fun parse(
        text: String,
        capabilities: RadioCapabilities,
    ): List<RadioChannel> {
        val records = parseRecords(text)
        val headerRecord = records.firstOrNull { record ->
            record.fields.any { it.isNotBlank() } &&
                !record.fields.first().trim().startsWith("#")
        } ?: throw configError("CSV", "CSV file is empty")

        val headers = headerRecord.fields.map { it.trim() }
        if ("Location" !in headers || "Frequency" !in headers) {
            throw configError(
                "CSV line ${headerRecord.line}",
                "header must contain at least Location and Frequency",
            )
        }
        val headerIndex = headers.withIndex().associate { (index, name) -> name to index }
        val dataRecords = records.drop(records.indexOf(headerRecord) + 1)
        val issues = mutableListOf<ConfigValidationIssue>()
        val channels = mutableListOf<RadioChannel>()

        for (record in dataRecords) {
            if (record.fields.all { it.isBlank() }) continue
            if (record.fields.first().trim().startsWith("#")) continue
            try {
                channels += parseChannel(
                    row = record.fields,
                    line = record.line,
                    headerIndex = headerIndex,
                    capabilities = capabilities,
                )
            } catch (error: IllegalArgumentException) {
                issues += ConfigValidationIssue(
                    "CSV line ${record.line}",
                    error.message ?: "invalid CSV row",
                )
            }
        }

        if (channels.isEmpty() && issues.isEmpty()) {
            issues += ConfigValidationIssue("CSV", "no channels found in CSV file")
        }
        issues += RadioConfigurationValidator.validateChannels(capabilities, channels)
        if (issues.isNotEmpty()) {
            throw RadioConfigurationException(issues)
        }
        return channels.sortedBy { it.location }
    }

    private fun channelToRow(
        capabilities: RadioCapabilities,
        channel: RadioChannel,
    ): List<String> {
        val powerWatts = capabilities.powerOption(channel.power)?.watts ?: 0.0
        val powerText = if (powerWatts >= 10.0) {
            String.format(Locale.ROOT, "%.0fW", powerWatts)
        } else {
            String.format(Locale.ROOT, "%.1fW", powerWatts)
        }
        return listOf(
            channel.location.toString(),
            channel.name,
            formatFrequency(channel.rxFrequencyHz),
            channel.duplex.csvValue,
            formatFrequency(channel.offsetHz),
            channel.toneMode.csvValue,
            String.format(Locale.ROOT, "%.1f", channel.txToneHz),
            String.format(Locale.ROOT, "%.1f", channel.rxToneHz),
            String.format(Locale.ROOT, "%03d", channel.dtcsCode),
            channel.dtcsPolarity,
            String.format(Locale.ROOT, "%03d", channel.rxDtcsCode),
            channel.crossMode,
            channel.mode.csvValue,
            String.format(Locale.ROOT, "%.2f", channel.tuningStepKhz),
            if (channel.skip) "S" else "",
            powerText,
            channel.comment,
            "",
            "",
            "",
            "",
        )
    }

    private fun parseChannel(
        row: List<String>,
        line: Int,
        headerIndex: Map<String, Int>,
        capabilities: RadioCapabilities,
    ): RadioChannel {
        fun raw(name: String): String? {
            val index = headerIndex[name] ?: return null
            return row.getOrNull(index)
        }

        fun field(name: String, default: String = ""): String {
            val value = raw(name)?.trim()
            return if (value.isNullOrEmpty()) default else value
        }

        val locationText = field("Location")
        val location = locationText.toIntOrNull()
            ?: throw IllegalArgumentException("Location '$locationText' is not an integer")
        val frequencyText = field("Frequency")
        val frequency = parseFrequency(frequencyText)
            ?: throw IllegalArgumentException("Frequency '$frequencyText' is not valid")
        val offset = parseFrequency(field("Offset", "0.000000"))
            ?: throw IllegalArgumentException("Offset '${field("Offset")}' is not valid")
        val duplex = when (val value = field("Duplex")) {
            "" -> Duplex.SIMPLEX
            "+" -> Duplex.PLUS
            "-" -> Duplex.MINUS
            "split" -> Duplex.SPLIT
            "off" -> Duplex.OFF
            else -> throw IllegalArgumentException("Duplex '$value' is not +, -, split, off, or empty")
        }
        val toneMode = when (val value = field("Tone")) {
            "" -> ToneMode.NONE
            "Tone" -> ToneMode.TONE
            "TSQL" -> ToneMode.TSQL
            "DTCS" -> ToneMode.DTCS
            "Cross" -> ToneMode.CROSS
            else -> throw IllegalArgumentException("Tone mode '$value' is not supported")
        }
        val txTone = parseDoubleField(field("rToneFreq", "88.5"), "rToneFreq")
        val rxTone = parseDoubleField(field("cToneFreq", "88.5"), "cToneFreq")
        val dtcsCode = parseIntegerField(field("DtcsCode", "23"), "DtcsCode")
        val rxDtcsCode = parseIntegerField(field("RxDtcsCode", dtcsCode.toString()), "RxDtcsCode")
        val polarity = field("DtcsPolarity", "NN").uppercase(Locale.ROOT)
        if (polarity.length != 2 || polarity.any { it != 'N' && it != 'R' }) {
            throw IllegalArgumentException("DtcsPolarity '$polarity' must be NN, NR, RN, or RR")
        }
        val crossMode = field("CrossMode", "Tone->Tone")
        val modeText = field("Mode", ChannelMode.FM.csvValue)
        val mode = ChannelMode.entries.firstOrNull { it.csvValue == modeText }
            ?: throw IllegalArgumentException("Mode '$modeText' is not supported")
        val defaultStep = capabilities.tuningStepsKhz.firstOrNull { abs(it - 5.0) < 0.001 }
            ?: capabilities.tuningStepsKhz.first()
        val tuningStep = parseDoubleField(
            field("TStep", String.format(Locale.ROOT, "%.2f", defaultStep)),
            "TStep",
        )
        val skipText = field("Skip")
        val skip = when (skipText) {
            "" -> false
            "S" -> true
            else -> throw IllegalArgumentException("Skip '$skipText' must be empty or S")
        }
        val power = parsePower(field("Power"), capabilities)
        val comment = raw("Comment").orEmpty()
        return RadioChannel(
            location = location,
            name = raw("Name").orEmpty().trimEnd(),
            rxFrequencyHz = frequency,
            duplex = duplex,
            offsetHz = offset,
            toneMode = toneMode,
            txToneHz = txTone,
            rxToneHz = rxTone,
            dtcsCode = dtcsCode,
            rxDtcsCode = rxDtcsCode,
            dtcsPolarity = polarity,
            crossMode = crossMode,
            mode = mode,
            tuningStepKhz = tuningStep,
            skip = skip,
            power = power,
            comment = comment,
        )
    }

    private fun parsePower(text: String, capabilities: RadioCapabilities): PowerLevel {
        if (text.isBlank()) return PowerLevel.HIGH
        val normalized = text.trim()
        val labelMatch = when (normalized.lowercase(Locale.ROOT)) {
            "high" -> PowerLevel.HIGH
            "med", "mid", "medium" -> PowerLevel.MEDIUM
            "low" -> PowerLevel.LOW
            else -> null
        }
        if (labelMatch != null) {
            if (capabilities.powerOption(labelMatch) == null) {
                throw IllegalArgumentException("Power '$normalized' is not supported by this radio")
            }
            return labelMatch
        }
        val match = Regex("^([0-9]+(?:\\.[0-9]+)?)\\s*[Ww]?$").matchEntire(normalized)
            ?: throw IllegalArgumentException("Power '$normalized' is not a valid wattage or level")
        val watts = match.groupValues[1].toDoubleOrNull()
            ?: throw IllegalArgumentException("Power '$normalized' is not a valid wattage")
        return capabilities.closestPower(watts).level
    }

    private fun parseFrequency(text: String): Long? {
        val original = text.trim()
        if (original.isEmpty()) return 0L
        var value = original
        if (value.endsWith(" MHz")) value = value.removeSuffix(" MHz").trim()
        if (value.endsWith(" kHz")) {
            val khzText = value.removeSuffix(" kHz").trim()
            if (!khzText.matches(Regex("[0-9]+(?:\\.[0-9]+)?"))) return null
            val khz = khzText.toDoubleOrNull() ?: return null
            if (!khz.isFinite()) return null
            val hz = Math.round(khz * 1000.0)
            return if (hz < 0 || hz == Long.MAX_VALUE) null else hz
        }
        val parts = value.split(".")
        if (parts.size > 2) return null
        val mhzText = parts[0].ifEmpty { "0" }
        if (!mhzText.all { it.isDigit() }) return null
        val mhz = mhzText.toLongOrNull() ?: return null
        val fraction = if (parts.size == 2) parts[1] else ""
        if (!fraction.all { it.isDigit() } || fraction.length > 6) return null
        val hz = fraction.padEnd(6, '0').toLongOrNull() ?: return null
        return FrequencyFormat.checkedCombineMhz(mhz, hz)
    }

    private fun parseDoubleField(text: String, name: String): Double =
        text.toDoubleOrNull() ?: throw IllegalArgumentException("$name '$text' is not a valid number")

    private fun parseIntegerField(text: String, name: String): Int =
        text.toIntOrNull() ?: throw IllegalArgumentException("$name '$text' is not a valid integer")

    private fun formatFrequency(hz: Long): String =
        String.format(Locale.ROOT, "%d.%06d", hz / 1_000_000L, hz % 1_000_000L)

    private fun csvRow(values: List<String>): String = values.joinToString(",") { escape(it) }

    private fun escape(value: String): String {
        if (value.none { it == ',' || it == '"' || it == '\n' || it == '\r' }) return value
        return buildString {
            append('"')
            value.forEach { char ->
                if (char == '"') append("\"\"") else append(char)
            }
            append('"')
        }
    }

    private data class CsvRecord(
        val fields: List<String>,
        val line: Int,
    )

    private fun parseRecords(text: String): List<CsvRecord> {
        val source = text.removePrefix("\uFEFF")
        val records = mutableListOf<CsvRecord>()
        val fields = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var line = 1
        var recordLine = 1
        var index = 0

        fun endField() {
            fields += field.toString()
            field.setLength(0)
        }

        fun endRecord() {
            endField()
            records += CsvRecord(fields.toList(), recordLine)
            fields.clear()
            recordLine = line + 1
        }

        while (index < source.length) {
            val char = source[index]
            if (inQuotes) {
                if (char == '"') {
                    if (index + 1 < source.length && source[index + 1] == '"') {
                        field.append('"')
                        index += 2
                        continue
                    }
                    inQuotes = false
                } else {
                    if (char == '\n') line++
                    field.append(char)
                }
                index++
                continue
            }
            when (char) {
                '"' -> inQuotes = true
                ',' -> endField()
                '\r' -> {
                    if (index + 1 < source.length && source[index + 1] == '\n') index++
                    endRecord()
                    line++
                    recordLine = line
                }
                '\n' -> {
                    line++
                    endRecord()
                }
                else -> field.append(char)
            }
            index++
        }
        if (inQuotes) {
            throw configError("CSV line $recordLine", "unterminated quoted field")
        }
        if (field.isNotEmpty() || fields.isNotEmpty()) {
            endField()
            records += CsvRecord(fields.toList(), recordLine)
        }
        return records
    }

    private fun configError(scope: String, message: String): RadioConfigurationException =
        RadioConfigurationException(listOf(ConfigValidationIssue(scope, message)))
}
