package org.hamconfig.config

import java.io.Serializable
import java.util.Locale

/** Local inputs for one assistant session. Only a confirmed candidate enters the radio draft. */
internal data class RepeaterDraft(
    val frequency: String,
    val direction: Duplex,
    val offset: String,
    val position: String,
    val tone: Double,
    val code: Int,
    val mode: ChannelMode,
    val power: PowerLevel,
    val step: Double,
    val automatic: Boolean = true,
    val name: String = "",
    val toneMode: ToneMode = ToneMode.NONE,
    val polarity: String = "NN",
    val skip: Boolean = false,
    val comment: String = "",
    val handsetLocator: String? = null,
) : Serializable {
    fun withFrequency(text: String, locale: Locale): RepeaterDraft {
        val edited = copy(frequency = text)
        return if (automatic) edited.withSuggestion(locale) else edited
    }

    fun withSuggestion(locale: Locale): RepeaterDraft {
        val hz = LocalizedDecimal.parseMhz(frequency, locale) ?: return copy(automatic = true)
        val shift = RepeaterChannelBuilder.inferShift(hz)
        return copy(
            automatic = true,
            direction = shift.duplex,
            offset = LocalizedDecimal.formatMhz(shift.offsetHz, locale),
        )
    }

    fun analyze(configuration: RadioConfiguration, locale: Locale): ChannelEditorAnalysis {
        val csvComment = listOfNotNull(handsetLocator, comment.trim().takeIf { it.isNotEmpty() })
            .joinToString(" · ")
        val form = ChannelEditorForm(
            locationText = position,
            name = name.trimEnd(),
            rxFrequencyText = frequency,
            offsetFrequencyText = if (direction == Duplex.SIMPLEX) "0" else offset,
            duplex = direction,
            toneMode = toneMode,
            txToneHz = if (toneMode == ToneMode.TONE || toneMode == ToneMode.TSQL) tone else 88.5,
            rxToneHz = if (toneMode == ToneMode.TSQL) tone else 88.5,
            dtcsCode = if (toneMode == ToneMode.DTCS) code else 23,
            rxDtcsCode = if (toneMode == ToneMode.DTCS) code else 23,
            dtcsPolarity = if (toneMode == ToneMode.DTCS) polarity else "NN",
            crossMode = "Tone->Tone",
            mode = mode,
            tuningStepKhz = step,
            skip = skip,
            power = power,
            comment = csvComment,
        )
        return ChannelEditorRules.analyze(form, configuration, originalLocation = null, locale)
    }

    companion object {
        fun start(configuration: RadioConfiguration, locale: Locale): RepeaterDraft? {
            val base = ChannelListRules.defaultChannel(configuration) ?: return null
            val capabilities = configuration.capabilities
            return RepeaterDraft(
                frequency = LocalizedDecimal.formatMhz(146_940_000L, locale),
                direction = Duplex.SIMPLEX,
                offset = "",
                position = base.location.toString(),
                tone = capabilities.tonesHz.firstOrNull { it == 100.0 } ?: capabilities.tonesHz.first(),
                code = capabilities.dtcsCodes.first(),
                mode = base.mode,
                power = base.power,
                step = base.tuningStepKhz,
            ).withSuggestion(locale)
        }
    }
}
