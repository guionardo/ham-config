package org.hamconfig.config

import org.hamconfig.radio.RadioModel
import kotlin.math.abs

enum class ChannelMode(val csvValue: String) {
    WFM("WFM"),
    FM("FM"),
    NFM("NFM"),
}

enum class ToneMode(val csvValue: String) {
    NONE(""),
    TONE("Tone"),
    TSQL("TSQL"),
    DTCS("DTCS"),
    CROSS("Cross"),
}

enum class Duplex(val csvValue: String) {
    SIMPLEX(""),
    PLUS("+"),
    MINUS("-"),
    SPLIT("split"),
    OFF("off"),
}

enum class PowerLevel(val csvLabel: String) {
    HIGH("High"),
    MEDIUM("Mid"),
    LOW("Low"),
}

data class RadioPowerOption(
    val level: PowerLevel,
    val watts: Double,
)

data class RadioCapabilities(
    val model: RadioModel,
    val locationRange: IntRange,
    val maxNameLength: Int,
    val frequencyBandsHz: List<LongRange>,
    val modes: List<ChannelMode>,
    val tonesHz: List<Double>,
    val dtcsCodes: List<Int>,
    val powerOptions: List<RadioPowerOption>,
    val tuningStepsKhz: List<Double>,
    val crossModes: List<String>,
) {
    fun powerOption(level: PowerLevel): RadioPowerOption? =
        powerOptions.firstOrNull { it.level == level }

    fun closestPower(watts: Double): RadioPowerOption =
        powerOptions.minBy { option -> abs(option.watts - watts) }

    fun supportsTone(hz: Double): Boolean = tonesHz.any { abs(it - hz) < 0.05 }

    fun isFrequencyAllowed(hz: Long): Boolean =
        frequencyBandsHz.any { hz in it }
}

data class RadioChannel(
    val location: Int,
    val name: String,
    val rxFrequencyHz: Long,
    val duplex: Duplex = Duplex.SIMPLEX,
    val offsetHz: Long = 0L,
    val toneMode: ToneMode = ToneMode.NONE,
    val txToneHz: Double = 88.5,
    val rxToneHz: Double = 88.5,
    val dtcsCode: Int = 23,
    val rxDtcsCode: Int = 23,
    val dtcsPolarity: String = "NN",
    val crossMode: String = "Tone->Tone",
    val mode: ChannelMode = ChannelMode.FM,
    val tuningStepKhz: Double = 5.0,
    val skip: Boolean = false,
    val power: PowerLevel = PowerLevel.HIGH,
    val comment: String = "",
) {
    val txFrequencyHz: Long
        get() = when (duplex) {
            Duplex.SIMPLEX -> rxFrequencyHz
            Duplex.PLUS -> rxFrequencyHz + offsetHz
            Duplex.MINUS -> rxFrequencyHz - offsetHz
            Duplex.SPLIT -> offsetHz
            Duplex.OFF -> 0L
        }
}

data class RadioSettingField(
    val id: String,
    val label: String,
    val value: Int,
    val minValue: Int,
    val maxValue: Int,
    val unit: String? = null,
) {
    val isBoolean: Boolean
        get() = minValue == 0 && maxValue == 1 && unit == null
}

data class RadioConfiguration(
    val model: RadioModel,
    val capabilities: RadioCapabilities,
    val channels: List<RadioChannel>,
    val settings: List<RadioSettingField>,
) {
    val channelByLocation: Map<Int, RadioChannel>
        get() = channels.associateBy { it.location }
}

fun RadioConfiguration.withSettingValue(id: String, value: Int): RadioConfiguration? {
    val field = settings.singleOrNull { it.id == id } ?: return null
    if (value == field.value || value !in field.minValue..field.maxValue) return null
    return copy(settings = settings.map { if (it.id == id) it.copy(value = value) else it })
}

data class ConfigValidationIssue(
    val scope: String,
    val message: String,
) {
    override fun toString(): String = "$scope: $message"
}

class RadioConfigurationException(
    val issues: List<ConfigValidationIssue>,
) : Exception(issues.joinToString("; ") { it.toString() })

object ConfigSettingIds {
    const val SQUELCH = "squelch"
    const val BACKLIGHT_TIMEOUT = "backlight_timeout"
    const val BEEP = "beep"
}

object RadioConfigurationValidator {
    fun validate(configuration: RadioConfiguration): List<ConfigValidationIssue> {
        val issues = mutableListOf<ConfigValidationIssue>()
        if (configuration.model != configuration.capabilities.model) {
            issues += ConfigValidationIssue(
                "Configuration",
                "model ${configuration.model.displayName} does not match capabilities for " +
                    configuration.capabilities.model.displayName,
            )
        }
        issues += validateChannels(configuration.capabilities, configuration.channels)
        issues += validateSettings(configuration.settings)
        return issues
    }

    fun validateChannels(
        capabilities: RadioCapabilities,
        channels: List<RadioChannel>,
    ): List<ConfigValidationIssue> {
        val issues = mutableListOf<ConfigValidationIssue>()
        val seenLocations = mutableSetOf<Int>()
        for (channel in channels) {
            val scope = "Channel ${channel.location}"
            if (channel.location !in capabilities.locationRange) {
                issues += ConfigValidationIssue(
                    scope,
                    "location must be between ${capabilities.locationRange.first} and " +
                        "${capabilities.locationRange.last}",
                )
            }
            if (!seenLocations.add(channel.location)) {
                issues += ConfigValidationIssue(scope, "duplicate channel location")
            }
            if (channel.name.length > capabilities.maxNameLength) {
                issues += ConfigValidationIssue(
                    scope,
                    "name is ${channel.name.length} characters; maximum is ${capabilities.maxNameLength}",
                )
            }
            if (channel.name.any { it.code !in 0x20..0x7E }) {
                issues += ConfigValidationIssue(scope, "name must contain printable ASCII characters")
            }
            if (channel.rxFrequencyHz <= 0L || channel.rxFrequencyHz % 10L != 0L) {
                issues += ConfigValidationIssue(scope, "receive frequency must be a positive 10 Hz step")
            } else if (!capabilities.isFrequencyAllowed(channel.rxFrequencyHz)) {
                issues += ConfigValidationIssue(
                    scope,
                    "receive frequency ${formatMhz(channel.rxFrequencyHz)} is outside the radio's bands",
                )
            }
            validateDuplex(capabilities, channel, scope, issues)
            validateTone(capabilities, channel, scope, issues)
            if (channel.mode !in capabilities.modes) {
                issues += ConfigValidationIssue(scope, "mode ${channel.mode.csvValue} is not supported")
            }
            if (capabilities.powerOption(channel.power) == null) {
                issues += ConfigValidationIssue(scope, "power ${channel.power.csvLabel} is not supported")
            }
            if (capabilities.tuningStepsKhz.none { abs(it - channel.tuningStepKhz) < 0.001 }) {
                issues += ConfigValidationIssue(
                    scope,
                    "tuning step ${channel.tuningStepKhz} kHz is not supported",
                )
            }
            if (channel.comment.any { it == '\n' || it == '\r' }) {
                issues += ConfigValidationIssue(scope, "comment must be a single line")
            }
        }
        return issues
    }

    private fun validateDuplex(
        capabilities: RadioCapabilities,
        channel: RadioChannel,
        scope: String,
        issues: MutableList<ConfigValidationIssue>,
    ) {
        if (channel.duplex == Duplex.OFF) {
            if (channel.offsetHz != 0L) {
                issues += ConfigValidationIssue(scope, "duplex off requires a zero offset")
            }
            return
        }
        val offsetRequired = channel.duplex == Duplex.PLUS ||
            channel.duplex == Duplex.MINUS ||
            channel.duplex == Duplex.SPLIT
        if (offsetRequired) {
            if (channel.duplex == Duplex.SPLIT) {
                if (channel.offsetHz <= 0L || channel.offsetHz % 10L != 0L) {
                    issues += ConfigValidationIssue(scope, "split TX frequency must be a positive 10 Hz step")
                } else if (!capabilities.isFrequencyAllowed(channel.offsetHz)) {
                    issues += ConfigValidationIssue(
                        scope,
                        "split TX frequency ${formatMhz(channel.offsetHz)} is outside the radio's bands",
                    )
                }
            } else if (channel.offsetHz <= 0L || channel.offsetHz % 10L != 0L) {
                issues += ConfigValidationIssue(scope, "offset must be a positive 10 Hz step")
            }
        }
        if (channel.duplex == Duplex.PLUS || channel.duplex == Duplex.MINUS) {
            val tx = channel.txFrequencyHz
            if (tx <= 0L || !capabilities.isFrequencyAllowed(tx)) {
                issues += ConfigValidationIssue(
                    scope,
                    "transmit frequency ${formatMhz(tx)} is outside the radio's bands",
                )
            }
        }
    }

    private fun validateTone(
        capabilities: RadioCapabilities,
        channel: RadioChannel,
        scope: String,
        issues: MutableList<ConfigValidationIssue>,
    ) {
        if (channel.dtcsPolarity.length != 2 ||
            channel.dtcsPolarity.any { it != 'N' && it != 'R' }
        ) {
            issues += ConfigValidationIssue(scope, "DTCS polarity must be NN, NR, RN, or RR")
        }
        when (channel.toneMode) {
            ToneMode.NONE -> Unit
            ToneMode.TONE -> {
                if (!capabilities.supportsTone(channel.txToneHz)) {
                    issues += ConfigValidationIssue(scope, "TX tone ${channel.txToneHz} Hz is not supported")
                }
            }
            ToneMode.TSQL -> {
                if (!capabilities.supportsTone(channel.txToneHz)) {
                    issues += ConfigValidationIssue(scope, "TX tone ${channel.txToneHz} Hz is not supported")
                }
                if (!capabilities.supportsTone(channel.rxToneHz)) {
                    issues += ConfigValidationIssue(scope, "RX tone ${channel.rxToneHz} Hz is not supported")
                }
                if (abs(channel.txToneHz - channel.rxToneHz) >= 0.05) {
                    issues += ConfigValidationIssue(scope, "TSQL requires matching TX and RX tones")
                }
            }
            ToneMode.DTCS -> {
                if (channel.dtcsCode !in capabilities.dtcsCodes) {
                    issues += ConfigValidationIssue(scope, "DTCS code ${channel.dtcsCode} is not supported")
                }
                if (channel.rxDtcsCode !in capabilities.dtcsCodes) {
                    issues += ConfigValidationIssue(scope, "RX DTCS code ${channel.rxDtcsCode} is not supported")
                }
                if (channel.dtcsCode != channel.rxDtcsCode) {
                    issues += ConfigValidationIssue(scope, "DTCS mode requires matching TX and RX codes")
                }
            }
            ToneMode.CROSS -> {
                if (channel.crossMode !in capabilities.crossModes) {
                    issues += ConfigValidationIssue(scope, "cross mode ${channel.crossMode} is not supported")
                    return
                }
                val (txSide, rxSide) = channel.crossMode.split("->", limit = 2).let { parts ->
                    val tx = parts.getOrElse(0) { "" }
                    val rx = parts.getOrElse(1) { "" }
                    tx to rx
                }
                if (txSide == "Tone" && !capabilities.supportsTone(channel.txToneHz)) {
                    issues += ConfigValidationIssue(scope, "TX tone ${channel.txToneHz} Hz is not supported")
                }
                if (txSide == "DTCS" && channel.dtcsCode !in capabilities.dtcsCodes) {
                    issues += ConfigValidationIssue(scope, "DTCS code ${channel.dtcsCode} is not supported")
                }
                if (rxSide == "Tone" && !capabilities.supportsTone(channel.rxToneHz)) {
                    issues += ConfigValidationIssue(scope, "RX tone ${channel.rxToneHz} Hz is not supported")
                }
                if (rxSide == "DTCS" && channel.rxDtcsCode !in capabilities.dtcsCodes) {
                    issues += ConfigValidationIssue(scope, "RX DTCS code ${channel.rxDtcsCode} is not supported")
                }
            }
        }
    }

    fun validateSettings(settings: List<RadioSettingField>): List<ConfigValidationIssue> {
        val issues = mutableListOf<ConfigValidationIssue>()
        val seen = mutableSetOf<String>()
        for (setting in settings) {
            if (!seen.add(setting.id)) {
                issues += ConfigValidationIssue("Settings", "duplicate setting ${setting.id}")
            }
            if (setting.value !in setting.minValue..setting.maxValue) {
                issues += ConfigValidationIssue(
                    "Settings",
                    "${setting.label} must be between ${setting.minValue} and ${setting.maxValue}",
                )
            }
        }
        return issues
    }

    fun requireValid(configuration: RadioConfiguration) {
        val issues = validate(configuration)
        if (issues.isNotEmpty()) {
            throw RadioConfigurationException(issues)
        }
    }

    fun formatMhz(hz: Long): String = "${FrequencyFormat.formatMhz(hz)} MHz"
}

object RadioCapabilitiesCatalog {
    private val standardTones: List<Double> = listOf(
        67.0, 69.3, 71.9, 74.4, 77.0, 79.7, 82.5, 85.4, 88.5, 91.5, 94.8, 97.4,
        100.0, 103.5, 107.2, 110.9, 114.8, 118.8, 123.0, 127.3, 131.8, 136.5,
        141.3, 146.2, 151.4, 156.7, 159.8, 162.2, 165.5, 167.9, 171.3, 173.8,
        177.3, 179.9, 183.5, 186.2, 189.9, 192.8, 196.6, 199.5, 203.5, 206.5,
        210.7, 218.1, 225.7, 229.1, 233.6, 241.8, 250.3, 254.1,
    )
    private val standardDtcsCodes: List<Int> = listOf(
        23, 25, 26, 31, 32, 36, 43, 47, 51, 53, 54, 65, 71, 72, 73, 74, 114,
        115, 116, 122, 125, 131, 132, 134, 143, 145, 152, 155, 156, 162, 165,
        172, 174, 205, 212, 223, 225, 226, 243, 244, 245, 246, 251, 252, 255,
        261, 263, 265, 266, 271, 274, 306, 311, 315, 325, 331, 332, 343, 346,
        351, 356, 364, 365, 371, 411, 412, 413, 423, 431, 432, 445, 446, 452,
        454, 455, 462, 464, 465, 466, 503, 506, 516, 523, 526, 532, 546, 565,
        606, 612, 624, 627, 631, 632, 654, 662, 664, 703, 712, 723, 731, 732,
        734, 743, 754,
    )
    private val uv5rDtcsCodes: List<Int> = (standardDtcsCodes + 645).sorted()
    private val standardCrossModes = listOf(
        "Tone->Tone", "DTCS->", "->DTCS", "Tone->DTCS", "DTCS->Tone",
        "->Tone", "DTCS->DTCS", "Tone->",
    )

    fun forModel(model: RadioModel): RadioCapabilities = when (model) {
        RadioModel.BAOFENG_UV5R -> RadioCapabilities(
            model = model,
            locationRange = 0..127,
            maxNameLength = 7,
            frequencyBandsHz = listOf(136_000_000L..174_000_000L, 400_000_000L..520_000_000L),
            modes = listOf(ChannelMode.FM, ChannelMode.NFM),
            tonesHz = standardTones,
            dtcsCodes = uv5rDtcsCodes,
            powerOptions = listOf(
                RadioPowerOption(PowerLevel.HIGH, 4.0),
                RadioPowerOption(PowerLevel.LOW, 1.0),
            ),
            tuningStepsKhz = listOf(2.5, 5.0, 6.25, 10.0, 12.5, 20.0, 25.0, 50.0),
            crossModes = standardCrossModes,
        )
        RadioModel.RETE_VIS_RT85 -> RadioCapabilities(
            model = model,
            locationRange = 1..200,
            maxNameLength = 10,
            frequencyBandsHz = listOf(136_000_000L..174_000_000L, 400_000_000L..480_000_000L),
            modes = listOf(ChannelMode.WFM, ChannelMode.FM, ChannelMode.NFM),
            tonesHz = (listOf(62.5) + standardTones + 169.9).sorted(),
            dtcsCodes = standardDtcsCodes,
            powerOptions = listOf(
                RadioPowerOption(PowerLevel.HIGH, 5.0),
                RadioPowerOption(PowerLevel.MEDIUM, 2.5),
                RadioPowerOption(PowerLevel.LOW, 0.5),
            ),
            tuningStepsKhz = listOf(2.5, 5.0, 6.25, 10.0, 12.5, 25.0, 50.0, 100.0),
            crossModes = standardCrossModes,
        )
    }
}
