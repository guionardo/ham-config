package org.hamconfig.operator

import java.time.LocalDate
import java.util.UUID
import org.hamconfig.config.ChannelMode
import org.hamconfig.config.ChirpCsv
import org.hamconfig.config.Duplex
import org.hamconfig.config.PowerLevel
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.radio.RadioModel
import org.hamconfig.simplex.ApplicationPurpose
import org.hamconfig.simplex.ConfigurationStatus
import org.hamconfig.simplex.CoverageStatus
import org.hamconfig.simplex.CredentialConfidence
import org.hamconfig.simplex.ExistingRadioConfigurationAdapter
import org.hamconfig.simplex.NormativeSummary
import org.hamconfig.simplex.OccupancyState
import org.hamconfig.simplex.ReasonCode
import org.hamconfig.simplex.RuleDimension
import org.hamconfig.simplex.SearchStatus
import org.hamconfig.simplex.SimplexContractFixtures
import org.hamconfig.simplex.SimplexEngine
import org.hamconfig.simplex.SimplexFixtures
import org.hamconfig.simplex.SuggestionEligibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OperatorSimplexIntegrationTest {
    private val date = LocalDate.of(2026, 12, 31)
    private val profileId = UUID(0, 4701)
    private val revisionOne = UUID(0, 4702)
    private val revisionTwo = UUID(0, 4703)
    private val callsign = "SYNTH /PRIVACY"
    private val frequencyHz = 146_500_000L
    private val uv5rCapabilities = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R)

    private fun profile(
        coer: Coer? = Coer.B,
        credential: Standing = Standing.CURRENT,
        station: Standing = Standing.CURRENT,
        issuer: Territory = Territory.BR,
        operation: Territory = Territory.BR,
        presence: Presence = Presence.DOMESTIC,
        revision: UUID = revisionOne,
    ): OperatorProfile = OperatorProfile(
        id = profileId,
        revision = revision,
        confirmedOn = date,
        declaration = OperatorDraft(
            callsign = callsign,
            issuer = issuer,
            coer = coer,
            credential = credential,
            operation = operation,
            presence = presence,
            station = station,
        ),
    )

    private fun policyForClass(qualification: String) =
        SimplexContractFixtures.realHzSnapshot(qualificationId = qualification)

    private fun adapter() = ExistingRadioConfigurationAdapter(uv5rCapabilities)

    @Test
    fun declaredClassesIntegrateRealProjectionEvaluatorAndAdapterWithoutPersonalData() {
        for (coer in Coer.entries) {
            val projected = profile(coer = coer).toSimplexContext()
            assertEquals("BR", projected.issuingJurisdictionId)
            assertEquals("BR", projected.operatingJurisdictionId)
            assertEquals(revisionOne.toString(), projected.contextRevision)
            val declaration = projected.qualifications.single()
            assertEquals("BR", declaration.issuerJurisdictionId)
            assertEquals("COER.${coer.name}", declaration.qualificationId)
            assertFalse(projected.toString().contains(callsign))
            assertFalse(projected.toString().contains(profileId.toString()))

            val result = SimplexEngine.evaluate(
                SimplexContractFixtures.brRequest(
                    frequencyHz = frequencyHz,
                    operator = projected,
                    adapter = adapter(),
                ),
                policyForClass("COER.${coer.name}"),
            )
            assertEquals("COER.$coer coverage", CoverageStatus.CURRENT_QUALIFIED, result.coverage.status)
            assertEquals("COER.$coer normative", NormativeSummary.ALLOWED, result.normativeSummary)
            assertEquals("COER.$coer eligibility", SuggestionEligibility.ELIGIBLE, result.eligibility)
            assertEquals(CredentialConfidence.DECLARED, result.credentialContext.confidence)
            assertTrue(result.credentialContext.credentialSufficient)
            assertTrue(result.credentialContext.contextSufficient)
            assertEquals(
                listOf("BR" to "COER.${coer.name}"),
                result.credentialContext.relevantQualifications.map {
                    it.issuerJurisdictionId to it.qualificationId
                },
            )
            assertEquals(ConfigurationStatus.SUPPORTED, result.configuration.status)
            assertEquals(OccupancyState.UNKNOWN, result.occupancy)
            assertTrue(ReasonCode.ELIGIBLE_UNDER_DECLARED_INFORMATION in result.reasons)
            assertTrue(ReasonCode.OCCUPANCY_UNKNOWN in result.limitations)
            assertTrue(ReasonCode.POWER_NOT_EVALUATED in result.limitations)
            assertTrue(ReasonCode.OCCUPIED_SPECTRUM_NOT_EVALUATED in result.limitations)
            assertTrue(ReasonCode.LIMITATION_NOT_TX_AUTHORIZATION in result.limitations)
            assertEquals(2, result.notEvaluated.size)
            assertTrue(result.notEvaluated.all {
                it.reasonCode == ReasonCode.POWER_NOT_EVALUATED ||
                    it.reasonCode == ReasonCode.OCCUPIED_SPECTRUM_NOT_EVALUATED
            })
            val attribution = result.findings.single { it.dimension == RuleDimension.ATTRIBUTION }
            assertEquals(org.hamconfig.simplex.FindingStatus.PASS, attribution.status)
            assertEquals(listOf("REAL.ATTRIBUTION"), attribution.ruleIds)
            assertEquals(listOf("TEST.SRC.BR.REALHZ"), attribution.sourceRefs)
            assertEquals(listOf("TEST.SRC.BR.REALHZ@v1"), attribution.evidenceRevisions)
            assertTrue(result.findings.none { it.dimension == RuleDimension.ADVICE })
            assertFalse(result.toString().contains(callsign))
            assertFalse(result.toString().contains(profileId.toString()))
            assertFalse(result.toString().contains(revisionOne.toString()))
        }
    }

    @Test
    fun mismatchedDeclaredClassDoesNotProducePositivePrivilegeOrCandidate() {
        val projected = profile(coer = Coer.A).toSimplexContext()
        val result = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                frequencyHz = frequencyHz,
                operator = projected,
                adapter = adapter(),
            ),
            policyForClass("COER.B"),
        )
        assertEquals(CoverageStatus.OUTSIDE_SCOPE, result.coverage.status)
        assertTrue(ReasonCode.COVERAGE_OUTSIDE_SCOPE_QUALIFICATION in result.reasons)
        assertEquals(SuggestionEligibility.OUTSIDE_SCOPE, result.eligibility)
        assertTrue(result.findings.none { it.status == org.hamconfig.simplex.FindingStatus.PASS })
    }

    @Test
    fun inferredUnknownAndInvalidCredentialsFailClosedWithRealProjection() {
        val inferredSnapshot = OperatorSnapshot(
            contextRevision = revisionOne,
            issuer = Territory.BR,
            operation = Territory.BR,
            presence = Presence.DOMESTIC,
            stationAuthorization = Standing.CURRENT,
            qualifications = listOf(
                Qualification(
                    issuer = "BR",
                    id = "COER.B",
                    evidence = Evidence.INFERRED,
                    standing = Standing.CURRENT,
                    validity = Validity.Indeterminate,
                    evidenceAsOf = date,
                ),
            ),
        )
        val inferred = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                frequencyHz = frequencyHz,
                operator = inferredSnapshot.toSimplexContext(),
                adapter = adapter(),
            ),
            policyForClass("COER.B"),
        )
        assertEquals(CredentialConfidence.INFERRED, inferred.credentialContext.confidence)
        assertFalse(inferred.credentialContext.credentialSufficient)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, inferred.eligibility)
        assertTrue(ReasonCode.CREDENTIAL_INFERRED_ONLY in inferred.reasons)
        assertTrue(inferred.findings.none {
            it.dimension == RuleDimension.PRIVILEGE &&
                it.status == org.hamconfig.simplex.FindingStatus.PASS
        })

        val unknownCredential = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                frequencyHz = frequencyHz,
                operator = profile(coer = Coer.B, credential = Standing.UNKNOWN).toSimplexContext(),
                adapter = adapter(),
            ),
            policyForClass("COER.B"),
        )
        assertEquals(CredentialConfidence.UNKNOWN, unknownCredential.credentialContext.confidence)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, unknownCredential.eligibility)
        assertTrue(ReasonCode.CREDENTIAL_UNKNOWN in unknownCredential.reasons)
        assertTrue(unknownCredential.findings.none {
            it.dimension == RuleDimension.PRIVILEGE &&
                it.status == org.hamconfig.simplex.FindingStatus.PASS
        })

        val invalidCredential = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                frequencyHz = frequencyHz,
                operator = profile(coer = Coer.B, credential = Standing.NOT_CURRENT).toSimplexContext(),
                adapter = adapter(),
            ),
            SimplexContractFixtures.realHzSnapshot(),
        )
        assertEquals(CredentialConfidence.INVALID, invalidCredential.credentialContext.confidence)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, invalidCredential.eligibility)
        assertTrue(ReasonCode.CREDENTIAL_INVALID in invalidCredential.reasons)
    }

    @Test
    fun missingProfileAndInvalidOrUnknownStationFailClosed() {
        val policy = policyForClass("COER.B")
        val missing = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(frequencyHz, operator = null, adapter = adapter()),
            policy,
        )
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, missing.eligibility)
        assertTrue(ReasonCode.CONTEXT_MISSING in missing.reasons)
        assertTrue(ReasonCode.CREDENTIAL_MISSING in missing.reasons)
        assertTrue(missing.findings.none { it.status == org.hamconfig.simplex.FindingStatus.PASS })

        val unknownStation = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                frequencyHz,
                operator = profile(station = Standing.UNKNOWN).toSimplexContext(),
                adapter = adapter(),
            ),
            policy,
        )
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, unknownStation.eligibility)
        assertTrue(ReasonCode.CONTEXT_STATION_AUTHORIZATION_UNKNOWN in unknownStation.reasons)
        assertFalse(unknownStation.credentialContext.contextSufficient)

        val notCurrentStation = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                frequencyHz,
                operator = profile(station = Standing.NOT_CURRENT).toSimplexContext(),
                adapter = adapter(),
            ),
            policy,
        )
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, notCurrentStation.eligibility)
        assertTrue(ReasonCode.CONTEXT_STATION_AUTHORIZATION_NOT_CURRENT in notCurrentStation.reasons)

        val unavailable = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = org.hamconfig.simplex.FrequencyInterval(frequencyHz, true, frequencyHz + 12_500, true),
                grid = org.hamconfig.simplex.SearchGrid(frequencyHz, 12_500),
                context = SimplexFixtures.evaluationContext(date = date),
                operator = profile(station = Standing.UNKNOWN).toSimplexContext(),
                adapter = adapter(),
            ),
            policy,
        )
        assertEquals(SearchStatus.UNAVAILABLE, unavailable.status)
        assertTrue(ReasonCode.SEARCH_CREDENTIAL_OR_CONTEXT_INSUFFICIENT in unavailable.reasons)
    }

    @Test
    fun issuerOperationMismatchAndVisitorDoNotInheritDomesticCoverage() {
        val policy = policyForClass("COER.B")
        val visitor = profile(
            coer = null,
            credential = Standing.UNKNOWN,
            issuer = Territory.OTHER,
            operation = Territory.BR,
            presence = Presence.VISITOR,
        ).toSimplexContext()
        val visitorResult = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(frequencyHz, operator = visitor, adapter = adapter()),
            policy,
        )
        assertEquals(CoverageStatus.OUTSIDE_SCOPE, visitorResult.coverage.status)
        assertTrue(ReasonCode.COVERAGE_OUTSIDE_SCOPE_TERRITORY in visitorResult.reasons)
        assertEquals(SuggestionEligibility.OUTSIDE_SCOPE, visitorResult.eligibility)

        val foreignOperation = profile(
            coer = null,
            credential = Standing.UNKNOWN,
            issuer = Territory.BR,
            operation = Territory.OTHER,
            presence = Presence.VISITOR,
        ).toSimplexContext()
        val foreignResult = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(frequencyHz, operator = foreignOperation, adapter = adapter()),
            policy,
        )
        assertEquals(CoverageStatus.OUTSIDE_SCOPE, foreignResult.coverage.status)
        assertTrue(ReasonCode.COVERAGE_OUTSIDE_SCOPE_JURISDICTION in foreignResult.reasons)
        assertEquals(SuggestionEligibility.OUTSIDE_SCOPE, foreignResult.eligibility)
    }

    @Test
    fun changedContextRevisionInvalidatesOldCandidatesAndCursors() {
        val policy = policyForClass("COER.B")
        val firstProfile = profile(revision = revisionOne)
        val search = SimplexFixtures.query(
            range = org.hamconfig.simplex.FrequencyInterval(frequencyHz, true, frequencyHz + 12_500, true),
            grid = org.hamconfig.simplex.SearchGrid(frequencyHz, 12_500),
            pageSize = 1,
            maxEvaluations = 10,
            context = SimplexFixtures.evaluationContext(date = date),
            operator = firstProfile.toSimplexContext(),
            adapter = adapter(),
        )
        val first = SimplexEngine.suggest(search, policy)
        assertEquals(SearchStatus.CONTINUABLE, first.status)
        assertEquals(listOf(frequencyHz), first.candidates.map { it.frequencyHz })
        val cursor = first.nextCursor!!
        assertFalse(first.toString().contains(callsign))
        assertFalse(first.toString().contains(profileId.toString()))

        val secondProfile = firstProfile.declaration.confirm(firstProfile, date) { revisionTwo }
        assertNotEquals(firstProfile.revision, secondProfile.revision)
        val changed = SimplexEngine.suggest(
            search.copy(
                cursor = cursor,
                operator = secondProfile.toSimplexContext(),
            ),
            policy,
        )
        assertEquals(SearchStatus.INVALID_CURSOR, changed.status)
        assertTrue(ReasonCode.SEARCH_CURSOR_CONTEXT_CHANGED in changed.reasons)
        assertTrue(ReasonCode.SEARCH_CURSOR_INVALID in changed.reasons)
        assertTrue(changed.candidates.isEmpty())

        val fresh = SimplexEngine.suggest(
            search.copy(operator = secondProfile.toSimplexContext()),
            policy,
        )
        assertEquals(SearchStatus.CONTINUABLE, fresh.status)
        assertNotEquals(cursor.bindingFingerprint, fresh.nextCursor!!.bindingFingerprint)
    }

    @Test
    fun integrationPreservesManualConfigurationAndCsvValues() {
        val adapter = adapter()
        val policy = policyForClass("COER.B")
        val manualChannel = RadioChannel(
            location = 2,
            name = "MANUAL",
            rxFrequencyHz = frequencyHz,
            duplex = Duplex.SIMPLEX,
            mode = ChannelMode.FM,
            tuningStepKhz = 12.5,
            power = PowerLevel.LOW,
            comment = "manual",
        )
        val configuration = RadioConfiguration(
            model = RadioModel.BAOFENG_UV5R,
            capabilities = uv5rCapabilities,
            channels = listOf(manualChannel),
            settings = emptyList(),
        )
        val csvBefore = ChirpCsv.export(configuration)
        val result = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                frequencyHz = frequencyHz,
                operator = profile().toSimplexContext(),
                adapter = adapter,
                application = ApplicationPurpose.SIMPLEX_CONVERSATION,
            ),
            policy,
        )
        assertEquals(SuggestionEligibility.ELIGIBLE, result.eligibility)
        assertEquals(csvBefore, ChirpCsv.export(configuration))
        assertTrue(csvBefore.contains(",1.0W,"))
        assertTrue(csvBefore.contains(",12.50,"))
        assertFalse(csvBefore.contains("TEST."))
        assertFalse(csvBefore.contains("BR"))
    }
}
