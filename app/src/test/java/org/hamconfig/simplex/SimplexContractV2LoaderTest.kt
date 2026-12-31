package org.hamconfig.simplex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimplexContractV2LoaderTest {
    private fun payload(
        coverageInterval: String = """{"lowHz":1000,"lowInclusive":false,"highHz":2000,"highInclusive":false}""",
        boundaries: String = "[1000,2000]",
        coverageScopeBasis: String = "DERIVED_PRODUCT_STRICT_INTERIOR",
        dimensions: String = """["PRIVILEGE"]""",
        rasterApplicability: String = "KNOWN",
        ruleInterval: String = """{"lowHz":1000,"lowInclusive":false,"highHz":2000,"highInclusive":false}""",
        ruleScopeBasis: String = "DERIVED_PRODUCT_STRICT_INTERIOR",
        requiredConditions: String = "[]",
        extraRules: String = "",
        includeV2Metadata: Boolean = true,
    ): ByteArray {
        val coverageV2 = if (includeV2Metadata) {
            """,
            "scopeBasis":"$coverageScopeBasis",
            "unresolvedBoundaryHz":$boundaries,
            "rasterApplicability":"$rasterApplicability""""
        } else {
            ""
        }
        val ruleV2 = if (includeV2Metadata) {
            """,
              "scopeBasis":"$ruleScopeBasis""""
        } else {
            ""
        }
        return """
        {
          "sources":[{"id":"TEST.SRC.ONE","document":"Synthetic v2 loader fixture","revision":"v1","locator":"test"}],
          "coverage":[{
            "id":"COV.ONE",
            "jurisdictionId":"TEST.X",
            "subareaId":null,
            "frequencyIntervals":[$coverageInterval],
            "modes":["ANALOG_FM"],
            "applications":["SIMPLEX_CONVERSATION"],
            "qualificationSelector":{"kind":"ANY","refs":[]},
            "territorialCondition":"DOMESTIC",
            "dimensions":$dimensions,
            "completeness":"EXHAUSTIVE",
            "absenceSemantics":"UNKNOWN",
            "sourceRefs":["TEST.SRC.ONE"]$coverageV2
          }],
          "rules":[{
            "id":"R.ONE",
            "dimension":"PRIVILEGE",
            "effect":"ALLOW",
            "binding":"BINDING",
            "sourceRefs":["TEST.SRC.ONE"],
            "scope":{
              "jurisdictionId":"TEST.X",
              "subareaId":null,
              "frequencyIntervals":[$ruleInterval],
              "modes":["ANALOG_FM"],
              "applications":["SIMPLEX_CONVERSATION"],
              "qualificationRequirement":{"kind":"UNRESTRICTED","refs":[]},
              "territorialCondition":"DOMESTIC",
              "requiredConditions":$requiredConditions$ruleV2
            }
          }$extraRules]
        }
    """.trimIndent().toByteArray()
    }

    private fun manifest(
        payloadBytes: ByteArray,
        schemaVersion: Int = 2,
        releaseChannel: String = "TEST_FIXTURE",
        qualificationStatus: String = "QUALIFIED",
    ): ByteArray = """
        {
          "schemaVersion": $schemaVersion,
          "rulesetId": "TEST.V2",
          "revision": "1",
          "releaseChannel": "$releaseChannel",
          "qualificationStatus": "$qualificationStatus",
          "editorialStatus": "CURRENT",
          "jurisdictions": ["TEST.X"],
          "effectiveFrom": "2026-01-01",
          "effectiveTo": null,
          "reviewedAt": "2026-12-31",
          "reviewDueAt": "2027-12-31",
          "sourceRefs": ["TEST.SRC.ONE"],
          "payloadSha256": "${SimplexFixtures.sha256Hex(payloadBytes)}"
        }
    """.trimIndent().toByteArray()

    @Test
    fun loadsV2DerivedMetadataAndDefaultsLegacyShapeOnlyForV1() {
        val bytes = payload()
        val loaded = SimplexPolicyLoader.loadTestFixture(bytes, manifest(bytes))
        val snapshot = (loaded as PolicyLoadResult.Loaded).snapshot
        assertEquals(PolicyActivation.TEST_ONLY, snapshot.activation)
        val coverage = snapshot.coverage.single()
        assertEquals(ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR, coverage.scopeBasis)
        assertEquals(listOf(1000L, 2000L), coverage.unresolvedBoundaryHz)
        assertEquals(RasterApplicability.KNOWN, coverage.rasterApplicability)
        assertEquals(ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR, snapshot.rules.single().scope.scopeBasis)

        // v1 remains readable with conservative normative defaults.
        val legacy = SimplexFixtures.payloadBytes()
        val loadedLegacy = SimplexPolicyLoader.loadTestFixture(legacy, SimplexFixtures.manifestBytes())
        assertTrue(loadedLegacy is PolicyLoadResult.Loaded)
        val legacySnapshot = (loadedLegacy as PolicyLoadResult.Loaded).snapshot
        assertTrue(legacySnapshot.coverage.all {
            it.scopeBasis == ScopeBasis.NORMATIVE_INTERVAL &&
                it.unresolvedBoundaryHz.isEmpty() &&
                it.rasterApplicability == RasterApplicability.KNOWN
        })
        assertTrue(legacySnapshot.rules.all { it.scope.scopeBasis == ScopeBasis.NORMATIVE_INTERVAL })
    }

    @Test
    fun rejectsV2OnlyFieldsUnderV1ManifestAndRequiresThemUnderV2() {
        val legacyPayload = payload(includeV2Metadata = false)
        val loadedLegacy = SimplexPolicyLoader.loadTestFixture(legacyPayload, manifest(legacyPayload, schemaVersion = 1))
        assertTrue(loadedLegacy is PolicyLoadResult.Loaded)

        val legacyBase = legacyPayload.toString(Charsets.UTF_8)
        val injections = listOf(
            """"sourceRefs":["TEST.SRC.ONE"]""" to
                """"sourceRefs":["TEST.SRC.ONE"],"scopeBasis":"NORMATIVE_INTERVAL"""",
            """"sourceRefs":["TEST.SRC.ONE"]""" to
                """"sourceRefs":["TEST.SRC.ONE"],"unresolvedBoundaryHz":[]""",
            """"sourceRefs":["TEST.SRC.ONE"]""" to
                """"sourceRefs":["TEST.SRC.ONE"],"rasterApplicability":"KNOWN"""",
            """"requiredConditions":[]""" to
                """"requiredConditions":[],"scopeBasis":"NORMATIVE_INTERVAL"""",
        )
        injections.forEachIndexed { index, (from, to) ->
            val mutated = legacyBase.replaceFirst(from, to).toByteArray()
            val rejected = SimplexPolicyLoader.loadTestFixture(
                mutated,
                manifest(mutated, schemaVersion = 1),
            ) as PolicyLoadResult.Rejected
            assertTrue(
                "v1 injection $index must reject UNKNOWN_FIELD, got ${rejected.issues}",
                rejected.issues.any { it.code == PolicyLoadIssueCode.UNKNOWN_FIELD },
            )
        }

        val fullV2WithUnknownCondition = payload(requiredConditions = """["NOT_A_KNOWN_CONDITION"]""")
        val hybridRejected = SimplexPolicyLoader.loadTestFixture(
            fullV2WithUnknownCondition,
            manifest(fullV2WithUnknownCondition, schemaVersion = 1),
        ) as PolicyLoadResult.Rejected
        assertTrue(hybridRejected.issues.any { it.code == PolicyLoadIssueCode.UNKNOWN_FIELD })

        val missingV2Fields = payload(includeV2Metadata = false)
        val missingRejected = SimplexPolicyLoader.loadTestFixture(
            missingV2Fields,
            manifest(missingV2Fields, schemaVersion = 2),
        ) as PolicyLoadResult.Rejected
        assertTrue(missingRejected.issues.any { it.code == PolicyLoadIssueCode.MISSING_FIELD })
    }

    @Test
    fun rejectsContradictoryDerivedCoverageMetadata() {
        fun assertRejected(bytes: ByteArray, pathFragment: String) {
            val result = SimplexPolicyLoader.loadTestFixture(bytes, manifest(bytes))
            val rejected = result as PolicyLoadResult.Rejected
            assertTrue(
                "expected INVALID_VALUE at $pathFragment, got ${rejected.issues}",
                rejected.issues.any {
                    it.code == PolicyLoadIssueCode.INVALID_VALUE && it.path.contains(pathFragment)
                },
            )
        }

        assertRejected(
            payload(
                coverageInterval = """{"lowHz":1000,"lowInclusive":true,"highHz":2000,"highInclusive":false}""",
            ),
            "frequencyIntervals",
        )
        assertRejected(payload(boundaries = "[]"), "unresolvedBoundaryHz")
        assertRejected(payload(boundaries = "[1000]"), "unresolvedBoundaryHz")
        assertRejected(payload(boundaries = "[1000,1000,2000]"), "unresolvedBoundaryHz")
        assertRejected(payload(boundaries = "[-5,1000,2000]"), "unresolvedBoundaryHz")
        assertRejected(
            payload(
                coverageScopeBasis = "NORMATIVE_INTERVAL",
                boundaries = "[1000,2000]",
                ruleScopeBasis = "NORMATIVE_INTERVAL",
            ),
            "unresolvedBoundaryHz",
        )
        assertRejected(
            payload(
                coverageInterval = """{"lowHz":1000,"lowInclusive":false,"highHz":3000,"highInclusive":false}""",
                boundaries = "[1000,2000,3000]",
            ),
            "unresolvedBoundaryHz",
        )
    }

    @Test
    fun rejectsDerivedRuleInclusivityAndUnknownOrDuplicateConditions() {
        val inclusiveRule = payload(
            ruleInterval = """{"lowHz":1000,"lowInclusive":true,"highHz":2000,"highInclusive":false}""",
        )
        val rejectedRule = SimplexPolicyLoader.loadTestFixture(inclusiveRule, manifest(inclusiveRule))
            as PolicyLoadResult.Rejected
        assertTrue(rejectedRule.issues.any {
            it.code == PolicyLoadIssueCode.INVALID_VALUE && it.path.contains("scope.frequencyIntervals")
        })

        val unknownCondition = payload(requiredConditions = """["NOT_A_KNOWN_CONDITION"]""")
        val rejectedCondition = SimplexPolicyLoader.loadTestFixture(
            unknownCondition,
            manifest(unknownCondition),
        ) as PolicyLoadResult.Rejected
        assertTrue(rejectedCondition.issues.any {
            it.code == PolicyLoadIssueCode.INVALID_VALUE && it.path.contains("requiredConditions")
        })

        val duplicateCondition = payload(requiredConditions = """["NON_INTERFERENCE_EVIDENCE","NON_INTERFERENCE_EVIDENCE"]""")
        val rejectedDuplicate = SimplexPolicyLoader.loadTestFixture(
            duplicateCondition,
            manifest(duplicateCondition),
        ) as PolicyLoadResult.Rejected
        assertTrue(rejectedDuplicate.issues.any {
            it.code == PolicyLoadIssueCode.INVALID_VALUE && it.path.contains("requiredConditions")
        })
    }

    @Test
    fun validatesUnresolvedRasterApplicabilityMetadata() {
        val withoutRasterDimension = payload(
            dimensions = """["PRIVILEGE"]""",
            rasterApplicability = "UNRESOLVED",
        )
        val rejectedDimension = SimplexPolicyLoader.loadTestFixture(
            withoutRasterDimension,
            manifest(withoutRasterDimension),
        ) as PolicyLoadResult.Rejected
        assertTrue(rejectedDimension.issues.any {
            it.code == PolicyLoadIssueCode.INVALID_VALUE && it.path.contains("rasterApplicability")
        })

        val conflictingRasterRule = """
            ,{
              "id":"R.RASTER",
              "dimension":"RASTER",
              "effect":"REQUIRE",
              "binding":"BINDING",
              "sourceRefs":["TEST.SRC.ONE"],
              "nominalRaster":{"originHz":1000,"stepHz":10},
              "scope":{
                "jurisdictionId":"TEST.X",
                "subareaId":null,
                "frequencyIntervals":[{"lowHz":1000,"lowInclusive":false,"highHz":2000,"highInclusive":false}],
                "modes":["ANALOG_FM"],
                "applications":["SIMPLEX_CONVERSATION"],
                "qualificationRequirement":{"kind":"UNRESTRICTED","refs":[]},
                "territorialCondition":"DOMESTIC",
                "requiredConditions":[],
                "scopeBasis":"DERIVED_PRODUCT_STRICT_INTERIOR"
              }
            }
        """.trimIndent()
        val conflicting = payload(
            dimensions = """["PRIVILEGE","RASTER"]""",
            rasterApplicability = "UNRESOLVED",
            extraRules = conflictingRasterRule,
        )
        val rejectedConflict = SimplexPolicyLoader.loadTestFixture(conflicting, manifest(conflicting))
            as PolicyLoadResult.Rejected
        assertTrue(rejectedConflict.issues.any {
            it.code == PolicyLoadIssueCode.INVALID_VALUE && it.path.contains("rasterApplicability")
        })

        val validUnresolved = payload(
            dimensions = """["PRIVILEGE","RASTER"]""",
            rasterApplicability = "UNRESOLVED",
        )
        assertTrue(SimplexPolicyLoader.loadTestFixture(validUnresolved, manifest(validUnresolved)) is PolicyLoadResult.Loaded)
    }

    @Test
    fun productionTrustGateRemainsEmptyForV2Packages() {
        assertTrue(SimplexProductionTrust.approvedReleases.isEmpty())
        val bytes = payload()
        val production = manifest(
            bytes,
            releaseChannel = "PRODUCTION",
            qualificationStatus = "QUALIFIED",
        )
        val rejected = SimplexPolicyLoader.loadForProduction(bytes, production) as PolicyLoadResult.Rejected
        assertTrue(rejected.issues.any { it.code == PolicyLoadIssueCode.UNTRUSTED_RELEASE })
        assertNotNull(rejected.issues)
        assertFalse(SimplexPolicyLoader.loadForProduction(bytes, production) is PolicyLoadResult.Loaded)
    }
}
