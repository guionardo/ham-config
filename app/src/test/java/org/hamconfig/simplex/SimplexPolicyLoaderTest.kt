package org.hamconfig.simplex

import org.hamconfig.config.ChannelListRules
import org.hamconfig.config.ChirpCsv
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SimplexPolicyLoaderTest {
    @Test
    fun loadsSyntheticTestFixtureAsTestOnlySnapshot() {
        val snapshot = SimplexFixtures.snapshot()
        assertEquals("TEST.X", snapshot.manifest.rulesetId)
        assertEquals("1", snapshot.manifest.revision)
        assertEquals(PolicyActivation.TEST_ONLY, snapshot.activation)
        assertEquals(4, snapshot.sources.size)
        assertEquals(2, snapshot.coverage.size)
        assertEquals(9, snapshot.rules.size)
        assertEquals(
            "1db9bd296abf38f5fd336b40007bd1343a07f1c34eb89d45bbdf6fde96c718ef",
            snapshot.manifest.payloadSha256,
        )
    }

    @Test
    fun liveEvaluationRejectsSyntheticQualifiedFixture() {
        val snapshot = SimplexFixtures.snapshot()
        val result = SimplexEngine.evaluate(
            SimplexFixtures.request(
                frequencyHz = 1200,
                context = SimplexFixtures.evaluationContext(purpose = EvaluationPurpose.LIVE),
            ),
            snapshot,
        )
        assertEquals(CoverageStatus.PACKAGE_UNAVAILABLE, result.coverage.status)
        assertTrue(ReasonCode.POLICY_UNAVAILABLE_TEST_ONLY in result.reasons)
        assertEquals(SuggestionEligibility.UNAVAILABLE, result.eligibility)
        assertTrue(result.findings.none { it.status == FindingStatus.PASS })
    }

    @Test
    fun productionLoaderRejectsFlaggedFixtureWithoutTrustedRelease() {
        assertTrue(SimplexProductionTrust.approvedReleases.isEmpty())
        val payload = SimplexFixtures.payloadBytes()
        val manifest = SimplexFixtures.manifestText()
            .replace("\"releaseChannel\": \"TEST_FIXTURE\"", "\"releaseChannel\": \"PRODUCTION\"")
            .toByteArray()
        val result = SimplexPolicyLoader.loadForProduction(payload, manifest)
        assertFalse(result is PolicyLoadResult.Loaded)
        val rejected = result as PolicyLoadResult.Rejected
        assertTrue(rejected.issues.any { it.code == PolicyLoadIssueCode.UNTRUSTED_RELEASE })
    }

    @Test
    fun testLoaderRequiresTestFixtureChannel() {
        val payload = SimplexFixtures.payloadBytes()
        val manifest = SimplexFixtures.manifestText()
            .replace("\"releaseChannel\": \"TEST_FIXTURE\"", "\"releaseChannel\": \"PRODUCTION\"")
            .toByteArray()
        val rejected = SimplexPolicyLoader.loadTestFixture(payload, manifest) as PolicyLoadResult.Rejected
        assertTrue(rejected.issues.any { it.code == PolicyLoadIssueCode.TEST_FIXTURE_CHANNEL_REQUIRED })
    }

    @Test
    fun rejectsDigestMismatch() {
        val payload = (SimplexFixtures.payloadText() + " ").toByteArray()
        val rejected = SimplexPolicyLoader.loadTestFixture(payload, SimplexFixtures.manifestBytes())
            as PolicyLoadResult.Rejected
        assertEquals(PolicyLoadIssueCode.DIGEST_MISMATCH, rejected.issues.single().code)
    }

    @Test
    fun rejectsMissingRequiredManifestField() {
        val payload = SimplexFixtures.payloadBytes()
        val manifest = SimplexFixtures.manifestText()
            .replace("\"rulesetId\": \"TEST.X\",", "")
            .toByteArray()
        val rejected = SimplexPolicyLoader.loadTestFixture(payload, manifest) as PolicyLoadResult.Rejected
        assertEquals(PolicyLoadIssueCode.MISSING_FIELD, rejected.issues.single().code)
        assertTrue(rejected.issues.single().path.endsWith("rulesetId"))
    }

    @Test
    fun rejectsUnknownSchemaVersion() {
        val payload = SimplexFixtures.payloadBytes()
        val manifest = SimplexFixtures.manifestText()
            .replace("\"schemaVersion\": 1", "\"schemaVersion\": 3")
            .toByteArray()
        val rejected = SimplexPolicyLoader.loadTestFixture(payload, manifest) as PolicyLoadResult.Rejected
        assertEquals(PolicyLoadIssueCode.UNKNOWN_SCHEMA_VERSION, rejected.issues.single().code)
    }

    @Test
    fun rejectsMalformedJsonAndInvalidUtf8() {
        val invalidUtf8Bytes = byteArrayOf(0xC3.toByte(), 0x28)
        val invalidUtf8Manifest = SimplexFixtures.replacePayloadDigest(
            SimplexFixtures.manifestText(),
            invalidUtf8Bytes,
        ).toByteArray()
        val malformed = SimplexPolicyLoader.loadTestFixture(
            invalidUtf8Bytes,
            invalidUtf8Manifest,
        ) as PolicyLoadResult.Rejected
        assertEquals(PolicyLoadIssueCode.INVALID_UTF8, malformed.issues.single().code)

        val badJsonBytes = SimplexFixtures.payloadBytes() + "}".toByteArray()
        val badJsonManifest = SimplexFixtures.replacePayloadDigest(
            SimplexFixtures.manifestText(),
            badJsonBytes,
        ).toByteArray()
        val badJson = SimplexPolicyLoader.loadTestFixture(badJsonBytes, badJsonManifest)
            as PolicyLoadResult.Rejected
        assertEquals(PolicyLoadIssueCode.INVALID_JSON, badJson.issues.single().code)
    }

    @Test
    fun rejectsUnknownFieldAndUnknownEnum() {
        val original = SimplexFixtures.payloadText()
        val unknownField = original.replace(
            "\"sources\": [",
            "\"unexpected\": true,\n  \"sources\": [",
        ).toByteArray()
        val manifestWithField = SimplexFixtures.replacePayloadDigest(
            SimplexFixtures.manifestText(),
            unknownField,
        ).toByteArray()
        val fieldRejected = SimplexPolicyLoader.loadTestFixture(unknownField, manifestWithField)
            as PolicyLoadResult.Rejected
        assertTrue(fieldRejected.issues.any { it.code == PolicyLoadIssueCode.UNKNOWN_FIELD })

        val unknownEnum = original.replaceFirst("\"ANALOG_FM\"", "\"UNKNOWN_MODE\"").toByteArray()
        val manifestWithEnum = SimplexFixtures.replacePayloadDigest(
            SimplexFixtures.manifestText(),
            unknownEnum,
        ).toByteArray()
        val enumRejected = SimplexPolicyLoader.loadTestFixture(unknownEnum, manifestWithEnum)
            as PolicyLoadResult.Rejected
        assertTrue(enumRejected.issues.any { it.code == PolicyLoadIssueCode.UNKNOWN_ENUM })
    }

    @Test
    fun rejectsUnknownQualificationConditionType() {
        val original = SimplexFixtures.payloadText()
        val mutated = original.replaceFirst("\"kind\": \"UNRESTRICTED\"", "\"kind\": \"SCRIPT\"")
            .toByteArray()
        val manifest = SimplexFixtures.replacePayloadDigest(SimplexFixtures.manifestText(), mutated)
            .toByteArray()
        val rejected = SimplexPolicyLoader.loadTestFixture(mutated, manifest) as PolicyLoadResult.Rejected
        assertTrue(rejected.issues.any { it.code == PolicyLoadIssueCode.UNKNOWN_ENUM })
    }

    @Test
    fun rejectsDuplicateIds() {
        val original = SimplexFixtures.payloadText()
        val mutated = original.replaceFirst(
            "\"id\": \"R.PRIV.ALLOW.Q1\"",
            "\"id\": \"R.ATTR.ALLOW\"",
        ).toByteArray()
        val manifest = SimplexFixtures.replacePayloadDigest(SimplexFixtures.manifestText(), mutated)
            .toByteArray()
        val rejected = SimplexPolicyLoader.loadTestFixture(mutated, manifest) as PolicyLoadResult.Rejected
        assertTrue(rejected.issues.any { it.code == PolicyLoadIssueCode.DUPLICATE_ID })
    }

    @Test
    fun rejectsContradictoryScope() {
        val payload = minimalPayload(
            coverageJson = coverageJson(jurisdictionId = "TEST.Y"),
            rulesJson = minimalRuleJson(),
        )
        val rejected = SimplexPolicyLoader.loadTestFixture(payload, manifestFor(payload))
            as PolicyLoadResult.Rejected
        assertTrue(rejected.issues.any { it.code == PolicyLoadIssueCode.SCOPE_MISMATCH })
    }

    @Test
    fun rejectsUnknownSourceReferenceAndUnknownRelationTarget() {
        val payload = minimalPayload(
            coverageJson = coverageJson(),
            rulesJson = minimalRuleJson(
                sourceRefs = """["UNKNOWN.SOURCE"]""",
                relations = """[{"type":"EXCEPTION_TO","targetRuleId":"UNKNOWN.RULE"}]""",
            ),
        )
        val rejected = SimplexPolicyLoader.loadTestFixture(payload, manifestFor(payload))
            as PolicyLoadResult.Rejected
        assertTrue(rejected.issues.any { it.code == PolicyLoadIssueCode.UNKNOWN_SOURCE_REF })
        assertTrue(rejected.issues.any { it.code == PolicyLoadIssueCode.UNKNOWN_RULE_RELATION })
    }

    @Test
    fun rejectsCyclicRuleRelations() {
        val payload = minimalPayload(
            coverageJson = coverageJson(),
            rulesJson = """
                [
                  ${ruleJson("R.A", relations = """[{"type":"EXCEPTION_TO","targetRuleId":"R.B"}]""")},
                  ${ruleJson("R.B", relations = """[{"type":"REPLACES","targetRuleId":"R.A"}]""")}
                ]
            """.trimIndent(),
        )
        val rejected = SimplexPolicyLoader.loadTestFixture(payload, manifestFor(payload))
            as PolicyLoadResult.Rejected
        assertTrue(rejected.issues.any { it.code == PolicyLoadIssueCode.RELATION_CYCLE })
    }

    @Test
    fun rejectsInvalidDatesAndOutOfRangeIntegers() {
        val payload = minimalPayload(coverageJson = coverageJson(), rulesJson = """[${ruleJson("R.A")}]""")
        val manifest = manifestFor(payload)
            .toString(Charsets.UTF_8)
            .replace("\"effectiveTo\": null", "\"effectiveTo\": \"2025-01-01\"")
            .toByteArray()
        val dateRejected = SimplexPolicyLoader.loadTestFixture(payload, manifest)
            as PolicyLoadResult.Rejected
        assertTrue(dateRejected.issues.any { it.code == PolicyLoadIssueCode.INVALID_DATE })

        val rangeMutated = SimplexFixtures.payloadText()
            .replaceFirst("\"lowHz\": 1000", "\"lowHz\": 999999999999999999999999")
            .toByteArray()
        val manifestForRange = SimplexFixtures.replacePayloadDigest(
            SimplexFixtures.manifestText(),
            rangeMutated,
        ).toByteArray()
        val rangeRejected = SimplexPolicyLoader.loadTestFixture(rangeMutated, manifestForRange)
            as PolicyLoadResult.Rejected
        assertTrue(rangeRejected.issues.any { it.code == PolicyLoadIssueCode.INVALID_VALUE })
    }

    @Test
    fun researchStatusNeverYieldsLiveSuggestionEvenInTestEvaluation() {
        val base = SimplexFixtures.snapshot()
        val research = base.copy(
            manifest = base.manifest.copy(
                qualificationStatus = PolicyQualificationStatus.RESEARCH,
            ),
        )
        val result = SimplexEngine.evaluate(SimplexFixtures.request(1200), research)
        assertEquals(CoverageStatus.RESEARCH_ONLY, result.coverage.status)
        assertEquals(SuggestionEligibility.UNAVAILABLE, result.eligibility)
        assertTrue(ReasonCode.POLICY_RESEARCH_ONLY in result.reasons)
    }

    @Test
    fun invalidPackageDoesNotAffectEditorChirpOrBackupFlows() {
        val rejected = SimplexPolicyLoader.loadTestFixture(
            "not-json".toByteArray(),
            SimplexFixtures.manifestBytes(),
        )
        assertTrue(rejected is PolicyLoadResult.Rejected)

        val capabilities = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R)
        val configuration = RadioConfiguration(
            model = RadioModel.BAOFENG_UV5R,
            capabilities = capabilities,
            channels = emptyList(),
            settings = emptyList(),
        )
        val default = ChannelListRules.defaultChannel(configuration)!!
        val saved = ChannelListRules.saveChannel(configuration, originalLocation = null, channel = default)
        assertTrue(saved is org.hamconfig.config.ChannelSaveOutcome.Saved)
        val savedConfig = (saved as org.hamconfig.config.ChannelSaveOutcome.Saved).configuration
        val csv = ChirpCsv.export(savedConfig)
        assertTrue(csv.contains("146.520000"))
        assertFalse(csv.contains("TEST.X"))
        assertEquals(0, RadioConfigurationValidatorProxy.issues(savedConfig).size)
    }
}

private object RadioConfigurationValidatorProxy {
    fun issues(configuration: RadioConfiguration) =
        org.hamconfig.config.RadioConfigurationValidator.validate(configuration)
}

private fun minimalPayload(
    coverageJson: String,
    rulesJson: String,
): ByteArray = """
    {
      "sources": [
        {"id":"TEST.SRC.ONE","document":"Synthetic","revision":"v1","locator":"test"}
      ],
      "coverage": [$coverageJson],
      "rules": $rulesJson
    }
""".trimIndent().toByteArray()

private fun coverageJson(jurisdictionId: String = "TEST.X"): String = """
    {
      "id":"COV.1",
      "jurisdictionId":"$jurisdictionId",
      "subareaId":null,
      "frequencyIntervals":[{"lowHz":1000,"lowInclusive":true,"highHz":2000,"highInclusive":false}],
      "modes":["ANALOG_FM"],
      "applications":["SIMPLEX_CONVERSATION"],
      "qualificationSelector":{"kind":"ANY","refs":[]},
      "territorialCondition":"DOMESTIC",
      "dimensions":["PRIVILEGE"],
      "completeness":"EXHAUSTIVE",
      "absenceSemantics":"UNKNOWN",
      "sourceRefs":["TEST.SRC.ONE"]
    }
""".trimIndent().replace("\n", " ")

private fun minimalRuleJson(
    sourceRefs: String = """["TEST.SRC.ONE"]""",
    relations: String = "[]",
): String = "[${ruleJson("R.ONE", sourceRefs = sourceRefs, relations = relations)}]"

private fun ruleJson(
    id: String,
    sourceRefs: String = """["TEST.SRC.ONE"]""",
    relations: String = "[]",
): String = """
    {
      "id":"$id",
      "dimension":"PRIVILEGE",
      "effect":"ALLOW",
      "binding":"BINDING",
      "sourceRefs":$sourceRefs,
      "scope":{
        "jurisdictionId":"TEST.X",
        "subareaId":null,
        "frequencyIntervals":[{"lowHz":1000,"lowInclusive":true,"highHz":2000,"highInclusive":false}],
        "modes":["ANALOG_FM"],
        "applications":["SIMPLEX_CONVERSATION"],
        "qualificationRequirement":{"kind":"UNRESTRICTED","refs":[]},
        "territorialCondition":"DOMESTIC",
        "requiredConditions":[]
      },
      "relations":$relations
    }
""".trimIndent().replace("\n", " ")

private fun manifestFor(
    payload: ByteArray,
    rulesetId: String = "TEST.X",
    revision: String = "1",
    releaseChannel: String = "TEST_FIXTURE",
    qualificationStatus: String = "QUALIFIED",
    editorialStatus: String = "CURRENT",
    effectiveFrom: String = "2026-01-01",
    effectiveTo: String? = null,
    reviewedAt: String = "2026-12-31",
    reviewDueAt: String = "2027-12-31",
): ByteArray {
    val digest = SimplexFixtures.sha256Hex(payload)
    val effectiveToJson = if (effectiveTo == null) "null" else "\"$effectiveTo\""
    return """
        {
          "schemaVersion": 1,
          "rulesetId": "$rulesetId",
          "revision": "$revision",
          "releaseChannel": "$releaseChannel",
          "qualificationStatus": "$qualificationStatus",
          "editorialStatus": "$editorialStatus",
          "jurisdictions": ["TEST.X"],
          "effectiveFrom": "$effectiveFrom",
          "effectiveTo": $effectiveToJson,
          "reviewedAt": "$reviewedAt",
          "reviewDueAt": "$reviewDueAt",
          "sourceRefs": ["TEST.SRC.ONE"],
          "payloadSha256": "$digest"
        }
    """.trimIndent().toByteArray()
}
