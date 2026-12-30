package org.hamconfig.diagnostics

import org.hamconfig.config.ChirpCsv
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.radio.RadioException

/**
 * Production CSV draft-replacement planning. Importing CSV replaces channels;
 * choosing "Discard and continue" must also revert edited settings by building
 * the imported configuration from the clean source snapshot rather than the
 * dirty in-memory draft.
 */
object CsvImportPlanner {
    fun baseConfigurationForDecision(
        decision: DraftDecision?,
        current: RadioConfiguration,
        source: RadioConfiguration?,
    ): RadioConfiguration = if (decision == DraftDecision.DISCARD_AND_CONTINUE) {
        source ?: throw RadioException(
            "The clean source configuration is unavailable; the existing draft was preserved.",
        )
    } else {
        current
    }

    fun buildImportedConfiguration(
        csvText: String,
        baseConfiguration: RadioConfiguration,
    ): RadioConfiguration {
        val channels = ChirpCsv.parse(csvText, baseConfiguration.capabilities)
        return baseConfiguration.copy(channels = channels)
    }
}
