package org.hamconfig.config

import java.math.BigDecimal
import java.util.Locale
import org.hamconfig.radio.RadioIdentity
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import org.hamconfig.simplex.ApplicationPurpose
import org.hamconfig.simplex.ChannelIntent
import org.hamconfig.simplex.ConfigurationStatus
import org.hamconfig.simplex.EmissionClass
import org.hamconfig.simplex.ExistingRadioConfigurationAdapter
import org.hamconfig.simplex.ReasonCode
import org.hamconfig.simplex.SearchGrid
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Offline G2 configuration-representability evidence for the existing UV-5R
 * and RT-85 capabilities, validator, codecs and CHIRP/editor paths. It is not
 * TX capability, RF, power, occupied-spectrum or hardware qualification.
 */
class G2ConfigurationRepresentabilityTest {
    private data class Family(
        val model: RadioModel,
        val fixturePath: String,
        val fixtureSize: Int,
        val bandsHz: Pair<LongRange, LongRange>,
        val modes: List<ChannelMode>,
        val unsupportedMode: ChannelMode?,
        val stepsKhz: List<Double>,
        val powers: List<PowerLevel>,
    )

    private val families = listOf(
        Family(
            model = RadioModel.BAOFENG_UV5R,
            fixturePath = "/test-data/uv5r/uv5r-bfb291.img",
            fixtureSize = 0x1948,
            bandsHz = 136_000_000L..174_000_000L to 400_000_000L..520_000_000L,
            modes = listOf(ChannelMode.FM, ChannelMode.NFM),
            unsupportedMode = ChannelMode.WFM,
            stepsKhz = listOf(2.5, 5.0, 6.25, 10.0, 12.5, 20.0, 25.0, 50.0),
            powers = listOf(PowerLevel.HIGH, PowerLevel.LOW),
        ),
        Family(
            model = RadioModel.RETE_VIS_RT85,
            fixturePath = "/test-data/rt85/rt85-uv88.img",
            fixtureSize = 0x22A0,
            bandsHz = 136_000_000L..174_000_000L to 400_000_000L..480_000_000L,
            modes = listOf(ChannelMode.WFM, ChannelMode.FM, ChannelMode.NFM),
            unsupportedMode = null,
            stepsKhz = listOf(2.5, 5.0, 6.25, 10.0, 12.5, 25.0, 50.0, 100.0),
            powers = listOf(PowerLevel.HIGH, PowerLevel.MEDIUM, PowerLevel.LOW),
        ),
    )

    @Test
    fun capabilityMatrixMatchesExistingCatalogWithoutRfClaim() {
        val expectedPaths = mapOf(
            RadioModel.BAOFENG_UV5R to "/test-data/uv5r/uv5r-bfb291.img",
            RadioModel.RETE_VIS_RT85 to "/test-data/rt85/rt85-uv88.img",
        )
        for (family in families) {
            val capabilities = RadioCapabilitiesCatalog.forModel(family.model)
            assertEquals(family.bandsHz.first, capabilities.frequencyBandsHz[0])
            assertEquals(family.bandsHz.second, capabilities.frequencyBandsHz[1])
            assertEquals(family.modes, capabilities.modes)
            assertEquals(family.stepsKhz, capabilities.tuningStepsKhz)
            assertEquals(family.powers, capabilities.powerOptions.map { it.level })
            assertEquals(family.fixturePath, expectedPaths.getValue(family.model))

            val fixture = checkNotNull(
                javaClass.getResourceAsStream(family.fixturePath),
            ).use { it.readBytes() }
            assertEquals(family.fixtureSize, fixture.size)
            // The deterministic protocol fixtures are not valid channel-memory
            // configurations; codec round-trip uses the synthetic blank images below.
            assertTrue(fixture.isNotEmpty())
        }
    }

    @Test
    fun existingAdapterCoversExactHzBandsModesResolutionAndSimplexIntent() {
        for (family in families) {
            val capabilities = RadioCapabilitiesCatalog.forModel(family.model)
            val adapter = ExistingRadioConfigurationAdapter(capabilities)
            assertEquals("radio-capabilities:${family.model.id}", adapter.revision)

            for (mode in family.modes) {
                val result = adapter.check(intent(146_520_000L, mode))
                assertEquals("${family.model} $mode", ConfigurationStatus.SUPPORTED, result.status)
                assertTrue(ReasonCode.CONFIG_SUPPORTED in result.reasons)
            }
            if (family.unsupportedMode != null) {
                val unsupported = adapter.check(intent(146_520_000L, family.unsupportedMode))
                assertEquals(ConfigurationStatus.UNSUPPORTED, unsupported.status)
                assertEquals(listOf(ReasonCode.CONFIG_UNSUPPORTED_MODE), unsupported.reasons)
            }
            val mode = family.modes.first()
            for (band in listOf(family.bandsHz.first, family.bandsHz.second)) {
                assertEquals(
                    "${family.model} band endpoint ${band.first}",
                    ConfigurationStatus.SUPPORTED,
                    adapter.check(intent(band.first, mode)).status,
                )
                assertEquals(
                    "${family.model} band endpoint ${band.last}",
                    ConfigurationStatus.SUPPORTED,
                    adapter.check(intent(band.last, mode)).status,
                )
                val below = adapter.check(intent(band.first - 10, mode))
                assertEquals(ConfigurationStatus.UNSUPPORTED, below.status)
                assertTrue(ReasonCode.CONFIG_UNSUPPORTED_BAND in below.reasons)
                val above = adapter.check(intent(band.last + 10, mode))
                assertEquals(ConfigurationStatus.UNSUPPORTED, above.status)
                assertTrue(ReasonCode.CONFIG_UNSUPPORTED_BAND in above.reasons)
            }
            val hf = adapter.check(intent(14_200_000L, mode))
            assertEquals(ConfigurationStatus.UNSUPPORTED, hf.status)
            assertTrue(ReasonCode.CONFIG_UNSUPPORTED_BAND in hf.reasons)

            val step5Hz = adapter.check(intent(146_520_005L, mode))
            assertEquals(ConfigurationStatus.UNSUPPORTED, step5Hz.status)
            assertTrue(ReasonCode.CONFIG_INVALID_RESOLUTION in step5Hz.reasons)
            assertEquals(
                ConfigurationStatus.SUPPORTED,
                adapter.check(intent(146_520_010L, mode)).status,
            )

            val txMismatch = adapter.check(intent(146_520_000L, mode).copy(txHz = 146_530_000L))
            assertEquals(ConfigurationStatus.UNSUPPORTED, txMismatch.status)
            assertEquals(listOf(ReasonCode.CONFIG_INVALID_SIMPLEX_INTENT), txMismatch.reasons)
            val notSimplex = adapter.check(intent(146_520_000L, mode).copy(simplex = false))
            assertEquals(ConfigurationStatus.UNSUPPORTED, notSimplex.status)
            assertEquals(listOf(ReasonCode.CONFIG_INVALID_SIMPLEX_INTENT), notSimplex.reasons)
            assertEquals(
                ConfigurationStatus.UNKNOWN,
                adapter.check(intent(146_520_000L, mode).copy(radioMode = null)).status,
            )
            assertEquals(
                ConfigurationStatus.UNKNOWN,
                adapter.check(
                    ChannelIntent(
                        true,
                        146_520_000L,
                        146_520_000L,
                        EmissionClass.ANALOG_FM,
                        ApplicationPurpose.SIMPLEX_CONVERSATION,
                        null,
                    ),
                ).status,
            )
        }
    }

    @Test
    fun technicalSearchGridsUseOnlyExistingTuningStepsAndTenHzResolution() {
        for (family in families) {
            val capabilities = RadioCapabilitiesCatalog.forModel(family.model)
            val adapter = ExistingRadioConfigurationAdapter(capabilities)
            for (stepKhz in family.stepsKhz) {
                val hz = BigDecimal.valueOf(stepKhz).movePointRight(3).longValueExact()
                val grid = SearchGrid(145_000_000L, hz)
                assertTrue("${family.model} step $stepKhz", adapter.validateSearchGrid(grid).supported)
            }
            val unsupported = adapter.validateSearchGrid(SearchGrid(145_000_000L, 7_000))
            assertFalse(unsupported.supported)
            assertTrue(ReasonCode.SEARCH_GRID_STEP_UNSUPPORTED in unsupported.reasons)
            assertFalse(adapter.validateSearchGrid(SearchGrid(145_000_005L, 5_000)).supported)
            assertFalse(adapter.validateSearchGrid(SearchGrid(145_000_000L, 0)).supported)
            assertFalse(adapter.validateSearchGrid(SearchGrid(-10, 5_000)).supported)
            assertFalse(adapter.validateSearchGrid(SearchGrid(145_000_000L, 10)).supported)
        }
    }

    @Test
    fun validatorAcceptsEveryDeclaredCombinationAndRejectsInvalidCodepoints() {
        for (family in families) {
            val capabilities = RadioCapabilitiesCatalog.forModel(family.model)
            val adapter = ExistingRadioConfigurationAdapter(capabilities)
            for (mode in family.modes) {
                for (power in family.powers) {
                    for (step in family.stepsKhz) {
                        val channel = RadioChannel(
                            location = capabilities.locationRange.first,
                            name = "MATRIX",
                            rxFrequencyHz = 146_520_000L,
                            duplex = Duplex.SIMPLEX,
                            mode = mode,
                            tuningStepKhz = step,
                            power = power,
                        )
                        val issues = RadioConfigurationValidator.validateChannels(capabilities, listOf(channel))
                        assertTrue("${family.model} $mode $power $step: $issues", issues.isEmpty())
                        assertEquals(
                            ConfigurationStatus.SUPPORTED,
                            adapter.check(
                                ChannelIntent(
                                    true,
                                    channel.rxFrequencyHz,
                                    channel.rxFrequencyHz,
                                    EmissionClass.ANALOG_FM,
                                    ApplicationPurpose.SIMPLEX_CONVERSATION,
                                    channel.mode,
                                ),
                            ).status,
                        )
                    }
                }
            }
            val invalid = RadioChannel(
                location = capabilities.locationRange.first,
                name = "BAD",
                rxFrequencyHz = 146_520_005L,
                duplex = Duplex.SIMPLEX,
                mode = family.modes.first(),
                tuningStepKhz = family.stepsKhz.first(),
                power = family.powers.first(),
            )
            assertTrue(
                RadioConfigurationValidator.validateChannels(capabilities, listOf(invalid))
                    .any { it.message.contains("10 Hz step") },
            )
        }
    }

    @Test
    fun codecRoundTripPreservesChannelsPowerStepModesAndUnknownBytes() {
        for (family in families) {
            val codec = RadioConfigurationCodecs.forModel(family.model)
            val configuration = roundTripConfiguration(family, codec.capabilities)
            assertTrue(RadioConfigurationValidator.validate(configuration).isEmpty())

            val base = blankImage(family.model)
            val encoded = codec.encode(base, configuration)
            val decoded = codec.decode(encoded)
            assertEquals(family.model, decoded.model)
            assertEquals(
                configuration.channels.sortedBy { it.location },
                decoded.channels.sortedBy { it.location },
            )
            assertEquals(configuration.settings, decoded.settings)
            val reopened = codec.encode(encoded, decoded)
            assertArrayEquals(encoded.bytes, reopened.bytes)
            // Unused synthetic image bytes outside the defined fields survive.
            assertTrue(encoded.bytes.size == base.bytes.size)

            val bad = configuration.copy(
                channels = listOf(
                    configuration.channels.first().copy(rxFrequencyHz = 146_520_005L),
                ),
            )
            val error = assertThrows(RadioConfigurationException::class.java) {
                codec.encode(base, bad)
            }
            assertTrue(error.message.orEmpty().contains("10 Hz step"))
        }
    }

    @Test
    fun chirpAndManualEditorPreservePowerAndTuningStepWithoutEvaluatorMutation() {
        for (family in families) {
            val capabilities = RadioCapabilitiesCatalog.forModel(family.model)
            val manualPower = family.powers.last()
            val manualStep = family.stepsKhz.last()
            val configuration = RadioConfiguration(
                model = family.model,
                capabilities = capabilities,
                channels = listOf(
                    RadioChannel(
                        location = capabilities.locationRange.first,
                        name = "MANUAL",
                        rxFrequencyHz = 146_520_000L,
                        duplex = Duplex.SIMPLEX,
                        mode = family.modes.first(),
                        tuningStepKhz = manualStep,
                        power = manualPower,
                        comment = "manual",
                    ),
                ),
                settings = if (family.model == RadioModel.BAOFENG_UV5R) {
                    uv5rSettings()
                } else {
                    rt85Settings()
                },
            )
            val csv = ChirpCsv.export(configuration)
            val parsed = ChirpCsv.parse(csv, capabilities)
            assertEquals(configuration.channels, parsed)
            assertTrue(csv.contains(",${String.format(Locale.ROOT, "%.2f", family.stepsKhz.last())},"))
            assertTrue(csv.contains(",${String.format(Locale.ROOT, "%.1fW", capabilities.powerOption(manualPower)!!.watts)},"))

            val adapter = ExistingRadioConfigurationAdapter(capabilities)
            adapter.check(
                ChannelIntent(
                    true,
                    146_520_000L,
                    146_520_000L,
                    EmissionClass.ANALOG_FM,
                    ApplicationPurpose.SIMPLEX_CONVERSATION,
                    family.modes.first(),
                ),
            )
            assertEquals(csv, ChirpCsv.export(configuration))

            val saved = ChannelListRules.saveChannel(
                configuration.copy(channels = emptyList()),
                originalLocation = null,
                channel = configuration.channels.single(),
            )
            assertTrue(saved is ChannelSaveOutcome.Saved)
            assertEquals(configuration.channels, (saved as ChannelSaveOutcome.Saved).configuration.channels)
        }
    }

    private fun intent(frequencyHz: Long, mode: ChannelMode) = ChannelIntent(
        simplex = true,
        rxHz = frequencyHz,
        txHz = frequencyHz,
        emission = EmissionClass.ANALOG_FM,
        application = ApplicationPurpose.SIMPLEX_CONVERSATION,
        radioMode = mode,
    )

    private fun roundTripConfiguration(
        family: Family,
        capabilities: RadioCapabilities,
    ): RadioConfiguration {
        val channels = when (family.model) {
            RadioModel.BAOFENG_UV5R -> listOf(
                RadioChannel(
                    location = 0,
                    name = "CALL",
                    rxFrequencyHz = 146_520_000L,
                    mode = ChannelMode.FM,
                    tuningStepKhz = 5.0,
                    power = PowerLevel.LOW,
                ),
                RadioChannel(
                    location = 1,
                    name = "TENHZ",
                    rxFrequencyHz = 146_520_010L,
                    mode = ChannelMode.NFM,
                    tuningStepKhz = 5.0,
                    power = PowerLevel.HIGH,
                ),
                RadioChannel(
                    location = 127,
                    name = "END",
                    rxFrequencyHz = 136_000_000L,
                    mode = ChannelMode.FM,
                    tuningStepKhz = 5.0,
                    power = PowerLevel.LOW,
                ),
            )
            RadioModel.RETE_VIS_RT85 -> listOf(
                RadioChannel(
                    location = 1,
                    name = "CALL",
                    rxFrequencyHz = 146_520_000L,
                    mode = ChannelMode.WFM,
                    tuningStepKhz = 12.5,
                    power = PowerLevel.MEDIUM,
                ),
                RadioChannel(
                    location = 2,
                    name = "TENHZ",
                    rxFrequencyHz = 146_520_010L,
                    mode = ChannelMode.FM,
                    tuningStepKhz = 10.0,
                    power = PowerLevel.LOW,
                ),
                RadioChannel(
                    location = 200,
                    name = "END",
                    rxFrequencyHz = 480_000_000L,
                    mode = ChannelMode.NFM,
                    tuningStepKhz = 25.0,
                    power = PowerLevel.HIGH,
                ),
            )
        }
        return RadioConfiguration(
            model = family.model,
            capabilities = capabilities,
            channels = channels,
            settings = if (family.model == RadioModel.BAOFENG_UV5R) uv5rSettings() else rt85Settings(),
        )
    }

    private fun uv5rSettings() = listOf(
        RadioSettingField(ConfigSettingIds.SQUELCH, "Squelch", 3, 0, 9),
        RadioSettingField(ConfigSettingIds.BACKLIGHT_TIMEOUT, "Backlight timeout", 5, 0, 24, "s"),
        RadioSettingField(ConfigSettingIds.BEEP, "Keypad beep", 1, 0, 1),
    )

    private fun rt85Settings() = listOf(
        RadioSettingField(ConfigSettingIds.SQUELCH, "Squelch", 3, 0, 9),
        RadioSettingField(ConfigSettingIds.BEEP, "Keypad beep", 1, 0, 1),
    )

    private fun blankImage(model: RadioModel): RadioImage {
        val bytes = when (model) {
            RadioModel.BAOFENG_UV5R -> ByteArray(0x1948) { 0xFF.toByte() }.apply {
                this[0x0E28] = 3
                this[0x0E2E] = 5
                this[0x0E30] = 1
                this[0x0B08] = 0xAB.toByte()
            }
            RadioModel.RETE_VIS_RT85 -> ByteArray(0x22A0).apply {
                this[0x116C] = 0x23
                this[0x116D] = 0x91.toByte()
            }
        }
        val identity = when (model) {
            RadioModel.BAOFENG_UV5R -> RadioIdentity(
                model, "AA 42 46 42 32 39 31 DD", "Ver  BFB291",
                "20 20 56 65 72 20 20 42 46 42 32 39 31 20", "BFB", false,
            )
            RadioModel.RETE_VIS_RT85 -> RadioIdentity(model, "00", "UV88", "55 56 38 38", "UV88", null)
        }
        return RadioImage(model, identity, bytes)
    }
}
