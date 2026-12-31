package org.hamconfig.simplex

import org.hamconfig.config.ChannelMode
import java.time.LocalDate

/**
 * Pure, offline nominal simplex evaluation contract (MVP v0.3).
 *
 * Power, effective occupied spectrum and physical RF behaviour are deliberately
 * outside this contract. They are represented only as NOT_EVALUATED findings.
 * No type in this package reads Android state, clocks, radios, USB, storage or
 * the network.
 */

enum class PolicyReleaseChannel {
    PRODUCTION,
    TEST_FIXTURE,
}

enum class PolicyQualificationStatus {
    QUALIFIED,
    RESEARCH,
    UNQUALIFIED,
}

enum class PolicyEditorialStatus {
    CURRENT,
    STALE,
    WITHDRAWN,
}

enum class PolicyActivation {
    PRODUCTION,
    TEST_ONLY,
}

enum class EvaluationPurpose {
    LIVE,
    REPLAY,
    TEST,
}

enum class RuleDimension {
    ATTRIBUTION,
    PRIVILEGE,
    EMISSION,
    APPLICATION,
    CONDITIONS,
    RASTER,
    POWER,
    OCCUPIED_SPECTRUM,
    ADVICE,
}

enum class BindingForce {
    BINDING,
    ADVISORY,
}

enum class RuleEffect {
    ALLOW,
    DENY,
    REQUIRE,
    CALLING,
    PRIORITY,
    AVOID,
    RECOMMEND,
}

enum class RuleRelationType {
    EXCEPTION_TO,
    REPLACES,
}

enum class CoverageCompleteness {
    EXHAUSTIVE,
    PARTIAL,
    UNKNOWN,
}

/**
 * Distinguishes intervals that carry their own declared normative endpoints
 * from strict-interior intervals derived for product coverage. A derived
 * interval is never evidence that the published endpoints are legally
 * inclusive or exclusive; its exact boundary points are declared separately
 * as unresolved via [CoverageDeclaration.unresolvedBoundaryHz].
 */
enum class ScopeBasis {
    NORMATIVE_INTERVAL,
    DERIVED_PRODUCT_STRICT_INTERIOR,
}

/**
 * Material raster applicability can be unknown independently of generic
 * partial coverage. UNRESOLVED never invents an origin or step.
 */
enum class RasterApplicability {
    KNOWN,
    UNRESOLVED,
}

/**
 * Minimal typed test-only condition identifiers. Declared conditions are
 * operator declarations, not measurements or verification. Missing evidence
 * for a required condition remains UNKNOWN and cannot become an ordinary
 * candidate.
 */
enum class SimplexConditionId(val wireId: String) {
    NON_INTERFERENCE_EVIDENCE("NON_INTERFERENCE_EVIDENCE"),
}

enum class AbsenceSemantics {
    UNKNOWN,
    DENY,
}

enum class FindingStatus {
    PASS,
    DENY,
    RESTRICTED,
    UNKNOWN,
    CONFLICT,
    NOT_APPLICABLE,
    NOT_EVALUATED,
    OUTSIDE_SCOPE,
}

enum class NormativeSummary {
    ALLOWED,
    DENIED,
    RESTRICTED,
    UNKNOWN,
    OUTSIDE_SCOPE,
    UNAVAILABLE,
}

enum class SuggestionEligibility {
    ELIGIBLE,
    NOT_ELIGIBLE,
    NEEDS_INFORMATION,
    OUTSIDE_SCOPE,
    UNAVAILABLE,
}

enum class OccupancyState {
    UNKNOWN,
}

enum class ConfigurationStatus {
    SUPPORTED,
    UNSUPPORTED,
    UNKNOWN,
}

enum class OperatingPresence {
    DOMESTIC,
    VISITOR,
    UNKNOWN,
}

enum class EvidenceKind {
    DECLARED,
    INFERRED,
    VERIFIED,
    UNKNOWN,
}

enum class CredentialStatus {
    DECLARED_VALID,
    VERIFIED_VALID,
    EXPIRED,
    INVALID,
    UNKNOWN,
}

enum class CredentialConfidence {
    DECLARED,
    VERIFIED,
    INFERRED,
    UNKNOWN,
    EXPIRED,
    INVALID,
    MISSING,
}

enum class StationAuthorizationStatus {
    DECLARED_CURRENT,
    DECLARED_NOT_CURRENT,
    UNKNOWN,
}

enum class EmissionClass {
    ANALOG_FM,
    CW,
    SSB,
    DIGITAL,
    AM,
    UNKNOWN,
}

enum class ApplicationPurpose {
    SIMPLEX_CONVERSATION,
    CALLING,
    REPEATER,
    SATELLITE,
    UNKNOWN,
}

enum class AdviceKind {
    ORDINARY,
    RECOMMENDED,
    CALLING,
    PRIORITY,
    AVOID,
    UNKNOWN,
}

enum class TerritorialCondition {
    ANY,
    DOMESTIC,
    VISITOR,
}

enum class CoverageStatus {
    CURRENT_QUALIFIED,
    CURRENT_PARTIAL,
    OUTSIDE_SCOPE,
    UNKNOWN,
    NOT_QUALIFIED,
    RESEARCH_ONLY,
    STALE,
    WITHDRAWN,
    NOT_YET_EFFECTIVE,
    EFFECTIVE_ENDED,
    PACKAGE_UNAVAILABLE,
}

enum class ReasonCode {
    INPUT_INVALID_FREQUENCY,
    INPUT_FREQUENCY_OVERFLOW,
    INPUT_SIMPLEX_RX_TX_MISMATCH,
    INPUT_UNSUPPORTED_OPERATION,

    POLICY_UNAVAILABLE_TEST_ONLY,
    POLICY_NOT_QUALIFIED,
    POLICY_RESEARCH_ONLY,
    POLICY_EDITORIAL_STALE,
    POLICY_WITHDRAWN,
    POLICY_NOT_YET_EFFECTIVE,
    POLICY_EFFECTIVE_PERIOD_ENDED,
    POLICY_REVIEW_OVERDUE,
    COVERAGE_CURRENT_QUALIFIED,
    COVERAGE_CURRENT_PARTIAL,
    COVERAGE_BOUNDARY_UNRESOLVED,
    COVERAGE_OUTSIDE_SCOPE_JURISDICTION,
    COVERAGE_OUTSIDE_SCOPE_SUBAREA,
    COVERAGE_OUTSIDE_SCOPE_FREQUENCY,
    COVERAGE_OUTSIDE_SCOPE_MODE,
    COVERAGE_OUTSIDE_SCOPE_APPLICATION,
    COVERAGE_OUTSIDE_SCOPE_TERRITORY,
    COVERAGE_OUTSIDE_SCOPE_QUALIFICATION,
    COVERAGE_TERRITORY_UNKNOWN,
    COVERAGE_QUALIFICATION_UNKNOWN,
    COVERAGE_MISSING_DIMENSION,
    COVERAGE_INSUFFICIENT_FOR_POSITIVE,

    CREDENTIAL_MISSING,
    CREDENTIAL_DECLARED_VALID,
    CREDENTIAL_VERIFIED_VALID,
    CREDENTIAL_INFERRED_ONLY,
    CREDENTIAL_UNKNOWN,
    CREDENTIAL_DECLARATION_CONFLICT,
    CREDENTIAL_EXPIRED,
    CREDENTIAL_INVALID,
    CONTEXT_MISSING,
    CONTEXT_PRESENCE_UNKNOWN,
    CONTEXT_STATION_AUTHORIZATION_UNKNOWN,
    CONTEXT_STATION_AUTHORIZATION_NOT_CURRENT,
    CONTEXT_DECLARED_DOMESTIC,
    CONTEXT_DECLARED_VISITOR,

    NORMATIVE_ALLOW_RULE,
    NORMATIVE_DENY_RULE,
    NORMATIVE_NO_APPLICABLE_RULE,
    NORMATIVE_NO_RULE_IN_EXHAUSTIVE_SCOPE,
    NORMATIVE_CONFLICT,
    NORMATIVE_EXCEPTION_UNKNOWN,
    NORMATIVE_CONDITION_SATISFIED,
    NORMATIVE_CONDITION_NOT_SATISFIED,
    NORMATIVE_CONDITION_UNKNOWN,
    NORMATIVE_QUALIFICATION_NOT_MATCHED,
    NORMATIVE_QUALIFICATION_UNKNOWN,
    NORMATIVE_TERRITORY_NOT_MATCHED,
    NORMATIVE_TERRITORY_UNKNOWN,
    NORMATIVE_FOOTPRINT_DEPENDENT_UNKNOWN,
    NORMATIVE_RASTER_SATISFIED,
    NORMATIVE_RASTER_NOT_SATISFIED,
    NORMATIVE_RASTER_CONFLICT,
    NORMATIVE_NO_NORMATIVE_RASTER,
    NORMATIVE_RASTER_APPLICABILITY_UNKNOWN,

    ADVICE_ORDINARY,
    ADVICE_CALLING,
    ADVICE_PRIORITY,
    ADVICE_AVOID,
    ADVICE_RECOMMEND,
    ADVICE_UNKNOWN,
    ADVICE_CONFLICT,

    CONFIG_SUPPORTED,
    CONFIG_UNSUPPORTED_BAND,
    CONFIG_UNSUPPORTED_MODE,
    CONFIG_UNSUPPORTED_STEP,
    CONFIG_INVALID_RESOLUTION,
    CONFIG_INVALID_SIMPLEX_INTENT,
    CONFIG_UNKNOWN,
    CONFIG_UNSUPPORTED,
    SEARCH_GRID_INVALID,
    SEARCH_GRID_STEP_UNSUPPORTED,
    SEARCH_GRID_ORIGIN_UNSUPPORTED,
    ADAPTER_UNAVAILABLE,

    CALLING_REQUIRES_EXPLICIT_SELECTION,
    PRIORITY_SUPPRESSED,
    AVOID_SUPPRESSED,
    RESTRICTED_SUPPRESSED,
    OCCUPANCY_UNKNOWN,
    POWER_NOT_EVALUATED,
    OCCUPIED_SPECTRUM_NOT_EVALUATED,
    LIMITATION_NOT_TX_AUTHORIZATION,
    LIMITATION_NOT_LICENSE_VERIFIED,
    LIMITATION_NOT_FULL_CONFORMITY,
    LIMITATION_POWER_AND_SPECTRUM_NOT_ASSESSED,
    LIMITATION_OCCUPANCY_NOT_VERIFIED,

    SEARCH_COMPLETE,
    SEARCH_CONTINUABLE,
    SEARCH_PARTIAL_BUDGET,
    SEARCH_NO_ELIGIBLE_CANDIDATES,
    SEARCH_BUDGET_EXHAUSTED,
    SEARCH_LIMIT_INVALID,
    SEARCH_RANGE_INVALID,
    SEARCH_RANGE_OVERFLOW,
    SEARCH_CURSOR_INVALID,
    SEARCH_CURSOR_CONTEXT_CHANGED,
    SEARCH_INCOMPATIBLE_GRIDS,
    SEARCH_POLICY_UNAVAILABLE,
    SEARCH_OUTSIDE_SCOPE,
    SEARCH_CREDENTIAL_OR_CONTEXT_INSUFFICIENT,
    ELIGIBLE_UNDER_DECLARED_INFORMATION,
}

data class FrequencyInterval(
    val lowHz: Long,
    val lowInclusive: Boolean,
    val highHz: Long,
    val highInclusive: Boolean,
) {
    fun isValid(): Boolean {
        if (lowHz <= 0L || highHz <= 0L) return false
        if (lowHz < highHz) return true
        return lowHz == highHz && lowInclusive && highInclusive
    }

    fun contains(frequencyHz: Long): Boolean {
        val aboveLow = frequencyHz > lowHz || (lowInclusive && frequencyHz == lowHz)
        val belowHigh = frequencyHz < highHz || (highInclusive && frequencyHz == highHz)
        return aboveLow && belowHigh
    }

    fun overlaps(other: FrequencyInterval): Boolean {
        if (highHz < other.lowHz || other.highHz < lowHz) return false
        if (highHz == other.lowHz) {
            return highInclusive && other.lowInclusive
        }
        if (other.highHz == lowHz) {
            return other.highInclusive && lowInclusive
        }
        return true
    }
}

data class NominalRaster(
    val originHz: Long,
    val stepHz: Long,
) {
    fun isValid(): Boolean = originHz >= 0L && stepHz > 0L

    fun contains(frequencyHz: Long): Boolean {
        if (frequencyHz < originHz) return false
        val delta = frequencyHz - originHz
        return delta >= 0L && delta % stepHz == 0L
    }
}

data class SearchGrid(
    val originHz: Long,
    val stepHz: Long,
) {
    fun isValid(): Boolean = originHz >= 0L && stepHz > 0L
}

data class QualificationRef(
    val issuerJurisdictionId: String,
    val qualificationId: String,
)

data class PolicySource(
    val id: String,
    val document: String,
    val revision: String,
    val locator: String,
    val url: String? = null,
)

enum class QualificationSelectorKind {
    ANY,
    ANY_OF,
}

data class QualificationSelector(
    val kind: QualificationSelectorKind,
    val refs: List<QualificationRef>,
)

data class CoverageDeclaration(
    val id: String,
    val jurisdictionId: String,
    val subareaId: String?,
    val frequencyIntervalsHz: List<FrequencyInterval>,
    val modes: Set<EmissionClass>,
    val applications: Set<ApplicationPurpose>,
    val qualificationSelector: QualificationSelector,
    val territorialCondition: TerritorialCondition,
    val dimensions: Set<RuleDimension>,
    val completeness: CoverageCompleteness,
    val absenceSemantics: AbsenceSemantics,
    val sourceRefs: List<String>,
    val scopeBasis: ScopeBasis = ScopeBasis.NORMATIVE_INTERVAL,
    val unresolvedBoundaryHz: List<Long> = emptyList(),
    val rasterApplicability: RasterApplicability = RasterApplicability.KNOWN,
)

sealed interface QualificationRequirement {
    data object Unrestricted : QualificationRequirement

    data class AnyOf(val refs: List<QualificationRef>) : QualificationRequirement

    data class AllOf(val refs: List<QualificationRef>) : QualificationRequirement
}

data class RuleScope(
    val jurisdictionId: String,
    val subareaId: String?,
    val frequencyIntervalsHz: List<FrequencyInterval>,
    val modes: Set<EmissionClass>,
    val applications: Set<ApplicationPurpose>,
    val qualificationRequirement: QualificationRequirement,
    val territorialCondition: TerritorialCondition,
    val requiredConditions: Set<String>,
    val scopeBasis: ScopeBasis = ScopeBasis.NORMATIVE_INTERVAL,
)

data class RuleRelation(
    val type: RuleRelationType,
    val targetRuleId: String,
)

data class PolicyRule(
    val id: String,
    val dimension: RuleDimension,
    val effect: RuleEffect,
    val binding: BindingForce,
    val sourceRefs: List<String>,
    val scope: RuleScope,
    val nominalRaster: NominalRaster? = null,
    val dependsOnFootprint: Boolean = false,
    val relations: List<RuleRelation> = emptyList(),
)

data class PolicyManifest(
    val schemaVersion: Int,
    val rulesetId: String,
    val revision: String,
    val releaseChannel: PolicyReleaseChannel,
    val qualificationStatus: PolicyQualificationStatus,
    val editorialStatus: PolicyEditorialStatus,
    val jurisdictionIds: List<String>,
    val effectiveFrom: LocalDate,
    val effectiveTo: LocalDate?,
    val reviewedAt: LocalDate,
    val reviewDueAt: LocalDate,
    val sourceRefs: List<String>,
    val payloadSha256: String,
)

/**
 * A policy snapshot is either an explicitly unvalidated test fixture snapshot or
 * a validated production snapshot that can only be created by
 * [SimplexPolicyLoader] from an allowlisted release. Test snapshots cannot be
 * promoted to production through copying or manifest metadata changes.
 */
sealed interface PolicySnapshot {
    val manifest: PolicyManifest
    val activation: PolicyActivation
    val sources: List<PolicySource>
    val coverage: List<CoverageDeclaration>
    val rules: List<PolicyRule>

    val evaluationFingerprint: String
        get() = "${manifest.rulesetId}:${manifest.revision}:${manifest.payloadSha256}"
}

/**
 * Test-only snapshot used by synthetic fixtures. It is always TEST_ONLY even if
 * its manifest metadata claims a production channel; LIVE evaluation checks the
 * sealed snapshot implementation, not these public-looking fields.
 */
data class TestPolicySnapshot(
    override val manifest: PolicyManifest,
    override val sources: List<PolicySource>,
    override val coverage: List<CoverageDeclaration>,
    override val rules: List<PolicyRule>,
) : PolicySnapshot {
    override val activation: PolicyActivation
        get() = PolicyActivation.TEST_ONLY
}

sealed interface ValidityKnowledge {
    data object Indeterminate : ValidityKnowledge

    data class Until(val date: LocalDate) : ValidityKnowledge

    data object Unknown : ValidityKnowledge
}

data class QualificationDeclaration(
    val issuerJurisdictionId: String,
    val qualificationId: String,
    val evidenceKind: EvidenceKind,
    val status: CredentialStatus,
    val validity: ValidityKnowledge,
    val evidenceAsOf: LocalDate? = null,
) {
    val ref: QualificationRef
        get() = QualificationRef(issuerJurisdictionId, qualificationId)
}

/**
 * Minimal operator snapshot contract shared with the future #36 profile work.
 * It intentionally has no callsign, name, precise location or other personal
 * identifier: only the fields needed for nominal evaluation are present.
 */
data class OperatorContextSnapshot(
    val contextRevision: String,
    val issuingJurisdictionId: String?,
    val operatingJurisdictionId: String?,
    val subareaId: String? = null,
    val presence: OperatingPresence,
    val stationAuthorization: StationAuthorizationStatus,
    val qualifications: List<QualificationDeclaration>,
    val declaredConditions: Map<String, Boolean> = emptyMap(),
)

data class ChannelIntent(
    val simplex: Boolean,
    val rxHz: Long,
    val txHz: Long?,
    val emission: EmissionClass,
    val application: ApplicationPurpose,
    val radioMode: ChannelMode?,
)

data class ConfigurationRepresentation(
    val status: ConfigurationStatus,
    val reasons: List<ReasonCode>,
)

data class GridSupport(
    val supported: Boolean,
    val reasons: List<ReasonCode>,
)

interface SimplexConfigurationAdapter {
    val revision: String

    fun check(intent: ChannelIntent): ConfigurationRepresentation

    fun validateSearchGrid(grid: SearchGrid): GridSupport
}

data class EvaluationContext(
    val evaluationDate: LocalDate,
    val purpose: EvaluationPurpose = EvaluationPurpose.LIVE,
)

data class SimplexEvaluationRequest(
    val context: EvaluationContext,
    val operator: OperatorContextSnapshot?,
    val adapter: SimplexConfigurationAdapter,
    val intent: ChannelIntent,
)

data class PolicyFinding(
    val dimension: RuleDimension,
    val status: FindingStatus,
    val reasonCode: ReasonCode,
    val ruleIds: List<String> = emptyList(),
    val sourceRefs: List<String> = emptyList(),
    val evidenceRevisions: List<String> = emptyList(),
    val binding: BindingForce? = null,
) {
    internal fun semanticKey(): List<Any?> = listOf(
        dimension,
        status,
        reasonCode,
        binding,
    )
}

data class CoverageOutcome(
    val status: CoverageStatus,
    val matchedCoverageIds: List<String>,
    val reasons: List<ReasonCode>,
)

data class CredentialContextOutcome(
    val confidence: CredentialConfidence,
    val credentialSufficient: Boolean,
    val contextSufficient: Boolean,
    val reasons: List<ReasonCode>,
    val relevantQualifications: List<QualificationRef>,
)

data class ConfigurationOutcome(
    val status: ConfigurationStatus,
    val reasons: List<ReasonCode>,
    val adapterRevision: String,
)

data class AdviceFinding(
    val kind: AdviceKind,
    val binding: BindingForce,
    val reasonCode: ReasonCode,
    val ruleIds: List<String>,
    val sourceRefs: List<String>,
    val evidenceRevisions: List<String>,
)

data class AdviceOutcome(
    val kind: AdviceKind,
    val findings: List<AdviceFinding>,
    val suppressesOrdinary: Boolean,
    val reasons: List<ReasonCode>,
)

data class NotEvaluatedDimension(
    val dimension: RuleDimension,
    val reasonCode: ReasonCode,
    val ruleIds: List<String>,
    val sourceRefs: List<String>,
    val evidenceRevisions: List<String>,
)

data class EvaluationResult(
    val rulesetId: String,
    val rulesetRevision: String,
    val payloadSha256: String,
    val evaluationDate: LocalDate,
    val purpose: EvaluationPurpose,
    val inputValid: Boolean,
    val inputReasons: List<ReasonCode>,
    val coverage: CoverageOutcome,
    val credentialContext: CredentialContextOutcome,
    val findings: List<PolicyFinding>,
    val normativeSummary: NormativeSummary,
    val advice: AdviceOutcome,
    val configuration: ConfigurationOutcome,
    val occupancy: OccupancyState,
    val notEvaluated: List<NotEvaluatedDimension>,
    val eligibility: SuggestionEligibility,
    val reasons: List<ReasonCode>,
    val limitations: List<ReasonCode>,
)

data class SimplexSearchRange(
    val interval: FrequencyInterval,
)

data class SimplexSuggestQuery(
    val context: EvaluationContext,
    val operator: OperatorContextSnapshot?,
    val adapter: SimplexConfigurationAdapter,
    val emission: EmissionClass,
    val application: ApplicationPurpose,
    val radioMode: ChannelMode?,
    val range: FrequencyInterval,
    val technicalGrid: SearchGrid,
    val pageSize: Int,
    val maxEvaluations: Int,
    val cursor: SimplexSearchCursor? = null,
)

data class SimplexSearchCursor(
    val bindingFingerprint: String,
    val lastExaminedHz: Long,
)

enum class SearchStatus {
    COMPLETE,
    CONTINUABLE,
    PARTIAL,
    OUTSIDE_SCOPE,
    UNAVAILABLE,
    INVALID_QUERY,
    INVALID_CURSOR,
}

data class SimplexCandidate(
    val frequencyHz: Long,
    val evaluation: EvaluationResult,
)

data class CandidatePage(
    val status: SearchStatus,
    val rulesetId: String?,
    val rulesetRevision: String?,
    val payloadSha256: String?,
    val evaluationDate: LocalDate?,
    val candidates: List<SimplexCandidate>,
    val nextCursor: SimplexSearchCursor?,
    val examinedCount: Int,
    val evaluationsUsed: Int,
    val reasons: List<ReasonCode>,
    val limitations: List<ReasonCode>,
)
