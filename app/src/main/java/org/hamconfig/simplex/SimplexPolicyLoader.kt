package org.hamconfig.simplex

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.time.DateTimeException
import java.time.LocalDate
import java.util.Collections
import java.util.Locale

const val SUPPORTED_POLICY_SCHEMA_VERSION: Int = 2
const val LEGACY_POLICY_SCHEMA_VERSION: Int = 1

enum class PolicyLoadIssueCode {
    INVALID_UTF8,
    INVALID_JSON,
    MISSING_FIELD,
    UNKNOWN_FIELD,
    INVALID_TYPE,
    UNKNOWN_SCHEMA_VERSION,
    UNKNOWN_ENUM,
    INVALID_VALUE,
    INVALID_DATE,
    DUPLICATE_ID,
    UNKNOWN_SOURCE_REF,
    UNKNOWN_RULE_RELATION,
    RELATION_CYCLE,
    SCOPE_MISMATCH,
    DIGEST_MISMATCH,
    TEST_FIXTURE_CHANNEL_REQUIRED,
    UNSUPPORTED_RELEASE_CHANNEL,
    RELEASE_NOT_QUALIFIED,
    UNTRUSTED_RELEASE,
}

data class PolicyLoadIssue(
    val code: PolicyLoadIssueCode,
    val path: String,
    val detail: String,
)

sealed interface PolicyLoadResult {
    data class Loaded(val snapshot: PolicySnapshot) : PolicyLoadResult

    data class Rejected(val issues: List<PolicyLoadIssue>) : PolicyLoadResult
}

data class TrustedPolicyRelease(
    val rulesetId: String,
    val revision: String,
    val payloadSha256: String,
    val manifestSha256: String,
)

/**
 * Production release allowlist. There is intentionally no qualified production
 * dataset in this MVP change: adding one requires the reviewed #34 data and
 * #39 publication gate. A self-declared qualification flag in JSON is not
 * sufficient to activate a ruleset.
 */
object SimplexProductionTrust {
    val approvedReleases: List<TrustedPolicyRelease> = emptyList()
}

object SimplexPolicyLoader {
    private const val MAX_PAYLOAD_BYTES = 1024 * 1024

    fun loadTestFixture(payloadBytes: ByteArray, manifestBytes: ByteArray): PolicyLoadResult =
        load(payloadBytes, manifestBytes, production = false)

    fun loadForProduction(payloadBytes: ByteArray, manifestBytes: ByteArray): PolicyLoadResult =
        load(payloadBytes, manifestBytes, production = true)

    private fun load(
        payloadBytes: ByteArray,
        manifestBytes: ByteArray,
        production: Boolean,
    ): PolicyLoadResult {
        if (payloadBytes.size > MAX_PAYLOAD_BYTES || manifestBytes.size > MAX_PAYLOAD_BYTES) {
            return reject(
                PolicyLoadIssueCode.INVALID_VALUE,
                "$",
                "package exceeds defensive size limit",
            )
        }
        return try {
            val manifestJson = parseUtf8Json(manifestBytes, "manifest")
            val manifest = parseManifest(manifestJson)
            if (manifest.schemaVersion !in LEGACY_POLICY_SCHEMA_VERSION..SUPPORTED_POLICY_SCHEMA_VERSION) {
                throw LoadFailure(
                    PolicyLoadIssue(
                        PolicyLoadIssueCode.UNKNOWN_SCHEMA_VERSION,
                        "manifest.schemaVersion",
                        "unsupported schema version ${manifest.schemaVersion}",
                    ),
                )
            }
            val actualDigest = sha256Hex(payloadBytes)
            if (manifest.payloadSha256 != actualDigest) {
                throw LoadFailure(
                    PolicyLoadIssue(
                        PolicyLoadIssueCode.DIGEST_MISMATCH,
                        "manifest.payloadSha256",
                        "payload digest does not match manifest",
                    ),
                )
            }
            val payloadJson = parseUtf8Json(payloadBytes, "payload")
            val payload = parsePayload(payloadJson, manifest.schemaVersion)
            val manifestSha256 = sha256Hex(manifestBytes)
            val issues = mutableListOf<PolicyLoadIssue>()
            issues += validatePackage(manifest, payload)
            if (production) {
                if (manifest.releaseChannel != PolicyReleaseChannel.PRODUCTION) {
                    issues += PolicyLoadIssue(
                        PolicyLoadIssueCode.UNSUPPORTED_RELEASE_CHANNEL,
                        "manifest.releaseChannel",
                        "production loader requires a production release channel",
                    )
                }
                if (manifest.qualificationStatus != PolicyQualificationStatus.QUALIFIED) {
                    issues += PolicyLoadIssue(
                        PolicyLoadIssueCode.RELEASE_NOT_QUALIFIED,
                        "manifest.qualificationStatus",
                        "production loader requires qualified data",
                    )
                }
                val trusted = SimplexProductionTrust.approvedReleases.any { release ->
                    release.rulesetId == manifest.rulesetId &&
                        release.revision == manifest.revision &&
                        release.payloadSha256 == manifest.payloadSha256 &&
                        release.manifestSha256 == manifestSha256
                }
                if (!trusted) {
                    issues += PolicyLoadIssue(
                        PolicyLoadIssueCode.UNTRUSTED_RELEASE,
                        "manifest",
                        "release is not present in the trusted production allowlist",
                    )
                }
            } else if (manifest.releaseChannel != PolicyReleaseChannel.TEST_FIXTURE) {
                issues += PolicyLoadIssue(
                    PolicyLoadIssueCode.TEST_FIXTURE_CHANNEL_REQUIRED,
                    "manifest.releaseChannel",
                    "test loader requires releaseChannel TEST_FIXTURE",
                )
            }
            if (issues.isNotEmpty()) {
                return PolicyLoadResult.Rejected(issues.sortedWith(compareBy({ it.path }, { it.code.ordinal })))
            }
            val snapshot: PolicySnapshot = if (production) {
                ValidatedProductionSnapshot(
                    manifest = manifest,
                    sources = payload.sources.sortedBy { it.id },
                    coverage = payload.coverage,
                    rules = payload.rules,
                    manifestSha256 = manifestSha256,
                    approvedPayloadSha256 = actualDigest,
                )
            } else {
                TestPolicySnapshot(
                    manifest = manifest,
                    sources = payload.sources.sortedBy { it.id },
                    coverage = payload.coverage,
                    rules = payload.rules,
                )
            }
            PolicyLoadResult.Loaded(snapshot)
        } catch (failure: LoadFailure) {
            PolicyLoadResult.Rejected(listOf(failure.issue))
        }
    }

    private fun parseUtf8Json(bytes: ByteArray, label: String): JsonValue {
        val text = try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            throw LoadFailure(
                PolicyLoadIssue(
                    PolicyLoadIssueCode.INVALID_UTF8,
                    label,
                    "$label is not valid UTF-8",
                ),
            )
        }
        return try {
            SimpleJson.parse(text)
        } catch (error: JsonParseException) {
            throw LoadFailure(
                PolicyLoadIssue(
                    PolicyLoadIssueCode.INVALID_JSON,
                    label,
                    error.message ?: "$label is not valid JSON",
                ),
            )
        }
    }

    private data class ParsedPayload(
        val sources: List<PolicySource>,
        val coverage: List<CoverageDeclaration>,
        val rules: List<PolicyRule>,
    )

    private fun parseManifest(value: JsonValue): PolicyManifest {
        val obj = value.asObject("manifest")
        obj.checkFields(
            "manifest",
            required = setOf(
                "schemaVersion",
                "rulesetId",
                "revision",
                "releaseChannel",
                "qualificationStatus",
                "editorialStatus",
                "jurisdictions",
                "effectiveFrom",
                "effectiveTo",
                "reviewedAt",
                "reviewDueAt",
                "sourceRefs",
                "payloadSha256",
            ),
            optional = emptySet(),
        )
        val schemaVersion = obj.long("manifest", "schemaVersion").toIntChecked("manifest.schemaVersion")
        return PolicyManifest(
            schemaVersion = schemaVersion,
            rulesetId = obj.nonEmptyString("manifest", "rulesetId"),
            revision = obj.nonEmptyString("manifest", "revision"),
            releaseChannel = obj.enum("manifest", "releaseChannel"),
            qualificationStatus = obj.enum("manifest", "qualificationStatus"),
            editorialStatus = obj.enum("manifest", "editorialStatus"),
            jurisdictionIds = obj.stringList("manifest", "jurisdictions", allowEmpty = false),
            effectiveFrom = obj.date("manifest", "effectiveFrom"),
            effectiveTo = obj.nullableDate("manifest", "effectiveTo"),
            reviewedAt = obj.date("manifest", "reviewedAt"),
            reviewDueAt = obj.date("manifest", "reviewDueAt"),
            sourceRefs = obj.stringList("manifest", "sourceRefs", allowEmpty = false),
            payloadSha256 = obj.nonEmptyString("manifest", "payloadSha256").also {
                if (!it.matches(Regex("[0-9a-f]{64}"))) {
                    fail(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "manifest.payloadSha256",
                        "payloadSha256 must be 64 lowercase hexadecimal characters",
                    )
                }
            },
        )
    }

    private fun parsePayload(value: JsonValue, schemaVersion: Int): ParsedPayload {
        val obj = value.asObject("payload")
        obj.checkFields(
            "payload",
            required = setOf("sources", "coverage", "rules"),
            optional = emptySet(),
        )
        val sourceArray = obj.array("payload", "sources")
        val sources = sourceArray.items.mapIndexed { index, item ->
            parseSource(item.asObject("payload.sources[$index]"), "payload.sources[$index]")
        }
        val coverageArray = obj.array("payload", "coverage")
        val coverage = coverageArray.items.mapIndexed { index, item ->
            parseCoverage(item.asObject("payload.coverage[$index]"), "payload.coverage[$index]", schemaVersion)
        }
        val rulesArray = obj.array("payload", "rules")
        val rules = rulesArray.items.mapIndexed { index, item ->
            parseRule(item.asObject("payload.rules[$index]"), "payload.rules[$index]", schemaVersion)
        }
        return ParsedPayload(sources, coverage, rules)
    }

    private fun parseSource(obj: JsonValue.Obj, path: String): PolicySource {
        obj.checkFields(
            path,
            required = setOf("id", "document", "revision", "locator"),
            optional = setOf("url"),
        )
        return PolicySource(
            id = obj.nonEmptyString(path, "id"),
            document = obj.nonEmptyString(path, "document"),
            revision = obj.nonEmptyString(path, "revision"),
            locator = obj.nonEmptyString(path, "locator"),
            url = obj.optionalNonEmptyString(path, "url"),
        )
    }

    private fun parseCoverage(
        obj: JsonValue.Obj,
        path: String,
        schemaVersion: Int,
    ): CoverageDeclaration {
        val v2Fields = setOf("scopeBasis", "unresolvedBoundaryHz", "rasterApplicability")
        obj.checkFields(
            path,
            required = setOf(
                "id",
                "jurisdictionId",
                "subareaId",
                "frequencyIntervals",
                "modes",
                "applications",
                "qualificationSelector",
                "territorialCondition",
                "dimensions",
                "completeness",
                "absenceSemantics",
                "sourceRefs",
            ) + if (schemaVersion >= 2) v2Fields else emptySet(),
            optional = if (schemaVersion >= 2) emptySet() else v2Fields,
        )
        val intervals = obj.intervalList(path, "frequencyIntervals")
        val modes = obj.enumSet<EmissionClass>(path, "modes")
        val applications = obj.enumSet<ApplicationPurpose>(path, "applications")
        val selectorObj = obj.obj("qualificationSelector", path)
        selectorObj.checkFields(
            "$path.qualificationSelector",
            required = setOf("kind", "refs"),
            optional = emptySet(),
        )
        val selector = QualificationSelector(
            kind = selectorObj.enum("$path.qualificationSelector", "kind"),
            refs = selectorObj.qualificationRefList("$path.qualificationSelector", "refs"),
        )
        val dimensions = obj.enumSet<RuleDimension>(path, "dimensions")
        val scopeBasis = if (obj.fields.containsKey("scopeBasis")) {
            obj.enum<ScopeBasis>(path, "scopeBasis")
        } else {
            ScopeBasis.NORMATIVE_INTERVAL
        }
        val unresolvedBoundaryHz = if (obj.fields.containsKey("unresolvedBoundaryHz")) {
            obj.longList(path, "unresolvedBoundaryHz")
        } else {
            emptyList()
        }
        val rasterApplicability = if (obj.fields.containsKey("rasterApplicability")) {
            obj.enum<RasterApplicability>(path, "rasterApplicability")
        } else {
            RasterApplicability.KNOWN
        }
        return CoverageDeclaration(
            id = obj.nonEmptyString(path, "id"),
            jurisdictionId = obj.nonEmptyString(path, "jurisdictionId"),
            subareaId = obj.optionalNonEmptyString(path, "subareaId"),
            frequencyIntervalsHz = intervals,
            modes = modes,
            applications = applications,
            qualificationSelector = selector,
            territorialCondition = obj.enum(path, "territorialCondition"),
            dimensions = dimensions,
            completeness = obj.enum(path, "completeness"),
            absenceSemantics = obj.enum(path, "absenceSemantics"),
            sourceRefs = obj.stringList(path, "sourceRefs", allowEmpty = false),
            scopeBasis = scopeBasis,
            unresolvedBoundaryHz = unresolvedBoundaryHz,
            rasterApplicability = rasterApplicability,
        )
    }

    private fun parseRule(obj: JsonValue.Obj, path: String, schemaVersion: Int): PolicyRule {
        obj.checkFields(
            path,
            required = setOf(
                "id",
                "dimension",
                "effect",
                "binding",
                "sourceRefs",
                "scope",
            ),
            optional = setOf("nominalRaster", "dependsOnFootprint", "relations"),
        )
        val scopeObj = obj.obj("scope", path)
        val scopePath = "$path.scope"
        scopeObj.checkFields(
            scopePath,
            required = setOf(
                "jurisdictionId",
                "subareaId",
                "frequencyIntervals",
                "modes",
                "applications",
                "qualificationRequirement",
                "territorialCondition",
                "requiredConditions",
            ) + if (schemaVersion >= 2) setOf("scopeBasis") else emptySet(),
            optional = if (schemaVersion >= 2) emptySet() else setOf("scopeBasis"),
        )
        val requirementObj = scopeObj.obj("qualificationRequirement", scopePath)
        val requirementPath = "$scopePath.qualificationRequirement"
        requirementObj.checkFields(
            requirementPath,
            required = setOf("kind", "refs"),
            optional = emptySet(),
        )
        val requirementKind = requirementObj.nonEmptyString(requirementPath, "kind")
        val refs = requirementObj.qualificationRefList(requirementPath, "refs")
        val requirement = when (requirementKind) {
            "UNRESTRICTED" -> {
                if (refs.isNotEmpty()) {
                    fail(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$requirementPath.refs",
                        "UNRESTRICTED qualification requirement must not have refs",
                    )
                }
                QualificationRequirement.Unrestricted
            }
            "ANY_OF" -> QualificationRequirement.AnyOf(refs)
            "ALL_OF" -> QualificationRequirement.AllOf(refs)
            else -> fail(
                PolicyLoadIssueCode.UNKNOWN_ENUM,
                "$requirementPath.kind",
                "unknown qualification requirement kind \"$requirementKind\"",
            )
        }
        val conditionList = scopeObj.stringList(scopePath, "requiredConditions", allowEmpty = true)
        if (conditionList.distinct().size != conditionList.size) {
            fail(
                PolicyLoadIssueCode.INVALID_VALUE,
                "$scopePath.requiredConditions",
                "duplicate required condition",
            )
        }
        val scopeBasis = if (scopeObj.fields.containsKey("scopeBasis")) {
            scopeObj.enum<ScopeBasis>(scopePath, "scopeBasis")
        } else {
            ScopeBasis.NORMATIVE_INTERVAL
        }
        val scope = RuleScope(
            jurisdictionId = scopeObj.nonEmptyString(scopePath, "jurisdictionId"),
            subareaId = scopeObj.optionalNonEmptyString(scopePath, "subareaId"),
            frequencyIntervalsHz = scopeObj.intervalList(scopePath, "frequencyIntervals"),
            modes = scopeObj.enumSet<EmissionClass>(scopePath, "modes"),
            applications = scopeObj.enumSet<ApplicationPurpose>(scopePath, "applications"),
            qualificationRequirement = requirement,
            territorialCondition = scopeObj.enum(scopePath, "territorialCondition"),
            requiredConditions = conditionList.toSet(),
            scopeBasis = scopeBasis,
        )
        val raster = obj.optionalObject(path, "nominalRaster")?.let { rasterObj ->
            val rasterPath = "$path.nominalRaster"
            rasterObj.checkFields(rasterPath, required = setOf("originHz", "stepHz"), optional = emptySet())
            NominalRaster(
                originHz = rasterObj.long(rasterPath, "originHz"),
                stepHz = rasterObj.long(rasterPath, "stepHz"),
            )
        }
        val relations = if (obj.fields.containsKey("relations")) {
            obj.array(path, "relations").items.mapIndexed { index, item ->
                val relPath = "$path.relations[$index]"
                val relObj = item.asObject(relPath)
                relObj.checkFields(relPath, required = setOf("type", "targetRuleId"), optional = emptySet())
                RuleRelation(
                    type = relObj.enum(relPath, "type"),
                    targetRuleId = relObj.nonEmptyString(relPath, "targetRuleId"),
                )
            }
        } else {
            emptyList()
        }
        val dependsOnFootprint = if (obj.fields.containsKey("dependsOnFootprint")) {
            obj.boolean(path, "dependsOnFootprint")
        } else {
            false
        }
        return PolicyRule(
            id = obj.nonEmptyString(path, "id"),
            dimension = obj.enum(path, "dimension"),
            effect = obj.enum(path, "effect"),
            binding = obj.enum(path, "binding"),
            sourceRefs = obj.stringList(path, "sourceRefs", allowEmpty = false),
            scope = scope,
            nominalRaster = raster,
            dependsOnFootprint = dependsOnFootprint,
            relations = relations,
        )
    }

    private val nominalDimensions = setOf(
        RuleDimension.ATTRIBUTION,
        RuleDimension.PRIVILEGE,
        RuleDimension.EMISSION,
        RuleDimension.APPLICATION,
        RuleDimension.CONDITIONS,
        RuleDimension.RASTER,
    )

    private fun validatePackage(manifest: PolicyManifest, payload: ParsedPayload): List<PolicyLoadIssue> {
        val issues = mutableListOf<PolicyLoadIssue>()

        fun add(code: PolicyLoadIssueCode, path: String, detail: String) {
            issues += PolicyLoadIssue(code, path, detail)
        }

        if (manifest.jurisdictionIds.distinct().size != manifest.jurisdictionIds.size) {
            add(PolicyLoadIssueCode.INVALID_VALUE, "manifest.jurisdictions", "duplicate jurisdiction id")
        }
        if (manifest.sourceRefs.distinct().size != manifest.sourceRefs.size) {
            add(PolicyLoadIssueCode.INVALID_VALUE, "manifest.sourceRefs", "duplicate source reference")
        }
        if (manifest.effectiveTo != null && manifest.effectiveTo < manifest.effectiveFrom) {
            add(PolicyLoadIssueCode.INVALID_DATE, "manifest.effectiveTo", "effectiveTo precedes effectiveFrom")
        }
        if (manifest.reviewDueAt < manifest.reviewedAt) {
            add(PolicyLoadIssueCode.INVALID_DATE, "manifest.reviewDueAt", "reviewDueAt precedes reviewedAt")
        }

        val sourceIds = mutableSetOf<String>()
        payload.sources.forEachIndexed { index, source ->
            if (!sourceIds.add(source.id)) {
                add(PolicyLoadIssueCode.DUPLICATE_ID, "payload.sources[$index].id", "duplicate source id")
            }
        }
        manifest.sourceRefs.filterNot { it in sourceIds }.forEach { ref ->
            add(PolicyLoadIssueCode.UNKNOWN_SOURCE_REF, "manifest.sourceRefs", "unknown source $ref")
        }

        fun validateSourceRefs(
            path: String,
            refs: List<String>,
            allowEmpty: Boolean,
        ) {
            if (refs.isEmpty() && !allowEmpty) {
                add(PolicyLoadIssueCode.INVALID_VALUE, path, "sourceRefs must not be empty")
            }
            if (refs.distinct().size != refs.size) {
                add(PolicyLoadIssueCode.INVALID_VALUE, path, "duplicate source reference")
            }
            refs.filterNot { it in sourceIds }.forEach { ref ->
                add(PolicyLoadIssueCode.UNKNOWN_SOURCE_REF, path, "unknown source $ref")
            }
        }

        val coverageIds = mutableSetOf<String>()
        payload.coverage.forEachIndexed { index, coverage ->
            val path = "payload.coverage[$index]"
            if (!coverageIds.add(coverage.id)) {
                add(PolicyLoadIssueCode.DUPLICATE_ID, "$path.id", "duplicate coverage id")
            }
            if (coverage.jurisdictionId !in manifest.jurisdictionIds) {
                add(
                    PolicyLoadIssueCode.SCOPE_MISMATCH,
                    "$path.jurisdictionId",
                    "coverage jurisdiction is not declared by the manifest",
                )
            }
            if (coverage.frequencyIntervalsHz.isEmpty()) {
                add(PolicyLoadIssueCode.INVALID_VALUE, "$path.frequencyIntervals", "must not be empty")
            }
            coverage.frequencyIntervalsHz.forEachIndexed { intervalIndex, interval ->
                if (!interval.isValid()) {
                    add(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$path.frequencyIntervals[$intervalIndex]",
                        "invalid frequency interval",
                    )
                }
            }
            when (coverage.scopeBasis) {
                ScopeBasis.NORMATIVE_INTERVAL -> if (coverage.unresolvedBoundaryHz.isNotEmpty()) {
                    add(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$path.unresolvedBoundaryHz",
                        "unresolved boundary points require DERIVED_PRODUCT_STRICT_INTERIOR scope",
                    )
                }
                ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR -> {
                    val inclusive = coverage.frequencyIntervalsHz.withIndex().filter {
                        it.value.lowInclusive || it.value.highInclusive
                    }
                    inclusive.forEach { (intervalIndex, _) ->
                        add(
                            PolicyLoadIssueCode.INVALID_VALUE,
                            "$path.frequencyIntervals[$intervalIndex]",
                            "derived product scope intervals must be strict interior (both endpoints exclusive)",
                        )
                    }
                    if (coverage.unresolvedBoundaryHz.isEmpty()) {
                        add(
                            PolicyLoadIssueCode.INVALID_VALUE,
                            "$path.unresolvedBoundaryHz",
                            "derived product scope must declare exact unresolved boundary points",
                        )
                    }
                    if (coverage.unresolvedBoundaryHz.any { it <= 0L }) {
                        add(
                            PolicyLoadIssueCode.INVALID_VALUE,
                            "$path.unresolvedBoundaryHz",
                            "boundary frequencies must be positive exact Hz values",
                        )
                    }
                    if (coverage.unresolvedBoundaryHz.distinct().size != coverage.unresolvedBoundaryHz.size) {
                        add(
                            PolicyLoadIssueCode.INVALID_VALUE,
                            "$path.unresolvedBoundaryHz",
                            "duplicate unresolved boundary point",
                        )
                    }
                    val endpoints = coverage.frequencyIntervalsHz.flatMap { listOf(it.lowHz, it.highHz) }.toSet()
                    val declaredBoundaries = coverage.unresolvedBoundaryHz.toSet()
                    if (declaredBoundaries != endpoints) {
                        add(
                            PolicyLoadIssueCode.INVALID_VALUE,
                            "$path.unresolvedBoundaryHz",
                            "unresolved boundary points must exactly match the interval endpoints",
                        )
                    }
                    coverage.unresolvedBoundaryHz.forEach { boundaryHz ->
                        val inside = coverage.frequencyIntervalsHz.any {
                            boundaryHz > it.lowHz && boundaryHz < it.highHz
                        }
                        if (inside) {
                            add(
                                PolicyLoadIssueCode.INVALID_VALUE,
                                "$path.unresolvedBoundaryHz",
                                "unresolved boundary point $boundaryHz is inside a covered interval",
                            )
                        }
                    }
                }
            }
            if (coverage.rasterApplicability == RasterApplicability.UNRESOLVED) {
                if (RuleDimension.RASTER !in coverage.dimensions) {
                    add(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$path.rasterApplicability",
                        "UNRESOLVED raster applicability requires the RASTER dimension",
                    )
                }
                val conflictingRasterRules = payload.rules.filter { rule ->
                    rule.dimension == RuleDimension.RASTER &&
                        rule.scope.jurisdictionId == coverage.jurisdictionId &&
                        rule.scope.frequencyIntervalsHz.any { ruleInterval ->
                            coverage.frequencyIntervalsHz.any { coverageInterval ->
                                ruleInterval.overlaps(coverageInterval)
                            }
                        }
                }
                if (conflictingRasterRules.isNotEmpty()) {
                    add(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$path.rasterApplicability",
                        "UNRESOLVED raster applicability conflicts with explicit raster rule " +
                            conflictingRasterRules.map { it.id }.sorted().joinToString(","),
                    )
                }
            }
            if (coverage.modes.isEmpty()) {
                add(PolicyLoadIssueCode.INVALID_VALUE, "$path.modes", "must not be empty")
            }
            if (coverage.applications.isEmpty()) {
                add(PolicyLoadIssueCode.INVALID_VALUE, "$path.applications", "must not be empty")
            }
            when (coverage.qualificationSelector.kind) {
                QualificationSelectorKind.ANY -> if (coverage.qualificationSelector.refs.isNotEmpty()) {
                    add(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$path.qualificationSelector.refs",
                        "ANY selector must not declare references",
                    )
                }
                QualificationSelectorKind.ANY_OF -> if (coverage.qualificationSelector.refs.isEmpty()) {
                    add(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$path.qualificationSelector.refs",
                        "ANY_OF selector requires references",
                    )
                }
            }
            coverage.qualificationSelector.refs.forEachIndexed { refIndex, ref ->
                if (!validQualificationRef(ref)) {
                    add(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$path.qualificationSelector.refs[$refIndex]",
                        "qualification reference contains a blank field",
                    )
                }
            }
            if (coverage.dimensions.isEmpty()) {
                add(PolicyLoadIssueCode.INVALID_VALUE, "$path.dimensions", "must not be empty")
            }
            if (coverage.dimensions.any { it !in nominalDimensions }) {
                add(
                    PolicyLoadIssueCode.INVALID_VALUE,
                    "$path.dimensions",
                    "coverage may only declare nominal dimensions",
                )
            }
            validateSourceRefs("$path.sourceRefs", coverage.sourceRefs, allowEmpty = false)
        }

        val ruleIds = mutableSetOf<String>()
        payload.rules.forEachIndexed { index, rule ->
            if (!ruleIds.add(rule.id)) {
                add(PolicyLoadIssueCode.DUPLICATE_ID, "payload.rules[$index].id", "duplicate rule id")
            }
        }
        val rulesById = payload.rules.associateBy { it.id }
        payload.rules.forEachIndexed { index, rule ->
            val path = "payload.rules[$index]"
            if (rule.scope.jurisdictionId !in manifest.jurisdictionIds) {
                add(
                    PolicyLoadIssueCode.SCOPE_MISMATCH,
                    "$path.scope.jurisdictionId",
                    "rule jurisdiction is not declared by the manifest",
                )
            }
            if (rule.scope.frequencyIntervalsHz.isEmpty()) {
                add(PolicyLoadIssueCode.INVALID_VALUE, "$path.scope.frequencyIntervals", "must not be empty")
            }
            rule.scope.frequencyIntervalsHz.forEachIndexed { intervalIndex, interval ->
                if (!interval.isValid()) {
                    add(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$path.scope.frequencyIntervals[$intervalIndex]",
                        "invalid frequency interval",
                    )
                }
                if (rule.scope.scopeBasis == ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR &&
                    (interval.lowInclusive || interval.highInclusive)
                ) {
                    add(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$path.scope.frequencyIntervals[$intervalIndex]",
                        "derived product rule scope intervals must be strict interior",
                    )
                }
            }
            if (rule.scope.modes.isEmpty()) {
                add(PolicyLoadIssueCode.INVALID_VALUE, "$path.scope.modes", "must not be empty")
            }
            if (rule.scope.applications.isEmpty()) {
                add(PolicyLoadIssueCode.INVALID_VALUE, "$path.scope.applications", "must not be empty")
            }
            when (val requirement = rule.scope.qualificationRequirement) {
                QualificationRequirement.Unrestricted -> Unit
                is QualificationRequirement.AnyOf -> {
                    if (requirement.refs.isEmpty()) {
                        add(PolicyLoadIssueCode.INVALID_VALUE, "$path.scope.qualificationRequirement.refs", "must not be empty")
                    }
                    requirement.refs.forEachIndexed { refIndex, ref ->
                        if (!validQualificationRef(ref)) {
                            add(
                                PolicyLoadIssueCode.INVALID_VALUE,
                                "$path.scope.qualificationRequirement.refs[$refIndex]",
                                "qualification reference contains a blank field",
                            )
                        }
                    }
                }
                is QualificationRequirement.AllOf -> {
                    if (requirement.refs.isEmpty()) {
                        add(PolicyLoadIssueCode.INVALID_VALUE, "$path.scope.qualificationRequirement.refs", "must not be empty")
                    }
                    requirement.refs.forEachIndexed { refIndex, ref ->
                        if (!validQualificationRef(ref)) {
                            add(
                                PolicyLoadIssueCode.INVALID_VALUE,
                                "$path.scope.qualificationRequirement.refs[$refIndex]",
                                "qualification reference contains a blank field",
                            )
                        }
                    }
                }
            }
            if (rule.scope.requiredConditions.any { condition ->
                    condition.isBlank() || condition.any { it.isWhitespace() }
                }
            ) {
                add(PolicyLoadIssueCode.INVALID_VALUE, "$path.scope.requiredConditions", "condition ids must be non-blank tokens")
            }
            if (manifest.schemaVersion >= 2) {
                val supportedConditions = SimplexConditionId.entries.map { it.wireId }.toSet()
                rule.scope.requiredConditions.filterNot { it in supportedConditions }.forEach { condition ->
                    add(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$path.scope.requiredConditions",
                        "unknown condition id \"$condition\"",
                    )
                }
            }
            validateSourceRefs("$path.sourceRefs", rule.sourceRefs, allowEmpty = false)

            when (rule.dimension) {
                RuleDimension.ADVICE -> {
                    if (rule.effect !in setOf(
                            RuleEffect.CALLING,
                            RuleEffect.PRIORITY,
                            RuleEffect.AVOID,
                            RuleEffect.RECOMMEND,
                        )
                    ) {
                        add(
                            PolicyLoadIssueCode.INVALID_VALUE,
                            "$path.effect",
                            "advice dimension requires an advice effect",
                        )
                    }
                }
                else -> {
                    if (rule.effect !in setOf(RuleEffect.ALLOW, RuleEffect.DENY, RuleEffect.REQUIRE)) {
                        add(
                            PolicyLoadIssueCode.INVALID_VALUE,
                            "$path.effect",
                            "normative dimension requires ALLOW, DENY or REQUIRE",
                        )
                    }
                    if (rule.binding != BindingForce.BINDING) {
                        add(
                            PolicyLoadIssueCode.INVALID_VALUE,
                            "$path.binding",
                            "normative rules must be binding",
                        )
                    }
                }
            }
            if (rule.dimension == RuleDimension.RASTER) {
                val raster = rule.nominalRaster
                if (raster == null || !raster.isValid()) {
                    add(
                        PolicyLoadIssueCode.INVALID_VALUE,
                        "$path.nominalRaster",
                        "RASTER rules require a valid nominal raster",
                    )
                }
            } else if (rule.nominalRaster != null) {
                add(
                    PolicyLoadIssueCode.INVALID_VALUE,
                    "$path.nominalRaster",
                    "nominalRaster is only valid on RASTER rules",
                )
            }
            rule.relations.forEachIndexed { relationIndex, relation ->
                val relPath = "$path.relations[$relationIndex]"
                val target = rulesById[relation.targetRuleId]
                if (target == null) {
                    add(
                        PolicyLoadIssueCode.UNKNOWN_RULE_RELATION,
                        relPath,
                        "unknown target rule ${relation.targetRuleId}",
                    )
                } else {
                    if (target.id == rule.id) {
                        add(PolicyLoadIssueCode.RELATION_CYCLE, relPath, "rule relation points to itself")
                    }
                    if (target.dimension != rule.dimension) {
                        add(
                            PolicyLoadIssueCode.SCOPE_MISMATCH,
                            relPath,
                            "rule relation must target the same dimension",
                        )
                    }
                }
            }
        }
        val cycle = findRelationCycle(payload.rules)
        if (cycle != null) {
            add(PolicyLoadIssueCode.RELATION_CYCLE, "payload.rules", "rule relation cycle involving $cycle")
        }
        return issues
    }

    private fun findRelationCycle(rules: List<PolicyRule>): String? {
        val byId = rules.associateBy { it.id }
        val state = mutableMapOf<String, Int>() // 0 absent, 1 visiting, 2 done
        fun visit(id: String): String? {
            when (state[id]) {
                1 -> return id
                2 -> return null
            }
            state[id] = 1
            val rule = byId[id]
            if (rule != null) {
                for (relation in rule.relations) {
                    if (byId.containsKey(relation.targetRuleId)) {
                        val cycle = visit(relation.targetRuleId)
                        if (cycle != null) return cycle
                    }
                }
            }
            state[id] = 2
            return null
        }
        return rules.asSequence().map { it.id }.firstNotNullOfOrNull { visit(it) }
    }

    private fun validQualificationRef(ref: QualificationRef): Boolean =
        ref.issuerJurisdictionId.isNotBlank() && ref.qualificationId.isNotBlank()

    private fun fail(code: PolicyLoadIssueCode, path: String, detail: String): Nothing =
        throw LoadFailure(PolicyLoadIssue(code, path, detail))

    private fun reject(code: PolicyLoadIssueCode, path: String, detail: String): PolicyLoadResult =
        PolicyLoadResult.Rejected(listOf(PolicyLoadIssue(code, path, detail)))

    private fun JsonValue.asObject(path: String): JsonValue.Obj =
        this as? JsonValue.Obj
            ?: fail(PolicyLoadIssueCode.INVALID_TYPE, path, "expected object")

    private fun JsonValue.Obj.checkFields(
        path: String,
        required: Set<String>,
        optional: Set<String>,
    ) {
        val missing = required - fields.keys
        if (missing.isNotEmpty()) {
            val name = missing.sorted().first()
            fail(PolicyLoadIssueCode.MISSING_FIELD, "$path.$name", "missing required field")
        }
        val unknown = fields.keys - required - optional
        if (unknown.isNotEmpty()) {
            val name = unknown.sorted().first()
            fail(PolicyLoadIssueCode.UNKNOWN_FIELD, "$path.$name", "unknown field")
        }
    }

    private fun JsonValue.Obj.string(path: String, name: String): String {
        val value = fields[name] ?: fail(PolicyLoadIssueCode.MISSING_FIELD, "$path.$name", "missing field")
        return when (value) {
            is JsonValue.Str -> value.value
            else -> fail(PolicyLoadIssueCode.INVALID_TYPE, "$path.$name", "expected string")
        }
    }

    private fun JsonValue.Obj.nonEmptyString(path: String, name: String): String =
        string(path, name).also {
            if (it.isBlank()) fail(PolicyLoadIssueCode.INVALID_VALUE, "$path.$name", "must not be blank")
        }

    private fun JsonValue.Obj.optionalNonEmptyString(path: String, name: String): String? {
        if (!fields.containsKey(name)) return null
        return when (val value = fields[name]) {
            JsonValue.Null -> null
            is JsonValue.Str -> value.value.also {
                if (it.isBlank()) fail(PolicyLoadIssueCode.INVALID_VALUE, "$path.$name", "must not be blank")
            }
            else -> fail(PolicyLoadIssueCode.INVALID_TYPE, "$path.$name", "expected string or null")
        }
    }

    private fun JsonValue.Obj.long(path: String, name: String): Long {
        val value = fields[name] ?: fail(PolicyLoadIssueCode.MISSING_FIELD, "$path.$name", "missing field")
        val num = value as? JsonValue.Num
            ?: fail(PolicyLoadIssueCode.INVALID_TYPE, "$path.$name", "expected integer")
        if (!num.raw.matches(Regex("-?(0|[1-9][0-9]*)"))) {
            fail(PolicyLoadIssueCode.INVALID_TYPE, "$path.$name", "expected integer")
        }
        return num.raw.toLongOrNull()
            ?: fail(PolicyLoadIssueCode.INVALID_VALUE, "$path.$name", "integer is out of range")
    }

    private fun Long.toIntChecked(path: String): Int {
        if (this !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            fail(PolicyLoadIssueCode.INVALID_VALUE, path, "integer is out of range")
        }
        return toInt()
    }

    private fun JsonValue.Obj.boolean(path: String, name: String): Boolean {
        val value = fields[name] ?: fail(PolicyLoadIssueCode.MISSING_FIELD, "$path.$name", "missing field")
        return when (value) {
            is JsonValue.Bool -> value.value
            else -> fail(PolicyLoadIssueCode.INVALID_TYPE, "$path.$name", "expected boolean")
        }
    }

    private fun JsonValue.Obj.array(path: String, name: String): JsonValue.Arr {
        val value = fields[name] ?: fail(PolicyLoadIssueCode.MISSING_FIELD, "$path.$name", "missing field")
        return value as? JsonValue.Arr
            ?: fail(PolicyLoadIssueCode.INVALID_TYPE, "$path.$name", "expected array")
    }

    private fun JsonValue.Obj.obj(name: String, path: String): JsonValue.Obj {
        val value = fields[name] ?: fail(PolicyLoadIssueCode.MISSING_FIELD, "$path.$name", "missing field")
        return value.asObject("$path.$name")
    }

    private fun JsonValue.Obj.optionalObject(path: String, name: String): JsonValue.Obj? {
        if (!fields.containsKey(name)) return null
        return when (val value = fields[name]) {
            JsonValue.Null -> null
            is JsonValue.Obj -> value
            else -> fail(PolicyLoadIssueCode.INVALID_TYPE, "$path.$name", "expected object or null")
        }
    }

    private fun JsonValue.Obj.longList(path: String, name: String): List<Long> {
        val array = array(path, name)
        return array.items.mapIndexed { index, item ->
            val itemPath = "$path.$name[$index]"
            val num = item as? JsonValue.Num
                ?: fail(PolicyLoadIssueCode.INVALID_TYPE, itemPath, "expected integer")
            if (!num.raw.matches(Regex("-?(0|[1-9][0-9]*)"))) {
                fail(PolicyLoadIssueCode.INVALID_TYPE, itemPath, "expected integer")
            }
            num.raw.toLongOrNull()
                ?: fail(PolicyLoadIssueCode.INVALID_VALUE, itemPath, "integer is out of range")
        }
    }

    private fun JsonValue.Obj.stringList(path: String, name: String, allowEmpty: Boolean): List<String> {
        val array = array(path, name)
        val result = array.items.mapIndexed { index, item ->
            val value = item as? JsonValue.Str
                ?: fail(PolicyLoadIssueCode.INVALID_TYPE, "$path.$name[$index]", "expected string")
            if (value.value.isBlank()) {
                fail(PolicyLoadIssueCode.INVALID_VALUE, "$path.$name[$index]", "must not be blank")
            }
            value.value
        }
        if (result.isEmpty() && !allowEmpty) {
            fail(PolicyLoadIssueCode.INVALID_VALUE, "$path.$name", "must not be empty")
        }
        return result
    }

    private inline fun <reified E : Enum<E>> JsonValue.Obj.enum(path: String, name: String): E {
        val raw = nonEmptyString(path, name)
        return enumValues<E>().firstOrNull { it.name == raw }
            ?: fail(PolicyLoadIssueCode.UNKNOWN_ENUM, "$path.$name", "unknown enum value \"$raw\"")
    }

    private inline fun <reified E : Enum<E>> JsonValue.Obj.enumSet(path: String, name: String): Set<E> {
        val array = array(path, name)
        return array.items.mapIndexed { index, item ->
            val raw = (item as? JsonValue.Str)?.value
                ?: fail(PolicyLoadIssueCode.INVALID_TYPE, "$path.$name[$index]", "expected string")
            enumValues<E>().firstOrNull { it.name == raw }
                ?: fail(PolicyLoadIssueCode.UNKNOWN_ENUM, "$path.$name[$index]", "unknown enum value \"$raw\"")
        }.toSet()
    }

    private fun JsonValue.Obj.intervalList(path: String, name: String): List<FrequencyInterval> =
        array(path, name).items.mapIndexed { index, item ->
            val itemPath = "$path.$name[$index]"
            val obj = item.asObject(itemPath)
            obj.checkFields(
                itemPath,
                required = setOf("lowHz", "lowInclusive", "highHz", "highInclusive"),
                optional = emptySet(),
            )
            FrequencyInterval(
                lowHz = obj.long(itemPath, "lowHz"),
                lowInclusive = obj.boolean(itemPath, "lowInclusive"),
                highHz = obj.long(itemPath, "highHz"),
                highInclusive = obj.boolean(itemPath, "highInclusive"),
            )
        }

    private fun JsonValue.Obj.qualificationRefList(path: String, name: String): List<QualificationRef> =
        array(path, name).items.mapIndexed { index, item ->
            val itemPath = "$path.$name[$index]"
            val obj = item.asObject(itemPath)
            obj.checkFields(
                itemPath,
                required = setOf("issuerJurisdictionId", "qualificationId"),
                optional = emptySet(),
            )
            QualificationRef(
                issuerJurisdictionId = obj.nonEmptyString(itemPath, "issuerJurisdictionId"),
                qualificationId = obj.nonEmptyString(itemPath, "qualificationId"),
            )
        }

    private fun JsonValue.Obj.date(path: String, name: String): LocalDate {
        val raw = nonEmptyString(path, name)
        return parseDate(raw, "$path.$name")
    }

    private fun JsonValue.Obj.nullableDate(path: String, name: String): LocalDate? {
        if (!fields.containsKey(name)) return null
        return when (val value = fields[name]) {
            JsonValue.Null -> null
            is JsonValue.Str -> parseDate(value.value, "$path.$name")
            else -> fail(PolicyLoadIssueCode.INVALID_TYPE, "$path.$name", "expected date string or null")
        }
    }

    private fun parseDate(raw: String, path: String): LocalDate =
        try {
            LocalDate.parse(raw)
        } catch (_: DateTimeException) {
            fail(PolicyLoadIssueCode.INVALID_DATE, path, "expected ISO-8601 date")
        }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(Locale.ROOT, it) }

    internal fun isProductionSnapshotIntact(snapshot: PolicySnapshot): Boolean {
        val production = snapshot as? ValidatedProductionSnapshot ?: return false
        return production.isIntact()
    }

    /**
     * Non-forgeable production snapshot: private nested class, private
     * constructor, no data-class copy, defensively frozen contents and an
     * integrity digest recomputed before trusted LIVE use.
     */
    private class ValidatedProductionSnapshot(
        manifest: PolicyManifest,
        sources: List<PolicySource>,
        coverage: List<CoverageDeclaration>,
        rules: List<PolicyRule>,
        private val manifestSha256: String,
        private val approvedPayloadSha256: String,
    ) : PolicySnapshot {
        override val manifest: PolicyManifest = freezeManifest(manifest)
        override val sources: List<PolicySource> = freezeList(sources)
        override val coverage: List<CoverageDeclaration> = freezeList(coverage.map(::freezeCoverage))
        override val rules: List<PolicyRule> = freezeList(rules.map(::freezeRule))
        override val activation: PolicyActivation = PolicyActivation.PRODUCTION
        private val integrityDigest: String = snapshotDigest(
            manifest = this.manifest,
            sources = this.sources,
            coverage = this.coverage,
            rules = this.rules,
            manifestSha256 = manifestSha256,
            payloadSha256 = approvedPayloadSha256,
        )

        fun isIntact(): Boolean =
            manifest.payloadSha256 == approvedPayloadSha256 &&
                integrityDigest == snapshotDigest(
                    manifest = manifest,
                    sources = sources,
                    coverage = coverage,
                    rules = rules,
                    manifestSha256 = manifestSha256,
                    payloadSha256 = approvedPayloadSha256,
                )
    }

    private class LoadFailure(val issue: PolicyLoadIssue) : Exception(issue.detail)
}

private fun <T> freezeList(items: List<T>): List<T> =
    Collections.unmodifiableList(ArrayList(items))

private fun <T> freezeSet(items: Set<T>): Set<T> =
    Collections.unmodifiableSet(LinkedHashSet(items))

private fun freezeManifest(manifest: PolicyManifest): PolicyManifest = manifest.copy(
    jurisdictionIds = freezeList(manifest.jurisdictionIds),
    sourceRefs = freezeList(manifest.sourceRefs),
)

private fun freezeCoverage(coverage: CoverageDeclaration): CoverageDeclaration = coverage.copy(
    frequencyIntervalsHz = freezeList(coverage.frequencyIntervalsHz),
    modes = freezeSet(coverage.modes),
    applications = freezeSet(coverage.applications),
    qualificationSelector = coverage.qualificationSelector.copy(
        refs = freezeList(coverage.qualificationSelector.refs),
    ),
    dimensions = freezeSet(coverage.dimensions),
    sourceRefs = freezeList(coverage.sourceRefs),
    unresolvedBoundaryHz = freezeList(coverage.unresolvedBoundaryHz),
)

private fun freezeRequirement(requirement: QualificationRequirement): QualificationRequirement = when (requirement) {
    QualificationRequirement.Unrestricted -> requirement
    is QualificationRequirement.AnyOf -> requirement.copy(refs = freezeList(requirement.refs))
    is QualificationRequirement.AllOf -> requirement.copy(refs = freezeList(requirement.refs))
}

private fun freezeRule(rule: PolicyRule): PolicyRule = rule.copy(
    sourceRefs = freezeList(rule.sourceRefs),
    scope = rule.scope.copy(
        frequencyIntervalsHz = freezeList(rule.scope.frequencyIntervalsHz),
        modes = freezeSet(rule.scope.modes),
        applications = freezeSet(rule.scope.applications),
        qualificationRequirement = freezeRequirement(rule.scope.qualificationRequirement),
        requiredConditions = freezeSet(rule.scope.requiredConditions),
    ),
    relations = freezeList(rule.relations),
)

private fun snapshotDigest(
    manifest: PolicyManifest,
    sources: List<PolicySource>,
    coverage: List<CoverageDeclaration>,
    rules: List<PolicyRule>,
    manifestSha256: String,
    payloadSha256: String,
): String {
    val content = buildString {
        appendLine("manifestSha256=$manifestSha256")
        appendLine("payloadSha256=$payloadSha256")
        appendLine("manifest=$manifest")
        sources.forEach { appendLine("source=$it") }
        coverage.forEach { appendLine("coverage=$it") }
        rules.forEach { appendLine("rule=$it") }
    }
    return MessageDigest.getInstance("SHA-256")
        .digest(content.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(Locale.ROOT, it) }
}
