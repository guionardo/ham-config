package org.hamconfig.operator

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class OperatorForm(
    val saved: OperatorProfile? = null,
    val draft: OperatorDraft = saved?.declaration ?: OperatorDraft(),
    val unreadable: Boolean = false,
    val busy: Boolean = false,
    val failed: Boolean = false,
    val confirmingClear: Boolean = false,
    val stationReconfirmation: Boolean = false,
)

internal class OperatorViewModel(
    private val store: OperatorStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val today: () -> LocalDate,
) : ViewModel() {
    var form by mutableStateOf<OperatorForm?>(null)
        private set

    /**
     * Last successfully loaded or saved local declaration, projected to the
     * simplex assistant contract by the UI. Never contains callsign or profile id.
     */
    var profile by mutableStateOf<OperatorProfile?>(null)
        private set

    var profileLoaded by mutableStateOf(false)
        private set

    fun refreshProfile() {
        viewModelScope.launch {
            val result = withContext(io) { store.load() }
            result.fold(
                onSuccess = { profile = it },
                onFailure = { profile = null },
            )
            profileLoaded = true
        }
    }

    fun open() {
        if (form?.busy == true) return
        form = OperatorForm(busy = true)
        viewModelScope.launch {
            val result = withContext(io) { store.load() }
            result.fold(
                onSuccess = {
                    profile = it
                    profileLoaded = true
                    form = OperatorForm(saved = it)
                },
                onFailure = {
                    profile = null
                    profileLoaded = true
                    form = OperatorForm(unreadable = true)
                },
            )
        }
    }

    fun edit(draft: OperatorDraft) {
        val current = form ?: return
        if (current.busy || current.unreadable || current.confirmingClear) return
        val normalizedChanged = draft.comparisonCall != current.draft.comparisonCall
        val invalidatesStation = normalizedChanged && (
            current.saved != null ||
                current.draft.comparisonCall != null ||
                current.draft.station != Standing.UNKNOWN
            )
        val updated = if (invalidatesStation) {
            draft.copy(station = Standing.UNKNOWN)
        } else {
            draft
        }
        val savedStationDeclared = current.saved?.let { it.declaration.station != Standing.UNKNOWN } == true
        val reconfirm = when {
            invalidatesStation -> current.draft.station != Standing.UNKNOWN ||
                savedStationDeclared ||
                current.stationReconfirmation
            updated.station != Standing.UNKNOWN -> false
            else -> current.stationReconfirmation
        }
        form = current.copy(
            draft = updated,
            failed = false,
            stationReconfirmation = reconfirm,
        )
    }

    fun requestClear() {
        val current = form ?: return
        if (!current.busy && (current.saved != null || current.unreadable)) {
            form = current.copy(confirmingClear = true, failed = false)
        }
    }

    fun cancel() {
        val current = form ?: return
        if (!current.busy) form = if (current.confirmingClear) current.copy(confirmingClear = false) else null
    }

    fun submit() {
        val current = form ?: return
        if (current.busy || (current.unreadable && !current.confirmingClear)) return
        form = current.copy(busy = true, failed = false)
        viewModelScope.launch {
            val result = withContext(io) {
                if (current.confirmingClear) {
                    store.clear().map { null as OperatorProfile? }
                } else {
                    val candidate = current.draft.confirm(current.saved, today())
                    store.save(candidate).map { candidate }
                }
            }
            result.fold(
                onSuccess = { saved ->
                    profile = saved
                    profileLoaded = true
                    form = null
                },
                onFailure = { form = current.copy(failed = true) },
            )
        }
    }
}
