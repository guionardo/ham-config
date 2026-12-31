package org.hamconfig.simplex

import org.hamconfig.config.ConfigValidationIssue
import org.hamconfig.config.Duplex
import org.hamconfig.config.RadioCapabilities
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfigurationValidator
import java.math.BigDecimal
import kotlin.math.abs

/**
 * Adapts the existing radio configuration contracts to the pure simplex
 * evaluator. It does not reimplement radio editor validation: every candidate
 * is checked by [RadioConfigurationValidator.validateChannels]. Power is only
 * populated with an existing supported option so the existing validator can
 * run; the adapter never selects or recommends a power level.
 */
class ExistingRadioConfigurationAdapter(
    private val capabilities: RadioCapabilities,
) : SimplexConfigurationAdapter {
    override val revision: String = "radio-capabilities:${capabilities.model.id}"

    override fun check(intent: ChannelIntent): ConfigurationRepresentation {
        if (!intent.simplex || intent.txHz == null || intent.txHz != intent.rxHz) {
            return ConfigurationRepresentation(
                status = ConfigurationStatus.UNSUPPORTED,
                reasons = listOf(ReasonCode.CONFIG_INVALID_SIMPLEX_INTENT),
            )
        }
        val mode = intent.radioMode
        if (mode == null) {
            return ConfigurationRepresentation(
                status = ConfigurationStatus.UNKNOWN,
                reasons = listOf(ReasonCode.CONFIG_UNKNOWN),
            )
        }
        val defaultStep = capabilities.tuningStepsKhz.firstOrNull { abs(it - 5.0) < 0.001 }
            ?: capabilities.tuningStepsKhz.first()
        val defaultPower = capabilities.powerOptions.first().level
        val candidate = RadioChannel(
            location = capabilities.locationRange.first,
            name = "",
            rxFrequencyHz = intent.rxHz,
            duplex = Duplex.SIMPLEX,
            mode = mode,
            tuningStepKhz = defaultStep,
            power = defaultPower,
        )
        val issues = RadioConfigurationValidator.validateChannels(
            capabilities,
            listOf(candidate),
        )
        if (issues.isEmpty()) {
            return ConfigurationRepresentation(
                status = ConfigurationStatus.SUPPORTED,
                reasons = listOf(ReasonCode.CONFIG_SUPPORTED),
            )
        }
        val reasons = issues.map(::reasonForValidationIssue).distinct().sortedBy { it.ordinal }
        return ConfigurationRepresentation(
            status = ConfigurationStatus.UNSUPPORTED,
            reasons = reasons,
        )
    }

    override fun validateSearchGrid(grid: SearchGrid): GridSupport {
        val reasons = mutableListOf<ReasonCode>()
        if (!grid.isValid() || grid.originHz % 10L != 0L || grid.stepHz % 10L != 0L) {
            reasons += ReasonCode.SEARCH_GRID_INVALID
        }
        if (grid.originHz < 0L || grid.originHz % 10L != 0L) {
            reasons += ReasonCode.SEARCH_GRID_ORIGIN_UNSUPPORTED
        }
        val supportedStepsHz = capabilities.tuningStepsKhz.mapNotNull { khz ->
            try {
                BigDecimal.valueOf(khz).movePointRight(3).longValueExact()
            } catch (_: ArithmeticException) {
                null
            } catch (_: NumberFormatException) {
                null
            }
        }
        if (grid.stepHz <= 0L || grid.stepHz !in supportedStepsHz) {
            reasons += ReasonCode.SEARCH_GRID_STEP_UNSUPPORTED
        }
        val unique = reasons.distinct().sortedBy { it.ordinal }
        return GridSupport(unique.isEmpty(), unique)
    }

    private fun reasonForValidationIssue(issue: ConfigValidationIssue): ReasonCode {
        val message = issue.message
        return when {
            message.contains("outside the radio's bands") -> ReasonCode.CONFIG_UNSUPPORTED_BAND
            message.contains("10 Hz step") -> ReasonCode.CONFIG_INVALID_RESOLUTION
            message.contains("mode") -> ReasonCode.CONFIG_UNSUPPORTED_MODE
            message.contains("tuning step") -> ReasonCode.CONFIG_UNSUPPORTED_STEP
            else -> ReasonCode.CONFIG_UNSUPPORTED
        }
    }
}
