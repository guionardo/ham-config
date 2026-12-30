package org.hamconfig.config

/**
 * Builds a repeater channel from the operator's output frequency, shift
 * direction/offset, and access tone. The resulting channel still goes through
 * the normal model capability validation before it can be saved.
 */
object RepeaterChannelBuilder {
    data class ShiftSuggestion(
        val duplex: Duplex,
        val offsetHz: Long,
    )

    /**
     * Infers the standard IARU Region 2 repeater shift from the output
     * frequency. Frequencies outside the listed repeater sub-bands return a
     * simplex suggestion.
     */
    fun inferShift(outputFrequencyHz: Long): ShiftSuggestion = when {
        outputFrequencyHz in 146_000_000L..146_390_000L ||
            outputFrequencyHz in 147_000_000L..147_390_000L ->
            ShiftSuggestion(Duplex.PLUS, 600_000L)
        outputFrequencyHz in 146_600_000L..146_990_000L ||
            outputFrequencyHz in 147_600_000L..147_990_000L ->
            ShiftSuggestion(Duplex.MINUS, 600_000L)
        outputFrequencyHz in 439_000_000L..439_990_000L ->
            ShiftSuggestion(Duplex.MINUS, 5_000_000L)
        else -> ShiftSuggestion(Duplex.SIMPLEX, 0L)
    }

    fun build(
        base: RadioChannel,
        name: String,
        outputFrequencyHz: Long,
        direction: Duplex,
        offsetHz: Long,
        toneMode: ToneMode,
        ctcssToneHz: Double = 88.5,
        dtcsCode: Int = 23,
        dtcsPolarity: String = "NN",
        mode: ChannelMode = base.mode,
        power: PowerLevel = base.power,
        comment: String = "",
    ): RadioChannel {
        require(
            direction == Duplex.SIMPLEX ||
                direction == Duplex.PLUS ||
                direction == Duplex.MINUS,
        ) {
            "Repeater shift must be simplex, +, or -"
        }
        val usesCtcss = toneMode == ToneMode.TONE || toneMode == ToneMode.TSQL
        val usesDtcs = toneMode == ToneMode.DTCS
        return base.copy(
            name = name.trimEnd(),
            rxFrequencyHz = outputFrequencyHz,
            duplex = direction,
            offsetHz = if (direction == Duplex.SIMPLEX) 0L else offsetHz,
            toneMode = toneMode,
            txToneHz = if (usesCtcss) ctcssToneHz else 88.5,
            rxToneHz = if (toneMode == ToneMode.TSQL) ctcssToneHz else 88.5,
            dtcsCode = if (usesDtcs) dtcsCode else 23,
            rxDtcsCode = if (usesDtcs) dtcsCode else 23,
            dtcsPolarity = if (usesDtcs) dtcsPolarity else "NN",
            crossMode = "Tone->Tone",
            mode = mode,
            power = power,
            comment = comment.trim(),
        )
    }
}
