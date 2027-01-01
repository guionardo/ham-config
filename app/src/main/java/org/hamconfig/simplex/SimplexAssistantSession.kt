package org.hamconfig.simplex

/**
 * Pure presentation/session state for the contextual simplex assistant.
 *
 * The state stores only the consultation query, engine results and opaque
 * invalidation fingerprints. It never copies the channel configuration or
 * performs persistence; callers pass the current configuration/target to
 * [SimplexAssistantSessionController] for every transition so stale results
 * cannot be applied after context, profile, radio, source or policy changes.
 */
data class SimplexAssistantSessionState(
    val query: SimplexAssistantQuery = SimplexAssistantQuery(),
    val manualResult: SimplexManualResult = SimplexManualResult.Empty,
    val searchResult: SimplexSearchResult? = null,
    val page: CandidatePage? = null,
    val candidates: List<SimplexCandidate> = emptyList(),
    val selection: SimplexSelectionResult? = null,
    val selectedFrequencyHz: Long? = null,
    val selectionToken: SimplexSelectionToken? = null,
    val contextFingerprint: String = "",
    val queryFingerprint: String = "",
    val staleNotice: Boolean = false,
    val candidateLimitReached: Boolean = false,
) {
    val hasResult: Boolean
        get() = manualResult != SimplexManualResult.Empty ||
            searchResult != null ||
            candidates.isNotEmpty() ||
            selection != null
}

object SimplexAssistantSessionController {
    fun start(
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        query: SimplexAssistantQuery = SimplexAssistantQuery(),
    ): SimplexAssistantSessionState = SimplexAssistantSessionState(
        query = query,
        contextFingerprint = SimplexAssistantLogic.contextFingerprint(config, target),
        queryFingerprint = SimplexAssistantLogic.queryFingerprint(query),
    )

    fun isFresh(
        state: SimplexAssistantSessionState,
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        query: SimplexAssistantQuery = state.query,
    ): Boolean = state.query == query &&
        state.contextFingerprint == SimplexAssistantLogic.contextFingerprint(config, target) &&
        state.queryFingerprint == SimplexAssistantLogic.queryFingerprint(query)

    fun updateQuery(
        state: SimplexAssistantSessionState,
        query: SimplexAssistantQuery,
    ): SimplexAssistantSessionState {
        if (state.query == query) return state
        return clearResults(state.copy(query = query)).copy(
            queryFingerprint = SimplexAssistantLogic.queryFingerprint(query),
            staleNotice = false,
        )
    }

    /**
     * Applies context and query changes. Any relevant change invalidates the
     * previous cursor, result, candidate list and selection immediately and
     * leaves the query text intact for an explicit re-evaluation.
     */
    fun sync(
        state: SimplexAssistantSessionState,
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        query: SimplexAssistantQuery = state.query,
    ): SimplexAssistantSessionState {
        var next = if (state.query == query) state else updateQuery(state, query)
        val context = SimplexAssistantLogic.contextFingerprint(config, target)
        if (next.contextFingerprint != context) {
            val hadResult = next.hasResult
            next = clearResults(next).copy(
                contextFingerprint = context,
                staleNotice = next.staleNotice || hadResult,
            )
        }
        return next
    }

    fun evaluateManual(
        state: SimplexAssistantSessionState,
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        locale: java.util.Locale,
    ): SimplexAssistantSessionState {
        val current = sync(state, config, target)
        val context = SimplexAssistantLogic.contextFingerprint(config, target)
        val queryFp = SimplexAssistantLogic.queryFingerprint(current.query)
        val result = SimplexAssistantLogic.evaluateManual(config, target, current.query, locale)
        return clearResults(current).copy(
            manualResult = result,
            contextFingerprint = context,
            queryFingerprint = queryFp,
            staleNotice = false,
        )
    }

    fun search(
        state: SimplexAssistantSessionState,
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        locale: java.util.Locale,
        loadMore: Boolean = false,
    ): SimplexAssistantSessionState {
        val context = SimplexAssistantLogic.contextFingerprint(config, target)
        val queryFp = SimplexAssistantLogic.queryFingerprint(state.query)
        val wasFresh = state.contextFingerprint == context &&
            state.queryFingerprint == queryFp
        if (loadMore) {
            if (!wasFresh) return sync(state, config, target)
            val cursor = state.page?.nextCursor
            val remaining = SimplexAssistantLogic.remainingCandidateCapacity(state.candidates)
            if (cursor == null ||
                remaining <= 0 ||
                !SimplexAssistantLogic.canLoadMore(state.candidates, state.page)
            ) {
                return state
            }
            return when (
                val result = SimplexAssistantLogic.search(
                    config = config,
                    target = target,
                    query = state.query,
                    locale = locale,
                    cursor = cursor,
                )
            ) {
                is SimplexSearchResult.InvalidInput -> state.copy(
                    searchResult = result,
                    staleNotice = true,
                )
                is SimplexSearchResult.Unavailable -> state.copy(
                    searchResult = result,
                    page = null,
                    candidates = emptyList(),
                    selection = null,
                    selectedFrequencyHz = null,
                    selectionToken = null,
                )
                is SimplexSearchResult.Page -> {
                    val nextPage = result.page
                    if (nextPage.status == SearchStatus.INVALID_CURSOR) {
                        clearResults(state).copy(
                            searchResult = result,
                            page = nextPage,
                            contextFingerprint = context,
                            queryFingerprint = queryFp,
                            staleNotice = true,
                        )
                    } else {
                        val overflow = SimplexAssistantLogic.hasCandidateOverflow(
                            state.candidates,
                            nextPage,
                        )
                        state.copy(
                            searchResult = result,
                            page = nextPage,
                            candidates = SimplexAssistantLogic.mergeCandidates(
                                state.candidates,
                                nextPage,
                            ),
                            selection = null,
                            selectedFrequencyHz = null,
                            selectionToken = null,
                            contextFingerprint = context,
                            queryFingerprint = queryFp,
                            staleNotice = false,
                            candidateLimitReached = overflow,
                        )
                    }
                }
            }
        }
        val current = sync(state, config, target)
        return when (
            val result = SimplexAssistantLogic.search(
                config = config,
                target = target,
                query = current.query,
                locale = locale,
                cursor = null,
            )
        ) {
            is SimplexSearchResult.InvalidInput -> clearResults(current).copy(
                searchResult = result,
                contextFingerprint = context,
                queryFingerprint = queryFp,
                staleNotice = false,
            )
            is SimplexSearchResult.Unavailable -> clearResults(current).copy(
                searchResult = result,
                contextFingerprint = context,
                queryFingerprint = queryFp,
                staleNotice = false,
            )
            is SimplexSearchResult.Page -> clearResults(current).copy(
                searchResult = result,
                page = result.page,
                candidates = SimplexAssistantLogic.mergeCandidates(emptyList(), result.page),
                contextFingerprint = context,
                queryFingerprint = queryFp,
                staleNotice = false,
                candidateLimitReached = SimplexAssistantLogic.hasCandidateOverflow(
                    emptyList(),
                    result.page,
                ),
            )
        }
    }

    fun selectCandidate(
        state: SimplexAssistantSessionState,
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        locale: java.util.Locale,
        frequencyHz: Long,
    ): SimplexAssistantSessionState {
        val context = SimplexAssistantLogic.contextFingerprint(config, target)
        val queryFp = SimplexAssistantLogic.queryFingerprint(state.query)
        val fresh = state.contextFingerprint == context && state.queryFingerprint == queryFp
        if (!fresh) {
            return sync(state, config, target).copy(
                selection = SimplexSelectionResult.Stale(
                    listOf(
                        ReasonCode.SEARCH_CURSOR_CONTEXT_CHANGED,
                        ReasonCode.SEARCH_CURSOR_INVALID,
                    ),
                ),
                selectedFrequencyHz = frequencyHz,
                selectionToken = null,
            )
        }
        val token = SimplexAssistantLogic.tokenFor(
            config = config,
            target = target,
            query = state.query,
            frequencyHz = frequencyHz,
        )
        val result = SimplexAssistantLogic.validateSelection(
            config = config,
            target = target,
            query = state.query,
            token = token,
            locale = locale,
        )
        return state.copy(
            selection = result,
            selectedFrequencyHz = frequencyHz,
            selectionToken = token,
            contextFingerprint = context,
            queryFingerprint = queryFp,
            staleNotice = false,
        )
    }

    fun revalidateSelection(
        state: SimplexAssistantSessionState,
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        locale: java.util.Locale,
    ): Pair<SimplexAssistantSessionState, SimplexSelectionResult?> {
        val token = state.selectionToken
        if (token == null) {
            return state.copy(selection = null, selectedFrequencyHz = null) to null
        }
        val result = SimplexAssistantLogic.validateSelection(
            config = config,
            target = target,
            query = state.query,
            token = token,
            locale = locale,
        )
        return state.copy(selection = result) to result
    }

    fun clearSelection(state: SimplexAssistantSessionState): SimplexAssistantSessionState =
        state.copy(
            selection = null,
            selectedFrequencyHz = null,
            selectionToken = null,
        )

    private fun clearResults(state: SimplexAssistantSessionState): SimplexAssistantSessionState =
        state.copy(
            manualResult = SimplexManualResult.Empty,
            searchResult = null,
            page = null,
            candidates = emptyList(),
            selection = null,
            selectedFrequencyHz = null,
            selectionToken = null,
            candidateLimitReached = false,
        )
}
