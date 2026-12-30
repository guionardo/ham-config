package org.hamconfig.config

import java.util.Locale

enum class ChannelFilter {
    ALL,
    VHF,
    UHF,
    REPEATER,
}

enum class ChannelSort {
    POSITION,
    NAME,
    FREQUENCY,
}

sealed interface ChannelSaveOutcome {
    data class Saved(
        val configuration: RadioConfiguration,
        val channel: RadioChannel,
    ) : ChannelSaveOutcome

    data class Rejected(
        val issues: List<ConfigValidationIssue>,
    ) : ChannelSaveOutcome
}

object ChannelListRules {
    private val vhfBand = 136_000_000L..174_000_000L
    private val uhfBand = 400_000_000L..520_000_000L

    fun capacity(capabilities: RadioCapabilities): Int =
        capabilities.locationRange.count()

    fun formatPosition(location: Int, capabilities: RadioCapabilities): String {
        val width = capabilities.locationRange.last.toString().length
        return location.toString().padStart(width, '0')
    }

    fun firstFreeLocation(configuration: RadioConfiguration): Int? =
        configuration.capabilities.locationRange.firstOrNull {
            it !in configuration.channelByLocation
        }

    fun defaultChannel(configuration: RadioConfiguration): RadioChannel? {
        val location = firstFreeLocation(configuration) ?: return null
        val capabilities = configuration.capabilities
        val defaultMode = capabilities.modes.firstOrNull { it == ChannelMode.FM }
            ?: capabilities.modes.first()
        val defaultStep = capabilities.tuningStepsKhz.firstOrNull {
            kotlin.math.abs(it - 5.0) < 0.001
        } ?: capabilities.tuningStepsKhz.first()
        return RadioChannel(
            location = location,
            name = "",
            rxFrequencyHz = 146_520_000L,
            mode = defaultMode,
            tuningStepKhz = defaultStep,
            power = capabilities.powerOptions.first().level,
        )
    }

    fun isPositionOccupied(
        configuration: RadioConfiguration,
        location: Int,
        excludingLocation: Int? = null,
    ): Boolean = configuration.channels.any {
        it.location == location && it.location != excludingLocation
    }

    fun validateCandidate(
        configuration: RadioConfiguration,
        originalLocation: Int?,
        candidate: RadioChannel,
    ): List<ConfigValidationIssue> {
        val issues = mutableListOf<ConfigValidationIssue>()
        issues += RadioConfigurationValidator.validateChannels(
            configuration.capabilities,
            listOf(candidate),
        )
        if (isPositionOccupied(configuration, candidate.location, originalLocation)) {
            issues += ConfigValidationIssue(
                "Memory position ${candidate.location}",
                "position ${candidate.location} is already occupied",
            )
        }
        return issues
    }

    fun saveChannel(
        configuration: RadioConfiguration,
        originalLocation: Int?,
        channel: RadioChannel,
    ): ChannelSaveOutcome {
        val issues = validateCandidate(configuration, originalLocation, channel)
        if (issues.isNotEmpty()) return ChannelSaveOutcome.Rejected(issues)
        val channels = configuration.channels
            .filterNot { existing ->
                existing.location == originalLocation || existing.location == channel.location
            }
            .plus(channel)
            .sortedBy { it.location }
        return ChannelSaveOutcome.Saved(
            configuration = configuration.copy(channels = channels),
            channel = channel,
        )
    }

    fun duplicateChannel(
        configuration: RadioConfiguration,
        sourceChannel: RadioChannel,
        targetLocation: Int? = null,
    ): ChannelSaveOutcome {
        val target = targetLocation ?: firstFreeLocation(configuration)
        if (target == null) {
            return ChannelSaveOutcome.Rejected(
                listOf(
                    ConfigValidationIssue(
                        "Memory",
                        "memory is full: all ${capacity(configuration.capabilities)} positions are occupied",
                    ),
                ),
            )
        }
        val copy = sourceChannel.copy(location = target)
        return saveChannel(configuration, originalLocation = null, channel = copy)
    }

    fun deleteChannel(
        configuration: RadioConfiguration,
        location: Int,
    ): RadioConfiguration = configuration.copy(
        channels = configuration.channels.filterNot { it.location == location },
    )

    fun filterChannels(
        capabilities: RadioCapabilities,
        channels: List<RadioChannel>,
        query: String,
        filter: ChannelFilter,
        sort: ChannelSort,
        ascending: Boolean,
    ): List<RadioChannel> {
        val normalizedQuery = query.trim()
        val lowerQuery = normalizedQuery.lowercase(Locale.ROOT)
        val frequencyQuery = normalizedQuery.replace(',', '.')
        val filtered = channels.filter { channel ->
            val matchesFilter = when (filter) {
                ChannelFilter.ALL -> true
                ChannelFilter.VHF -> isVhf(channel)
                ChannelFilter.UHF -> isUhf(channel)
                ChannelFilter.REPEATER -> isRepeater(channel)
            }
            if (!matchesFilter) return@filter false
            if (normalizedQuery.isEmpty()) return@filter true
            val location = channel.location.toString()
            val paddedLocation = formatPosition(channel.location, capabilities)
            val numericPosition = normalizedQuery.takeIf { it.isNotEmpty() && it.all { ch -> ch.isDigit() } }
                ?.trimStart('0')
                ?.ifEmpty { "0" }
                ?.toIntOrNull()
            val positionMatches = numericPosition != null &&
                (channel.location == numericPosition || paddedLocation == normalizedQuery)
            val frequency = FrequencyFormat.formatMhz(channel.rxFrequencyHz)
            positionMatches ||
                channel.rxFrequencyHz.toString().contains(frequencyQuery) ||
                channel.name.lowercase(Locale.ROOT).contains(lowerQuery) ||
                frequency.contains(frequencyQuery)
        }
        val comparator = when (sort) {
            ChannelSort.POSITION -> compareBy<RadioChannel> { it.location }
            ChannelSort.NAME -> compareBy<RadioChannel> { it.name.lowercase(Locale.ROOT) }
                .thenBy { it.location }
            ChannelSort.FREQUENCY -> compareBy<RadioChannel> { it.rxFrequencyHz }
                .thenBy { it.location }
        }
        return if (ascending) filtered.sortedWith(comparator) else filtered.sortedWith(comparator.reversed())
    }

    fun isVhf(channel: RadioChannel): Boolean = channel.rxFrequencyHz in vhfBand

    fun isUhf(channel: RadioChannel): Boolean = channel.rxFrequencyHz in uhfBand

    fun isRepeater(channel: RadioChannel): Boolean = when (channel.duplex) {
        Duplex.PLUS, Duplex.MINUS, Duplex.SPLIT -> true
        Duplex.SIMPLEX, Duplex.OFF -> false
    }
}

data class ChannelEditorForm(
    val locationText: String,
    val name: String,
    val rxFrequencyText: String,
    val offsetFrequencyText: String,
    val duplex: Duplex,
    val toneMode: ToneMode,
    val txToneHz: Double,
    val rxToneHz: Double,
    val dtcsCode: Int,
    val rxDtcsCode: Int,
    val dtcsPolarity: String,
    val crossMode: String,
    val mode: ChannelMode,
    val tuningStepKhz: Double,
    val skip: Boolean,
    val power: PowerLevel,
    val comment: String,
) {
    companion object {
        fun fromChannel(
            channel: RadioChannel,
            capabilities: RadioCapabilities,
            locale: Locale = Locale.getDefault(),
        ): ChannelEditorForm = ChannelEditorForm(
            locationText = channel.location.toString(),
            name = channel.name,
            rxFrequencyText = LocalizedDecimal.formatMhz(channel.rxFrequencyHz, locale),
            offsetFrequencyText = LocalizedDecimal.formatMhz(channel.offsetHz, locale),
            duplex = channel.duplex,
            toneMode = channel.toneMode,
            txToneHz = channel.txToneHz,
            rxToneHz = channel.rxToneHz,
            dtcsCode = channel.dtcsCode,
            rxDtcsCode = channel.rxDtcsCode,
            dtcsPolarity = channel.dtcsPolarity,
            crossMode = channel.crossMode,
            mode = channel.mode,
            tuningStepKhz = channel.tuningStepKhz,
            skip = channel.skip,
            power = channel.power,
            comment = channel.comment,
        )

        fun fromDefaultChannel(
            channel: RadioChannel,
            capabilities: RadioCapabilities,
            locale: Locale = Locale.getDefault(),
        ): ChannelEditorForm = fromChannel(channel, capabilities, locale)
    }
}

enum class ChannelEditorField {
    POSITION,
    NAME,
    RX_FREQUENCY,
    DUPLEX,
    TONE,
    MODE,
    POWER,
    STEP,
    COMMENT,
    GENERAL,
}

data class ChannelEditorAnalysis(
    val candidate: RadioChannel?,
    val issues: List<ConfigValidationIssue>,
    val fieldIssues: Map<ChannelEditorField, List<String>>,
    val positionDisplay: String,
    val computedRxText: String?,
    val computedTxText: String?,
    val txDisabled: Boolean,
    val nameLength: Int,
    val nameMaxLength: Int,
) {
    fun issuesFor(field: ChannelEditorField): List<String> =
        fieldIssues[field].orEmpty()

    val isValid: Boolean
        get() = candidate != null && issues.isEmpty()
}

data class ToneFieldVisibility(
    val showTxTone: Boolean = false,
    val showRxTone: Boolean = false,
    val showTxDtcs: Boolean = false,
    val showRxDtcs: Boolean = false,
    val showPolarity: Boolean = false,
)

object ChannelEditorRules {
    fun crossModeSides(crossMode: String): Pair<String, String> {
        val parts = crossMode.split("->", limit = 2)
        return parts.getOrElse(0) { "" } to parts.getOrElse(1) { "" }
    }

    fun showsOffsetField(duplex: Duplex): Boolean =
        duplex == Duplex.PLUS || duplex == Duplex.MINUS

    fun showsSplitField(duplex: Duplex): Boolean = duplex == Duplex.SPLIT

    fun toneFields(toneMode: ToneMode, crossMode: String): ToneFieldVisibility = when (toneMode) {
        ToneMode.NONE -> ToneFieldVisibility()
        ToneMode.TONE -> ToneFieldVisibility(showTxTone = true)
        ToneMode.TSQL -> ToneFieldVisibility(showTxTone = true, showRxTone = true)
        ToneMode.DTCS -> ToneFieldVisibility(
            showTxDtcs = true,
            showRxDtcs = true,
            showPolarity = true,
        )
        ToneMode.CROSS -> {
            val (txSide, rxSide) = crossModeSides(crossMode)
            val txDtcs = txSide == "DTCS"
            val rxDtcs = rxSide == "DTCS"
            ToneFieldVisibility(
                showTxTone = txSide == "Tone",
                showRxTone = rxSide == "Tone",
                showTxDtcs = txDtcs,
                showRxDtcs = rxDtcs,
                showPolarity = txDtcs || rxDtcs,
            )
        }
    }

    fun analyze(
        form: ChannelEditorForm,
        configuration: RadioConfiguration,
        originalLocation: Int?,
        locale: Locale = Locale.getDefault(),
    ): ChannelEditorAnalysis {
        val capabilities = configuration.capabilities
        val issues = mutableListOf<ConfigValidationIssue>()
        val fieldIssues = mutableMapOf<ChannelEditorField, MutableList<String>>()

        fun addIssue(field: ChannelEditorField, scope: String, message: String) {
            issues += ConfigValidationIssue(scope, message)
            fieldIssues.getOrPut(field) { mutableListOf() } += message
        }

        val location = parseMemoryPosition(form.locationText)
        if (location == null) {
            addIssue(
                ChannelEditorField.POSITION,
                "Memory position",
                "enter a whole number without sign or decimal point",
            )
        }
        val rx = LocalizedDecimal.parseMhz(form.rxFrequencyText, locale)
        if (rx == null) {
            addIssue(ChannelEditorField.RX_FREQUENCY, "Receive frequency", "enter a valid frequency in MHz")
        }
        val offsetRequired = form.duplex == Duplex.PLUS ||
            form.duplex == Duplex.MINUS ||
            form.duplex == Duplex.SPLIT
        val parsedOffset = LocalizedDecimal.parseMhz(form.offsetFrequencyText, locale)
        val offsetField = if (form.duplex == Duplex.SPLIT) "Split TX" else "Offset"
        if (offsetRequired && parsedOffset == null) {
            addIssue(ChannelEditorField.DUPLEX, offsetField, "enter a valid frequency in MHz")
        }
        val effectiveOffset = when (form.duplex) {
            Duplex.OFF -> 0L
            Duplex.SIMPLEX -> parsedOffset ?: 0L
            Duplex.PLUS, Duplex.MINUS, Duplex.SPLIT -> parsedOffset ?: 0L
        }

        val candidate = if (location != null && rx != null && (!offsetRequired || parsedOffset != null)) {
            RadioChannel(
                location = location,
                name = form.name,
                rxFrequencyHz = rx,
                duplex = form.duplex,
                offsetHz = effectiveOffset,
                toneMode = form.toneMode,
                txToneHz = form.txToneHz,
                rxToneHz = form.rxToneHz,
                dtcsCode = form.dtcsCode,
                rxDtcsCode = form.rxDtcsCode,
                dtcsPolarity = form.dtcsPolarity,
                crossMode = form.crossMode,
                mode = form.mode,
                tuningStepKhz = form.tuningStepKhz,
                skip = form.skip,
                power = form.power,
                comment = form.comment,
            )
        } else {
            null
        }

        if (candidate != null) {
            val validationIssues = ChannelListRules.validateCandidate(
                configuration = configuration,
                originalLocation = originalLocation,
                candidate = candidate,
            )
            for (issue in validationIssues) {
                val field = fieldForIssue(issue.message)
                issues += issue
                fieldIssues.getOrPut(field) { mutableListOf() } += issue.message
            }
        }

        val positionDisplay = when {
            location == null -> form.locationText.trim().ifEmpty { "--" }
            location in capabilities.locationRange -> ChannelListRules.formatPosition(location, capabilities)
            location >= 0 -> location.toString().padStart(capabilities.locationRange.last.toString().length, '0')
            else -> location.toString()
        }
        val txDisabled = form.duplex == Duplex.OFF
        return ChannelEditorAnalysis(
            candidate = candidate,
            issues = issues,
            fieldIssues = fieldIssues,
            positionDisplay = positionDisplay,
            computedRxText = candidate?.let { LocalizedDecimal.formatMhz(it.rxFrequencyHz, locale) },
            computedTxText = if (candidate == null || txDisabled) {
                null
            } else {
                LocalizedDecimal.formatMhz(candidate.txFrequencyHz, locale)
            },
            txDisabled = txDisabled,
            nameLength = form.name.length,
            nameMaxLength = capabilities.maxNameLength,
        )
    }

    fun fieldForIssue(message: String): ChannelEditorField {
        val lower = message.lowercase(Locale.ROOT)
        return when {
            lower.contains("location") || lower.contains("occupied") || lower.contains("duplicate") ->
                ChannelEditorField.POSITION
            lower.contains("name") -> ChannelEditorField.NAME
            lower.contains("receive frequency") -> ChannelEditorField.RX_FREQUENCY
            lower.contains("offset") || lower.contains("transmit frequency") ||
                lower.contains("duplex") || lower.contains("split") -> ChannelEditorField.DUPLEX
            lower.contains("tone") || lower.contains("tsql") || lower.contains("dtcs") ||
                lower.contains("cross mode") -> ChannelEditorField.TONE
            lower.contains("mode") -> ChannelEditorField.MODE
            lower.contains("power") -> ChannelEditorField.POWER
            lower.contains("tuning step") -> ChannelEditorField.STEP
            lower.contains("comment") -> ChannelEditorField.COMMENT
            else -> ChannelEditorField.GENERAL
        }
    }

    fun parseMemoryPosition(text: String): Int? {
        val trimmed = text.trim()
        if (!Regex("-?[0-9]+").matches(trimmed)) return null
        return trimmed.toIntOrNull()
    }

    fun formatToneLabel(hz: Double, locale: Locale = Locale.getDefault()): String =
        "${LocalizedDecimal.formatFixed(hz, 1, locale)} Hz"

    fun formatStepLabel(stepKhz: Double, locale: Locale = Locale.getDefault()): String =
        "${LocalizedDecimal.formatFixed(stepKhz, 2, locale)} kHz"
}
