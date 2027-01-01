package org.hamconfig.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.LocalDate
import org.hamconfig.R
import org.hamconfig.operator.FileOperatorStore
import org.hamconfig.operator.Coer
import org.hamconfig.operator.OperatorDraft
import org.hamconfig.operator.OperatorForm
import org.hamconfig.operator.OperatorViewModel
import org.hamconfig.operator.Presence
import org.hamconfig.operator.Standing
import org.hamconfig.operator.Territory
import org.hamconfig.operator.toSimplexContext

@Composable
internal fun operatorViewModel(): OperatorViewModel {
    val application = LocalContext.current.applicationContext
    return viewModel { OperatorViewModel(FileOperatorStore(application.noBackupFilesDir)) { LocalDate.now() } }
}

/**
 * Bridges the local operator profile into the UI-safe [SimplexOperatorAccess]
 * holder. Production loads the shared local store; explicit test/debug
 * environments pass a fixed synthetic context so the device profile is never
 * read or overwritten.
 */
@Composable
internal fun rememberSimplexOperatorAccess(
    fixedContext: org.hamconfig.simplex.OperatorContextSnapshot?,
    fixedTestContext: Boolean,
    setupEnabled: Boolean,
): SimplexOperatorAccess {
    if (fixedContext != null) {
        return SimplexOperatorAccess(
            context = fixedContext,
            loaded = true,
            setupOpen = false,
            setupEnabled = false,
            fixedTestContext = fixedTestContext,
            openSetup = {},
        )
    }
    val operator = operatorViewModel()
    LaunchedEffect(operator) { operator.refreshProfile() }
    return SimplexOperatorAccess(
        context = operator.profile?.toSimplexContext(),
        loaded = operator.profileLoaded,
        setupOpen = operator.form != null,
        setupEnabled = setupEnabled,
        fixedTestContext = false,
        openSetup = { operator.open() },
    )
}

@Composable
internal fun OperatorDialog(form: OperatorForm, model: OperatorViewModel) {
    Dialog(
        onDismissRequest = model::cancel,
        properties = DialogProperties(
            decorFitsSystemWindows = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        stringResource(R.string.operator_title),
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    when {
                        form.busy -> Text(stringResource(R.string.operator_busy))
                        form.confirmingClear -> Text(stringResource(R.string.operator_confirm))
                        form.unreadable -> Text(stringResource(R.string.operator_unreadable))
                        else -> {
                            Text(stringResource(R.string.operator_notice))
                            form.saved?.let { Text(stringResource(R.string.operator_saved, it.confirmedOn)) }
                            OperatorFields(
                                draft = form.draft,
                                stationReconfirmation = form.stationReconfirmation,
                                edit = model::edit,
                            )
                        }
                    }
                    if (form.failed) {
                        Text(
                            stringResource(R.string.operator_failed),
                            Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (!form.busy) {
                        val retry = form.unreadable && !form.confirmingClear
                        Button(if (retry) model::open else model::submit, Modifier.fillMaxWidth()) {
                            Text(stringResource(when {
                                retry -> R.string.operator_retry
                                form.confirmingClear -> R.string.operator_clear
                                else -> R.string.operator_save
                            }))
                        }
                        TextButton(model::cancel, Modifier.fillMaxWidth()) { Text(stringResource(R.string.operator_cancel)) }
                        if (!form.confirmingClear && (form.saved != null || form.unreadable)) {
                            TextButton(model::requestClear, Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.operator_clear))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OperatorFields(
    draft: OperatorDraft,
    stationReconfirmation: Boolean,
    edit: (OperatorDraft) -> Unit,
) {
    val territories = listOf(Territory.UNKNOWN, Territory.BR, Territory.OTHER)
    val statuses = Standing.entries
    Choice(R.string.operator_issuer, draft.issuer, territories) { edit(draft.changeIssuer(it)) }
    OutlinedTextField(
        value = draft.callsign,
        onValueChange = { value ->
            if (OperatorDraft.isValidCallsign(value)) {
                edit(draft.changeCallsign(value))
            }
        },
        singleLine = true,
        label = { Text(stringResource(R.string.operator_call)) },
        supportingText = { Text(stringResource(R.string.operator_hint)) },
        modifier = Modifier.fillMaxWidth(),
    )
    if (draft.issuer == Territory.BR) {
        Choice(R.string.operator_class, draft.coer, listOf<Coer?>(null) + Coer.entries) { edit(draft.changeClass(it)) }
        if (draft.coer != null) {
            Choice(R.string.operator_credential, draft.credential, statuses) { edit(draft.copy(credential = it)) }
        }
    }
    Choice(R.string.operator_operation, draft.operation, territories) { edit(draft.changeOperation(it)) }
    val domestic = draft.operation == Territory.BR && draft.issuer == Territory.BR
    if (draft.issuer == Territory.OTHER || draft.operation == Territory.OTHER || draft.presence == Presence.VISITOR) {
        Text(stringResource(R.string.operator_foreign))
    }
    val contexts = Presence.entries.filter { domestic || it != Presence.DOMESTIC }
    Choice(R.string.operator_presence, draft.presence, contexts) {
        if (it != draft.presence) edit(draft.copy(presence = it, station = Standing.UNKNOWN))
    }
    Choice(R.string.operator_station, draft.station, statuses) { edit(draft.copy(station = it)) }
    if (stationReconfirmation) {
        Text(
            stringResource(R.string.operator_reconfirm_station),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.tertiary,
        )
    }
}

@Composable
private fun <T : Enum<*>?> Choice(label: Int, value: T, options: List<T>, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
            Text(stringResource(label) + " · " + choiceLabel(value))
        }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(choiceLabel(option)) },
                    modifier = Modifier.semantics { selected = option == value },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun choiceLabel(option: Enum<*>?): String {
    if (option is Coer) return option.name
    return stringResource(when (option) {
        Territory.BR -> R.string.operator_br
        Territory.OTHER -> R.string.operator_other
        Presence.DOMESTIC -> R.string.operator_domestic
        Presence.VISITOR -> R.string.operator_visitor
        Standing.CURRENT -> R.string.operator_current
        Standing.NOT_CURRENT -> R.string.operator_inactive
        else -> R.string.operator_unknown
    })
}
