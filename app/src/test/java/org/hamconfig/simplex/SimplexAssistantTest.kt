package org.hamconfig.simplex

import java.time.LocalDate
import java.util.Locale
import org.hamconfig.config.ChannelEditorForm
import org.hamconfig.config.ChannelMode
import org.hamconfig.config.Duplex
import org.hamconfig.config.PowerLevel
import org.hamconfig.config.RadioCapabilities
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioSettingField
import org.hamconfig.config.ToneMode
import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimplexAssistantTest {
    private val locale = Locale.US
    private val date = SimplexFixtures.testDate
    private val snapshot = SimplexFixtures.snapshot()
    private val operator = SimplexFixtures.defaultOperator()

    private fun capabilities(): RadioCapabilities {
        val base = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R)
        return base.copy(
            frequencyBandsHz = listOf(10L..2_000_000_000L),
            tuningStepsKhz = listOf(0.01, 5.0),
        )
    }

    private fun configuration(capabilities: RadioCapabilities = capabilities()): RadioConfiguration =
        RadioConfiguration(
            model = capabilities.model,
            capabilities = capabilities,
            channels = listOf(
                RadioChannel(
                    location = 0,
                    name = "TEST1",
                    rxFrequencyHz = 1400L,
                    duplex = Duplex.SIMPLEX,
                    toneMode = ToneMode.NONE,
                    mode = ChannelMode.FM,
                    tuningStepKhz = 0.01,
                    power = PowerLevel.HIGH,
                    comment = "Synthetic test fixture",
                ),
                RadioChannel(
                    location = 5,
                    name = "RPT",
                    rxFrequencyHz = 1300L,
                    duplex = Duplex.PLUS,
                    offsetHz = 100L,
                    toneMode = ToneMode.NONE,
                    mode = ChannelMode.FM,
                    tuningStepKhz = 0.01,
                    power = PowerLevel.LOW,
                ),
            ),
            settings = listOf(RadioSettingField("squelch", "Squelch", 3, 0, 9)),
        )

    private fun config(
        policy: SimplexPolicySupply = SimplexPolicySupply.Available(snapshot, EvaluationPurpose.TEST, true),
        operator: OperatorContextSnapshot? = this.operator,
        evaluationDate: LocalDate = date,
    ): SimplexAssistantConfig = SimplexAssistantConfig(
        policy = policy,
        operator = operator,
        evaluationDate = evaluationDate,
        adapterFactory = { ExistingRadioConfigurationAdapter(it) },
        testFixture = true,
    )

    private fun target(
        configuration: RadioConfiguration = configuration(),
        originalLocation: Int? = 0,
        baseForm: ChannelEditorForm? = null,
        capturedInitialChannel: RadioChannel? = null,
    ): SimplexAssistantTarget {
        val channel = originalLocation?.let { configuration.channelByLocation[it] }
        val form = baseForm ?: channel?.let {
            ChannelEditorForm.fromChannel(it, configuration.capabilities, locale)
        } ?: ChannelEditorForm.fromChannel(
            configuration.channels.first(),
            configuration.capabilities,
            locale,
        )
        return SimplexAssistantTarget(
            configuration = configuration,
            originalLocation = originalLocation,
            baseForm = form,
            capturedInitialChannel = capturedInitialChannel ?: channel,
            sourceRevision = 3L,
            sourceSha256 = "abc123",
            sourceFileName = "synthetic.img",
        )
    }

    private fun query(
        manual: String = "0.0011",
        start: String = "0.0011",
        end: String = "0.0016",
        step: Double? = null,
        allowConversion: Boolean = false,
    ) = SimplexAssistantQuery(
        manualFrequencyText = manual,
        rangeStartText = start,
        rangeEndText = end,
        tuningStepKhz = step,
        allowSimplexConversion = allowConversion,
    )

    @Test
    fun productionSupplyFailsClosedForManualSearchAndSelection() {
        val production = SimplexProductionAssistant.config(operator, date)
        assertTrue(production.policy is SimplexPolicySupply.Unavailable)
        assertFalse(production.testFixture)

        val currentTarget = target()
        val manual = SimplexAssistantLogic.evaluateManual(production, currentTarget, query(), locale)
        assertTrue(manual is SimplexManualResult.Unavailable)
        val reasons = (manual as SimplexManualResult.Unavailable).reasons
        assertTrue(ReasonCode.SEARCH_POLICY_UNAVAILABLE in reasons)
        assertTrue(ReasonCode.POLICY_NOT_QUALIFIED in reasons)

        val search = SimplexAssistantLogic.search(production, currentTarget, query(), locale)
        assertTrue(search is SimplexSearchResult.Unavailable)
        assertTrue((search as SimplexSearchResult.Unavailable).reasons.contains(ReasonCode.POLICY_NOT_QUALIFIED))

        val token = SimplexAssistantLogic.tokenFor(production, currentTarget, query(), 1100L)
        val selection = SimplexAssistantLogic.validateSelection(production, currentTarget, query(), token, locale)
        assertTrue(selection is SimplexSelectionResult.Blocked)
        assertEquals(
            SimplexApplyBlock.POLICY_UNAVAILABLE,
            (selection as SimplexSelectionResult.Blocked).block,
        )
        assertTrue(selection.reasons.contains(ReasonCode.SEARCH_POLICY_UNAVAILABLE))

        val limitations = SimplexAssistantLogic.persistentLimitations()
        assertTrue(ReasonCode.POWER_NOT_EVALUATED in limitations)
        assertTrue(ReasonCode.OCCUPIED_SPECTRUM_NOT_EVALUATED in limitations)
        assertTrue(ReasonCode.OCCUPANCY_UNKNOWN in limitations)
        assertTrue(ReasonCode.LIMITATION_NOT_TX_AUTHORIZATION in limitations)
        assertTrue(ReasonCode.LIMITATION_NOT_LICENSE_VERIFIED in limitations)
        assertTrue(ReasonCode.LIMITATION_NOT_FULL_CONFORMITY in limitations)
    }

    @Test
    fun exactHzLocaleInputIsParsedWithoutRoundingAndInvalidTextIsPreserved() {
        val config = config()
        val currentTarget = target()

        val usExact = SimplexAssistantLogic.evaluateManual(
            config,
            currentTarget,
            query(manual = "146.52001"),
            Locale.US,
        )
        assertTrue(usExact is SimplexManualResult.Evaluated)
        assertEquals(146_520_010L, (usExact as SimplexManualResult.Evaluated).frequencyHz)

        val ptBr = Locale.forLanguageTag("pt-BR")
        val ptExact = SimplexAssistantLogic.evaluateManual(
            config,
            currentTarget,
            query(manual = "146,52001"),
            ptBr,
        )
        assertTrue(ptExact is SimplexManualResult.Evaluated)
        assertEquals(146_520_010L, (ptExact as SimplexManualResult.Evaluated).frequencyHz)

        val mixed = Locale.forLanguageTag("pt-BR")
        val mixedResult = SimplexAssistantLogic.evaluateManual(
            config,
            currentTarget,
            query(manual = "146,520.01"),
            mixed,
        )
        assertEquals(SimplexManualResult.InvalidInput(parseFailed = true), mixedResult)

        val malformed = SimplexAssistantLogic.evaluateManual(
            config,
            currentTarget,
            query(manual = "not-a-frequency"),
            locale,
        )
        assertEquals(SimplexManualResult.InvalidInput(parseFailed = true), malformed)

        val zero = SimplexAssistantLogic.evaluateManual(config, currentTarget, query(manual = "0"), locale)
        assertEquals(SimplexManualResult.InvalidInput(parseFailed = false), zero)

        val empty = SimplexAssistantLogic.evaluateManual(config, currentTarget, query(manual = "   "), locale)
        assertEquals(SimplexManualResult.Empty, empty)
    }

    @Test
    fun fixtureManualEligibilityCarriesNotEvaluatedDisclosuresAndPreservesOtherFields() {
        val config = config()
        val currentTarget = target()
        val manual = SimplexAssistantLogic.evaluateManual(
            config,
            currentTarget,
            query(manual = "0.0011"),
            locale,
        )
        val evaluation = (manual as SimplexManualResult.Evaluated).evaluation
        assertEquals(1100L, manual.frequencyHz)
        assertEquals(SuggestionEligibility.ELIGIBLE, evaluation.eligibility)
        assertEquals(OccupancyState.UNKNOWN, evaluation.occupancy)
        assertTrue(evaluation.limitations.contains(ReasonCode.POWER_NOT_EVALUATED))
        assertTrue(evaluation.limitations.contains(ReasonCode.OCCUPIED_SPECTRUM_NOT_EVALUATED))
        assertTrue(evaluation.findings.any {
            it.dimension == RuleDimension.POWER && it.status == FindingStatus.NOT_EVALUATED
        })
        assertTrue(evaluation.findings.any {
            it.dimension == RuleDimension.OCCUPIED_SPECTRUM && it.status == FindingStatus.NOT_EVALUATED
        })

        val token = SimplexAssistantLogic.tokenFor(config, currentTarget, query(), 1100L)
        val selected = SimplexAssistantLogic.validateSelection(
            config,
            currentTarget,
            query(),
            token,
            locale,
        )
        assertTrue(selected is SimplexSelectionResult.Ready)
        val preview = (selected as SimplexSelectionResult.Ready).preview
        assertFalse(preview.newChannel)
        assertEquals(0, preview.channel.location)
        assertEquals(1100L, preview.channel.rxFrequencyHz)
        assertEquals(Duplex.SIMPLEX, preview.channel.duplex)
        assertEquals(ChannelMode.FM, preview.channel.mode)
        assertEquals(PowerLevel.HIGH, preview.channel.power)
        assertEquals("TEST1", preview.channel.name)
        assertEquals("Synthetic test fixture", preview.channel.comment)
        assertEquals("0.0011", preview.form.rxFrequencyText)
        assertFalse(preview.conversionRequired)
        assertFalse(preview.offsetChanged)
        assertFalse(preview.positionChanged)
        assertFalse(preview.modeChanged)
        assertTrue(preview.issues.isEmpty())

        // The assistant never evaluates or recommends power.
        val manualDifference = SimplexAssistantLogic.evaluateManual(
            config,
            currentTarget,
            query(manual = "0.0011"),
            locale,
        ) as SimplexManualResult.Evaluated
        assertTrue(manualDifference.evaluation.reasons.contains(
            ReasonCode.ELIGIBLE_UNDER_DECLARED_INFORMATION,
        ))
    }

    @Test
    fun nonSimplexTargetRequiresExplicitConversionBeforePreview() {
        val config = config()
        val currentTarget = target(originalLocation = 5)

        val withoutOptIn = query(manual = "0.0011", allowConversion = false)
        val token = SimplexAssistantLogic.tokenFor(config, currentTarget, withoutOptIn, 1100L)
        val blocked = SimplexAssistantLogic.validateSelection(
            config,
            currentTarget,
            withoutOptIn,
            token,
            locale,
        )
        assertTrue(blocked is SimplexSelectionResult.Blocked)
        assertEquals(
            SimplexApplyBlock.SIMPLEX_CONVERSION_REQUIRED,
            (blocked as SimplexSelectionResult.Blocked).block,
        )
        assertTrue(blocked.reasons.contains(ReasonCode.INPUT_UNSUPPORTED_OPERATION))

        val withOptIn = query(manual = "0.0011", allowConversion = true)
        val optedToken = SimplexAssistantLogic.tokenFor(config, currentTarget, withOptIn, 1100L)
        val ready = SimplexAssistantLogic.validateSelection(
            config,
            currentTarget,
            withOptIn,
            optedToken,
            locale,
        )
        assertTrue(ready is SimplexSelectionResult.Ready)
        val preview = (ready as SimplexSelectionResult.Ready).preview
        assertTrue(preview.conversionRequired)
        assertTrue(preview.offsetChanged)
        assertEquals(Duplex.SIMPLEX, preview.form.duplex)
        assertEquals("0.000", preview.form.offsetFrequencyText)
        assertEquals(5, preview.channel.location)
        assertEquals("RPT", preview.channel.name)
        assertEquals(PowerLevel.LOW, preview.channel.power)
        assertEquals(ChannelMode.FM, preview.channel.mode)
        assertEquals(1100L, preview.channel.rxFrequencyHz)
        assertEquals(0L, preview.channel.offsetHz)
    }

    @Test
    fun searchPagesMergeInStableOrderAndPartialEmptyDiffersFromCompleteEmpty() {
        val config = config()
        val currentTarget = target()
        val firstPage = SimplexAssistantLogic.search(
            config = config,
            target = currentTarget,
            query = query(manual = "", step = 0.01),
            locale = locale,
            pageSize = 5,
            maxEvaluations = 40,
        ) as SimplexSearchResult.Page
        assertEquals(SearchStatus.CONTINUABLE, firstPage.page.status)
        assertEquals(
            listOf(1100L, 1110L, 1120L, 1130L, 1140L),
            firstPage.page.candidates.map { it.frequencyHz },
        )
        assertTrue(firstPage.page.candidates.all {
            it.evaluation.eligibility == SuggestionEligibility.ELIGIBLE
        })
        assertNotNull(firstPage.page.nextCursor)

        val secondPage = SimplexAssistantLogic.search(
            config = config,
            target = currentTarget,
            query = query(manual = "", step = 0.01),
            locale = locale,
            cursor = firstPage.page.nextCursor,
            pageSize = 5,
            maxEvaluations = 40,
        ) as SimplexSearchResult.Page
        assertEquals(
            listOf(1150L, 1160L, 1170L, 1180L, 1190L),
            secondPage.page.candidates.map { it.frequencyHz },
        )
        val merged = SimplexAssistantLogic.mergeCandidates(
            firstPage.page.candidates,
            secondPage.page,
        )
        assertEquals(10, merged.size)
        assertEquals(merged.map { it.frequencyHz }.sorted(), merged.map { it.frequencyHz })
        assertEquals(merged.map { it.frequencyHz }.distinct().size, merged.size)

        val partialEmptyQuery = query(manual = "", start = "0.0015", end = "0.00153", step = 0.01)
        val partial = SimplexAssistantLogic.search(
            config = config,
            target = currentTarget,
            query = partialEmptyQuery,
            locale = locale,
            pageSize = 7,
            maxEvaluations = 2,
        ) as SimplexSearchResult.Page
        assertEquals(SearchStatus.PARTIAL, partial.page.status)
        assertTrue(partial.page.candidates.isEmpty())
        assertTrue(ReasonCode.SEARCH_PARTIAL_BUDGET in partial.page.reasons)
        assertTrue(ReasonCode.SEARCH_BUDGET_EXHAUSTED in partial.page.reasons)
        assertTrue(SimplexAssistantLogic.canLoadMore(emptyList(), partial.page))

        val completeAfterPartial = SimplexAssistantLogic.search(
            config = config,
            target = currentTarget,
            query = partialEmptyQuery,
            locale = locale,
            cursor = partial.page.nextCursor,
            pageSize = 7,
            maxEvaluations = 2,
        ) as SimplexSearchResult.Page
        assertEquals(SearchStatus.COMPLETE, completeAfterPartial.page.status)
        assertTrue(completeAfterPartial.page.candidates.isEmpty())
        assertTrue(ReasonCode.SEARCH_COMPLETE in completeAfterPartial.page.reasons)
        assertTrue(ReasonCode.SEARCH_NO_ELIGIBLE_CANDIDATES in completeAfterPartial.page.reasons)
        assertFalse(SimplexAssistantLogic.canLoadMore(emptyList(), completeAfterPartial.page))

        val full = SimplexAssistantLogic.search(
            config = config,
            target = currentTarget,
            query = query(manual = "", step = 0.01),
            locale = locale,
            pageSize = 100,
            maxEvaluations = 200,
        ) as SimplexSearchResult.Page
        assertEquals(SearchStatus.COMPLETE, full.page.status)
        assertEquals(40, full.page.candidates.size)
        assertEquals(1100L, full.page.candidates.first().frequencyHz)
        assertEquals(1490L, full.page.candidates.last().frequencyHz)

        val limitAccumulated = List(SimplexAssistantLogic.MAX_ACCUMULATED_CANDIDATES) {
            firstPage.page.candidates.first()
        }
        assertFalse(SimplexAssistantLogic.canLoadMore(limitAccumulated, firstPage.page))
        assertTrue(SimplexAssistantLogic.isCandidateListLimitReached(limitAccumulated, firstPage.page))
    }

    @Test
    fun invalidSearchInputsAreSeparatedFromUnavailablePolicy() {
        val currentTarget = target()
        val unavailable = config(policy = SimplexPolicySupply.Unavailable(listOf(ReasonCode.POLICY_NOT_QUALIFIED)))
        val invalidParse = SimplexAssistantLogic.search(
            unavailable,
            currentTarget,
            query(manual = "", start = "bad", end = "0.0016"),
            locale,
        )
        assertTrue(invalidParse is SimplexSearchResult.InvalidInput)
        assertTrue((invalidParse as SimplexSearchResult.InvalidInput).parseFailed)

        val reversed = SimplexAssistantLogic.search(
            unavailable,
            currentTarget,
            query(manual = "", start = "0.0016", end = "0.0011"),
            locale,
        )
        assertEquals(
            SimplexSearchResult.InvalidInput(
                parseFailed = false,
                reasons = listOf(ReasonCode.SEARCH_RANGE_INVALID),
            ),
            reversed,
        )

        val tooLarge = SimplexAssistantLogic.search(
            unavailable,
            currentTarget,
            query(manual = "", start = "0.0011", end = "100.0000", step = 0.01),
            locale,
        )
        assertTrue(tooLarge is SimplexSearchResult.InvalidInput)

        val unavailableValid = SimplexAssistantLogic.search(
            unavailable,
            currentTarget,
            query(manual = "", start = "0.0011", end = "0.0016", step = 0.01),
            locale,
        )
        assertTrue(unavailableValid is SimplexSearchResult.Unavailable)
        assertEquals(
            listOf(ReasonCode.POLICY_NOT_QUALIFIED),
            (unavailableValid as SimplexSearchResult.Unavailable).reasons,
        )

        val invalidStep = SimplexAssistantLogic.search(
            unavailable,
            currentTarget,
            query(manual = "", start = "0.0011", end = "0.0016", step = 12.5),
            locale,
        )
        assertEquals(
            SimplexSearchResult.InvalidInput(
                parseFailed = false,
                reasons = listOf(ReasonCode.SEARCH_GRID_STEP_UNSUPPORTED),
            ),
            invalidStep,
        )
    }

    @Test
    fun selectionIsStaleAfterContextQueryOrTargetMutationAndBlocksUnsafeTargets() {
        val config = config()
        val currentTarget = target()
        val selectionQuery = query(manual = "0.0011")
        val token = SimplexAssistantLogic.tokenFor(config, currentTarget, selectionQuery, 1100L)

        val changedDate = SimplexAssistantLogic.validateSelection(
            config.copy(evaluationDate = date.plusDays(1)),
            currentTarget,
            selectionQuery,
            token,
            locale,
        )
        assertTrue(changedDate is SimplexSelectionResult.Stale)
        assertTrue(ReasonCode.SEARCH_CURSOR_CONTEXT_CHANGED in (changedDate as SimplexSelectionResult.Stale).reasons)

        val changedOperator = SimplexAssistantLogic.validateSelection(
            config.copy(operator = SimplexFixtures.defaultOperator(contextRevision = "ctx-2")),
            currentTarget,
            selectionQuery,
            token,
            locale,
        )
        assertTrue(changedOperator is SimplexSelectionResult.Stale)

        val changedQuery = SimplexAssistantLogic.validateSelection(
            config,
            currentTarget,
            selectionQuery.copy(application = ApplicationPurpose.CALLING),
            token,
            locale,
        )
        assertTrue(changedQuery is SimplexSelectionResult.Stale)

        val changedTargetConfig = currentTarget.copy(
            configuration = currentTarget.configuration.copy(
                channels = currentTarget.configuration.channels.drop(1),
            ),
        )
        val changedConfiguration = SimplexAssistantLogic.validateSelection(
            config,
            changedTargetConfig,
            selectionQuery,
            token,
            locale,
        )
        assertTrue(changedConfiguration is SimplexSelectionResult.Stale)

        // Editing the initial channel under the target is detected at preview time.
        val modifiedConfiguration = currentTarget.configuration.copy(
            channels = currentTarget.configuration.channels.map { channel ->
                if (channel.location == 0) channel.copy(name = "CHANGED") else channel
            },
        )
        val freshConfig = config()
        val freshQuery = query(manual = "0.0011")
        val freshTarget = target(configuration = modifiedConfiguration).copy(
            capturedInitialChannel = currentTarget.capturedInitialChannel,
        )
        val changedChannelToken = SimplexAssistantLogic.tokenFor(freshConfig, freshTarget, freshQuery, 1100L)
        val changedChannel = SimplexAssistantLogic.validateSelection(
            freshConfig,
            freshTarget,
            freshQuery,
            changedChannelToken,
            locale,
        )
        assertTrue(changedChannel is SimplexSelectionResult.Blocked)
        assertEquals(SimplexApplyBlock.TARGET_CHANGED, (changedChannel as SimplexSelectionResult.Blocked).block)

        // Removing the target is detected even when the fingerprint was captured afterwards.
        val removedTarget = target(
            configuration = currentTarget.configuration.copy(
                channels = currentTarget.configuration.channels.filterNot { it.location == 0 },
            ),
            originalLocation = 0,
            capturedInitialChannel = currentTarget.capturedInitialChannel,
        )
        val removedToken = SimplexAssistantLogic.tokenFor(freshConfig, removedTarget, freshQuery, 1100L)
        val removed = SimplexAssistantLogic.validateSelection(
            freshConfig,
            removedTarget,
            freshQuery,
            removedToken,
            locale,
        )
        assertTrue(removed is SimplexSelectionResult.Blocked)
        assertEquals(SimplexApplyBlock.TARGET_REMOVED, (removed as SimplexSelectionResult.Blocked).block)

        // New channel creation fails when memory is full, while inspection stays available.
        val caps = capabilities()
        val fullConfig = configuration(caps).copy(
            channels = caps.locationRange.map { location ->
                RadioChannel(location = location, name = "F$location", rxFrequencyHz = 1400L)
            },
        )
        val fullTarget = target(
            configuration = fullConfig,
            originalLocation = null,
            baseForm = ChannelEditorForm.fromChannel(fullConfig.channels.first(), caps, locale),
            capturedInitialChannel = null,
        )
        val fullToken = SimplexAssistantLogic.tokenFor(freshConfig, fullTarget, freshQuery, 1100L)
        val full = SimplexAssistantLogic.validateSelection(
            freshConfig,
            fullTarget,
            freshQuery,
            fullToken,
            locale,
        )
        assertTrue(full is SimplexSelectionResult.Blocked)
        assertEquals(SimplexApplyBlock.MEMORY_FULL, (full as SimplexSelectionResult.Blocked).block)

        // Position conflicts introduced in the editor target are blocked.
        val conflictForm = currentTarget.baseForm.copy(locationText = "5")
        val conflictTarget = target(baseForm = conflictForm)
        val conflictToken = SimplexAssistantLogic.tokenFor(freshConfig, conflictTarget, freshQuery, 1100L)
        val conflict = SimplexAssistantLogic.validateSelection(
            freshConfig,
            conflictTarget,
            freshQuery,
            conflictToken,
            locale,
        )
        assertTrue(conflict is SimplexSelectionResult.Blocked)
        assertEquals(SimplexApplyBlock.POSITION_CONFLICT, (conflict as SimplexSelectionResult.Blocked).block)
    }

    @Test
    fun nonEligibleManualResultCannotBeSelectedAndCallingRequiresExplicitPurpose() {
        val config = config()
        val currentTarget = target()
        val ineligible = query(manual = "0.0015")
        val evaluation = (SimplexAssistantLogic.evaluateManual(
            config,
            currentTarget,
            ineligible,
            locale,
        ) as SimplexManualResult.Evaluated).evaluation
        assertFalse(evaluation.eligibility == SuggestionEligibility.ELIGIBLE)
        val token = SimplexAssistantLogic.tokenFor(config, currentTarget, ineligible, 1500L)
        val selection = SimplexAssistantLogic.validateSelection(
            config,
            currentTarget,
            ineligible,
            token,
            locale,
        )
        assertTrue(selection is SimplexSelectionResult.NotEligible)

        val callingRule = SimplexFixtures.rule(
            id = "ADV.CALLING",
            dimension = RuleDimension.ADVICE,
            effect = RuleEffect.CALLING,
            binding = BindingForce.ADVISORY,
        )
        val callingConfig = config(
            policy = SimplexPolicySupply.Available(
                snapshot = SimplexFixtures.snapshotWith(rules = snapshot.rules + callingRule),
                purpose = EvaluationPurpose.TEST,
                testOnly = true,
            ),
        )
        val callingQuery = query(manual = "0.0011").copy(
            application = ApplicationPurpose.CALLING,
        )
        val callingEval = (SimplexAssistantLogic.evaluateManual(
            callingConfig,
            currentTarget,
            callingQuery,
            locale,
        ) as SimplexManualResult.Evaluated).evaluation
        assertEquals(AdviceKind.CALLING, callingEval.advice.kind)
        assertEquals(SuggestionEligibility.ELIGIBLE, callingEval.eligibility)
        val callingToken = SimplexAssistantLogic.tokenFor(callingConfig, currentTarget, callingQuery, 1100L)
        val callingSelection = SimplexAssistantLogic.validateSelection(
            callingConfig,
            currentTarget,
            callingQuery,
            callingToken,
            locale,
        )
        assertTrue(callingSelection is SimplexSelectionResult.Ready)

        val conversationQuery = query(manual = "0.0011")
        val conversationEval = (SimplexAssistantLogic.evaluateManual(
            callingConfig,
            currentTarget,
            conversationQuery,
            locale,
        ) as SimplexManualResult.Evaluated).evaluation
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, conversationEval.eligibility)
        assertEquals(AdviceKind.CALLING, conversationEval.advice.kind)
        assertTrue(ReasonCode.CALLING_REQUIRES_EXPLICIT_SELECTION in conversationEval.reasons)
    }

    @Test
    fun targetFingerprintIncludesFormSourceAndAdapterChanges() {
        val config = config()
        val currentTarget = target()
        val base = SimplexAssistantLogic.contextFingerprint(config, currentTarget)
        val formChanged = currentTarget.copy(baseForm = currentTarget.baseForm.copy(comment = "changed"))
        assertFalse(base == SimplexAssistantLogic.contextFingerprint(config, formChanged))
        val sourceChanged = currentTarget.copy(sourceRevision = 4L)
        assertFalse(base == SimplexAssistantLogic.contextFingerprint(config, sourceChanged))
        val shaChanged = currentTarget.copy(sourceSha256 = "different")
        assertFalse(base == SimplexAssistantLogic.contextFingerprint(config, shaChanged))
        val radioChanged = currentTarget.copy(
            configuration = currentTarget.configuration.copy(
                capabilities = currentTarget.configuration.capabilities.copy(
                    tuningStepsKhz = listOf(0.01),
                ),
            ),
        )
        assertFalse(base == SimplexAssistantLogic.contextFingerprint(config, radioChanged))
        assertFalse(base == SimplexAssistantLogic.contextFingerprint(config.copy(testFixture = false), currentTarget))
    }

    @Test
    fun searchEmptyPresentationDistinguishesFinalEmptyPageFromWholeEmptyAndPartial() {
        val config = config()
        val currentTarget = target()
        val pageQuery = query(manual = "", start = "0.0011", end = "0.00156", step = 0.01)
        var cursor: SimplexSearchCursor? = null
        var accumulated = emptyList<SimplexCandidate>()
        val pages = mutableListOf<CandidatePage>()
        while (true) {
            val result = SimplexAssistantLogic.search(
                config = config,
                target = currentTarget,
                query = pageQuery,
                locale = locale,
                cursor = cursor,
                pageSize = 5,
                maxEvaluations = 40,
            ) as SimplexSearchResult.Page
            pages += result.page
            accumulated = SimplexAssistantLogic.mergeCandidates(accumulated, result.page)
            if (result.page.status == SearchStatus.COMPLETE) break
            cursor = result.page.nextCursor
        }
        assertEquals(9, pages.size)
        assertEquals(40, accumulated.size)
        val finalPage = pages.last()
        assertEquals(SearchStatus.COMPLETE, finalPage.status)
        assertTrue(finalPage.candidates.isEmpty())
        assertTrue(ReasonCode.SEARCH_NO_ELIGIBLE_CANDIDATES in finalPage.reasons)
        assertEquals(
            SearchPageEmptyKind.FINAL_PAGE_EMPTY,
            SimplexAssistantLogic.searchPageEmptyKind(accumulated, finalPage),
        )
        val displayedFinalReasons = SimplexAssistantLogic.pageReasonsForDisplay(accumulated, finalPage)
        assertTrue(ReasonCode.SEARCH_COMPLETE in displayedFinalReasons)
        assertFalse(ReasonCode.SEARCH_NO_ELIGIBLE_CANDIDATES in displayedFinalReasons)

        val completeEmpty = SimplexAssistantLogic.search(
            config = config,
            target = currentTarget,
            query = query(manual = "", start = "0.0015", end = "0.00156", step = 0.01),
            locale = locale,
            pageSize = 10,
            maxEvaluations = 40,
        ) as SimplexSearchResult.Page
        assertEquals(SearchStatus.COMPLETE, completeEmpty.page.status)
        assertTrue(completeEmpty.page.candidates.isEmpty())
        assertEquals(
            SearchPageEmptyKind.WHOLE_SEARCH_EMPTY,
            SimplexAssistantLogic.searchPageEmptyKind(emptyList(), completeEmpty.page),
        )
        assertTrue(
            ReasonCode.SEARCH_NO_ELIGIBLE_CANDIDATES in
                SimplexAssistantLogic.pageReasonsForDisplay(emptyList(), completeEmpty.page),
        )

        val partial = SimplexAssistantLogic.search(
            config = config,
            target = currentTarget,
            query = query(manual = "", start = "0.0015", end = "0.00153", step = 0.01),
            locale = locale,
            pageSize = 7,
            maxEvaluations = 2,
        ) as SimplexSearchResult.Page
        assertEquals(SearchStatus.PARTIAL, partial.page.status)
        assertTrue(partial.page.candidates.isEmpty())
        assertEquals(
            SearchPageEmptyKind.PARTIAL_EMPTY,
            SimplexAssistantLogic.searchPageEmptyKind(emptyList(), partial.page),
        )
    }
}
