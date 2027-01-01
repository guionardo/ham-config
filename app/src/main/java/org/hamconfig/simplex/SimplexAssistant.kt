package org.hamconfig.simplex

import org.hamconfig.config.ChannelEditorAnalysis
import org.hamconfig.config.ChannelEditorField
import org.hamconfig.config.ChannelEditorForm
import org.hamconfig.config.ChannelEditorRules
import org.hamconfig.config.ChannelListRules
import org.hamconfig.config.ChannelMode
import org.hamconfig.config.ConfigValidationIssue
import org.hamconfig.config.Duplex
import org.hamconfig.config.LocalizedDecimal
import org.hamconfig.config.RadioCapabilities
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale

/**
 * Production policy supply for the contextual simplex assistant.
 *
 * No qualified production dataset is bundled in this MVP. Production therefore
 * always fails closed and never offers a positive candidate action. Debug-only
 * simulation may inject a synthetic test fixture through an explicit
 * [SimplexAssistantEnvironment]; main release code never constructs one.
 */
object SimplexProductionAssistant {
    val unavailableReasons: List<ReasonCode> = listOf(
        ReasonCode.SEARCH_POLICY_UNAVAILABLE,
        ReasonCode.POLICY_NOT_QUALIFIED,
    )

    fun environment(): SimplexAssistantEnvironment = SimplexAssistantEnvironment(
        policy = SimplexPolicySupply.Unavailable(unavailableReasons),
        evaluationDate = LocalDate.now(),
        adapterFactory = { capabilities -> ExistingRadioConfigurationAdapter(capabilities) },
        testFixture = false,
        profileSetupEnabled = true,
    )

    fun config(
        operator: OperatorContextSnapshot?,
        evaluationDate: LocalDate,
    ): SimplexAssistantConfig = SimplexAssistantConfig(
        policy = SimplexPolicySupply.Unavailable(unavailableReasons),
        operator = operator,
        evaluationDate = evaluationDate,
        adapterFactory = { capabilities -> ExistingRadioConfigurationAdapter(capabilities) },
        testFixture = false,
    )
}

/**
 * Host-supplied runtime context. [fixedOperator] exists only for explicit
 * synthetic test/debug harnesses so they never read or overwrite a device
 * profile; production leaves it null and loads the local operator store.
 */
data class SimplexAssistantEnvironment(
    val policy: SimplexPolicySupply,
    val evaluationDate: LocalDate,
    val adapterFactory: (RadioCapabilities) -> SimplexConfigurationAdapter,
    val testFixture: Boolean = false,
    val profileSetupEnabled: Boolean = true,
    val fixedOperator: OperatorContextSnapshot? = null,
) {
    fun config(operator: OperatorContextSnapshot?): SimplexAssistantConfig =
        SimplexAssistantConfig(
            policy = policy,
            operator = fixedOperator ?: operator,
            evaluationDate = evaluationDate,
            adapterFactory = adapterFactory,
            testFixture = testFixture,
        )
}

sealed interface SimplexPolicySupply {
    data class Available(
        val snapshot: PolicySnapshot,
        val purpose: EvaluationPurpose,
        val testOnly: Boolean = snapshot.activation == PolicyActivation.TEST_ONLY,
    ) : SimplexPolicySupply

    data class Unavailable(val reasons: List<ReasonCode>) : SimplexPolicySupply
}

data class SimplexAssistantConfig(
    val policy: SimplexPolicySupply,
    val operator: OperatorContextSnapshot?,
    val evaluationDate: LocalDate,
    val adapterFactory: (RadioCapabilities) -> SimplexConfigurationAdapter,
    val testFixture: Boolean = false,
)

enum class SimplexQueryMode {
    MANUAL,
    SEARCH,
}

data class SimplexAssistantQuery(
    val mode: SimplexQueryMode = SimplexQueryMode.MANUAL,
    val manualFrequencyText: String = "",
    val rangeStartText: String = "",
    val rangeEndText: String = "",
    val radioMode: ChannelMode? = null,
    val application: ApplicationPurpose = ApplicationPurpose.SIMPLEX_CONVERSATION,
    val tuningStepKhz: Double? = null,
    /** Explicit opt-in before replacing a non-simplex channel target with simplex RX=TX. */
    val allowSimplexConversion: Boolean = false,
)

/**
 * Snapshot of the contextual editor target captured by the assistant entry.
 * The assistant never copies the configuration as a second source of truth;
 * callers pass the current state again for every evaluation and preview.
 */
data class SimplexAssistantTarget(
    val configuration: RadioConfiguration,
    val originalLocation: Int?,
    val baseForm: ChannelEditorForm,
    val capturedInitialChannel: RadioChannel?,
    val sourceRevision: Long,
    val sourceSha256: String?,
    val sourceFileName: String?,
) {
    val isNewChannel: Boolean get() = originalLocation == null
}

data class SimplexSelectionToken(
    val contextFingerprint: String,
    val queryFingerprint: String,
    val frequencyHz: Long,
)

sealed interface SimplexManualResult {
    data object Empty : SimplexManualResult

    data class InvalidInput(
        val parseFailed: Boolean,
        val reasons: List<ReasonCode> = listOf(ReasonCode.INPUT_INVALID_FREQUENCY),
    ) : SimplexManualResult

    data class Unavailable(val reasons: List<ReasonCode>) : SimplexManualResult

    data class Evaluated(
        val frequencyHz: Long,
        val evaluation: EvaluationResult,
    ) : SimplexManualResult
}

sealed interface SimplexSearchResult {
    data class InvalidInput(
        val parseFailed: Boolean,
        val reasons: List<ReasonCode>,
    ) : SimplexSearchResult

    data class Unavailable(val reasons: List<ReasonCode>) : SimplexSearchResult

    data class Page(
        val page: CandidatePage,
        val contextFingerprint: String,
        val queryFingerprint: String,
    ) : SimplexSearchResult
}

enum class SimplexApplyBlock {
    STALE_CONTEXT,
    STALE_CURSOR,
    TARGET_REMOVED,
    TARGET_CHANGED,
    MEMORY_FULL,
    POSITION_CONFLICT,
    INVALID_FIELD,
    NOT_ELIGIBLE,
    POLICY_UNAVAILABLE,
    SIMPLEX_CONVERSION_REQUIRED,
}

sealed interface SimplexSelectionResult {
    data class Ready(
        val token: SimplexSelectionToken,
        val evaluation: EvaluationResult,
        val preview: SimplexApplicationPreview,
    ) : SimplexSelectionResult

    data class Stale(val reasons: List<ReasonCode>) : SimplexSelectionResult

    data class Blocked(
        val block: SimplexApplyBlock,
        val evaluation: EvaluationResult? = null,
        val issues: List<ConfigValidationIssue> = emptyList(),
        val reasons: List<ReasonCode> = emptyList(),
    ) : SimplexSelectionResult

    data class NotEligible(val evaluation: EvaluationResult) : SimplexSelectionResult
}

/**
 * Page presentation is derived from the page plus the candidates accumulated
 * from earlier pages. The engine reports page-scoped statuses; the UI must not
 * present a final empty page as a whole-search empty result when earlier pages
 * already produced eligible candidates.
 */
enum class SearchPageEmptyKind {
    NONE,
    PARTIAL_EMPTY,
    WHOLE_SEARCH_EMPTY,
    FINAL_PAGE_EMPTY,
}

data class SimplexApplicationPreview(
    val form: ChannelEditorForm,
    val channel: RadioChannel,
    val newChannel: Boolean,
    val originalLocation: Int?,
    val conversionRequired: Boolean,
    val offsetChanged: Boolean,
    val modeChanged: Boolean,
    val positionChanged: Boolean,
    val beforeRxText: String,
    val beforeTxText: String?,
    val afterRxText: String,
    val afterTxText: String,
    val issues: List<ConfigValidationIssue>,
    val analysis: ChannelEditorAnalysis,
)

object SimplexAssistantLogic {
    const val DEFAULT_PAGE_SIZE = 5
    const val DEFAULT_MAX_EVALUATIONS = 40
    const val MAX_ACCUMULATED_CANDIDATES = 50
    const val MAX_SEARCH_GRID_POINTS = 2_000L

    fun persistentLimitations(): List<ReasonCode> = listOf(
        ReasonCode.POWER_NOT_EVALUATED,
        ReasonCode.OCCUPIED_SPECTRUM_NOT_EVALUATED,
        ReasonCode.OCCUPANCY_UNKNOWN,
        ReasonCode.LIMITATION_NOT_TX_AUTHORIZATION,
        ReasonCode.LIMITATION_NOT_LICENSE_VERIFIED,
        ReasonCode.LIMITATION_NOT_FULL_CONFORMITY,
        ReasonCode.LIMITATION_POWER_AND_SPECTRUM_NOT_ASSESSED,
        ReasonCode.LIMITATION_OCCUPANCY_NOT_VERIFIED,
    )

    fun emissionFor(mode: ChannelMode?): EmissionClass = when (mode) {
        ChannelMode.FM, ChannelMode.NFM, ChannelMode.WFM, null -> EmissionClass.ANALOG_FM
    }

    fun tuningStepHz(stepKhz: Double): Long? = try {
        BigDecimal.valueOf(stepKhz).movePointRight(3).longValueExact()
    } catch (_: ArithmeticException) {
        null
    } catch (_: NumberFormatException) {
        null
    }

    fun contextFingerprint(
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
    ): String = buildString {
        val policy = config.policy
        append("policy=")
        when (policy) {
            is SimplexPolicySupply.Available -> {
                append(policy.snapshot.evaluationFingerprint)
                append('|').append(policy.purpose)
                append('|').append(policy.testOnly)
            }
            is SimplexPolicySupply.Unavailable -> {
                append("unavailable:")
                append(policy.reasons.joinToString(",") { it.name })
            }
        }
        append("|fixture=").append(config.testFixture)
        append("|operator=")
        val operator = config.operator
        if (operator == null) {
            append("missing")
        } else {
            append(operator.contextRevision)
            append('|').append(operator.issuingJurisdictionId)
            append('|').append(operator.operatingJurisdictionId)
            append('|').append(operator.subareaId)
            append('|').append(operator.presence)
            append('|').append(operator.stationAuthorization)
            append('|').append(operator.qualifications.joinToString(",") {
                "${it.issuerJurisdictionId}:${it.qualificationId}:${it.evidenceKind}:${it.status}:${it.validity}"
            })
            append('|').append(operator.declaredConditions.toSortedMap().entries.joinToString(",") {
                "${it.key}=${it.value}"
            })
        }
        append("|date=").append(config.evaluationDate)
        val capabilities = target.configuration.capabilities
        append("|radio=").append(capabilities.model.id)
        append('|').append(capabilitiesFingerprint(capabilities))
        append('|').append(adapterRevision(config, capabilities))
        append("|source=").append(target.sourceRevision)
        append('|').append(target.sourceSha256)
        append('|').append(target.sourceFileName)
        append("|target=").append(target.originalLocation ?: "new")
        append('|').append(channelFingerprint(target.capturedInitialChannel))
        append("|form=").append(formFingerprint(target.baseForm))
        append("|config=").append(target.configuration.channels.joinToString(";") { channelFingerprint(it) })
    }


    private fun capabilitiesFingerprint(capabilities: RadioCapabilities): String = listOf(
        capabilities.locationRange,
        capabilities.maxNameLength,
        capabilities.frequencyBandsHz,
        capabilities.modes,
        capabilities.tonesHz,
        capabilities.dtcsCodes,
        capabilities.powerOptions.joinToString(",") { "${it.level}:${it.watts}" },
        capabilities.tuningStepsKhz,
        capabilities.crossModes,
    ).joinToString(";")

    private fun formFingerprint(form: ChannelEditorForm): String = listOf(
        form.locationText,
        form.name,
        form.rxFrequencyText,
        form.offsetFrequencyText,
        form.duplex,
        form.toneMode,
        form.txToneHz,
        form.rxToneHz,
        form.dtcsCode,
        form.rxDtcsCode,
        form.dtcsPolarity,
        form.crossMode,
        form.mode,
        form.tuningStepKhz,
        form.skip,
        form.power,
        form.comment,
    ).joinToString(":")

    fun queryFingerprint(query: SimplexAssistantQuery): String = listOf(
        query.mode.name,
        query.manualFrequencyText,
        query.rangeStartText,
        query.rangeEndText,
        query.radioMode?.name,
        query.application.name,
        query.tuningStepKhz?.toString(),
        query.allowSimplexConversion,
    ).joinToString("|")

    fun adapterFor(
        config: SimplexAssistantConfig,
        capabilities: RadioCapabilities,
    ): SimplexConfigurationAdapter = config.adapterFactory(capabilities)

    private fun adapterRevision(
        config: SimplexAssistantConfig,
        capabilities: RadioCapabilities,
    ): String = runCatching { adapterFor(config, capabilities).revision }
        .getOrElse { "adapter-unavailable" }

    private fun channelFingerprint(channel: RadioChannel?): String {
        if (channel == null) return "none"
        return listOf(
            channel.location,
            channel.name,
            channel.rxFrequencyHz,
            channel.duplex,
            channel.offsetHz,
            channel.toneMode,
            channel.txToneHz,
            channel.rxToneHz,
            channel.dtcsCode,
            channel.rxDtcsCode,
            channel.dtcsPolarity,
            channel.crossMode,
            channel.mode,
            channel.tuningStepKhz,
            channel.skip,
            channel.power,
            channel.comment,
        ).joinToString(":")
    }

    fun evaluateManual(
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        query: SimplexAssistantQuery,
        locale: Locale,
    ): SimplexManualResult {
        val raw = query.manualFrequencyText.trim()
        if (raw.isEmpty()) return SimplexManualResult.Empty
        val hz = LocalizedDecimal.parseMhz(raw, locale)
            ?: return SimplexManualResult.InvalidInput(parseFailed = true)
        if (hz <= 0L) return SimplexManualResult.InvalidInput(parseFailed = false)
        val policy = config.policy
        if (policy is SimplexPolicySupply.Unavailable) {
            return SimplexManualResult.Unavailable(policy.reasons)
        }
        policy as SimplexPolicySupply.Available
        val adapter = adapterFor(config, target.configuration.capabilities)
        val radioMode = query.radioMode ?: target.baseForm.mode
        val request = SimplexEvaluationRequest(
            context = EvaluationContext(config.evaluationDate, policy.purpose),
            operator = config.operator,
            adapter = adapter,
            intent = ChannelIntent(
                simplex = true,
                rxHz = hz,
                txHz = hz,
                emission = emissionFor(radioMode),
                application = query.application,
                radioMode = radioMode,
            ),
        )
        return SimplexManualResult.Evaluated(
            frequencyHz = hz,
            evaluation = SimplexEngine.evaluate(request, policy.snapshot),
        )
    }

    fun search(
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        query: SimplexAssistantQuery,
        locale: Locale,
        cursor: SimplexSearchCursor? = null,
        pageSize: Int = DEFAULT_PAGE_SIZE,
        maxEvaluations: Int = DEFAULT_MAX_EVALUATIONS,
    ): SimplexSearchResult {
        val startRaw = query.rangeStartText.trim()
        val endRaw = query.rangeEndText.trim()
        if (startRaw.isEmpty() || endRaw.isEmpty()) {
            return SimplexSearchResult.InvalidInput(
                parseFailed = true,
                reasons = listOf(ReasonCode.SEARCH_RANGE_INVALID),
            )
        }
        val lowHz = LocalizedDecimal.parseMhz(startRaw, locale)
        val highHz = LocalizedDecimal.parseMhz(endRaw, locale)
        if (lowHz == null || highHz == null) {
            return SimplexSearchResult.InvalidInput(
                parseFailed = true,
                reasons = listOf(ReasonCode.SEARCH_RANGE_INVALID),
            )
        }
        if (lowHz > highHz) {
            return SimplexSearchResult.InvalidInput(
                parseFailed = false,
                reasons = listOf(ReasonCode.SEARCH_RANGE_INVALID),
            )
        }
        val capabilities = target.configuration.capabilities
        val stepKhz = query.tuningStepKhz ?: capabilities.tuningStepsKhz.firstOrNull() ?: 5.0
        val stepHz = tuningStepHz(stepKhz)
            ?: return SimplexSearchResult.InvalidInput(
                parseFailed = false,
                reasons = listOf(ReasonCode.SEARCH_GRID_STEP_UNSUPPORTED),
            )
        if (stepHz <= 0L || lowHz <= 0L || highHz <= 0L) {
            return SimplexSearchResult.InvalidInput(
                parseFailed = false,
                reasons = listOf(ReasonCode.SEARCH_RANGE_INVALID),
            )
        }
        if (highHz - lowHz > stepHz * MAX_SEARCH_GRID_POINTS) {
            return SimplexSearchResult.InvalidInput(
                parseFailed = false,
                reasons = listOf(ReasonCode.SEARCH_RANGE_INVALID),
            )
        }
        val originHz = lowHz - (lowHz % stepHz)
        if (originHz < 0L) {
            return SimplexSearchResult.InvalidInput(
                parseFailed = false,
                reasons = listOf(ReasonCode.SEARCH_GRID_ORIGIN_UNSUPPORTED),
            )
        }
        val gridSupport = try {
            adapterFor(config, capabilities).validateSearchGrid(SearchGrid(originHz, stepHz))
        } catch (_: RuntimeException) {
            return SimplexSearchResult.Unavailable(listOf(ReasonCode.ADAPTER_UNAVAILABLE))
        }
        if (!gridSupport.supported) {
            return SimplexSearchResult.InvalidInput(
                parseFailed = false,
                reasons = gridSupport.reasons.ifEmpty { listOf(ReasonCode.SEARCH_GRID_INVALID) },
            )
        }
        val policy = config.policy
        if (policy is SimplexPolicySupply.Unavailable) {
            return SimplexSearchResult.Unavailable(policy.reasons)
        }
        policy as SimplexPolicySupply.Available
        val adapter = adapterFor(config, capabilities)
        val radioMode = query.radioMode ?: target.baseForm.mode
        val suggestQuery = SimplexSuggestQuery(
            context = EvaluationContext(config.evaluationDate, policy.purpose),
            operator = config.operator,
            adapter = adapter,
            emission = emissionFor(radioMode),
            application = query.application,
            radioMode = radioMode,
            range = FrequencyInterval(lowHz, lowInclusive = true, highHz, highInclusive = true),
            technicalGrid = SearchGrid(originHz = originHz, stepHz = stepHz),
            pageSize = pageSize,
            maxEvaluations = maxEvaluations,
            cursor = cursor,
        )
        val page = SimplexEngine.suggest(suggestQuery, policy.snapshot)
        return SimplexSearchResult.Page(
            page = page,
            contextFingerprint = contextFingerprint(config, target),
            queryFingerprint = queryFingerprint(query),
        )
    }

    fun mergeCandidates(
        existing: List<SimplexCandidate>,
        page: CandidatePage,
    ): List<SimplexCandidate> = (existing + page.candidates)
        .distinctBy { it.frequencyHz }
        .sortedBy { it.frequencyHz }
        .take(MAX_ACCUMULATED_CANDIDATES)

    fun hasCandidateOverflow(
        existing: List<SimplexCandidate>,
        page: CandidatePage,
    ): Boolean = (existing + page.candidates)
        .distinctBy { it.frequencyHz }
        .size > MAX_ACCUMULATED_CANDIDATES

    fun canLoadMore(
        accumulated: List<SimplexCandidate>,
        page: CandidatePage?,
    ): Boolean = page?.nextCursor != null &&
        accumulated.size < MAX_ACCUMULATED_CANDIDATES &&
        page.status in setOf(SearchStatus.CONTINUABLE, SearchStatus.PARTIAL)

    fun remainingCandidateCapacity(accumulated: Collection<SimplexCandidate>): Int =
        (MAX_ACCUMULATED_CANDIDATES - accumulated.size).coerceAtLeast(0)

    fun isCandidateListLimitReached(
        accumulated: List<SimplexCandidate>,
        page: CandidatePage?,
    ): Boolean = page?.nextCursor != null &&
        accumulated.size >= MAX_ACCUMULATED_CANDIDATES

    fun searchPageEmptyKind(
        accumulated: List<SimplexCandidate>,
        page: CandidatePage,
    ): SearchPageEmptyKind {
        if (page.candidates.isNotEmpty()) return SearchPageEmptyKind.NONE
        return when (page.status) {
            SearchStatus.CONTINUABLE, SearchStatus.PARTIAL -> SearchPageEmptyKind.PARTIAL_EMPTY
            SearchStatus.COMPLETE -> if (accumulated.isEmpty()) {
                SearchPageEmptyKind.WHOLE_SEARCH_EMPTY
            } else {
                SearchPageEmptyKind.FINAL_PAGE_EMPTY
            }
            else -> SearchPageEmptyKind.NONE
        }
    }

    /**
     * The engine's SEARCH_NO_ELIGIBLE_CANDIDATES reason is page-scoped. Do not
     * repeat it above candidates already accumulated from earlier pages.
     */
    fun pageReasonsForDisplay(
        accumulated: List<SimplexCandidate>,
        page: CandidatePage,
    ): List<ReasonCode> = if (accumulated.isEmpty()) {
        page.reasons
    } else {
        page.reasons.filterNot { it == ReasonCode.SEARCH_NO_ELIGIBLE_CANDIDATES }
    }

    fun tokenFor(
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        query: SimplexAssistantQuery,
        frequencyHz: Long,
    ): SimplexSelectionToken = SimplexSelectionToken(
        contextFingerprint = contextFingerprint(config, target),
        queryFingerprint = queryFingerprint(query),
        frequencyHz = frequencyHz,
    )

    fun validateSelection(
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        query: SimplexAssistantQuery,
        token: SimplexSelectionToken,
        locale: Locale,
    ): SimplexSelectionResult {
        val currentContext = contextFingerprint(config, target)
        val currentQuery = queryFingerprint(query)
        if (currentContext != token.contextFingerprint || currentQuery != token.queryFingerprint) {
            return SimplexSelectionResult.Stale(
                listOf(
                    ReasonCode.SEARCH_CURSOR_CONTEXT_CHANGED,
                    ReasonCode.SEARCH_CURSOR_INVALID,
                ),
            )
        }
        val policy = config.policy
        if (policy is SimplexPolicySupply.Unavailable) {
            return SimplexSelectionResult.Blocked(
                block = SimplexApplyBlock.POLICY_UNAVAILABLE,
                reasons = policy.reasons,
            )
        }
        policy as SimplexPolicySupply.Available
        if (token.frequencyHz <= 0L) {
            return SimplexSelectionResult.Blocked(SimplexApplyBlock.INVALID_FIELD)
        }
        val capabilities = target.configuration.capabilities
        val adapter = adapterFor(config, capabilities)
        val radioMode = query.radioMode ?: target.baseForm.mode
        val evaluation = SimplexEngine.evaluate(
            SimplexEvaluationRequest(
                context = EvaluationContext(config.evaluationDate, policy.purpose),
                operator = config.operator,
                adapter = adapter,
                intent = ChannelIntent(
                    simplex = true,
                    rxHz = token.frequencyHz,
                    txHz = token.frequencyHz,
                    emission = emissionFor(radioMode),
                    application = query.application,
                    radioMode = radioMode,
                ),
            ),
            policy.snapshot,
        )
        if (evaluation.eligibility != SuggestionEligibility.ELIGIBLE) {
            return SimplexSelectionResult.NotEligible(evaluation)
        }
        return when (val preview = buildPreview(config, target, query, token.frequencyHz, locale)) {
            is PreviewResult.Blocked -> SimplexSelectionResult.Blocked(
                block = preview.block,
                evaluation = evaluation,
                issues = preview.issues,
                reasons = preview.reasons,
            )
            is PreviewResult.Ready -> SimplexSelectionResult.Ready(
                token = token,
                evaluation = evaluation,
                preview = preview.preview,
            )
        }
    }

    private sealed interface PreviewResult {
        data class Ready(val preview: SimplexApplicationPreview) : PreviewResult

        data class Blocked(
            val block: SimplexApplyBlock,
            val issues: List<ConfigValidationIssue> = emptyList(),
            val reasons: List<ReasonCode> = emptyList(),
        ) : PreviewResult
    }

    private fun buildPreview(
        config: SimplexAssistantConfig,
        target: SimplexAssistantTarget,
        query: SimplexAssistantQuery,
        frequencyHz: Long,
        locale: Locale,
    ): PreviewResult {
        val configuration = target.configuration
        val originalLocation = target.originalLocation
        val newChannel = originalLocation == null
        val initialChannel = target.capturedInitialChannel
        val locationText: String
        if (newChannel) {
            val free = ChannelListRules.firstFreeLocation(configuration)
                ?: return PreviewResult.Blocked(SimplexApplyBlock.MEMORY_FULL)
            locationText = free.toString()
        } else {
            val currentChannel = configuration.channelByLocation[originalLocation]
                ?: return PreviewResult.Blocked(SimplexApplyBlock.TARGET_REMOVED)
            if (initialChannel == null || currentChannel != initialChannel) {
                return PreviewResult.Blocked(SimplexApplyBlock.TARGET_CHANGED)
            }
            locationText = target.baseForm.locationText
        }

        val baseForm = target.baseForm
        val convertingToSimplex = baseForm.duplex != Duplex.SIMPLEX
        if (convertingToSimplex && !query.allowSimplexConversion) {
            return PreviewResult.Blocked(
                block = SimplexApplyBlock.SIMPLEX_CONVERSION_REQUIRED,
                reasons = listOf(ReasonCode.INPUT_UNSUPPORTED_OPERATION),
            )
        }
        val mode = query.radioMode ?: baseForm.mode
        val zeroText = LocalizedDecimal.formatMhz(0L, locale)
        val proposed = baseForm.copy(
            locationText = locationText,
            rxFrequencyText = LocalizedDecimal.formatMhz(frequencyHz, locale),
            duplex = Duplex.SIMPLEX,
            offsetFrequencyText = if (convertingToSimplex) zeroText else baseForm.offsetFrequencyText,
            mode = mode,
        )
        val baseAnalysis = ChannelEditorRules.analyze(
            form = baseForm,
            configuration = configuration,
            originalLocation = originalLocation,
            locale = locale,
        )
        val analysis = ChannelEditorRules.analyze(
            form = proposed,
            configuration = configuration,
            originalLocation = originalLocation,
            locale = locale,
        )
        val structuralIssues = listOf(
            ChannelEditorField.POSITION,
            ChannelEditorField.RX_FREQUENCY,
            ChannelEditorField.DUPLEX,
            ChannelEditorField.MODE,
        ).flatMap { field -> analysis.issuesFor(field).map { field to it } }
        if (structuralIssues.isNotEmpty()) {
            val block = when {
                structuralIssues.any { it.first == ChannelEditorField.POSITION } ->
                    SimplexApplyBlock.POSITION_CONFLICT
                else -> SimplexApplyBlock.INVALID_FIELD
            }
            return PreviewResult.Blocked(
                block = block,
                issues = analysis.issues,
            )
        }
        val candidate = analysis.candidate
            ?: return PreviewResult.Blocked(
                block = SimplexApplyBlock.INVALID_FIELD,
                issues = analysis.issues,
            )
        val beforeRx = baseAnalysis.computedRxText ?: baseForm.rxFrequencyText.ifBlank { "—" }
        val beforeTx = if (baseAnalysis.txDisabled) {
            null
        } else {
            baseAnalysis.computedTxText ?: "—"
        }
        val afterText = LocalizedDecimal.formatMhz(frequencyHz, locale)
        val baseOffset = LocalizedDecimal.parseMhz(baseForm.offsetFrequencyText, locale)
        val offsetChanged = convertingToSimplex && (baseOffset == null || baseOffset != 0L)
        val modeChanged = baseForm.mode != mode
        val positionChanged = newChannel
        val conversionRequired = convertingToSimplex
        return PreviewResult.Ready(
            SimplexApplicationPreview(
                form = proposed,
                channel = candidate,
                newChannel = newChannel,
                originalLocation = originalLocation,
                conversionRequired = conversionRequired,
                offsetChanged = offsetChanged,
                modeChanged = modeChanged,
                positionChanged = positionChanged,
                beforeRxText = beforeRx,
                beforeTxText = beforeTx,
                afterRxText = afterText,
                afterTxText = afterText,
                issues = analysis.issues,
                analysis = analysis,
            ),
        )
    }
}
