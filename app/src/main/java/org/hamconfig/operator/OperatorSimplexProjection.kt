package org.hamconfig.operator

import org.hamconfig.simplex.CredentialStatus
import org.hamconfig.simplex.EvidenceKind
import org.hamconfig.simplex.OperatingPresence
import org.hamconfig.simplex.OperatorContextSnapshot
import org.hamconfig.simplex.QualificationDeclaration
import org.hamconfig.simplex.StationAuthorizationStatus
import org.hamconfig.simplex.ValidityKnowledge

/**
 * Projects an operator declaration onto the pure #37 context contract.
 *
 * No callsign, profile id or precise location crosses this boundary. Only the
 * revision token is carried so callers can invalidate prior evaluations after
 * a save, clear or failed reload.
 */
internal fun OperatorSnapshot.toSimplexContext(): OperatorContextSnapshot =
    OperatorContextSnapshot(
        contextRevision = contextRevision.toString(),
        issuingJurisdictionId = issuer.toSimplexJurisdictionId(),
        operatingJurisdictionId = operation.toSimplexJurisdictionId(),
        subareaId = null,
        presence = when (presence) {
            Presence.UNKNOWN -> OperatingPresence.UNKNOWN
            Presence.DOMESTIC -> OperatingPresence.DOMESTIC
            Presence.VISITOR -> OperatingPresence.VISITOR
        },
        stationAuthorization = when (stationAuthorization) {
            Standing.UNKNOWN -> StationAuthorizationStatus.UNKNOWN
            Standing.CURRENT -> StationAuthorizationStatus.DECLARED_CURRENT
            Standing.NOT_CURRENT -> StationAuthorizationStatus.DECLARED_NOT_CURRENT
        },
        qualifications = qualifications.map { it.toSimplexDeclaration() },
        declaredConditions = emptyMap(),
    )

internal fun OperatorProfile.toSimplexContext(): OperatorContextSnapshot =
    snapshot().toSimplexContext()

private fun Territory.toSimplexJurisdictionId(): String? = when (this) {
    Territory.BR -> "BR"
    Territory.OTHER -> "OTHER"
    Territory.UNKNOWN -> null
}

private fun Qualification.toSimplexDeclaration(): QualificationDeclaration {
    // The local profile never produces authority-verified evidence.
    val evidenceKind = when (evidence) {
        Evidence.DECLARED -> EvidenceKind.DECLARED
        Evidence.INFERRED -> EvidenceKind.INFERRED
        Evidence.UNKNOWN -> EvidenceKind.UNKNOWN
        Evidence.VERIFIED -> EvidenceKind.UNKNOWN
    }
    val status = when {
        evidence == Evidence.VERIFIED || evidence == Evidence.UNKNOWN -> CredentialStatus.UNKNOWN
        standing == Standing.CURRENT -> CredentialStatus.DECLARED_VALID
        standing == Standing.NOT_CURRENT -> CredentialStatus.INVALID
        else -> CredentialStatus.UNKNOWN
    }
    return QualificationDeclaration(
        issuerJurisdictionId = issuer,
        qualificationId = id,
        evidenceKind = evidenceKind,
        status = status,
        validity = when (val value = validity) {
            Validity.Unknown -> ValidityKnowledge.Unknown
            Validity.Indeterminate -> ValidityKnowledge.Indeterminate
            is Validity.Until -> ValidityKnowledge.Until(value.date)
        },
        evidenceAsOf = evidenceAsOf,
    )
}
