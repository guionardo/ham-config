package org.hamconfig.operator

import java.time.LocalDate
import java.util.Locale
import java.util.UUID

internal enum class Territory { UNKNOWN, BR, OTHER }
internal enum class Presence { UNKNOWN, DOMESTIC, VISITOR }
internal enum class Standing { UNKNOWN, CURRENT, NOT_CURRENT }
internal enum class Evidence { UNKNOWN, INFERRED, DECLARED, VERIFIED }
internal enum class Coer { A, B, C }

internal sealed interface Validity {
    data object Unknown : Validity
    data object Indeterminate : Validity
    data class Until(val date: LocalDate) : Validity
}

internal data class Qualification(
    val issuer: String,
    val id: String,
    val evidence: Evidence,
    val standing: Standing,
    val validity: Validity,
    val evidenceAsOf: LocalDate?,
)

// Projection for #37. No profile ID or station callsign crosses this boundary.
internal data class OperatorSnapshot(
    val contextRevision: UUID,
    val issuer: Territory,
    val operation: Territory,
    val presence: Presence,
    val stationAuthorization: Standing,
    val qualifications: List<Qualification>,
)

internal data class OperatorDraft(
    val callsign: String = "",
    val issuer: Territory = Territory.UNKNOWN,
    val coer: Coer? = null,
    val credential: Standing = Standing.UNKNOWN,
    val operation: Territory = Territory.UNKNOWN,
    val presence: Presence = Presence.UNKNOWN,
    val station: Standing = Standing.UNKNOWN,
) {
    init {
        require(isValidCallsign(callsign))
        require(issuer == Territory.BR || coer == null)
        require(coer != null || credential == Standing.UNKNOWN)
        require(presence != Presence.DOMESTIC || (issuer == Territory.BR && operation == Territory.BR))
    }

    val comparisonCall: String? get() = normalizeCallsign(callsign)

    /**
     * Updates the original callsign text. Only a change in the conservative
     * comparison value invalidates the declared station status; case and outer
     * whitespace changes preserve it. Class, issuer, territory and presence are
     * never inferred from the callsign.
     */
    fun changeCallsign(value: String): OperatorDraft {
        require(isValidCallsign(value))
        val changed = normalizeCallsign(value) != comparisonCall
        return copy(
            callsign = value,
            station = if (changed) Standing.UNKNOWN else station,
        )
    }

    fun changeIssuer(value: Territory) = if (issuer == value) this else copy(
        issuer = value, coer = null, credential = Standing.UNKNOWN,
        presence = Presence.UNKNOWN, station = Standing.UNKNOWN,
    )

    fun changeClass(value: Coer?) = if (coer == value) this else copy(coer = value, credential = Standing.UNKNOWN)

    fun changeOperation(value: Territory) = if (operation == value) this else copy(
        operation = value, presence = Presence.UNKNOWN, station = Standing.UNKNOWN,
    )

    fun confirm(previous: OperatorProfile?, date: LocalDate, newId: () -> UUID = { UUID.randomUUID() }) =
        OperatorProfile(previous?.id ?: newId(), newId(), date, copy(callsign = callsign.ifBlank { "" }))

    override fun toString() = "OperatorDraft(redacted)"

    companion object {
        const val MAX_CALLSIGN = 64

        fun isValidCallsign(value: String): Boolean =
            value.length <= MAX_CALLSIGN && value.none { it.isISOControl() }

        fun normalizeCallsign(value: String): String? =
            value.trim().ifEmpty { null }?.uppercase(Locale.ROOT)
    }
}

internal data class OperatorProfile(
    val id: UUID,
    val revision: UUID,
    val confirmedOn: LocalDate,
    val declaration: OperatorDraft,
) {
    fun snapshot() = with(declaration) {
        OperatorSnapshot(
            revision, issuer, operation, presence, station,
            listOfNotNull(coer?.let {
                Qualification("BR", "COER.$it", Evidence.DECLARED, credential, Validity.Indeterminate, confirmedOn)
            }),
        )
    }

    override fun toString() = "OperatorProfile(redacted)"
}
