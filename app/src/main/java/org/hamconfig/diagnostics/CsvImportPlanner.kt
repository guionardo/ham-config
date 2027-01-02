package org.hamconfig.diagnostics

import org.hamconfig.config.ChirpCsv
import org.hamconfig.config.ConfigValidationIssue
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioConfigurationException
import org.hamconfig.config.RadioConfigurationValidator

enum class CsvImportMode { MERGE, REPLACE }

/** The current draft and its source revision are captured before reading the document. */
class CsvImportPreview internal constructor(
    val current: RadioConfiguration,
    val sourceRevision: Long,
    val imported: List<RadioChannel>,
    val issues: List<ConfigValidationIssue>,
) {
    val conflicts = current.channelByLocation.let { slots -> imported.mapNotNull { slots[it.location] } }

    fun candidate(mode: CsvImportMode, configuration: RadioConfiguration?, revision: Long): RadioConfiguration? {
        if (configuration != current || revision != sourceRevision || issues.isNotEmpty() || imported.isEmpty()) {
            return null
        }
        val channels = when (mode) {
            CsvImportMode.REPLACE -> imported
            CsvImportMode.MERGE -> (current.channelByLocation + imported.associateBy { it.location })
                .values.sortedBy { it.location }
        }
        val candidate = current.copy(channels = channels)
        return candidate.takeIf { RadioConfigurationValidator.validate(it).isEmpty() }
    }
}

object CsvImportPlanner {
    fun preview(csvText: String, current: RadioConfiguration, sourceRevision: Long): CsvImportPreview {
        return try {
            val imported = ChirpCsv.parse(csvText, current.capabilities)
            val issues = RadioConfigurationValidator.validate(current.copy(channels = imported))
            CsvImportPreview(current, sourceRevision, imported, issues)
        } catch (error: RadioConfigurationException) {
            CsvImportPreview(current, sourceRevision, emptyList(), error.issues)
        }
    }
}
