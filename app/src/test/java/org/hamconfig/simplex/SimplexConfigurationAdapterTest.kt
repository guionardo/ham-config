package org.hamconfig.simplex

import org.hamconfig.config.ChannelMode
import org.hamconfig.config.ChirpCsv
import org.hamconfig.config.ConfigValidationIssue
import org.hamconfig.config.Duplex
import org.hamconfig.config.PowerLevel
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioConfigurationValidator
import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SimplexConfigurationAdapterTest {
    private val uv5rCapabilities = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R)
    private val rt85Capabilities = RadioCapabilitiesCatalog.forModel(RadioModel.RETE_VIS_RT85)

    @Test
    fun existingAdapterMatchesValidatorForFrequencyModeAndResolution() {
        val uv5r = ExistingRadioConfigurationAdapter(uv5rCapabilities)
        val cases = listOf(
            ChannelIntent(true, 146_520_000L, 146_520_000L, EmissionClass.ANALOG_FM, ApplicationPurpose.SIMPLEX_CONVERSATION, ChannelMode.FM),
            ChannelIntent(true, 146_520_000L, 146_520_000L, EmissionClass.ANALOG_FM, ApplicationPurpose.SIMPLEX_CONVERSATION, ChannelMode.NFM),
            ChannelIntent(true, 146_520_005L, 146_520_005L, EmissionClass.ANALOG_FM, ApplicationPurpose.SIMPLEX_CONVERSATION, ChannelMode.FM),
            ChannelIntent(true, 300_000_000L, 300_000_000L, EmissionClass.ANALOG_FM, ApplicationPurpose.SIMPLEX_CONVERSATION, ChannelMode.FM),
            ChannelIntent(true, 146_520_000L, 146_520_000L, EmissionClass.ANALOG_FM, ApplicationPurpose.SIMPLEX_CONVERSATION, ChannelMode.WFM),
            ChannelIntent(false, 146_520_000L, 146_530_000L, EmissionClass.ANALOG_FM, ApplicationPurpose.SIMPLEX_CONVERSATION, ChannelMode.FM),
        )
        cases.forEach { intent ->
            val result = uv5r.check(intent)
            val expectedIssues = if (!intent.simplex || intent.txHz != intent.rxHz) {
                listOf(ConfigValidationIssue("test", "invalid simplex intent"))
            } else {
                val mode = intent.radioMode!!
                val defaultStep = uv5rCapabilities.tuningStepsKhz.firstOrNull {
                    kotlin.math.abs(it - 5.0) < 0.001
                } ?: uv5rCapabilities.tuningStepsKhz.first()
                RadioConfigurationValidator.validateChannels(
                    uv5rCapabilities,
                    listOf(
                        RadioChannel(
                            location = uv5rCapabilities.locationRange.first,
                            name = "",
                            rxFrequencyHz = intent.rxHz,
                            duplex = Duplex.SIMPLEX,
                            mode = mode,
                            tuningStepKhz = defaultStep,
                            power = uv5rCapabilities.powerOptions.first().level,
                        ),
                    ),
                )
            }
            assertEquals(
                "adapter/validator mismatch for $intent",
                expectedIssues.isEmpty(),
                result.status == ConfigurationStatus.SUPPORTED,
            )
        }
        assertEquals(
            ConfigurationStatus.UNKNOWN,
            uv5r.check(
                ChannelIntent(
                    true, 146_520_000L, 146_520_000L,
                    EmissionClass.ANALOG_FM, ApplicationPurpose.SIMPLEX_CONVERSATION, null,
                ),
            ).status,
        )
        assertEquals(
            ConfigurationStatus.SUPPORTED,
            ExistingRadioConfigurationAdapter(rt85Capabilities).check(
                ChannelIntent(
                    true, 146_520_000L, 146_520_000L,
                    EmissionClass.ANALOG_FM, ApplicationPurpose.SIMPLEX_CONVERSATION, ChannelMode.WFM,
                ),
            ).status,
        )
    }

    @Test
    fun existingAdapterSearchGridUsesExplicitSupportedTuningStepsOnly() {
        val uv5r = ExistingRadioConfigurationAdapter(uv5rCapabilities)
        assertTrue(uv5r.validateSearchGrid(SearchGrid(0, 5_000)).supported)
        assertTrue(uv5r.validateSearchGrid(SearchGrid(145_000_000, 12_500)).supported)
        assertFalse(uv5r.validateSearchGrid(SearchGrid(0, 7_000)).supported)
        val unsupported = uv5r.validateSearchGrid(SearchGrid(0, 7_000))
        assertEquals(listOf(ReasonCode.SEARCH_GRID_STEP_UNSUPPORTED), unsupported.reasons)
        assertFalse(uv5r.validateSearchGrid(SearchGrid(5, 5_000)).supported)
        assertFalse(uv5r.validateSearchGrid(SearchGrid(0, 0)).supported)
        assertFalse(uv5r.validateSearchGrid(SearchGrid(-10, 5_000)).supported)

        val rt85 = ExistingRadioConfigurationAdapter(rt85Capabilities)
        assertTrue(rt85.validateSearchGrid(SearchGrid(0, 10_000)).supported)
        assertFalse(rt85.validateSearchGrid(SearchGrid(0, 7_500)).supported)
    }

    @Test
    fun adapterIntegrationUsesExistingValidationAndPreservesManualChannelValues() {
        val baseManifest = SimplexFixtures.snapshot().manifest
        val source = PolicySource("TEST.SRC.ONE", "Synthetic real-Hz configuration fixture", "v1", "test")
        val interval = FrequencyInterval(146_500_000, true, 146_600_000, false)
        val coverage = CoverageDeclaration(
            id = "COV.REAL",
            jurisdictionId = "TEST.X",
            subareaId = null,
            frequencyIntervalsHz = listOf(interval),
            modes = setOf(EmissionClass.ANALOG_FM),
            applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION),
            qualificationSelector = QualificationSelector(QualificationSelectorKind.ANY, emptyList()),
            territorialCondition = TerritorialCondition.DOMESTIC,
            dimensions = setOf(
                RuleDimension.ATTRIBUTION,
                RuleDimension.PRIVILEGE,
                RuleDimension.EMISSION,
                RuleDimension.APPLICATION,
                RuleDimension.CONDITIONS,
            ),
            completeness = CoverageCompleteness.EXHAUSTIVE,
            absenceSemantics = AbsenceSemantics.UNKNOWN,
            sourceRefs = listOf("TEST.SRC.ONE"),
        )
        val rules = listOf(
            RuleDimension.ATTRIBUTION to RuleEffect.ALLOW,
            RuleDimension.PRIVILEGE to RuleEffect.ALLOW,
            RuleDimension.EMISSION to RuleEffect.ALLOW,
            RuleDimension.APPLICATION to RuleEffect.ALLOW,
            RuleDimension.CONDITIONS to RuleEffect.REQUIRE,
        ).map { (dimension, effect) ->
            SimplexFixtures.rule(
                id = "REAL.${dimension.name}",
                dimension = dimension,
                effect = effect,
                intervals = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION),
                sourceRefs = listOf("TEST.SRC.ONE"),
            )
        }
        val policy = PolicySnapshot(
            manifest = baseManifest.copy(
                jurisdictionIds = listOf("TEST.X"),
                sourceRefs = listOf("TEST.SRC.ONE"),
            ),
            activation = PolicyActivation.TEST_ONLY,
            sources = listOf(source),
            coverage = listOf(coverage),
            rules = rules,
        )
        val adapter = ExistingRadioConfigurationAdapter(uv5rCapabilities)
        val fmResult = SimplexEngine.evaluate(
            SimplexFixtures.request(
                frequencyHz = 146_520_000L,
                adapter = adapter,
                radioMode = ChannelMode.FM,
            ),
            policy,
        )
        assertEquals(NormativeSummary.ALLOWED, fmResult.normativeSummary)
        assertEquals(ConfigurationStatus.SUPPORTED, fmResult.configuration.status)
        assertEquals(SuggestionEligibility.ELIGIBLE, fmResult.eligibility)

        val nfmResult = SimplexEngine.evaluate(
            SimplexFixtures.request(
                frequencyHz = 146_520_000L,
                adapter = adapter,
                radioMode = ChannelMode.NFM,
            ),
            policy,
        )
        assertEquals(SuggestionEligibility.ELIGIBLE, nfmResult.eligibility)

        val badResolution = SimplexEngine.evaluate(
            SimplexFixtures.request(
                frequencyHz = 146_520_005L,
                adapter = adapter,
                radioMode = ChannelMode.FM,
            ),
            policy,
        )
        assertEquals(ConfigurationStatus.UNSUPPORTED, badResolution.configuration.status)
        assertTrue(ReasonCode.CONFIG_INVALID_RESOLUTION in badResolution.reasons)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, badResolution.eligibility)

        val unsupportedMode = SimplexEngine.evaluate(
            SimplexFixtures.request(
                frequencyHz = 146_520_000L,
                adapter = adapter,
                radioMode = ChannelMode.WFM,
            ),
            policy,
        )
        assertEquals(ConfigurationStatus.UNSUPPORTED, unsupportedMode.configuration.status)
        assertTrue(ReasonCode.CONFIG_UNSUPPORTED_MODE in unsupportedMode.reasons)

        val unknownMode = SimplexEngine.evaluate(
            SimplexFixtures.request(
                frequencyHz = 146_520_000L,
                adapter = adapter,
                radioMode = null,
            ),
            policy,
        )
        assertEquals(ConfigurationStatus.UNKNOWN, unknownMode.configuration.status)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, unknownMode.eligibility)

        val page = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = interval,
                grid = SearchGrid(146_500_000, 12_500),
                pageSize = 100,
                maxEvaluations = 100,
                adapter = adapter,
                radioMode = ChannelMode.FM,
            ),
            policy,
        )
        assertEquals(SearchStatus.COMPLETE, page.status)
        assertEquals(
            buildList {
                var hz = 146_500_000L
                while (hz < 146_600_000L) {
                    add(hz)
                    hz += 12_500L
                }
            },
            page.candidates.map { it.frequencyHz },
        )
        assertTrue(page.candidates.all { it.evaluation.configuration.status == ConfigurationStatus.SUPPORTED })
        assertTrue(page.candidates.all { it.frequencyHz % 12_500L == 0L })

        val manualChannel = RadioChannel(
            location = 3,
            name = "MANUAL",
            rxFrequencyHz = 146_520_000L,
            duplex = Duplex.SIMPLEX,
            mode = ChannelMode.FM,
            tuningStepKhz = 12.5,
            power = PowerLevel.LOW,
            comment = "manual",
        )
        val configuration = RadioConfiguration(
            model = RadioModel.BAOFENG_UV5R,
            capabilities = uv5rCapabilities,
            channels = listOf(manualChannel),
            settings = emptyList(),
        )
        val csvBefore = ChirpCsv.export(configuration)
        SimplexEngine.evaluate(
            SimplexFixtures.request(
                frequencyHz = 146_520_000L,
                adapter = adapter,
                radioMode = ChannelMode.FM,
            ),
            policy,
        )
        val csvAfter = ChirpCsv.export(configuration)
        assertEquals(csvBefore, csvAfter)
        assertTrue(csvAfter.contains(",1.0W,"))
        assertTrue(csvAfter.contains(",12.50,"))
        assertFalse(csvAfter.contains("TEST.X"))
    }
}
