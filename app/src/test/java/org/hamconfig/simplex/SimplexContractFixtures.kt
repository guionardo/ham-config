package org.hamconfig.simplex

import org.hamconfig.config.ChannelMode
import java.time.LocalDate

/**
 * Synthetic/test-only contract fixtures. Nothing here is a qualified BR policy
 * package or a production asset. Documentary boundary inputs are read from the
 * immutable 2026-12-31.2 test snapshot without modifying it.
 */
object SimplexContractFixtures {
    const val BR_SOURCE_ID = "TEST.SRC.BR.DERIVED"

    data class SegmentRow(
        val id: String,
        val lowHz: Long,
        val highHz: Long,
        val modes: String,
        val application: String,
    )

    private fun resourceText(path: String): String =
        SimplexContractFixtures::class.java.getResourceAsStream(path)?.use {
            it.readBytes().toString(Charsets.UTF_8)
        } ?: error("missing test resource $path")

    fun documentarySegments(): List<SegmentRow> =
        resourceText("/test-data/br-nominal/2026-12-31.2/segments.tsv")
            .trimEnd()
            .lines()
            .drop(1)
            .map { line ->
                val cells = line.split('\t')
                SegmentRow(cells[0], cells[1].toLong(), cells[2].toLong(), cells[3], cells[4])
            }

    fun documentaryBoundaries(): List<Long> =
        resourceText("/test-data/br-nominal/2026-12-31.2/coverage.tsv")
            .trimEnd()
            .lines()
            .drop(1)
            .map { line -> line.split('\t')[0].toLong() }

    fun documentaryCaseIds(): List<String> =
        resourceText("/test-data/br-nominal/2026-12-31.2/cases.tsv")
            .trimEnd()
            .lines()
            .drop(1)
            .map { line -> line.split('\t')[0] }

    private fun jsonString(value: String): String =
        buildString {
            append('"')
            value.forEach { ch ->
                when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
            append('"')
        }

    private fun intervalJson(interval: FrequencyInterval): String =
        """{"lowHz":${interval.lowHz},"lowInclusive":${interval.lowInclusive},"highHz":${interval.highHz},"highInclusive":${interval.highInclusive}}"""

    fun derivedBoundarySnapshot(): PolicySnapshot {
        val segments = documentarySegments()
        val boundaries = documentaryBoundaries()
        val intervals = segments.map {
            FrequencyInterval(it.lowHz, lowInclusive = false, highHz = it.highHz, highInclusive = false)
        }
        val intervalsJson = intervals.joinToString(",") { intervalJson(it) }
        val boundariesJson = boundaries.joinToString(",")
        val coverage = """
            {
              "id":"COV.BR.DERIVED.TEST",
              "jurisdictionId":"BR",
              "subareaId":null,
              "frequencyIntervals":[$intervalsJson],
              "modes":["ANALOG_FM"],
              "applications":["SIMPLEX_CONVERSATION","CALLING"],
              "qualificationSelector":{"kind":"ANY_OF","refs":[
                {"issuerJurisdictionId":"BR","qualificationId":"COER.A"},
                {"issuerJurisdictionId":"BR","qualificationId":"COER.B"},
                {"issuerJurisdictionId":"BR","qualificationId":"COER.C"}
              ]},
              "territorialCondition":"DOMESTIC",
              "dimensions":["ATTRIBUTION","PRIVILEGE","EMISSION","APPLICATION","CONDITIONS"],
              "completeness":"EXHAUSTIVE",
              "absenceSemantics":"DENY",
              "sourceRefs":["$BR_SOURCE_ID"],
              "scopeBasis":"DERIVED_PRODUCT_STRICT_INTERIOR",
              "unresolvedBoundaryHz":[$boundariesJson],
              "rasterApplicability":"KNOWN"
            }
        """.trimIndent().replace("\n", " ")
        fun rule(id: String, dimension: RuleDimension, effect: RuleEffect): String {
            val requirement = if (dimension == RuleDimension.PRIVILEGE) {
                """{"kind":"ANY_OF","refs":[
                    {"issuerJurisdictionId":"BR","qualificationId":"COER.A"},
                    {"issuerJurisdictionId":"BR","qualificationId":"COER.B"},
                    {"issuerJurisdictionId":"BR","qualificationId":"COER.C"}
                ]}"""
            } else {
                """{"kind":"UNRESTRICTED","refs":[]}"""
            }
            return """
                {
                  "id":"$id",
                  "dimension":"${dimension.name}",
                  "effect":"${effect.name}",
                  "binding":"BINDING",
                  "sourceRefs":["$BR_SOURCE_ID"],
                  "scope":{
                    "jurisdictionId":"BR",
                    "subareaId":null,
                    "frequencyIntervals":[$intervalsJson],
                    "modes":["ANALOG_FM"],
                    "applications":["SIMPLEX_CONVERSATION","CALLING"],
                    "qualificationRequirement":$requirement,
                    "territorialCondition":"DOMESTIC",
                    "requiredConditions":[],
                    "scopeBasis":"DERIVED_PRODUCT_STRICT_INTERIOR"
                  }
                }
            """.trimIndent().replace("\n", " ")
        }
        val rules = listOf(
            rule("TEST.BR.ATTRIBUTION", RuleDimension.ATTRIBUTION, RuleEffect.ALLOW),
            rule("TEST.BR.PRIVILEGE", RuleDimension.PRIVILEGE, RuleEffect.ALLOW),
            rule("TEST.BR.EMISSION", RuleDimension.EMISSION, RuleEffect.ALLOW),
            rule("TEST.BR.APPLICATION", RuleDimension.APPLICATION, RuleEffect.ALLOW),
            rule("TEST.BR.CONDITIONS", RuleDimension.CONDITIONS, RuleEffect.REQUIRE),
        ).joinToString(",")
        val payload = """
            {
              "sources":[{"id":"$BR_SOURCE_ID","document":"Synthetic test-only derived boundary fixture built from documentary test inputs","revision":"test-v1","locator":"test-only generated from immutable .2 TSV inputs"}],
              "coverage":[$coverage],
              "rules":[$rules]
            }
        """.trimIndent().replace("\n", " ")
        val payloadBytes = payload.toByteArray(Charsets.UTF_8)
        val manifest = """
            {
              "schemaVersion": 2,
              "rulesetId": "TEST.BR.DERIVED",
              "revision": "test-1",
              "releaseChannel": "TEST_FIXTURE",
              "qualificationStatus": "QUALIFIED",
              "editorialStatus": "CURRENT",
              "jurisdictions": ["BR"],
              "effectiveFrom": "2026-01-01",
              "effectiveTo": null,
              "reviewedAt": "2026-12-31",
              "reviewDueAt": "2027-12-31",
              "sourceRefs": ["$BR_SOURCE_ID"],
              "payloadSha256": "${SimplexFixtures.sha256Hex(payloadBytes)}"
            }
        """.trimIndent()
        return when (val result = SimplexPolicyLoader.loadTestFixture(payloadBytes, manifest.toByteArray(Charsets.UTF_8))) {
            is PolicyLoadResult.Loaded -> result.snapshot
            is PolicyLoadResult.Rejected -> error("derived test fixture rejected: ${result.issues}")
        }
    }

    fun brOperator(
        qualification: String = "COER.A",
        contextRevision: String = "ctx-test-1",
    ): OperatorContextSnapshot = SimplexFixtures.defaultOperator(
        issuer = "BR",
        operating = "BR",
        qualification = qualification,
        declaredConditions = emptyMap(),
        contextRevision = contextRevision,
    )

    private fun pointRuleJson(
        id: String,
        dimension: RuleDimension,
        effect: RuleEffect,
        intervalJson: String,
    ): String = """
        {
          "id":"$id",
          "dimension":"${dimension.name}",
          "effect":"${effect.name}",
          "binding":"BINDING",
          "sourceRefs":["TEST.SRC.POINT"],
          "scope":{
            "jurisdictionId":"TEST.X",
            "subareaId":null,
            "frequencyIntervals":[$intervalJson],
            "modes":["ANALOG_FM"],
            "applications":["SIMPLEX_CONVERSATION"],
            "qualificationRequirement":{"kind":"UNRESTRICTED","refs":[]},
            "territorialCondition":"DOMESTIC",
            "requiredConditions":[],
            "scopeBasis":"NORMATIVE_INTERVAL"
          }
        }
    """.trimIndent().replace("\n", " ")

    /**
     * Small loaded v2 fixture for exact-boundary positive-coverage regressions.
     * The derived coverage declares only the strict interior and both exact
     * endpoints unresolved; base broad ALLOW/REQUIRE rules deliberately match
     * the endpoints to verify that boundary-only coverage cannot create PASS.
     */
    fun derivedPointSnapshot(
        extraCoverageJson: String = "",
        extraRulesJson: String = "",
    ): PolicySnapshot {
        val broad = """{"lowHz":1000,"lowInclusive":true,"highHz":2000,"highInclusive":true}"""
        val baseRules = listOf(
            pointRuleJson("POINT.ATTR.BROAD.ALLOW", RuleDimension.ATTRIBUTION, RuleEffect.ALLOW, broad),
            pointRuleJson("POINT.PRIV.BROAD.ALLOW", RuleDimension.PRIVILEGE, RuleEffect.ALLOW, broad),
            pointRuleJson("POINT.EMIT.BROAD.ALLOW", RuleDimension.EMISSION, RuleEffect.ALLOW, broad),
            pointRuleJson("POINT.APPS.BROAD.ALLOW", RuleDimension.APPLICATION, RuleEffect.ALLOW, broad),
            pointRuleJson("POINT.COND.BROAD.REQUIRE", RuleDimension.CONDITIONS, RuleEffect.REQUIRE, broad),
        ).joinToString(",")
        val extraCoverage = if (extraCoverageJson.isBlank()) "" else ",$extraCoverageJson"
        val extraRules = if (extraRulesJson.isBlank()) "" else ",$extraRulesJson"
        val payload = """
            {
              "sources":[{"id":"TEST.SRC.POINT","document":"Synthetic v2 point boundary fixture","revision":"v1","locator":"test-only"}],
              "coverage":[{
                "id":"COV.POINT.DERIVED",
                "jurisdictionId":"TEST.X",
                "subareaId":null,
                "frequencyIntervals":[{"lowHz":1000,"lowInclusive":false,"highHz":2000,"highInclusive":false}],
                "modes":["ANALOG_FM"],
                "applications":["SIMPLEX_CONVERSATION"],
                "qualificationSelector":{"kind":"ANY","refs":[]},
                "territorialCondition":"DOMESTIC",
                "dimensions":["ATTRIBUTION","PRIVILEGE","EMISSION","APPLICATION","CONDITIONS"],
                "completeness":"EXHAUSTIVE",
                "absenceSemantics":"DENY",
                "sourceRefs":["TEST.SRC.POINT"],
                "scopeBasis":"DERIVED_PRODUCT_STRICT_INTERIOR",
                "unresolvedBoundaryHz":[1000,2000],
                "rasterApplicability":"KNOWN"
              }$extraCoverage],
              "rules":[$baseRules$extraRules]
            }
        """.trimIndent().replace("\n", " ")
        val payloadBytes = payload.toByteArray(Charsets.UTF_8)
        val manifest = """
            {
              "schemaVersion": 2,
              "rulesetId": "TEST.POINT",
              "revision": "test-1",
              "releaseChannel": "TEST_FIXTURE",
              "qualificationStatus": "QUALIFIED",
              "editorialStatus": "CURRENT",
              "jurisdictions": ["TEST.X"],
              "effectiveFrom": "2026-01-01",
              "effectiveTo": null,
              "reviewedAt": "2026-12-31",
              "reviewDueAt": "2027-12-31",
              "sourceRefs": ["TEST.SRC.POINT"],
              "payloadSha256": "${SimplexFixtures.sha256Hex(payloadBytes)}"
            }
        """.trimIndent()
        return when (val result = SimplexPolicyLoader.loadTestFixture(payloadBytes, manifest.toByteArray(Charsets.UTF_8))) {
            is PolicyLoadResult.Loaded -> result.snapshot
            is PolicyLoadResult.Rejected -> error("point fixture rejected: ${result.issues}")
        }
    }

    fun exactPointRuleJson(
        id: String,
        dimension: RuleDimension,
        effect: RuleEffect,
        lowHz: Long = 1000,
        highHz: Long = 1000,
        scopeBasis: ScopeBasis = ScopeBasis.NORMATIVE_INTERVAL,
    ): String = pointRuleJson(
        id,
        dimension,
        effect,
        """{"lowHz":$lowHz,"lowInclusive":true,"highHz":$highHz,"highInclusive":true}""",
    ).replace("\"scopeBasis\":\"NORMATIVE_INTERVAL\"", "\"scopeBasis\":\"${scopeBasis.name}\"")

    fun realHzSnapshot(
        interval: FrequencyInterval = FrequencyInterval(146_390_000, false, 146_600_000, false),
        boundaries: List<Long> = listOf(146_390_000, 146_600_000),
        extraRules: List<PolicyRule> = emptyList(),
        qualificationId: String? = null,
        rasterApplicability: RasterApplicability = RasterApplicability.KNOWN,
        includeRasterDimension: Boolean = false,
        absenceSemantics: AbsenceSemantics = AbsenceSemantics.UNKNOWN,
    ): TestPolicySnapshot {
        val source = PolicySource(
            id = "TEST.SRC.BR.REALHZ",
            document = "Synthetic real-Hz test-only contract fixture",
            revision = "v1",
            locator = "test-only",
        )
        val selector = if (qualificationId == null) {
            QualificationSelector(QualificationSelectorKind.ANY, emptyList())
        } else {
            QualificationSelector(
                QualificationSelectorKind.ANY_OF,
                listOf(QualificationRef("BR", qualificationId)),
            )
        }
        val requirement = if (qualificationId == null) {
            QualificationRequirement.Unrestricted
        } else {
            QualificationRequirement.AnyOf(listOf(QualificationRef("BR", qualificationId)))
        }
        val dimensions = buildSet {
            addAll(
                listOf(
                    RuleDimension.ATTRIBUTION,
                    RuleDimension.PRIVILEGE,
                    RuleDimension.EMISSION,
                    RuleDimension.APPLICATION,
                    RuleDimension.CONDITIONS,
                ),
            )
            if (includeRasterDimension) add(RuleDimension.RASTER)
        }
        val coverage = CoverageDeclaration(
            id = "COV.BR.REALHZ",
            jurisdictionId = "BR",
            subareaId = null,
            frequencyIntervalsHz = listOf(interval),
            modes = setOf(EmissionClass.ANALOG_FM),
            applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
            qualificationSelector = selector,
            territorialCondition = TerritorialCondition.DOMESTIC,
            dimensions = dimensions,
            completeness = CoverageCompleteness.EXHAUSTIVE,
            absenceSemantics = absenceSemantics,
            sourceRefs = listOf(source.id),
            scopeBasis = ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR,
            unresolvedBoundaryHz = boundaries,
            rasterApplicability = rasterApplicability,
        )
        val rules = listOf(
            SimplexFixtures.rule(
                id = "REAL.ATTRIBUTION",
                dimension = RuleDimension.ATTRIBUTION,
                effect = RuleEffect.ALLOW,
                intervals = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
                qualificationRequirement = requirement,
                sourceRefs = listOf(source.id),
            ).copy(scope = SimplexFixtures.rule("tmp", RuleDimension.ATTRIBUTION, RuleEffect.ALLOW).scope.copy(
                jurisdictionId = "BR",
                frequencyIntervalsHz = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
                qualificationRequirement = requirement,
                scopeBasis = ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR,
            )),
            SimplexFixtures.rule(
                id = "REAL.PRIVILEGE",
                dimension = RuleDimension.PRIVILEGE,
                effect = RuleEffect.ALLOW,
                intervals = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
                qualificationRequirement = requirement,
                sourceRefs = listOf(source.id),
            ).copy(scope = SimplexFixtures.rule("tmp", RuleDimension.PRIVILEGE, RuleEffect.ALLOW).scope.copy(
                jurisdictionId = "BR",
                frequencyIntervalsHz = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
                qualificationRequirement = requirement,
                scopeBasis = ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR,
            )),
            SimplexFixtures.rule(
                id = "REAL.EMISSION",
                dimension = RuleDimension.EMISSION,
                effect = RuleEffect.ALLOW,
                intervals = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
                qualificationRequirement = requirement,
                sourceRefs = listOf(source.id),
            ).copy(scope = SimplexFixtures.rule("tmp", RuleDimension.EMISSION, RuleEffect.ALLOW).scope.copy(
                jurisdictionId = "BR",
                frequencyIntervalsHz = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
                qualificationRequirement = requirement,
                scopeBasis = ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR,
            )),
            SimplexFixtures.rule(
                id = "REAL.APPLICATION",
                dimension = RuleDimension.APPLICATION,
                effect = RuleEffect.ALLOW,
                intervals = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
                qualificationRequirement = requirement,
                sourceRefs = listOf(source.id),
            ).copy(scope = SimplexFixtures.rule("tmp", RuleDimension.APPLICATION, RuleEffect.ALLOW).scope.copy(
                jurisdictionId = "BR",
                frequencyIntervalsHz = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
                qualificationRequirement = requirement,
                scopeBasis = ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR,
            )),
            SimplexFixtures.rule(
                id = "REAL.CONDITIONS",
                dimension = RuleDimension.CONDITIONS,
                effect = RuleEffect.REQUIRE,
                intervals = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
                qualificationRequirement = requirement,
                sourceRefs = listOf(source.id),
            ).copy(scope = SimplexFixtures.rule("tmp", RuleDimension.CONDITIONS, RuleEffect.REQUIRE).scope.copy(
                jurisdictionId = "BR",
                frequencyIntervalsHz = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
                qualificationRequirement = requirement,
                scopeBasis = ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR,
            )),
        ) + extraRules
        val manifest = SimplexFixtures.snapshot().manifest.copy(
            schemaVersion = 2,
            rulesetId = "TEST.BR.REALHZ",
            revision = "test-1",
            jurisdictionIds = listOf("BR"),
            sourceRefs = listOf(source.id),
            effectiveFrom = LocalDate.parse("2026-01-01"),
            reviewedAt = LocalDate.parse("2026-12-31"),
            reviewDueAt = LocalDate.parse("2027-12-31"),
        )
        return TestPolicySnapshot(
            manifest = manifest,
            sources = listOf(source),
            coverage = listOf(coverage),
            rules = rules,
        )
    }

    fun brRequest(
        frequencyHz: Long,
        operator: OperatorContextSnapshot? = brOperator(),
        application: ApplicationPurpose = ApplicationPurpose.SIMPLEX_CONVERSATION,
        adapter: SimplexConfigurationAdapter = SyntheticConfigurationAdapter(),
        context: EvaluationContext = SimplexFixtures.evaluationContext(date = LocalDate.parse("2026-12-31")),
        radioMode: ChannelMode? = ChannelMode.FM,
    ): SimplexEvaluationRequest = SimplexFixtures.request(
        frequencyHz = frequencyHz,
        application = application,
        operator = operator,
        adapter = adapter,
        context = context,
        radioMode = radioMode,
    )
}
