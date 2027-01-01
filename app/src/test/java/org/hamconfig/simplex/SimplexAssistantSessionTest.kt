package org.hamconfig.simplex

import java.time.LocalDate
import java.util.Locale
import org.hamconfig.config.ChannelEditorForm
import org.hamconfig.config.ChannelMode
import org.hamconfig.config.Duplex
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioSettingField
import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimplexAssistantSessionTest {
    private val locale = Locale.US
    private val snapshot = SimplexFixtures.snapshot()
    private val operator = SimplexFixtures.defaultOperator()
    private val date = SimplexFixtures.testDate

    private fun config(
        operator: OperatorContextSnapshot? = this.operator,
        date: LocalDate = this.date,
        policy: SimplexPolicySupply = SimplexPolicySupply.Available(snapshot, EvaluationPurpose.TEST, true),
    ): SimplexAssistantConfig = SimplexAssistantConfig(
        policy = policy,
        operator = operator,
        evaluationDate = date,
        adapterFactory = { ExistingRadioConfigurationAdapter(it) },
        testFixture = true,
    )

    private fun configuration(): RadioConfiguration {
        val base = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R)
        val capabilities = base.copy(
            frequencyBandsHz = listOf(10L..2_000_000_000L),
            tuningStepsKhz = listOf(0.01, 5.0),
        )
        return RadioConfiguration(
            model = capabilities.model,
            capabilities = capabilities,
            channels = listOf(
                RadioChannel(
                    location = 0,
                    name = "TEST1",
                    rxFrequencyHz = 1400L,
                    duplex = Duplex.SIMPLEX,
                    mode = ChannelMode.FM,
                    tuningStepKhz = 0.01,
                ),
            ),
            settings = listOf(RadioSettingField("squelch", "Squelch", 3, 0, 9)),
        )
    }

    private fun target(
        configuration: RadioConfiguration = configuration(),
        originalLocation: Int? = 0,
    ): SimplexAssistantTarget {
        val channel = originalLocation?.let { configuration.channelByLocation[it] }
        val form = channel?.let {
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
            capturedInitialChannel = channel,
            sourceRevision = 1L,
            sourceSha256 = "sha",
            sourceFileName = "image.img",
        )
    }

    @Test
    fun queryEditsClearResultsButPreserveExactRawInput() {
        val currentConfig = config()
        val currentTarget = target()
        val base = SimplexAssistantSessionController.start(currentConfig, currentTarget)
        val withQuery = SimplexAssistantSessionController.updateQuery(
            base,
            SimplexAssistantQuery(manualFrequencyText = "146,52001"),
        )
        val evaluated = SimplexAssistantSessionController.evaluateManual(
            withQuery,
            currentConfig,
            currentTarget,
            Locale.forLanguageTag("pt-BR"),
        )
        assertTrue(evaluated.manualResult is SimplexManualResult.Evaluated)
        val changed = SimplexAssistantSessionController.updateQuery(
            evaluated,
            evaluated.query.copy(manualFrequencyText = "146,52x"),
        )
        assertEquals("146,52x", changed.query.manualFrequencyText)
        assertEquals(SimplexManualResult.Empty, changed.manualResult)
        assertNull(changed.selection)
        assertFalse(changed.hasResult)
    }

    @Test
    fun contextChangeInvalidatesResultsSelectionAndCursorButKeepsQuery() {
        val currentConfig = config()
        val currentTarget = target()
        val query = SimplexAssistantQuery(
            mode = SimplexQueryMode.SEARCH,
            rangeStartText = "0.0011",
            rangeEndText = "0.0016",
            tuningStepKhz = 0.01,
        )
        var state = SimplexAssistantSessionController.start(currentConfig, currentTarget, query)
        state = SimplexAssistantSessionController.search(state, currentConfig, currentTarget, locale)
        val page = state.page
        assertNotNull(page)
        assertTrue(state.candidates.isNotEmpty())
        state = SimplexAssistantSessionController.selectCandidate(
            state,
            currentConfig,
            currentTarget,
            locale,
            state.candidates.first().frequencyHz,
        )
        assertTrue(state.selection is SimplexSelectionResult.Ready)

        val changed = SimplexAssistantSessionController.sync(
            state,
            config(operator = SimplexFixtures.defaultOperator(contextRevision = "ctx-2")),
            currentTarget,
        )
        assertEquals(query, changed.query)
        assertTrue(changed.staleNotice)
        assertNull(changed.page)
        assertTrue(changed.candidates.isEmpty())
        assertNull(changed.selection)
        assertNull(changed.selectionToken)
        assertNull(changed.selectedFrequencyHz)

        val changedTarget = currentTarget.copy(
            configuration = currentTarget.configuration.copy(
                channels = currentTarget.configuration.channels + RadioChannel(
                    location = 2,
                    name = "ADDED",
                    rxFrequencyHz = 1400L,
                ),
            ),
        )
        val invalidatedByTarget = SimplexAssistantSessionController.sync(
            state,
            currentConfig,
            changedTarget,
        )
        assertTrue(invalidatedByTarget.staleNotice)
        assertTrue(invalidatedByTarget.candidates.isEmpty())
    }

    @Test
    fun searchLoadMoreMergesPagesAndLoadMoreAfterContextChangeDoesNotReuseCursor() {
        val currentConfig = config()
        val currentTarget = target()
        val query = SimplexAssistantQuery(
            mode = SimplexQueryMode.SEARCH,
            rangeStartText = "0.0011",
            rangeEndText = "0.0016",
            tuningStepKhz = 0.01,
        )
        var state = SimplexAssistantSessionController.search(
            SimplexAssistantSessionController.start(currentConfig, currentTarget, query),
            currentConfig,
            currentTarget,
            locale,
        )
        val firstCount = state.candidates.size
        assertEquals(5, firstCount)
        assertEquals(1100L, state.candidates.first().frequencyHz)
        assertTrue(state.searchResult is SimplexSearchResult.Page)
        assertTrue(SimplexAssistantLogic.canLoadMore(state.candidates, state.page))

        state = SimplexAssistantSessionController.search(
            state,
            currentConfig,
            currentTarget,
            locale,
            loadMore = true,
        )
        assertEquals(firstCount + 5, state.candidates.size)
        assertEquals(1150L, state.candidates[5].frequencyHz)
        assertFalse(SimplexAssistantLogic.canLoadMore(state.candidates, state.page) && state.candidates.size == 0)

        val staleState = SimplexAssistantSessionController.sync(
            state,
            config(date = date.plusDays(1)),
            currentTarget,
        )
        assertTrue(staleState.staleNotice)
        val afterStaleLoadMore = SimplexAssistantSessionController.search(
            staleState,
            config(date = date.plusDays(1)),
            currentTarget,
            locale,
            loadMore = true,
        )
        assertTrue(afterStaleLoadMore.candidates.isEmpty())
        assertNull(afterStaleLoadMore.page)
        assertNull(afterStaleLoadMore.selection)
    }

    @Test
    fun selectionRevalidationUsesStoredTokenAndClearsOnQueryChange() {
        val currentConfig = config()
        val currentTarget = target()
        val query = SimplexAssistantQuery(manualFrequencyText = "0.0011")
        var state = SimplexAssistantSessionController.start(currentConfig, currentTarget, query)
        state = SimplexAssistantSessionController.evaluateManual(state, currentConfig, currentTarget, locale)
        state = SimplexAssistantSessionController.selectCandidate(
            state,
            currentConfig,
            currentTarget,
            locale,
            1100L,
        )
        val ready = state.selection
        assertTrue(ready is SimplexSelectionResult.Ready)
        assertNotNull(state.selectionToken)

        val (stillReadyState, stillReady) = SimplexAssistantSessionController.revalidateSelection(
            state,
            currentConfig,
            currentTarget,
            locale,
        )
        assertTrue(stillReady is SimplexSelectionResult.Ready)
        assertEquals(ready, stillReadyState.selection)

        val changedConfig = config(operator = SimplexFixtures.defaultOperator(contextRevision = "ctx-2"))
        val (staleState, stale) = SimplexAssistantSessionController.revalidateSelection(
            state,
            changedConfig,
            currentTarget,
            locale,
        )
        assertTrue(stale is SimplexSelectionResult.Stale)
        assertTrue(staleState.selection is SimplexSelectionResult.Stale)

        val cleared = SimplexAssistantSessionController.clearSelection(staleState)
        assertNull(cleared.selection)
        assertNull(cleared.selectionToken)
        assertNull(cleared.selectedFrequencyHz)

        val selectedAfterStale = SimplexAssistantSessionController.selectCandidate(
            staleState,
            changedConfig,
            currentTarget,
            locale,
            1100L,
        )
        assertTrue(selectedAfterStale.selection is SimplexSelectionResult.Stale)
        assertNull(selectedAfterStale.selectionToken)
    }

    @Test
    fun unavailableSessionKeepsQueryAndShowsUnavailableWithoutCandidates() {
        val unavailableConfig = config(
            policy = SimplexPolicySupply.Unavailable(listOf(ReasonCode.POLICY_NOT_QUALIFIED)),
        )
        val currentTarget = target()
        val query = SimplexAssistantQuery(
            mode = SimplexQueryMode.SEARCH,
            rangeStartText = "0.0011",
            rangeEndText = "0.0016",
            tuningStepKhz = 0.01,
        )
        var state = SimplexAssistantSessionController.start(unavailableConfig, currentTarget, query)
        state = SimplexAssistantSessionController.search(state, unavailableConfig, currentTarget, locale)
        assertEquals(query, state.query)
        assertTrue(state.searchResult is SimplexSearchResult.Unavailable)
        assertTrue(state.candidates.isEmpty())
        assertNull(state.selection)
        assertFalse(state.staleNotice)

        state = SimplexAssistantSessionController.evaluateManual(
            SimplexAssistantSessionController.updateQuery(
                state,
                state.query.copy(manualFrequencyText = "0.0011"),
            ),
            unavailableConfig,
            currentTarget,
            locale,
        )
        assertTrue(state.manualResult is SimplexManualResult.Unavailable)
        assertEquals("0.0011", state.query.manualFrequencyText)
    }

    @Test
    fun profileSetupRoundTripPreservesQueryAndManualInspectionOnMemoryFull() {
        val currentTarget = target()
        val query = SimplexAssistantQuery(manualFrequencyText = "0.0011")
        var state = SimplexAssistantSessionController.start(
            config(operator = null),
            currentTarget,
            query,
        )
        state = SimplexAssistantSessionController.evaluateManual(
            state,
            config(operator = null),
            currentTarget,
            locale,
        )
        assertTrue(state.manualResult is SimplexManualResult.Evaluated)
        val needsInfo = (state.manualResult as SimplexManualResult.Evaluated).evaluation
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, needsInfo.eligibility)

        // The local profile is saved explicitly and returns to the same query.
        val savedProfileConfig = config()
        val returned = SimplexAssistantSessionController.sync(
            state,
            savedProfileConfig,
            currentTarget,
        )
        assertEquals(query, returned.query)
        assertTrue(returned.staleNotice)
        assertTrue(returned.manualResult is SimplexManualResult.Empty)
        val reevaluated = SimplexAssistantSessionController.evaluateManual(
            returned,
            savedProfileConfig,
            currentTarget,
            locale,
        )
        assertEquals(
            SuggestionEligibility.ELIGIBLE,
            (reevaluated.manualResult as SimplexManualResult.Evaluated).evaluation.eligibility,
        )
    }

    @Test
    fun loadMoreBoundsRequestToRemainingCapacityAndReportsLimitWithoutExhaustion() {
        val currentConfig = config()
        val currentTarget = target()
        val query = SimplexAssistantQuery(
            mode = SimplexQueryMode.SEARCH,
            rangeStartText = "0.0011",
            rangeEndText = "0.0016",
            tuningStepKhz = 0.01,
        )
        val first = SimplexAssistantSessionController.search(
            SimplexAssistantSessionController.start(currentConfig, currentTarget, query),
            currentConfig,
            currentTarget,
            locale,
        )
        val template = first.candidates.first()
        val synthesized = List(SimplexAssistantLogic.MAX_ACCUMULATED_CANDIDATES - 1) { index ->
            template.copy(frequencyHz = 100_000L + index * 10L)
        }
        var state = first.copy(candidates = synthesized)
        assertEquals(49, state.candidates.size)
        assertEquals(1, SimplexAssistantLogic.remainingCandidateCapacity(state.candidates))
        assertTrue(SimplexAssistantLogic.canLoadMore(state.candidates, state.page))

        state = SimplexAssistantSessionController.search(
            state,
            currentConfig,
            currentTarget,
            locale,
            loadMore = true,
        )
        assertEquals(50, state.candidates.size)
        assertEquals(50, state.candidates.map { it.frequencyHz }.distinct().size)
        assertEquals(
            state.candidates.map { it.frequencyHz }.sorted(),
            state.candidates.map { it.frequencyHz },
        )
        val page = state.page
        assertNotNull(page)
        assertEquals(
            listOf(1150L, 1160L, 1170L, 1180L, 1190L),
            page!!.candidates.map { it.frequencyHz },
        )
        assertEquals(SearchStatus.CONTINUABLE, page.status)
        assertNotNull(page.nextCursor)
        assertTrue(state.candidateLimitReached)
        assertFalse(SimplexAssistantLogic.canLoadMore(state.candidates, page))
        assertTrue(SimplexAssistantLogic.isCandidateListLimitReached(state.candidates, page))

        val withoutAdditionalRequest = SimplexAssistantSessionController.search(
            state,
            currentConfig,
            currentTarget,
            locale,
            loadMore = true,
        )
        assertEquals(state, withoutAdditionalRequest)
    }

}
