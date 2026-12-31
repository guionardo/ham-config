package org.hamconfig.simplex

import java.math.BigInteger
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale

object SimplexEngine {
    const val MAX_PAGE_SIZE = 100
    const val MAX_EVALUATIONS_PER_PAGE = 10_000

    private val coreDimensions = listOf(
        RuleDimension.ATTRIBUTION,
        RuleDimension.PRIVILEGE,
        RuleDimension.EMISSION,
        RuleDimension.APPLICATION,
        RuleDimension.CONDITIONS,
    )

    private val notEvaluatedDimensions = listOf(
        RuleDimension.POWER to ReasonCode.POWER_NOT_EVALUATED,
        RuleDimension.OCCUPIED_SPECTRUM to ReasonCode.OCCUPIED_SPECTRUM_NOT_EVALUATED,
    )

    private val persistentLimitations = listOf(
        ReasonCode.POWER_NOT_EVALUATED,
        ReasonCode.OCCUPIED_SPECTRUM_NOT_EVALUATED,
        ReasonCode.OCCUPANCY_UNKNOWN,
        ReasonCode.LIMITATION_NOT_TX_AUTHORIZATION,
        ReasonCode.LIMITATION_NOT_LICENSE_VERIFIED,
        ReasonCode.LIMITATION_NOT_FULL_CONFORMITY,
        ReasonCode.LIMITATION_POWER_AND_SPECTRUM_NOT_ASSESSED,
        ReasonCode.LIMITATION_OCCUPANCY_NOT_VERIFIED,
    ).distinct().sortedBy { it.ordinal }

    fun evaluate(
        request: SimplexEvaluationRequest,
        snapshot: PolicySnapshot,
    ): EvaluationResult {
        val intent = request.intent
        val operator = request.operator
        val evaluationDate = request.context.evaluationDate
        val sourceRevisions = snapshot.sources.associate { it.id to it.revision }

        val inputReasons = validateIntent(intent)
        val inputValid = inputReasons.isEmpty()

        val policy = assessPolicy(snapshot, request.context)
        val credentialContext = buildCredentialContext(operator, evaluationDate)
        val configuration = evaluateConfiguration(request.adapter, intent)

        val coverage = if (!inputValid) {
            CoverageOutcome(
                status = CoverageStatus.UNKNOWN,
                matchedCoverageIds = emptyList(),
                reasons = listOf(inputReasons.first()),
            )
        } else if (policy.status != CoverageStatus.CURRENT_QUALIFIED) {
            CoverageOutcome(
                status = policy.status,
                matchedCoverageIds = emptyList(),
                reasons = policy.reasons,
            )
        } else {
            val selection = selectCoverage(
                snapshot = snapshot,
                operator = operator,
                evaluationDate = evaluationDate,
                emission = intent.emission,
                application = intent.application,
                frequencyMatch = { coverage -> pointFrequencyMatch(coverage, intent.rxHz) },
            )
            CoverageOutcome(
                status = selection.status,
                matchedCoverageIds = selection.matched.map { it.id }.distinct().sorted(),
                reasons = selection.reasons,
            )
        }

        val findings = mutableListOf<PolicyFinding>()
        val notEvaluated = mutableListOf<NotEvaluatedDimension>()
        val dimensionOutcomes = mutableMapOf<RuleDimension, DimOutcome>()

        val boundaryUnresolved = inputValid &&
            policy.status == CoverageStatus.CURRENT_QUALIFIED &&
            coverage.status == CoverageStatus.UNKNOWN &&
            ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED in coverage.reasons

        val nominalEvaluable = inputValid &&
            policy.status == CoverageStatus.CURRENT_QUALIFIED &&
            (boundaryUnresolved ||
                coverage.status in setOf(CoverageStatus.CURRENT_QUALIFIED, CoverageStatus.CURRENT_PARTIAL))

        val selection = if (nominalEvaluable) {
            selectCoverage(
                snapshot = snapshot,
                operator = operator,
                evaluationDate = evaluationDate,
                emission = intent.emission,
                application = intent.application,
                frequencyMatch = { candidate -> pointFrequencyMatch(candidate, intent.rxHz) },
            )
        } else {
            null
        }

        if (nominalEvaluable && selection != null) {
            coreDimensions.forEach { dimension ->
                val evaluation = evaluateDimension(
                    dimension = dimension,
                    snapshot = snapshot,
                    intent = intent,
                    operator = operator,
                    evaluationDate = evaluationDate,
                    selection = selection,
                    boundaryUnresolved = boundaryUnresolved,
                )
                findings += evaluation.findings
                dimensionOutcomes[dimension] = evaluation.outcome
            }
            val rasterRelevant = snapshot.rules.any { it.dimension == RuleDimension.RASTER } ||
                selection.matched.any { RuleDimension.RASTER in it.dimensions }
            if (rasterRelevant) {
                val evaluation = evaluateDimension(
                    dimension = RuleDimension.RASTER,
                    snapshot = snapshot,
                    intent = intent,
                    operator = operator,
                    evaluationDate = evaluationDate,
                    selection = selection,
                    boundaryUnresolved = boundaryUnresolved,
                )
                findings += evaluation.findings
                dimensionOutcomes[RuleDimension.RASTER] = evaluation.outcome
            } else {
                findings += PolicyFinding(
                    dimension = RuleDimension.RASTER,
                    status = FindingStatus.NOT_APPLICABLE,
                    reasonCode = ReasonCode.NORMATIVE_NO_NORMATIVE_RASTER,
                )
                dimensionOutcomes[RuleDimension.RASTER] = DimOutcome.NOT_APPLICABLE
            }
        } else {
            val status = when {
                !inputValid -> FindingStatus.UNKNOWN
                coverage.status == CoverageStatus.OUTSIDE_SCOPE -> FindingStatus.OUTSIDE_SCOPE
                else -> FindingStatus.UNKNOWN
            }
            val reason = when {
                !inputValid -> inputReasons.first()
                coverage.reasons.isNotEmpty() -> coverage.reasons.first()
                else -> ReasonCode.COVERAGE_MISSING_DIMENSION
            }
            coreDimensions.forEach { dimension ->
                findings += PolicyFinding(
                    dimension = dimension,
                    status = status,
                    reasonCode = reason,
                )
                dimensionOutcomes[dimension] = when (status) {
                    FindingStatus.OUTSIDE_SCOPE -> DimOutcome.OUTSIDE_SCOPE
                    else -> DimOutcome.UNKNOWN
                }
            }
            val rasterRelevant = snapshot.rules.any { it.dimension == RuleDimension.RASTER } ||
                snapshot.coverage.any { RuleDimension.RASTER in it.dimensions }
            if (rasterRelevant) {
                findings += PolicyFinding(
                    dimension = RuleDimension.RASTER,
                    status = status,
                    reasonCode = reason,
                )
                dimensionOutcomes[RuleDimension.RASTER] = if (status == FindingStatus.OUTSIDE_SCOPE) {
                    DimOutcome.OUTSIDE_SCOPE
                } else {
                    DimOutcome.UNKNOWN
                }
            } else {
                findings += PolicyFinding(
                    dimension = RuleDimension.RASTER,
                    status = FindingStatus.NOT_APPLICABLE,
                    reasonCode = ReasonCode.NORMATIVE_NO_NORMATIVE_RASTER,
                )
                dimensionOutcomes[RuleDimension.RASTER] = DimOutcome.NOT_APPLICABLE
            }
        }

        val operatingJurisdictionId = operator?.operatingJurisdictionId
        notEvaluatedDimensions.forEach { (dimension, reason) ->
            val matchingRules = snapshot.rules.filter { rule ->
                rule.dimension == dimension &&
                    operatingJurisdictionId != null &&
                    rule.scope.jurisdictionId == operatingJurisdictionId &&
                    rule.scope.frequencyIntervalsHz.any { it.contains(intent.rxHz) } &&
                    intent.emission in rule.scope.modes &&
                    intent.application in rule.scope.applications
            }.sortedBy { it.id }
            val ruleIds = matchingRules.map { it.id }.distinct().sorted()
            val sourceRefs = matchingRules.flatMap { it.sourceRefs }.distinct().sorted()
            val evidenceRevisions = evidenceRevisions(sourceRefs, sourceRevisions)
            val binding = matchingRules.map { it.binding }.distinct().singleOrNull()
            findings += PolicyFinding(
                dimension = dimension,
                status = FindingStatus.NOT_EVALUATED,
                reasonCode = reason,
                ruleIds = ruleIds,
                sourceRefs = sourceRefs,
                evidenceRevisions = evidenceRevisions,
                binding = binding,
            )
            notEvaluated += NotEvaluatedDimension(
                dimension = dimension,
                reasonCode = reason,
                ruleIds = ruleIds,
                sourceRefs = sourceRefs,
                evidenceRevisions = evidenceRevisions,
            )
        }

        val normalizedFindings = normalizeFindings(findings, sourceRevisions)

        val normativeSummary = when {
            !inputValid -> NormativeSummary.UNKNOWN
            policy.status != CoverageStatus.CURRENT_QUALIFIED -> when (policy.status) {
                CoverageStatus.OUTSIDE_SCOPE -> NormativeSummary.OUTSIDE_SCOPE
                CoverageStatus.UNKNOWN -> NormativeSummary.UNKNOWN
                else -> NormativeSummary.UNAVAILABLE
            }
            coverage.status == CoverageStatus.OUTSIDE_SCOPE -> NormativeSummary.OUTSIDE_SCOPE
            coverage.status == CoverageStatus.UNKNOWN -> when {
                boundaryUnresolved && dimensionOutcomes.values.any { it == DimOutcome.DENY } ->
                    NormativeSummary.DENIED
                boundaryUnresolved && dimensionOutcomes.values.any { it == DimOutcome.RESTRICTED } ->
                    NormativeSummary.RESTRICTED
                else -> NormativeSummary.UNKNOWN
            }
            coverage.status in setOf(
                CoverageStatus.NOT_QUALIFIED,
                CoverageStatus.RESEARCH_ONLY,
                CoverageStatus.STALE,
                CoverageStatus.WITHDRAWN,
                CoverageStatus.NOT_YET_EFFECTIVE,
                CoverageStatus.EFFECTIVE_ENDED,
                CoverageStatus.PACKAGE_UNAVAILABLE,
            ) -> NormativeSummary.UNAVAILABLE
            dimensionOutcomes.values.any { it == DimOutcome.DENY } -> NormativeSummary.DENIED
            dimensionOutcomes.values.any { it == DimOutcome.UNKNOWN } -> NormativeSummary.UNKNOWN
            dimensionOutcomes.values.any { it == DimOutcome.RESTRICTED } -> NormativeSummary.RESTRICTED
            dimensionOutcomes.values.any { it == DimOutcome.OUTSIDE_SCOPE } -> NormativeSummary.OUTSIDE_SCOPE
            coverage.status != CoverageStatus.CURRENT_QUALIFIED -> NormativeSummary.UNKNOWN
            coreDimensions.all { dimensionOutcomes[it] == DimOutcome.PASS } -> NormativeSummary.ALLOWED
            else -> NormativeSummary.UNKNOWN
        }

        val advice = evaluateAdvice(
            snapshot = snapshot,
            intent = intent,
            operator = operator,
            evaluationDate = evaluationDate,
            inputValid = inputValid,
            policyStatus = policy.status,
            coverageStatus = coverage.status,
            sourceRevisions = sourceRevisions,
        )

        val eligibility = determineEligibility(
            inputValid = inputValid,
            policyStatus = policy.status,
            coverageStatus = coverage.status,
            credentialContext = credentialContext,
            configuration = configuration,
            normativeSummary = normativeSummary,
            advice = advice,
            operator = operator,
            intent = intent,
        )

        val extraReasons = mutableListOf<ReasonCode>()
        if (eligibility == SuggestionEligibility.ELIGIBLE) {
            extraReasons += ReasonCode.ELIGIBLE_UNDER_DECLARED_INFORMATION
        }
        when (advice.kind) {
            AdviceKind.PRIORITY -> extraReasons += ReasonCode.PRIORITY_SUPPRESSED
            AdviceKind.AVOID -> extraReasons += ReasonCode.AVOID_SUPPRESSED
            AdviceKind.CALLING -> if (intent.application != ApplicationPurpose.CALLING) {
                extraReasons += ReasonCode.CALLING_REQUIRES_EXPLICIT_SELECTION
            }
            AdviceKind.UNKNOWN -> extraReasons += ReasonCode.ADVICE_UNKNOWN
            else -> Unit
        }
        if (normativeSummary == NormativeSummary.RESTRICTED) {
            extraReasons += ReasonCode.RESTRICTED_SUPPRESSED
        }
        if (policy.status != CoverageStatus.CURRENT_QUALIFIED) {
            extraReasons += policy.reasons
        }

        val reasons = buildList {
            addAll(inputReasons)
            addAll(coverage.reasons)
            addAll(credentialContext.reasons)
            addAll(normalizedFindings.map { it.reasonCode })
            addAll(advice.reasons)
            addAll(advice.findings.map { it.reasonCode })
            addAll(configuration.reasons)
            addAll(extraReasons)
        }.distinct().sortedBy { it.ordinal }

        return EvaluationResult(
            rulesetId = snapshot.manifest.rulesetId,
            rulesetRevision = snapshot.manifest.revision,
            payloadSha256 = snapshot.manifest.payloadSha256,
            evaluationDate = evaluationDate,
            purpose = request.context.purpose,
            inputValid = inputValid,
            inputReasons = inputReasons.sortedBy { it.ordinal },
            coverage = coverage,
            credentialContext = credentialContext,
            findings = normalizedFindings,
            normativeSummary = normativeSummary,
            advice = advice,
            configuration = configuration,
            occupancy = OccupancyState.UNKNOWN,
            notEvaluated = notEvaluated.sortedBy { it.dimension.ordinal },
            eligibility = eligibility,
            reasons = reasons,
            limitations = persistentLimitations,
        )
    }

    fun suggest(
        query: SimplexSuggestQuery,
        snapshot: PolicySnapshot,
    ): CandidatePage {
        val evaluationDate = query.context.evaluationDate
        if (query.context.purpose == EvaluationPurpose.REPLAY) {
            return emptyPage(
                query,
                snapshot,
                SearchStatus.UNAVAILABLE,
                listOf(ReasonCode.SEARCH_POLICY_UNAVAILABLE),
            )
        }
        val validationReasons = mutableListOf<ReasonCode>()
        if (query.pageSize !in 1..MAX_PAGE_SIZE) validationReasons += ReasonCode.SEARCH_LIMIT_INVALID
        if (query.maxEvaluations !in 1..MAX_EVALUATIONS_PER_PAGE) validationReasons += ReasonCode.SEARCH_LIMIT_INVALID
        if (!query.range.isValid()) validationReasons += ReasonCode.SEARCH_RANGE_INVALID
        if (!query.technicalGrid.isValid()) validationReasons += ReasonCode.SEARCH_GRID_INVALID
        if (validationReasons.isNotEmpty()) {
            return emptyPage(
                query,
                snapshot,
                SearchStatus.INVALID_QUERY,
                validationReasons + ReasonCode.SEARCH_LIMIT_INVALID,
            )
        }

        val gridSupport = try {
            query.adapter.validateSearchGrid(query.technicalGrid)
        } catch (_: RuntimeException) {
            GridSupport(false, listOf(ReasonCode.ADAPTER_UNAVAILABLE))
        }
        if (!gridSupport.supported) {
            val status = if (ReasonCode.ADAPTER_UNAVAILABLE in gridSupport.reasons) {
                SearchStatus.UNAVAILABLE
            } else {
                SearchStatus.INVALID_QUERY
            }
            val reasons = gridSupport.reasons.ifEmpty { listOf(ReasonCode.SEARCH_GRID_INVALID) }
            return emptyPage(query, snapshot, status, reasons)
        }

        val policy = assessPolicy(snapshot, query.context)
        if (policy.status != CoverageStatus.CURRENT_QUALIFIED) {
            return emptyPage(
                query,
                snapshot,
                SearchStatus.UNAVAILABLE,
                policy.reasons + ReasonCode.SEARCH_POLICY_UNAVAILABLE,
            )
        }

        val credentialContext = buildCredentialContext(query.operator, evaluationDate)
        if (!credentialContext.credentialSufficient || !credentialContext.contextSufficient) {
            return emptyPage(
                query,
                snapshot,
                SearchStatus.UNAVAILABLE,
                credentialContext.reasons + ReasonCode.SEARCH_CREDENTIAL_OR_CONTEXT_INSUFFICIENT,
            )
        }

        val queryCoverage = selectCoverage(
            snapshot = snapshot,
            operator = query.operator,
            evaluationDate = evaluationDate,
            emission = query.emission,
            application = query.application,
            frequencyMatch = { coverage -> rangeFrequencyMatch(coverage, query.range) },
        )
        val boundaryOnlyQuery = ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED in queryCoverage.reasons
        when (queryCoverage.status) {
            CoverageStatus.OUTSIDE_SCOPE -> {
                return emptyPage(
                    query,
                    snapshot,
                    SearchStatus.OUTSIDE_SCOPE,
                    queryCoverage.reasons + ReasonCode.SEARCH_OUTSIDE_SCOPE,
                )
            }
            CoverageStatus.UNKNOWN -> {
                if (ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED !in queryCoverage.reasons) {
                    return emptyPage(
                        query,
                        snapshot,
                        SearchStatus.UNAVAILABLE,
                        queryCoverage.reasons + ReasonCode.SEARCH_OUTSIDE_SCOPE,
                    )
                }
            }
            else -> Unit
        }

        // Candidate enumeration always follows the explicit technical grid and
        // uses the same evaluator as point evaluation. Normative raster rules,
        // including REPLACES/exception chains and scoped rasters, are applied
        // per candidate instead of being prefiltered across the whole query.
        val iterationGrid = query.technicalGrid

        val fingerprint = searchFingerprint(query, snapshot)
        val cursor = query.cursor
        if (cursor != null) {
            if (cursor.bindingFingerprint != fingerprint) {
                return emptyPage(
                    query,
                    snapshot,
                    SearchStatus.INVALID_CURSOR,
                    listOf(
                        ReasonCode.SEARCH_CURSOR_INVALID,
                        ReasonCode.SEARCH_CURSOR_CONTEXT_CHANGED,
                    ),
                )
            }
            if (!isOnGrid(iterationGrid, cursor.lastExaminedHz) ||
                !query.range.contains(cursor.lastExaminedHz)
            ) {
                return emptyPage(
                    query,
                    snapshot,
                    SearchStatus.INVALID_CURSOR,
                    listOf(ReasonCode.SEARCH_CURSOR_INVALID),
                )
            }
        }

        val indexRange = gridIndexRange(iterationGrid, query.range)
        if (indexRange == null) {
            return emptyPage(
                query,
                snapshot,
                SearchStatus.INVALID_QUERY,
                listOf(ReasonCode.SEARCH_RANGE_OVERFLOW),
            )
        }
        val startIndex: BigInteger = if (cursor == null) {
            indexRange.first
        } else {
            val cursorIndex = BigInteger.valueOf(cursor.lastExaminedHz)
                .subtract(BigInteger.valueOf(iterationGrid.originHz))
                .divide(BigInteger.valueOf(iterationGrid.stepHz))
            cursorIndex + BigInteger.ONE
        }

        val candidates = mutableListOf<SimplexCandidate>()
        var examinedCount = 0
        var evaluationsUsed = 0
        var lastExamined: Long? = cursor?.lastExaminedHz
        var index = startIndex
        var moreRemain = false

        if (index > indexRange.last) {
            return CandidatePage(
                status = SearchStatus.COMPLETE,
                rulesetId = snapshot.manifest.rulesetId,
                rulesetRevision = snapshot.manifest.revision,
                payloadSha256 = snapshot.manifest.payloadSha256,
                evaluationDate = evaluationDate,
                candidates = emptyList(),
                nextCursor = null,
                examinedCount = 0,
                evaluationsUsed = 0,
                reasons = buildList {
                    add(ReasonCode.SEARCH_COMPLETE)
                    add(ReasonCode.SEARCH_NO_ELIGIBLE_CANDIDATES)
                    if (boundaryOnlyQuery) add(ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED)
                },
                limitations = persistentLimitations,
            )
        }

        while (index <= indexRange.last) {
            if (evaluationsUsed >= query.maxEvaluations) {
                moreRemain = true
                break
            }
            if (candidates.size >= query.pageSize) {
                moreRemain = true
                break
            }
            val frequency = gridPoint(iterationGrid, index) ?: return emptyPage(
                query,
                snapshot,
                SearchStatus.INVALID_QUERY,
                listOf(ReasonCode.SEARCH_RANGE_OVERFLOW),
            )
            val request = SimplexEvaluationRequest(
                context = query.context,
                operator = query.operator,
                adapter = query.adapter,
                intent = ChannelIntent(
                    simplex = true,
                    rxHz = frequency,
                    txHz = frequency,
                    emission = query.emission,
                    application = query.application,
                    radioMode = query.radioMode,
                ),
            )
            val result = evaluate(request, snapshot)
            examinedCount++
            evaluationsUsed++
            lastExamined = frequency
            if (result.eligibility == SuggestionEligibility.ELIGIBLE) {
                candidates += SimplexCandidate(frequency, result)
            }
            if (index == indexRange.last) {
                index += BigInteger.ONE
                moreRemain = false
                break
            }
            index += BigInteger.ONE
            moreRemain = true
        }

        val rangeExhausted = index > indexRange.last
        val budgetExhausted = !rangeExhausted && evaluationsUsed >= query.maxEvaluations
        val reasons = mutableListOf<ReasonCode>()
        if (boundaryOnlyQuery) reasons += ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED
        val status: SearchStatus
        val nextCursor: SimplexSearchCursor?
        when {
            rangeExhausted -> {
                status = SearchStatus.COMPLETE
                nextCursor = null
                reasons += ReasonCode.SEARCH_COMPLETE
                if (candidates.isEmpty()) {
                    reasons += ReasonCode.SEARCH_NO_ELIGIBLE_CANDIDATES
                }
            }
            candidates.isNotEmpty() -> {
                status = SearchStatus.CONTINUABLE
                nextCursor = SimplexSearchCursor(
                    bindingFingerprint = fingerprint,
                    lastExaminedHz = lastExamined ?: error("cursor requires examined point"),
                )
                reasons += ReasonCode.SEARCH_CONTINUABLE
                if (budgetExhausted) reasons += ReasonCode.SEARCH_BUDGET_EXHAUSTED
            }
            budgetExhausted -> {
                status = SearchStatus.PARTIAL
                nextCursor = SimplexSearchCursor(
                    bindingFingerprint = fingerprint,
                    lastExaminedHz = lastExamined ?: error("cursor requires examined point"),
                )
                reasons += ReasonCode.SEARCH_PARTIAL_BUDGET
                reasons += ReasonCode.SEARCH_BUDGET_EXHAUSTED
            }
            else -> {
                status = SearchStatus.CONTINUABLE
                nextCursor = SimplexSearchCursor(
                    bindingFingerprint = fingerprint,
                    lastExaminedHz = lastExamined ?: error("cursor requires examined point"),
                )
                reasons += ReasonCode.SEARCH_CONTINUABLE
            }
        }

        return CandidatePage(
            status = status,
            rulesetId = snapshot.manifest.rulesetId,
            rulesetRevision = snapshot.manifest.revision,
            payloadSha256 = snapshot.manifest.payloadSha256,
            evaluationDate = evaluationDate,
            candidates = candidates,
            nextCursor = nextCursor,
            examinedCount = examinedCount,
            evaluationsUsed = evaluationsUsed,
            reasons = reasons.distinct().sortedBy { it.ordinal },
            limitations = persistentLimitations,
        )
    }

    private fun emptyPage(
        query: SimplexSuggestQuery,
        snapshot: PolicySnapshot,
        status: SearchStatus,
        reasons: List<ReasonCode>,
    ): CandidatePage = CandidatePage(
        status = status,
        rulesetId = snapshot.manifest.rulesetId,
        rulesetRevision = snapshot.manifest.revision,
        payloadSha256 = snapshot.manifest.payloadSha256,
        evaluationDate = query.context.evaluationDate,
        candidates = emptyList(),
        nextCursor = null,
        examinedCount = 0,
        evaluationsUsed = 0,
        reasons = reasons.distinct().sortedBy { it.ordinal },
        limitations = persistentLimitations,
    )

    private enum class FrequencyMatch { NONE, INTERVAL, BOUNDARY_UNRESOLVED }

    private enum class Tri { TRUE, FALSE, UNKNOWN }

    private enum class MatchKind { NOT_APPLICABLE, APPLIED, POTENTIAL_UNKNOWN, RESTRICTED }

    private data class RuleMatch(
        val kind: MatchKind,
        val unknownReason: ReasonCode? = null,
    )

    private enum class DimOutcome { PASS, DENY, RESTRICTED, UNKNOWN, OUTSIDE_SCOPE, NOT_APPLICABLE }

    private data class DimensionEvaluation(
        val outcome: DimOutcome,
        val findings: List<PolicyFinding>,
    )

    private data class PolicyAssessment(
        val status: CoverageStatus,
        val reasons: List<ReasonCode>,
    )

    private data class CoverageSelection(
        val status: CoverageStatus,
        val matched: List<CoverageDeclaration>,
        val reasons: List<ReasonCode>,
        val independentMatched: List<CoverageDeclaration> = emptyList(),
    )

    private fun validateIntent(intent: ChannelIntent): List<ReasonCode> {
        val reasons = mutableListOf<ReasonCode>()
        if (!intent.simplex) {
            reasons += ReasonCode.INPUT_UNSUPPORTED_OPERATION
        }
        if (intent.rxHz <= 0L) reasons += ReasonCode.INPUT_INVALID_FREQUENCY
        if (intent.txHz == null) {
            reasons += ReasonCode.INPUT_SIMPLEX_RX_TX_MISMATCH
        } else {
            if (intent.txHz <= 0L) reasons += ReasonCode.INPUT_INVALID_FREQUENCY
            if (intent.simplex && intent.txHz != intent.rxHz) {
                reasons += ReasonCode.INPUT_SIMPLEX_RX_TX_MISMATCH
            }
        }
        return reasons.distinct().sortedBy { it.ordinal }
    }

    private fun assessPolicy(
        snapshot: PolicySnapshot,
        context: EvaluationContext,
    ): PolicyAssessment {
        val manifest = snapshot.manifest
        if (context.purpose == EvaluationPurpose.LIVE) {
            val trustedProduction = SimplexPolicyLoader.isProductionSnapshotIntact(snapshot) &&
                snapshot.activation == PolicyActivation.PRODUCTION &&
                manifest.releaseChannel == PolicyReleaseChannel.PRODUCTION
            if (!trustedProduction) {
                return PolicyAssessment(
                    CoverageStatus.PACKAGE_UNAVAILABLE,
                    listOf(ReasonCode.POLICY_UNAVAILABLE_TEST_ONLY),
                )
            }
        }
        if (manifest.qualificationStatus == PolicyQualificationStatus.RESEARCH) {
            return PolicyAssessment(CoverageStatus.RESEARCH_ONLY, listOf(ReasonCode.POLICY_RESEARCH_ONLY))
        }
        if (manifest.qualificationStatus == PolicyQualificationStatus.UNQUALIFIED) {
            return PolicyAssessment(CoverageStatus.NOT_QUALIFIED, listOf(ReasonCode.POLICY_NOT_QUALIFIED))
        }
        if (manifest.editorialStatus == PolicyEditorialStatus.WITHDRAWN) {
            return PolicyAssessment(CoverageStatus.WITHDRAWN, listOf(ReasonCode.POLICY_WITHDRAWN))
        }
        if (manifest.editorialStatus == PolicyEditorialStatus.STALE) {
            return PolicyAssessment(CoverageStatus.STALE, listOf(ReasonCode.POLICY_EDITORIAL_STALE))
        }
        if (context.evaluationDate < manifest.effectiveFrom) {
            return PolicyAssessment(
                CoverageStatus.NOT_YET_EFFECTIVE,
                listOf(ReasonCode.POLICY_NOT_YET_EFFECTIVE),
            )
        }
        if (manifest.effectiveTo != null && context.evaluationDate > manifest.effectiveTo) {
            return PolicyAssessment(
                CoverageStatus.EFFECTIVE_ENDED,
                listOf(ReasonCode.POLICY_EFFECTIVE_PERIOD_ENDED),
            )
        }
        if (context.evaluationDate > manifest.reviewDueAt) {
            return PolicyAssessment(CoverageStatus.STALE, listOf(ReasonCode.POLICY_REVIEW_OVERDUE))
        }
        return PolicyAssessment(CoverageStatus.CURRENT_QUALIFIED, emptyList())
    }

    private fun buildCredentialContext(
        operator: OperatorContextSnapshot?,
        evaluationDate: LocalDate,
    ): CredentialContextOutcome {
        if (operator == null) {
            return CredentialContextOutcome(
                confidence = CredentialConfidence.MISSING,
                credentialSufficient = false,
                contextSufficient = false,
                reasons = listOf(
                    ReasonCode.CONTEXT_MISSING,
                    ReasonCode.CREDENTIAL_MISSING,
                ),
                relevantQualifications = emptyList(),
            )
        }
        val reasons = mutableListOf<ReasonCode>()
        if (operator.issuingJurisdictionId.isNullOrBlank() ||
            operator.operatingJurisdictionId.isNullOrBlank()
        ) {
            reasons += ReasonCode.CONTEXT_MISSING
        }
        when (operator.presence) {
            OperatingPresence.UNKNOWN -> reasons += ReasonCode.CONTEXT_PRESENCE_UNKNOWN
            OperatingPresence.DOMESTIC -> reasons += ReasonCode.CONTEXT_DECLARED_DOMESTIC
            OperatingPresence.VISITOR -> reasons += ReasonCode.CONTEXT_DECLARED_VISITOR
        }
        when (operator.stationAuthorization) {
            StationAuthorizationStatus.UNKNOWN ->
                reasons += ReasonCode.CONTEXT_STATION_AUTHORIZATION_UNKNOWN
            StationAuthorizationStatus.DECLARED_NOT_CURRENT ->
                reasons += ReasonCode.CONTEXT_STATION_AUTHORIZATION_NOT_CURRENT
            StationAuthorizationStatus.DECLARED_CURRENT -> Unit
        }
        val contextSufficient = !operator.issuingJurisdictionId.isNullOrBlank() &&
            !operator.operatingJurisdictionId.isNullOrBlank() &&
            operator.presence != OperatingPresence.UNKNOWN &&
            operator.stationAuthorization == StationAuthorizationStatus.DECLARED_CURRENT

        val confidence: CredentialConfidence
        val credentialReason: ReasonCode
        if (operator.qualifications.isEmpty()) {
            confidence = CredentialConfidence.MISSING
            credentialReason = ReasonCode.CREDENTIAL_MISSING
        } else {
            val declarations = operator.qualifications
            val grouped = declarations.groupBy { it.ref }
            val hasConflict = grouped.values.any { group ->
                val statuses = group.map { evaluateQualificationDeclaration(it, evaluationDate) }.toSet()
                Tri.TRUE in statuses && Tri.FALSE in statuses
            }
            val usableGroups = grouped.values.filter { group ->
                val statuses = group.map { evaluateQualificationDeclaration(it, evaluationDate) }
                statuses.isNotEmpty() && statuses.all { it == Tri.TRUE }
            }
            val verifiedUsable = usableGroups.any { group ->
                group.any {
                    it.evidenceKind == EvidenceKind.VERIFIED &&
                        it.status == CredentialStatus.VERIFIED_VALID
                }
            }
            val declaredUsable = usableGroups.any { group ->
                group.any {
                    it.evidenceKind == EvidenceKind.DECLARED &&
                        it.status == CredentialStatus.DECLARED_VALID
                }
            }
            val effectivelyExpired = declarations.any { declaration ->
                declaration.status == CredentialStatus.EXPIRED ||
                    (declaration.status in setOf(
                        CredentialStatus.DECLARED_VALID,
                        CredentialStatus.VERIFIED_VALID,
                    ) &&
                        declaration.validity is ValidityKnowledge.Until &&
                        evaluationDate > declaration.validity.date)
            }
            when {
                hasConflict -> {
                    confidence = CredentialConfidence.UNKNOWN
                    credentialReason = ReasonCode.CREDENTIAL_DECLARATION_CONFLICT
                }
                verifiedUsable -> {
                    confidence = CredentialConfidence.VERIFIED
                    credentialReason = ReasonCode.CREDENTIAL_VERIFIED_VALID
                }
                declaredUsable -> {
                    confidence = CredentialConfidence.DECLARED
                    credentialReason = ReasonCode.CREDENTIAL_DECLARED_VALID
                }
                effectivelyExpired -> {
                    confidence = CredentialConfidence.EXPIRED
                    credentialReason = ReasonCode.CREDENTIAL_EXPIRED
                }
                declarations.any { it.status == CredentialStatus.INVALID } -> {
                    confidence = CredentialConfidence.INVALID
                    credentialReason = ReasonCode.CREDENTIAL_INVALID
                }
                declarations.any { it.evidenceKind == EvidenceKind.INFERRED } -> {
                    confidence = CredentialConfidence.INFERRED
                    credentialReason = ReasonCode.CREDENTIAL_INFERRED_ONLY
                }
                else -> {
                    confidence = CredentialConfidence.UNKNOWN
                    credentialReason = ReasonCode.CREDENTIAL_UNKNOWN
                }
            }
        }
        reasons += credentialReason
        val credentialSufficient = confidence == CredentialConfidence.DECLARED ||
            confidence == CredentialConfidence.VERIFIED
        val relevant = operator.qualifications
            .map { it.ref }
            .distinct()
            .sortedWith(compareBy({ it.issuerJurisdictionId }, { it.qualificationId }))
        return CredentialContextOutcome(
            confidence = confidence,
            credentialSufficient = credentialSufficient,
            contextSufficient = contextSufficient,
            reasons = reasons.distinct().sortedBy { it.ordinal },
            relevantQualifications = relevant,
        )
    }

    private fun evaluateQualificationDeclaration(
        declaration: QualificationDeclaration,
        evaluationDate: LocalDate,
    ): Tri {
        when (declaration.status) {
            CredentialStatus.EXPIRED, CredentialStatus.INVALID -> return Tri.FALSE
            CredentialStatus.UNKNOWN -> return Tri.UNKNOWN
            CredentialStatus.DECLARED_VALID -> {
                if (declaration.evidenceKind != EvidenceKind.DECLARED) return Tri.UNKNOWN
            }
            CredentialStatus.VERIFIED_VALID -> {
                if (declaration.evidenceKind != EvidenceKind.VERIFIED) return Tri.UNKNOWN
            }
        }
        val evidenceAsOf = declaration.evidenceAsOf
        if (evidenceAsOf != null && evidenceAsOf > evaluationDate) return Tri.UNKNOWN
        return when (val validity = declaration.validity) {
            ValidityKnowledge.Indeterminate -> Tri.TRUE
            is ValidityKnowledge.Until -> if (evaluationDate > validity.date) Tri.FALSE else Tri.TRUE
            ValidityKnowledge.Unknown -> Tri.UNKNOWN
        }
    }

    private fun evaluateQualificationRef(
        ref: QualificationRef,
        operator: OperatorContextSnapshot?,
        evaluationDate: LocalDate,
    ): Tri {
        if (operator == null) return Tri.UNKNOWN
        // An empty qualification set is a missing qualification context, not
        // proof that the operator is known to lack the required class.
        if (operator.qualifications.isEmpty()) return Tri.UNKNOWN
        val matches = operator.qualifications.filter {
            it.issuerJurisdictionId == ref.issuerJurisdictionId &&
                it.qualificationId == ref.qualificationId
        }
        // Non-empty declarations for other classes are a confirmed mismatch.
        if (matches.isEmpty()) return Tri.FALSE
        val truths = matches.map { evaluateQualificationDeclaration(it, evaluationDate) }
        // Contradictory or unresolved declarations for the same issuer/class
        // stay UNKNOWN; TRUE never wins over a simultaneous FALSE/UNKNOWN.
        return when {
            truths.all { it == Tri.TRUE } -> Tri.TRUE
            truths.all { it == Tri.FALSE } -> Tri.FALSE
            else -> Tri.UNKNOWN
        }
    }

    private fun evaluateQualificationRequirement(
        requirement: QualificationRequirement,
        operator: OperatorContextSnapshot?,
        evaluationDate: LocalDate,
    ): Tri = when (requirement) {
        QualificationRequirement.Unrestricted -> Tri.TRUE
        is QualificationRequirement.AnyOf -> {
            val truths = requirement.refs.map { evaluateQualificationRef(it, operator, evaluationDate) }
            when {
                Tri.TRUE in truths -> Tri.TRUE
                truths.all { it == Tri.FALSE } -> Tri.FALSE
                else -> Tri.UNKNOWN
            }
        }
        is QualificationRequirement.AllOf -> {
            val truths = requirement.refs.map { evaluateQualificationRef(it, operator, evaluationDate) }
            when {
                Tri.FALSE in truths -> Tri.FALSE
                truths.all { it == Tri.TRUE } -> Tri.TRUE
                else -> Tri.UNKNOWN
            }
        }
    }

    private fun evaluateTerritory(
        condition: TerritorialCondition,
        operator: OperatorContextSnapshot?,
    ): Tri {
        if (operator == null) return Tri.UNKNOWN
        return when (condition) {
            TerritorialCondition.ANY -> Tri.TRUE
            TerritorialCondition.DOMESTIC -> when {
                operator.presence == OperatingPresence.UNKNOWN -> Tri.UNKNOWN
                operator.presence != OperatingPresence.DOMESTIC -> Tri.FALSE
                operator.issuingJurisdictionId == null || operator.operatingJurisdictionId == null ->
                    Tri.UNKNOWN
                operator.issuingJurisdictionId == operator.operatingJurisdictionId -> Tri.TRUE
                else -> Tri.FALSE
            }
            TerritorialCondition.VISITOR -> when (operator.presence) {
                OperatingPresence.UNKNOWN -> Tri.UNKNOWN
                OperatingPresence.VISITOR -> Tri.TRUE
                OperatingPresence.DOMESTIC -> Tri.FALSE
            }
        }
    }

    private fun evaluateConditions(
        conditions: Set<String>,
        operator: OperatorContextSnapshot?,
    ): Tri {
        if (conditions.isEmpty()) return Tri.TRUE
        if (operator == null) return Tri.UNKNOWN
        val truths = conditions.map { condition ->
            when (operator.declaredConditions[condition]) {
                true -> Tri.TRUE
                false -> Tri.FALSE
                null -> Tri.UNKNOWN
            }
        }
        return when {
            Tri.FALSE in truths -> Tri.FALSE
            Tri.UNKNOWN in truths -> Tri.UNKNOWN
            else -> Tri.TRUE
        }
    }

    private fun matchSubarea(required: String?, actual: String?): Tri = when {
        required == null -> Tri.TRUE
        actual == null -> Tri.UNKNOWN
        required == actual -> Tri.TRUE
        else -> Tri.FALSE
    }

    private fun computeRuleMatch(
        rule: PolicyRule,
        intent: ChannelIntent,
        operator: OperatorContextSnapshot?,
        evaluationDate: LocalDate,
    ): RuleMatch {
        if (operator == null) return RuleMatch(MatchKind.NOT_APPLICABLE)
        val scope = rule.scope
        if (scope.jurisdictionId != operator.operatingJurisdictionId) return RuleMatch(MatchKind.NOT_APPLICABLE)
        if (scope.frequencyIntervalsHz.none { it.contains(intent.rxHz) }) {
            return RuleMatch(MatchKind.NOT_APPLICABLE)
        }
        if (intent.emission !in scope.modes) return RuleMatch(MatchKind.NOT_APPLICABLE)
        if (intent.application !in scope.applications) return RuleMatch(MatchKind.NOT_APPLICABLE)

        when (matchSubarea(scope.subareaId, operator.subareaId)) {
            Tri.FALSE -> return RuleMatch(MatchKind.NOT_APPLICABLE)
            Tri.UNKNOWN -> return RuleMatch(
                MatchKind.POTENTIAL_UNKNOWN,
                ReasonCode.NORMATIVE_TERRITORY_UNKNOWN,
            )
            Tri.TRUE -> Unit
        }
        when (evaluateQualificationRequirement(scope.qualificationRequirement, operator, evaluationDate)) {
            Tri.FALSE -> return RuleMatch(MatchKind.NOT_APPLICABLE)
            Tri.UNKNOWN -> return RuleMatch(
                MatchKind.POTENTIAL_UNKNOWN,
                ReasonCode.NORMATIVE_QUALIFICATION_UNKNOWN,
            )
            Tri.TRUE -> Unit
        }
        when (evaluateTerritory(scope.territorialCondition, operator)) {
            Tri.FALSE -> return RuleMatch(MatchKind.NOT_APPLICABLE)
            Tri.UNKNOWN -> return RuleMatch(
                MatchKind.POTENTIAL_UNKNOWN,
                ReasonCode.NORMATIVE_TERRITORY_UNKNOWN,
            )
            Tri.TRUE -> Unit
        }
        when (evaluateConditions(scope.requiredConditions, operator)) {
            Tri.FALSE -> {
                val restricts = rule.effect == RuleEffect.REQUIRE ||
                    (rule.dimension == RuleDimension.ADVICE &&
                        rule.effect in setOf(RuleEffect.CALLING, RuleEffect.PRIORITY, RuleEffect.AVOID))
                if (restricts) {
                    return if (rule.dependsOnFootprint) {
                        RuleMatch(
                            MatchKind.POTENTIAL_UNKNOWN,
                            ReasonCode.NORMATIVE_FOOTPRINT_DEPENDENT_UNKNOWN,
                        )
                    } else {
                        RuleMatch(MatchKind.RESTRICTED)
                    }
                }
                return RuleMatch(MatchKind.NOT_APPLICABLE)
            }
            Tri.UNKNOWN -> return RuleMatch(
                MatchKind.POTENTIAL_UNKNOWN,
                ReasonCode.NORMATIVE_CONDITION_UNKNOWN,
            )
            Tri.TRUE -> Unit
        }
        if (rule.dependsOnFootprint) {
            return RuleMatch(
                MatchKind.POTENTIAL_UNKNOWN,
                ReasonCode.NORMATIVE_FOOTPRINT_DEPENDENT_UNKNOWN,
            )
        }
        return RuleMatch(MatchKind.APPLIED)
    }

    private fun evaluateDimension(
        dimension: RuleDimension,
        snapshot: PolicySnapshot,
        intent: ChannelIntent,
        operator: OperatorContextSnapshot?,
        evaluationDate: LocalDate,
        selection: CoverageSelection,
        boundaryUnresolved: Boolean = false,
    ): DimensionEvaluation {
        val dimensionCoverage = selection.matched.filter { dimension in it.dimensions }
        if (dimensionCoverage.isEmpty()) {
            val coverageSources = selection.matched.flatMap { it.sourceRefs }.distinct().sorted()
            return DimensionEvaluation(
                outcome = DimOutcome.UNKNOWN,
                findings = listOf(
                    PolicyFinding(
                        dimension = dimension,
                        status = FindingStatus.UNKNOWN,
                        reasonCode = if (boundaryUnresolved) {
                            ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED
                        } else {
                            ReasonCode.COVERAGE_MISSING_DIMENSION
                        },
                        sourceRefs = coverageSources,
                    ),
                ),
            )
        }
        if (dimension == RuleDimension.RASTER &&
            selection.matched.any { it.rasterApplicability == RasterApplicability.UNRESOLVED }
        ) {
            val coverageSources = dimensionCoverage.flatMap { it.sourceRefs }.distinct().sorted()
            return DimensionEvaluation(
                outcome = DimOutcome.UNKNOWN,
                findings = listOf(
                    PolicyFinding(
                        dimension = dimension,
                        status = FindingStatus.UNKNOWN,
                        reasonCode = if (boundaryUnresolved) {
                            ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED
                        } else {
                            ReasonCode.NORMATIVE_RASTER_APPLICABILITY_UNKNOWN
                        },
                        sourceRefs = coverageSources,
                    ),
                ),
            )
        }
        val hasExhaustive = dimensionCoverage.any { it.completeness == CoverageCompleteness.EXHAUSTIVE }
        val positiveCoverageSupported = if (boundaryUnresolved) {
            selection.independentMatched
                .filter { dimension in it.dimensions }
                .any { it.completeness == CoverageCompleteness.EXHAUSTIVE }
        } else {
            hasExhaustive
        }
        val coverageSources = dimensionCoverage.flatMap { it.sourceRefs }.distinct().sorted()
        val rules = snapshot.rules.filter { it.dimension == dimension }.sortedBy { it.id }
        val matches = rules.associate { rule ->
            rule.id to computeRuleMatch(rule, intent, operator, evaluationDate)
        }

        val suppressed = mutableSetOf<String>()
        val unresolved = mutableMapOf<String, MutableList<PolicyRule>>()
        rules.forEach { rule ->
            val relationMatch = matches.getValue(rule.id)
            rule.relations.forEach { relation ->
                val target = rules.firstOrNull { it.id == relation.targetRuleId } ?: return@forEach
                val targetMatch = matches.getValue(target.id)
                if (targetMatch.kind == MatchKind.NOT_APPLICABLE) return@forEach
                when (relationMatch.kind) {
                    MatchKind.APPLIED -> suppressed += target.id
                    MatchKind.POTENTIAL_UNKNOWN ->
                        unresolved.getOrPut(target.id) { mutableListOf() } += rule
                    MatchKind.RESTRICTED, MatchKind.NOT_APPLICABLE -> Unit
                }
            }
        }

        val rawFindings = mutableListOf<PolicyFinding>()
        val appliedRules = mutableListOf<PolicyRule>()
        val requireRestricted = mutableListOf<PolicyRule>()
        val potentialUnknown = mutableListOf<Pair<PolicyRule, ReasonCode>>()
        val exceptionUnknown = mutableListOf<PolicyFinding>()

        rules.forEach { rule ->
            val match = matches.getValue(rule.id)
            if (match.kind == MatchKind.NOT_APPLICABLE) return@forEach
            if (rule.id in suppressed) return@forEach
            val unresolvedRelations = unresolved[rule.id]
            if (!unresolvedRelations.isNullOrEmpty()) {
                val related = listOf(rule) + unresolvedRelations
                exceptionUnknown += PolicyFinding(
                    dimension = dimension,
                    status = FindingStatus.UNKNOWN,
                    reasonCode = ReasonCode.NORMATIVE_EXCEPTION_UNKNOWN,
                    ruleIds = related.map { it.id },
                    sourceRefs = related.flatMap { it.sourceRefs },
                    binding = rule.binding,
                )
            } else {
                when (match.kind) {
                    MatchKind.APPLIED -> appliedRules += rule
                    MatchKind.RESTRICTED -> requireRestricted += rule
                    MatchKind.POTENTIAL_UNKNOWN -> potentialUnknown += rule to
                        (match.unknownReason ?: ReasonCode.NORMATIVE_CONDITION_UNKNOWN)
                    MatchKind.NOT_APPLICABLE -> Unit
                }
            }
        }
        rawFindings += exceptionUnknown

        requireRestricted.forEach { rule ->
            rawFindings += PolicyFinding(
                dimension = dimension,
                status = FindingStatus.RESTRICTED,
                reasonCode = ReasonCode.NORMATIVE_CONDITION_NOT_SATISFIED,
                ruleIds = listOf(rule.id),
                sourceRefs = rule.sourceRefs,
                binding = rule.binding,
            )
        }
        potentialUnknown.forEach { (rule, reason) ->
            rawFindings += PolicyFinding(
                dimension = dimension,
                status = FindingStatus.UNKNOWN,
                reasonCode = reason,
                ruleIds = listOf(rule.id),
                sourceRefs = rule.sourceRefs,
                binding = rule.binding,
            )
        }

        val appliedAllows = mutableListOf<PolicyRule>()
        val appliedDenies = mutableListOf<PolicyRule>()
        val requirePassed = mutableListOf<PolicyRule>()
        val rasterSatisfied = mutableListOf<PolicyRule>()
        val rasterFailed = mutableListOf<PolicyRule>()

        if (dimension == RuleDimension.RASTER) {
            val rasterRequirements = appliedRules.filter {
                it.effect == RuleEffect.REQUIRE && it.nominalRaster != null
            }
            val distinctRasters = rasterRequirements.mapNotNull { it.nominalRaster }.distinct()
            if (distinctRasters.size > 1) {
                rawFindings += PolicyFinding(
                    dimension = dimension,
                    status = FindingStatus.CONFLICT,
                    reasonCode = ReasonCode.NORMATIVE_RASTER_CONFLICT,
                    ruleIds = rasterRequirements.map { it.id },
                    sourceRefs = rasterRequirements.flatMap { it.sourceRefs },
                    binding = BindingForce.BINDING,
                )
            } else {
                rasterRequirements.forEach { rule ->
                    val raster = rule.nominalRaster!!
                    if (raster.contains(intent.rxHz)) {
                        rasterSatisfied += rule
                    } else {
                        rasterFailed += rule
                    }
                }
                appliedRules.filter { it.effect != RuleEffect.REQUIRE || it.nominalRaster == null }
                    .forEach { rule ->
                        when (rule.effect) {
                            RuleEffect.ALLOW -> appliedAllows += rule
                            RuleEffect.DENY -> appliedDenies += rule
                            RuleEffect.REQUIRE -> requirePassed += rule
                            else -> Unit
                        }
                    }
            }
        } else {
            appliedRules.forEach { rule ->
                when (rule.effect) {
                    RuleEffect.ALLOW -> appliedAllows += rule
                    RuleEffect.DENY -> appliedDenies += rule
                    RuleEffect.REQUIRE -> requirePassed += rule
                    else -> Unit
                }
            }
        }

        val canConflict = !boundaryUnresolved || positiveCoverageSupported
        if (appliedAllows.isNotEmpty() && appliedDenies.isNotEmpty() && canConflict) {
            val involved = appliedAllows + appliedDenies
            rawFindings += PolicyFinding(
                dimension = dimension,
                status = FindingStatus.CONFLICT,
                reasonCode = ReasonCode.NORMATIVE_CONFLICT,
                ruleIds = involved.map { it.id },
                sourceRefs = involved.flatMap { it.sourceRefs },
                binding = BindingForce.BINDING,
            )
        } else {
            if (appliedAllows.isNotEmpty()) {
                if (!positiveCoverageSupported) {
                    rawFindings += PolicyFinding(
                        dimension = dimension,
                        status = FindingStatus.UNKNOWN,
                        reasonCode = if (boundaryUnresolved) {
                            ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED
                        } else {
                            ReasonCode.COVERAGE_INSUFFICIENT_FOR_POSITIVE
                        },
                        ruleIds = appliedAllows.map { it.id },
                        sourceRefs = appliedAllows.flatMap { it.sourceRefs },
                        binding = BindingForce.BINDING,
                    )
                } else {
                    appliedAllows.forEach { rule ->
                        rawFindings += PolicyFinding(
                            dimension = dimension,
                            status = FindingStatus.PASS,
                            reasonCode = ReasonCode.NORMATIVE_ALLOW_RULE,
                            ruleIds = listOf(rule.id),
                            sourceRefs = rule.sourceRefs,
                            binding = rule.binding,
                        )
                    }
                }
            }
            appliedDenies.forEach { rule ->
                rawFindings += PolicyFinding(
                    dimension = dimension,
                    status = FindingStatus.DENY,
                    reasonCode = ReasonCode.NORMATIVE_DENY_RULE,
                    ruleIds = listOf(rule.id),
                    sourceRefs = rule.sourceRefs,
                    binding = rule.binding,
                )
            }
        }
        requirePassed.forEach { rule ->
            rawFindings += if (boundaryUnresolved && !positiveCoverageSupported) {
                PolicyFinding(
                    dimension = dimension,
                    status = FindingStatus.UNKNOWN,
                    reasonCode = ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED,
                    ruleIds = listOf(rule.id),
                    sourceRefs = rule.sourceRefs,
                    binding = rule.binding,
                )
            } else {
                PolicyFinding(
                    dimension = dimension,
                    status = FindingStatus.PASS,
                    reasonCode = ReasonCode.NORMATIVE_CONDITION_SATISFIED,
                    ruleIds = listOf(rule.id),
                    sourceRefs = rule.sourceRefs,
                    binding = rule.binding,
                )
            }
        }
        rasterSatisfied.forEach { rule ->
            rawFindings += if (boundaryUnresolved && !positiveCoverageSupported) {
                PolicyFinding(
                    dimension = dimension,
                    status = FindingStatus.UNKNOWN,
                    reasonCode = ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED,
                    ruleIds = listOf(rule.id),
                    sourceRefs = rule.sourceRefs,
                    binding = rule.binding,
                )
            } else {
                PolicyFinding(
                    dimension = dimension,
                    status = FindingStatus.PASS,
                    reasonCode = ReasonCode.NORMATIVE_RASTER_SATISFIED,
                    ruleIds = listOf(rule.id),
                    sourceRefs = rule.sourceRefs,
                    binding = rule.binding,
                )
            }
        }
        rasterFailed.forEach { rule ->
            rawFindings += PolicyFinding(
                dimension = dimension,
                status = FindingStatus.DENY,
                reasonCode = ReasonCode.NORMATIVE_RASTER_NOT_SATISFIED,
                ruleIds = listOf(rule.id),
                sourceRefs = rule.sourceRefs,
                binding = rule.binding,
            )
        }

        if (rawFindings.isEmpty()) {
            if (boundaryUnresolved) {
                rawFindings += PolicyFinding(
                    dimension = dimension,
                    status = FindingStatus.UNKNOWN,
                    reasonCode = ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED,
                    sourceRefs = coverageSources,
                )
            } else if (!hasExhaustive) {
                rawFindings += PolicyFinding(
                    dimension = dimension,
                    status = FindingStatus.UNKNOWN,
                    reasonCode = ReasonCode.COVERAGE_CURRENT_PARTIAL,
                    sourceRefs = coverageSources,
                )
            } else {
                val semantics = dimensionCoverage.map { it.absenceSemantics }.distinct()
                if (semantics.size == 1 && semantics.single() == AbsenceSemantics.DENY) {
                    rawFindings += PolicyFinding(
                        dimension = dimension,
                        status = FindingStatus.DENY,
                        reasonCode = ReasonCode.NORMATIVE_NO_RULE_IN_EXHAUSTIVE_SCOPE,
                        sourceRefs = coverageSources,
                        binding = BindingForce.BINDING,
                    )
                } else {
                    rawFindings += PolicyFinding(
                        dimension = dimension,
                        status = FindingStatus.UNKNOWN,
                        reasonCode = ReasonCode.NORMATIVE_NO_APPLICABLE_RULE,
                        sourceRefs = coverageSources,
                    )
                }
            }
        }

        val outcome = when {
            rawFindings.any { it.status == FindingStatus.DENY } -> DimOutcome.DENY
            rawFindings.any { it.status == FindingStatus.CONFLICT } -> DimOutcome.UNKNOWN
            rawFindings.any { it.status == FindingStatus.UNKNOWN } -> DimOutcome.UNKNOWN
            rawFindings.any { it.status == FindingStatus.RESTRICTED } -> DimOutcome.RESTRICTED
            rawFindings.any { it.status == FindingStatus.PASS } -> DimOutcome.PASS
            else -> DimOutcome.UNKNOWN
        }
        return DimensionEvaluation(outcome, rawFindings)
    }

    private fun evaluateAdvice(
        snapshot: PolicySnapshot,
        intent: ChannelIntent,
        operator: OperatorContextSnapshot?,
        evaluationDate: LocalDate,
        inputValid: Boolean,
        policyStatus: CoverageStatus,
        coverageStatus: CoverageStatus,
        sourceRevisions: Map<String, String>,
    ): AdviceOutcome {
        val enabled = inputValid &&
            policyStatus == CoverageStatus.CURRENT_QUALIFIED &&
            coverageStatus in setOf(CoverageStatus.CURRENT_QUALIFIED, CoverageStatus.CURRENT_PARTIAL)
        if (!enabled) {
            return AdviceOutcome(
                kind = AdviceKind.UNKNOWN,
                findings = emptyList(),
                suppressesOrdinary = true,
                reasons = listOf(ReasonCode.ADVICE_UNKNOWN),
            )
        }
        val rules = snapshot.rules.filter { it.dimension == RuleDimension.ADVICE }.sortedBy { it.id }
        if (rules.isEmpty()) {
            return AdviceOutcome(
                kind = AdviceKind.ORDINARY,
                findings = emptyList(),
                suppressesOrdinary = false,
                reasons = listOf(ReasonCode.ADVICE_ORDINARY),
            )
        }
        val matches = rules.associate { rule ->
            rule.id to computeRuleMatch(rule, intent, operator, evaluationDate)
        }
        val suppressed = mutableSetOf<String>()
        val unresolved = mutableMapOf<String, MutableList<PolicyRule>>()
        rules.forEach { rule ->
            val relationMatch = matches.getValue(rule.id)
            rule.relations.forEach { relation ->
                val target = rules.firstOrNull { it.id == relation.targetRuleId } ?: return@forEach
                if (matches.getValue(target.id).kind == MatchKind.NOT_APPLICABLE) return@forEach
                when (relationMatch.kind) {
                    MatchKind.APPLIED -> suppressed += target.id
                    MatchKind.POTENTIAL_UNKNOWN ->
                        unresolved.getOrPut(target.id) { mutableListOf() } += rule
                    MatchKind.RESTRICTED, MatchKind.NOT_APPLICABLE -> Unit
                }
            }
        }
        val findings = mutableListOf<AdviceFinding>()
        rules.forEach { rule ->
            val match = matches.getValue(rule.id)
            if (match.kind == MatchKind.NOT_APPLICABLE || rule.id in suppressed) return@forEach
            val unresolvedRelations = unresolved[rule.id]
            if (!unresolvedRelations.isNullOrEmpty()) {
                val related = listOf(rule) + unresolvedRelations
                findings += AdviceFinding(
                    kind = AdviceKind.UNKNOWN,
                    binding = rule.binding,
                    reasonCode = ReasonCode.ADVICE_UNKNOWN,
                    ruleIds = related.map { it.id }.sorted(),
                    sourceRefs = related.flatMap { it.sourceRefs }.distinct().sorted(),
                    evidenceRevisions = evidenceRevisions(
                        related.flatMap { it.sourceRefs },
                        sourceRevisions,
                    ),
                )
            } else {
                when (match.kind) {
                    MatchKind.APPLIED -> {
                        val kind = when (rule.effect) {
                            RuleEffect.CALLING -> AdviceKind.CALLING
                            RuleEffect.PRIORITY -> AdviceKind.PRIORITY
                            RuleEffect.AVOID -> AdviceKind.AVOID
                            RuleEffect.RECOMMEND -> AdviceKind.RECOMMENDED
                            else -> AdviceKind.UNKNOWN
                        }
                        val reason = when (kind) {
                            AdviceKind.CALLING -> ReasonCode.ADVICE_CALLING
                            AdviceKind.PRIORITY -> ReasonCode.ADVICE_PRIORITY
                            AdviceKind.AVOID -> ReasonCode.ADVICE_AVOID
                            AdviceKind.RECOMMENDED -> ReasonCode.ADVICE_RECOMMEND
                            else -> ReasonCode.ADVICE_UNKNOWN
                        }
                        findings += AdviceFinding(
                            kind = kind,
                            binding = rule.binding,
                            reasonCode = reason,
                            ruleIds = listOf(rule.id),
                            sourceRefs = rule.sourceRefs.distinct().sorted(),
                            evidenceRevisions = evidenceRevisions(rule.sourceRefs, sourceRevisions),
                        )
                    }
                    MatchKind.POTENTIAL_UNKNOWN, MatchKind.RESTRICTED -> {
                        findings += AdviceFinding(
                            kind = AdviceKind.UNKNOWN,
                            binding = rule.binding,
                            reasonCode = if (match.kind == MatchKind.POTENTIAL_UNKNOWN) {
                                match.unknownReason ?: ReasonCode.ADVICE_UNKNOWN
                            } else {
                                ReasonCode.ADVICE_UNKNOWN
                            },
                            ruleIds = listOf(rule.id),
                            sourceRefs = rule.sourceRefs.distinct().sorted(),
                            evidenceRevisions = evidenceRevisions(rule.sourceRefs, sourceRevisions),
                        )
                    }
                    MatchKind.NOT_APPLICABLE -> Unit
                }
            }
        }
        val normalized = normalizeAdviceFindings(findings)
        val kind = when {
            normalized.any { it.kind == AdviceKind.UNKNOWN } -> AdviceKind.UNKNOWN
            normalized.any { it.kind == AdviceKind.AVOID } -> AdviceKind.AVOID
            normalized.any { it.kind == AdviceKind.PRIORITY } -> AdviceKind.PRIORITY
            normalized.any { it.kind == AdviceKind.CALLING } -> AdviceKind.CALLING
            normalized.any { it.kind == AdviceKind.RECOMMENDED } -> AdviceKind.RECOMMENDED
            else -> AdviceKind.ORDINARY
        }
        val suppressesOrdinary = when (kind) {
            AdviceKind.UNKNOWN, AdviceKind.AVOID, AdviceKind.PRIORITY -> true
            AdviceKind.CALLING -> intent.application != ApplicationPurpose.CALLING
            AdviceKind.ORDINARY, AdviceKind.RECOMMENDED -> false
        }
        val reasons = buildList {
            addAll(normalized.map { it.reasonCode })
            if (kind == AdviceKind.UNKNOWN) add(ReasonCode.ADVICE_UNKNOWN)
            if (normalized.isEmpty()) add(ReasonCode.ADVICE_ORDINARY)
        }.distinct().sortedBy { it.ordinal }
        return AdviceOutcome(
            kind = kind,
            findings = normalized,
            suppressesOrdinary = suppressesOrdinary,
            reasons = reasons,
        )
    }

    private fun pointFrequencyMatch(
        coverage: CoverageDeclaration,
        frequencyHz: Long,
    ): FrequencyMatch = when {
        frequencyHz in coverage.unresolvedBoundaryHz -> FrequencyMatch.BOUNDARY_UNRESOLVED
        coverage.frequencyIntervalsHz.any { it.contains(frequencyHz) } -> FrequencyMatch.INTERVAL
        else -> FrequencyMatch.NONE
    }

    private fun rangeFrequencyMatch(
        coverage: CoverageDeclaration,
        range: FrequencyInterval,
    ): FrequencyMatch {
        if (coverage.frequencyIntervalsHz.any { it.overlaps(range) }) return FrequencyMatch.INTERVAL
        if (coverage.unresolvedBoundaryHz.any { range.contains(it) }) {
            return FrequencyMatch.BOUNDARY_UNRESOLVED
        }
        return FrequencyMatch.NONE
    }

    private fun selectCoverage(
        snapshot: PolicySnapshot,
        operator: OperatorContextSnapshot?,
        evaluationDate: LocalDate,
        emission: EmissionClass,
        application: ApplicationPurpose,
        frequencyMatch: (CoverageDeclaration) -> FrequencyMatch,
    ): CoverageSelection {
        if (operator == null || operator.operatingJurisdictionId == null) {
            return CoverageSelection(
                CoverageStatus.UNKNOWN,
                emptyList(),
                listOf(ReasonCode.CONTEXT_MISSING),
            )
        }
        val operatingJurisdiction = operator.operatingJurisdictionId
        if (operatingJurisdiction !in snapshot.manifest.jurisdictionIds) {
            return CoverageSelection(
                CoverageStatus.OUTSIDE_SCOPE,
                emptyList(),
                listOf(ReasonCode.COVERAGE_OUTSIDE_SCOPE_JURISDICTION),
            )
        }
        val jurisdictionEntries = snapshot.coverage.filter {
            it.jurisdictionId == operatingJurisdiction
        }
        if (jurisdictionEntries.isEmpty()) {
            return CoverageSelection(
                CoverageStatus.OUTSIDE_SCOPE,
                emptyList(),
                listOf(ReasonCode.COVERAGE_OUTSIDE_SCOPE_JURISDICTION),
            )
        }
        val subareaEntries = jurisdictionEntries.filter {
            it.subareaId == null || it.subareaId == operator.subareaId
        }
        if (subareaEntries.isEmpty()) {
            val status = if (operator.subareaId == null) {
                CoverageStatus.UNKNOWN
            } else {
                CoverageStatus.OUTSIDE_SCOPE
            }
            return CoverageSelection(
                status,
                emptyList(),
                listOf(ReasonCode.COVERAGE_OUTSIDE_SCOPE_SUBAREA),
            )
        }
        val frequencyEntries = subareaEntries.map { it to frequencyMatch(it) }
            .filter { it.second != FrequencyMatch.NONE }
        if (frequencyEntries.isEmpty()) {
            return CoverageSelection(
                CoverageStatus.OUTSIDE_SCOPE,
                emptyList(),
                listOf(ReasonCode.COVERAGE_OUTSIDE_SCOPE_FREQUENCY),
            )
        }
        val modeEntries = frequencyEntries.filter { (entry, _) -> emission in entry.modes }
        if (modeEntries.isEmpty()) {
            return CoverageSelection(
                CoverageStatus.OUTSIDE_SCOPE,
                emptyList(),
                listOf(ReasonCode.COVERAGE_OUTSIDE_SCOPE_MODE),
            )
        }
        val applicationEntries = modeEntries.filter { (entry, _) -> application in entry.applications }
        if (applicationEntries.isEmpty()) {
            return CoverageSelection(
                CoverageStatus.OUTSIDE_SCOPE,
                emptyList(),
                listOf(ReasonCode.COVERAGE_OUTSIDE_SCOPE_APPLICATION),
            )
        }
        val territoryMatched = mutableListOf<Pair<CoverageDeclaration, FrequencyMatch>>()
        var anyTerritoryUnknown = false
        applicationEntries.forEach { pair ->
            val entry = pair.first
            when (evaluateTerritory(entry.territorialCondition, operator)) {
                Tri.TRUE -> territoryMatched += pair
                Tri.UNKNOWN -> anyTerritoryUnknown = true
                Tri.FALSE -> Unit
            }
        }
        if (territoryMatched.isEmpty()) {
            return if (anyTerritoryUnknown) {
                CoverageSelection(
                    CoverageStatus.UNKNOWN,
                    emptyList(),
                    listOf(ReasonCode.COVERAGE_TERRITORY_UNKNOWN),
                )
            } else {
                CoverageSelection(
                    CoverageStatus.OUTSIDE_SCOPE,
                    emptyList(),
                    listOf(ReasonCode.COVERAGE_OUTSIDE_SCOPE_TERRITORY),
                )
            }
        }
        val qualificationMatched = mutableListOf<Pair<CoverageDeclaration, FrequencyMatch>>()
        var anyQualificationUnknown = false
        territoryMatched.forEach { pair ->
            val entry = pair.first
            val selector = entry.qualificationSelector
            when (selector.kind) {
                QualificationSelectorKind.ANY -> qualificationMatched += pair
                QualificationSelectorKind.ANY_OF -> {
                    val truths = selector.refs.map {
                        evaluateQualificationRef(it, operator, evaluationDate)
                    }
                    when {
                        Tri.TRUE in truths -> qualificationMatched += pair
                        truths.all { it == Tri.FALSE } -> Unit
                        else -> anyQualificationUnknown = true
                    }
                }
            }
        }
        if (qualificationMatched.isEmpty()) {
            return if (anyQualificationUnknown) {
                CoverageSelection(
                    CoverageStatus.UNKNOWN,
                    emptyList(),
                    listOf(ReasonCode.COVERAGE_QUALIFICATION_UNKNOWN),
                )
            } else {
                CoverageSelection(
                    CoverageStatus.OUTSIDE_SCOPE,
                    emptyList(),
                    listOf(ReasonCode.COVERAGE_OUTSIDE_SCOPE_QUALIFICATION),
                )
            }
        }
        val matchedDeclarations = qualificationMatched.map { it.first }
        if (qualificationMatched.any { it.second == FrequencyMatch.BOUNDARY_UNRESOLVED }) {
            return CoverageSelection(
                CoverageStatus.UNKNOWN,
                matchedDeclarations,
                listOf(ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED),
                independentMatched = qualificationMatched
                    .filter { it.second == FrequencyMatch.INTERVAL }
                    .map { it.first },
            )
        }
        val partial = matchedDeclarations.any { it.completeness != CoverageCompleteness.EXHAUSTIVE }
        val status = if (partial) CoverageStatus.CURRENT_PARTIAL else CoverageStatus.CURRENT_QUALIFIED
        val reason = if (partial) ReasonCode.COVERAGE_CURRENT_PARTIAL else ReasonCode.COVERAGE_CURRENT_QUALIFIED
        return CoverageSelection(status, matchedDeclarations, listOf(reason))
    }

    private fun determineEligibility(
        inputValid: Boolean,
        policyStatus: CoverageStatus,
        coverageStatus: CoverageStatus,
        credentialContext: CredentialContextOutcome,
        configuration: ConfigurationOutcome,
        normativeSummary: NormativeSummary,
        advice: AdviceOutcome,
        operator: OperatorContextSnapshot?,
        intent: ChannelIntent,
    ): SuggestionEligibility {
        if (policyStatus in setOf(
                CoverageStatus.NOT_QUALIFIED,
                CoverageStatus.RESEARCH_ONLY,
                CoverageStatus.STALE,
                CoverageStatus.WITHDRAWN,
                CoverageStatus.NOT_YET_EFFECTIVE,
                CoverageStatus.EFFECTIVE_ENDED,
                CoverageStatus.PACKAGE_UNAVAILABLE,
            )
        ) {
            return SuggestionEligibility.UNAVAILABLE
        }
        if (policyStatus == CoverageStatus.OUTSIDE_SCOPE || coverageStatus == CoverageStatus.OUTSIDE_SCOPE) {
            return SuggestionEligibility.OUTSIDE_SCOPE
        }
        if (!inputValid) return SuggestionEligibility.NOT_ELIGIBLE

        val hardFailure = listOf(
            credentialContext.confidence == CredentialConfidence.EXPIRED ||
                credentialContext.confidence == CredentialConfidence.INVALID,
            operator?.stationAuthorization == StationAuthorizationStatus.DECLARED_NOT_CURRENT,
            configuration.status == ConfigurationStatus.UNSUPPORTED,
            normativeSummary == NormativeSummary.DENIED,
            normativeSummary == NormativeSummary.RESTRICTED,
            advice.kind == AdviceKind.PRIORITY || advice.kind == AdviceKind.AVOID,
            advice.kind == AdviceKind.CALLING && intent.application != ApplicationPurpose.CALLING,
        ).any { it }
        if (hardFailure) return SuggestionEligibility.NOT_ELIGIBLE
        if (coverageStatus == CoverageStatus.UNKNOWN) return SuggestionEligibility.NEEDS_INFORMATION

        val needsInformation = listOf(
            !credentialContext.credentialSufficient,
            !credentialContext.contextSufficient,
            configuration.status == ConfigurationStatus.UNKNOWN,
            normativeSummary == NormativeSummary.UNKNOWN,
            coverageStatus == CoverageStatus.CURRENT_PARTIAL,
            advice.kind == AdviceKind.UNKNOWN,
        ).any { it }
        if (needsInformation) return SuggestionEligibility.NEEDS_INFORMATION

        val positive = inputValid &&
            normativeSummary == NormativeSummary.ALLOWED &&
            coverageStatus == CoverageStatus.CURRENT_QUALIFIED &&
            configuration.status == ConfigurationStatus.SUPPORTED &&
            credentialContext.credentialSufficient &&
            credentialContext.contextSufficient &&
            when (advice.kind) {
                AdviceKind.ORDINARY, AdviceKind.RECOMMENDED -> true
                AdviceKind.CALLING -> intent.application == ApplicationPurpose.CALLING
                else -> false
            }
        return if (positive) SuggestionEligibility.ELIGIBLE else SuggestionEligibility.NOT_ELIGIBLE
    }

    private fun evaluateConfiguration(
        adapter: SimplexConfigurationAdapter,
        intent: ChannelIntent,
    ): ConfigurationOutcome = try {
        val representation = adapter.check(intent)
        ConfigurationOutcome(
            status = representation.status,
            reasons = representation.reasons.ifEmpty {
                listOf(
                    when (representation.status) {
                        ConfigurationStatus.SUPPORTED -> ReasonCode.CONFIG_SUPPORTED
                        ConfigurationStatus.UNSUPPORTED -> ReasonCode.CONFIG_UNSUPPORTED
                        ConfigurationStatus.UNKNOWN -> ReasonCode.CONFIG_UNKNOWN
                    },
                )
            }.distinct().sortedBy { it.ordinal },
            adapterRevision = adapter.revision,
        )
    } catch (_: RuntimeException) {
        ConfigurationOutcome(
            status = ConfigurationStatus.UNKNOWN,
            reasons = listOf(ReasonCode.ADAPTER_UNAVAILABLE),
            adapterRevision = adapter.revision,
        )
    }

    private fun normalizeFindings(
        findings: List<PolicyFinding>,
        sourceRevisions: Map<String, String>,
    ): List<PolicyFinding> {
        data class MutableAggregate(
            val base: PolicyFinding,
            val ruleIds: MutableSet<String>,
            val sourceRefs: MutableSet<String>,
        )
        val groups = LinkedHashMap<List<Any?>, MutableAggregate>()
        findings.forEach { raw ->
            val ruleIds = raw.ruleIds.distinct().sorted()
            val sourceRefs = raw.sourceRefs.distinct().sorted()
            val normalized = raw.copy(
                ruleIds = ruleIds,
                sourceRefs = sourceRefs,
                evidenceRevisions = evidenceRevisions(sourceRefs, sourceRevisions),
            )
            val key = normalized.semanticKey()
            val existing = groups[key]
            if (existing == null) {
                groups[key] = MutableAggregate(
                    base = normalized,
                    ruleIds = ruleIds.toMutableSet(),
                    sourceRefs = sourceRefs.toMutableSet(),
                )
            } else {
                existing.ruleIds += ruleIds
                existing.sourceRefs += sourceRefs
            }
        }
        return groups.values.map { aggregate ->
            val sourceRefs = aggregate.sourceRefs.toList().sorted()
            aggregate.base.copy(
                ruleIds = aggregate.ruleIds.toList().sorted(),
                sourceRefs = sourceRefs,
                evidenceRevisions = evidenceRevisions(sourceRefs, sourceRevisions),
            )
        }.sortedWith(
            compareBy(
                { it.dimension.ordinal },
                { it.status.ordinal },
                { it.reasonCode.ordinal },
                { it.binding?.ordinal ?: -1 },
                { it.ruleIds.joinToString(",") },
            ),
        )
    }

    private fun normalizeAdviceFindings(findings: List<AdviceFinding>): List<AdviceFinding> {
        data class AdviceAggregate(
            val base: AdviceFinding,
            val ruleIds: MutableSet<String>,
            val sourceRefs: MutableSet<String>,
            val evidenceRevisions: MutableSet<String>,
        )
        val groups = LinkedHashMap<Triple<AdviceKind, BindingForce, ReasonCode>, AdviceAggregate>()
        findings.forEach { raw ->
            val key = Triple(raw.kind, raw.binding, raw.reasonCode)
            val existing = groups[key]
            if (existing == null) {
                groups[key] = AdviceAggregate(
                    base = raw.copy(
                        ruleIds = raw.ruleIds.distinct().sorted(),
                        sourceRefs = raw.sourceRefs.distinct().sorted(),
                        evidenceRevisions = raw.evidenceRevisions.distinct().sorted(),
                    ),
                    ruleIds = raw.ruleIds.toMutableSet(),
                    sourceRefs = raw.sourceRefs.toMutableSet(),
                    evidenceRevisions = raw.evidenceRevisions.toMutableSet(),
                )
            } else {
                existing.ruleIds += raw.ruleIds
                existing.sourceRefs += raw.sourceRefs
                existing.evidenceRevisions += raw.evidenceRevisions
            }
        }
        return groups.values.map { aggregate ->
            val sourceRefs = aggregate.sourceRefs.toList().sorted()
            aggregate.base.copy(
                ruleIds = aggregate.ruleIds.toList().sorted(),
                sourceRefs = sourceRefs,
                evidenceRevisions = aggregate.evidenceRevisions.toList().sorted(),
            )
        }.sortedWith(
            compareBy(
                { it.kind.ordinal },
                { it.binding.ordinal },
                { it.reasonCode.ordinal },
                { it.ruleIds.joinToString(",") },
            ),
        )
    }

    private fun evidenceRevisions(
        sourceRefs: List<String>,
        sourceRevisions: Map<String, String>,
    ): List<String> = sourceRefs.distinct()
        .mapNotNull { id -> sourceRevisions[id]?.let { revision -> "$id@$revision" } }
        .sorted()

    private data class GridIndexRange(
        val first: BigInteger,
        val last: BigInteger,
    )

    private fun gridIndexRange(grid: SearchGrid, range: FrequencyInterval): GridIndexRange? {
        val origin = BigInteger.valueOf(grid.originHz)
        val step = BigInteger.valueOf(grid.stepHz)
        val low = BigInteger.valueOf(range.lowHz)
        val high = BigInteger.valueOf(range.highHz)
        var first = ceilDiv(low.subtract(origin), step)
        var firstPoint = origin.add(first.multiply(step))
        if (firstPoint < low || (firstPoint == low && !range.lowInclusive)) {
            first += BigInteger.ONE
            firstPoint = origin.add(first.multiply(step))
        }
        var last = floorDiv(high.subtract(origin), step)
        var lastPoint = origin.add(last.multiply(step))
        if (lastPoint > high || (lastPoint == high && !range.highInclusive)) {
            last -= BigInteger.ONE
            lastPoint = origin.add(last.multiply(step))
        }
        if (first > last) return GridIndexRange(BigInteger.ONE, BigInteger.ZERO)
        if (firstPoint < BigInteger.ONE || lastPoint > BigInteger.valueOf(Long.MAX_VALUE)) return null
        if (first.bitLength() > 63 || last.bitLength() > 63) return null
        return GridIndexRange(first, last)
    }

    private fun ceilDiv(numerator: BigInteger, positiveDenominator: BigInteger): BigInteger {
        val result = numerator.divideAndRemainder(positiveDenominator)
        return if (result[1].signum() > 0) result[0] + BigInteger.ONE else result[0]
    }

    private fun floorDiv(numerator: BigInteger, positiveDenominator: BigInteger): BigInteger {
        val result = numerator.divideAndRemainder(positiveDenominator)
        return if (result[1].signum() < 0) result[0] - BigInteger.ONE else result[0]
    }

    private fun gridPoint(grid: SearchGrid, index: BigInteger): Long? {
        val value = BigInteger.valueOf(grid.originHz)
            .add(index.multiply(BigInteger.valueOf(grid.stepHz)))
        if (value < BigInteger.ONE || value > BigInteger.valueOf(Long.MAX_VALUE)) return null
        return try {
            value.longValueExact()
        } catch (_: ArithmeticException) {
            null
        }
    }

    private fun isOnGrid(grid: SearchGrid, frequencyHz: Long): Boolean {
        val delta = BigInteger.valueOf(frequencyHz).subtract(BigInteger.valueOf(grid.originHz))
        return delta.mod(BigInteger.valueOf(grid.stepHz)) == BigInteger.ZERO
    }

    private fun searchFingerprint(
        query: SimplexSuggestQuery,
        snapshot: PolicySnapshot,
    ): String {
        val binding = buildString {
            appendLine(snapshot.evaluationFingerprint)
            appendLine("adapter=${query.adapter.revision}")
            appendLine("date=${query.context.evaluationDate}")
            appendLine("purpose=${query.context.purpose}")
            appendLine("emission=${query.emission}")
            appendLine("application=${query.application}")
            appendLine("radioMode=${query.radioMode?.name}")
            appendLine(
                "range=${query.range.lowHz}:${query.range.lowInclusive}:" +
                    "${query.range.highHz}:${query.range.highInclusive}",
            )
            appendLine("grid=${query.technicalGrid.originHz}:${query.technicalGrid.stepHz}")
            appendLine("pageSize=${query.pageSize}")
            appendLine("maxEvaluations=${query.maxEvaluations}")
            val operator = query.operator
            appendLine("operatorRevision=${operator?.contextRevision}")
            appendLine("issuer=${operator?.issuingJurisdictionId}")
            appendLine("operating=${operator?.operatingJurisdictionId}")
            appendLine("subarea=${operator?.subareaId}")
            appendLine("presence=${operator?.presence}")
            appendLine("station=${operator?.stationAuthorization}")
            operator?.qualifications
                ?.map { qualificationKey(it) }
                ?.sorted()
                ?.forEach { appendLine("qualification=$it") }
            operator?.declaredConditions
                ?.toSortedMap()
                ?.forEach { (key, value) -> appendLine("condition=$key:$value") }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(binding.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    private fun qualificationKey(declaration: QualificationDeclaration): String {
        val validity = when (val value = declaration.validity) {
            ValidityKnowledge.Indeterminate -> "indeterminate"
            ValidityKnowledge.Unknown -> "unknown"
            is ValidityKnowledge.Until -> "until:${value.date}"
        }
        return listOf(
            declaration.issuerJurisdictionId,
            declaration.qualificationId,
            declaration.evidenceKind.name,
            declaration.status.name,
            validity,
            declaration.evidenceAsOf?.toString() ?: "",
        ).joinToString("|")
    }
}
