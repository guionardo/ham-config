package org.hamconfig.operator

import java.time.LocalDate
import java.util.UUID
import org.hamconfig.simplex.CredentialStatus
import org.hamconfig.simplex.EvidenceKind
import org.hamconfig.simplex.OperatingPresence
import org.hamconfig.simplex.StationAuthorizationStatus
import org.hamconfig.simplex.ValidityKnowledge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OperatorSimplexProjectionTest {
    private val date = LocalDate.of(2026, 12, 31)
    private val revision = UUID(0, 7)
    private val draft = OperatorDraft(
        callsign = "  SYNTH /X ",
        issuer = Territory.BR,
        coer = Coer.B,
        credential = Standing.CURRENT,
        operation = Territory.BR,
        presence = Presence.DOMESTIC,
        station = Standing.CURRENT,
    )
    private val profile = OperatorProfile(UUID(0, 8), revision, date, draft)
    private fun OperatorDraft.project() = OperatorProfile(UUID(0, 8), revision, date, this).toSimplexContext()

    @Test
    fun territoriesProjectSeparatelyWithExplicitOtherAndMissingUnknown() {
        val br = draft.project()
        assertEquals("BR", br.issuingJurisdictionId)
        assertEquals("BR", br.operatingJurisdictionId)

        val unknown = draft.copy(
            issuer = Territory.UNKNOWN,
            coer = null,
            credential = Standing.UNKNOWN,
            operation = Territory.UNKNOWN,
            presence = Presence.UNKNOWN,
            station = Standing.UNKNOWN,
        ).project()
        assertNull(unknown.issuingJurisdictionId)
        assertNull(unknown.operatingJurisdictionId)

        val foreignIssuer = draft.changeIssuer(Territory.OTHER).copy(presence = Presence.VISITOR)
            .project()
        assertEquals("OTHER", foreignIssuer.issuingJurisdictionId)
        assertEquals("BR", foreignIssuer.operatingJurisdictionId)
        assertEquals(OperatingPresence.VISITOR, foreignIssuer.presence)

        val foreignOperation = draft.changeOperation(Territory.OTHER).copy(presence = Presence.VISITOR)
            .project()
        assertEquals("BR", foreignOperation.issuingJurisdictionId)
        assertEquals("OTHER", foreignOperation.operatingJurisdictionId)
        assertEquals(OperatingPresence.VISITOR, foreignOperation.presence)
        assertNotEquals(foreignIssuer.issuingJurisdictionId, foreignIssuer.operatingJurisdictionId)
    }

    @Test
    fun presenceAndStationStandingMapWithoutCrossContamination() {
        val unknown = draft.copy(presence = Presence.UNKNOWN, station = Standing.UNKNOWN).project()
        assertEquals(OperatingPresence.UNKNOWN, unknown.presence)
        assertEquals(StationAuthorizationStatus.UNKNOWN, unknown.stationAuthorization)

        val visitor = draft.copy(presence = Presence.VISITOR, station = Standing.NOT_CURRENT).project()
        assertEquals(OperatingPresence.VISITOR, visitor.presence)
        assertEquals(StationAuthorizationStatus.DECLARED_NOT_CURRENT, visitor.stationAuthorization)

        val domestic = draft.copy(presence = Presence.DOMESTIC, station = Standing.CURRENT).project()
        assertEquals(OperatingPresence.DOMESTIC, domestic.presence)
        assertEquals(StationAuthorizationStatus.DECLARED_CURRENT, domestic.stationAuthorization)
    }

    @Test
    fun coerProjectsSeparateIssuerQualificationStatusAndIndeterminateValidity() {
        for (coer in Coer.entries) {
            val snapshot = draft.copy(coer = coer, credential = Standing.CURRENT).project()
            val qualification = snapshot.qualifications.single()
            assertEquals("BR", snapshot.issuingJurisdictionId)
            assertEquals("BR", qualification.issuerJurisdictionId)
            assertEquals("COER.${coer.name}", qualification.qualificationId)
            assertEquals(EvidenceKind.DECLARED, qualification.evidenceKind)
            assertEquals(CredentialStatus.DECLARED_VALID, qualification.status)
            assertEquals(ValidityKnowledge.Indeterminate, qualification.validity)
            assertEquals(date, qualification.evidenceAsOf)
        }

        val notCurrent = draft.copy(credential = Standing.NOT_CURRENT).project()
        assertEquals(CredentialStatus.INVALID, notCurrent.qualifications.single().status)
        assertEquals(StationAuthorizationStatus.DECLARED_CURRENT, notCurrent.stationAuthorization)

        val unknownCredential = draft.copy(credential = Standing.UNKNOWN).project()
        assertEquals(CredentialStatus.UNKNOWN, unknownCredential.qualifications.single().status)
        // COER validity stays indeterminate regardless of the credential or station standing.
        assertEquals(ValidityKnowledge.Indeterminate, unknownCredential.qualifications.single().validity)

        val noClass = draft.copy(coer = null, credential = Standing.UNKNOWN).project()
        assertTrue(noClass.qualifications.isEmpty())
    }

    @Test
    fun inferredAndUnknownEvidenceNeverProduceDecidableCredentialStatus() {
        for (evidence in listOf(Evidence.INFERRED, Evidence.UNKNOWN, Evidence.VERIFIED)) {
            for (standing in Standing.entries) {
                val projected = OperatorSnapshot(
                    contextRevision = revision,
                    issuer = Territory.BR,
                    operation = Territory.BR,
                    presence = Presence.DOMESTIC,
                    stationAuthorization = Standing.UNKNOWN,
                    qualifications = listOf(
                        Qualification(
                            issuer = "BR",
                            id = "COER.B",
                            evidence = evidence,
                            standing = standing,
                            validity = Validity.Indeterminate,
                            evidenceAsOf = date,
                        ),
                    ),
                ).toSimplexContext()
                val declaration = projected.qualifications.single()
                assertEquals(
                    if (evidence == Evidence.INFERRED) EvidenceKind.INFERRED else EvidenceKind.UNKNOWN,
                    declaration.evidenceKind,
                )
                assertEquals(CredentialStatus.UNKNOWN, declaration.status)
            }
        }
    }

    @Test
    fun projectionNeverProducesVerifiedEvidenceOrIdentity() {
        val verified = OperatorSnapshot(
            contextRevision = revision,
            issuer = Territory.BR,
            operation = Territory.BR,
            presence = Presence.DOMESTIC,
            stationAuthorization = Standing.CURRENT,
            qualifications = listOf(
                Qualification(
                    issuer = "BR",
                    id = "COER.A",
                    evidence = Evidence.VERIFIED,
                    standing = Standing.CURRENT,
                    validity = Validity.Indeterminate,
                    evidenceAsOf = date,
                ),
            ),
        ).toSimplexContext()
        val declaration = verified.qualifications.single()
        assertEquals(EvidenceKind.UNKNOWN, declaration.evidenceKind)
        assertEquals(CredentialStatus.UNKNOWN, declaration.status)
        assertFalse(verified.toString().contains("VERIFIED"))
        assertFalse(verified.toString().contains("SYNTH"))

        val projected = profile.toSimplexContext()
        assertEquals(revision.toString(), projected.contextRevision)
        assertFalse(projected.toString().contains("SYNTH"))
        assertFalse(projected.toString().contains(profile.id.toString()))
        assertFalse(profile.toString().contains("SYNTH"))
        assertFalse(profile.snapshot().toString().contains("SYNTH"))
    }
}
