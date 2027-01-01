package org.hamconfig.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import java.text.DateFormat
import java.time.Instant
import java.util.Date
import org.hamconfig.R
import org.hamconfig.diagnostics.BackupManagementRules
import org.hamconfig.diagnostics.DiagnosticUiState
import org.hamconfig.radio.BackupOrigin
import org.hamconfig.radio.RadioBackupStore
import org.hamconfig.radio.StoredBackup

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupsTabContent(
    state: DiagnosticUiState,
    onLoadBackup: (StoredBackup) -> Unit,
    onRefreshBackups: () -> Unit,
    onRequestCloseActiveImage: () -> Unit,
    onRenameBackup: (StoredBackup, String) -> Unit,
    onSetBackupProtected: (StoredBackup, Boolean) -> Unit,
    onExportBackup: (StoredBackup) -> Unit,
    onDeleteBackups: (List<StoredBackup>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val backups = state.savedBackups
    val activeSourceFileName = state.lastBackup?.imageFileName
    val activeExists = activeSourceFileName != null
    val recoveryRequired = state.recoveryRequired || state.operation.isRecoveryRequired
    val recoverySource = state.recovery?.source?.imageFileName
    val unresolvedJournal = state.draftRecoveryIssue != null
    fun eligible(backup: StoredBackup): Boolean {
        if (recoveryRequired && recoverySource == null) return false
        return BackupManagementRules.canDelete(
            backup = backup,
            activeSourceFileName = activeSourceFileName,
            hasDraft = state.configDirty || state.localImage.hasDraft,
            recoveryRequired = recoveryRequired,
            recoverySourceFileName = recoverySource,
            unresolvedDraftJournal = unresolvedJournal,
        )
    }

    val eligibleBackups = backups.filter(::eligible)
    var selectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedPaths by remember { mutableStateOf(setOf<String>()) }
    var renameTarget by remember { mutableStateOf<StoredBackup?>(null) }
    var unprotectTarget by remember { mutableStateOf<StoredBackup?>(null) }
    var deleteTargets by remember { mutableStateOf<List<StoredBackup>?>(null) }

    val validSelected = backups.filter { it.imageFile.absolutePath in selectedPaths && eligible(it) }
    val selectedBackupList = deleteTargets ?: emptyList()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.section_saved_backups, backups.size),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = onRefreshBackups, enabled = !state.busy) {
                        Text(stringResource(R.string.action_refresh))
                    }
                }
                Text(
                    text = stringResource(R.string.saved_backups_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (activeExists) {
                        OutlinedButton(
                            onClick = onRequestCloseActiveImage,
                            enabled = !state.busy,
                        ) {
                            Text(stringResource(R.string.action_close_active_image))
                        }
                    }
                    if (backups.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                selectionMode = !selectionMode
                                selectedPaths = emptySet()
                            },
                            enabled = !state.busy,
                        ) {
                            Text(
                                stringResource(
                                    if (selectionMode) R.string.action_backups_cancel_selection
                                    else R.string.action_backups_select,
                                ),
                            )
                        }
                    }
                }
                if (selectionMode) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                selectedPaths = eligibleBackups
                                    .map { it.imageFile.absolutePath }
                                    .toSet()
                            },
                            enabled = !state.busy && eligibleBackups.isNotEmpty(),
                        ) {
                            Text(stringResource(R.string.action_backups_select_all, eligibleBackups.size))
                        }
                        OutlinedButton(
                            onClick = { selectedPaths = emptySet() },
                            enabled = !state.busy && validSelected.isNotEmpty(),
                        ) {
                            Text(stringResource(R.string.action_backups_clear_selection))
                        }
                        OutlinedButton(
                            onClick = {
                                if (validSelected.isNotEmpty()) deleteTargets = validSelected
                            },
                            enabled = !state.busy && validSelected.isNotEmpty(),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                        ) {
                            Text(stringResource(R.string.action_backups_delete_selected, validSelected.size))
                        }
                    }
                }
                if (backups.isEmpty()) {
                    Text(
                        text = stringResource(R.string.backups_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        BackupManagementRules.groupByModel(backups).forEach { (model, group) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.backup_group_title, model.displayName, group.size),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                group.forEach { backup ->
                    val active = BackupManagementRules.isActive(backup, activeSourceFileName)
                    val canDelete = eligible(backup)
                    BackupCard(
                        backup = backup,
                        active = active,
                        canDelete = canDelete,
                        selectionMode = selectionMode,
                        selected = backup.imageFile.absolutePath in selectedPaths,
                        busy = state.busy,
                        eligible = canDelete,
                        onToggleSelected = { checked ->
                            val path = backup.imageFile.absolutePath
                            if (canDelete) {
                                selectedPaths = if (checked) selectedPaths + path else selectedPaths - path
                            }
                        },
                        deleteBlockedReason = if (!canDelete) {
                            stringResource(
                                when {
                                    backup.protected -> R.string.backup_select_ineligible_protected
                                    active -> R.string.backup_select_ineligible_active
                                    else -> R.string.backup_select_ineligible_safety
                                },
                            )
                        } else {
                            null
                        },
                        onOpen = { onLoadBackup(backup) },
                        onRename = { renameTarget = backup },
                        onExport = { onExportBackup(backup) },
                        onToggleProtection = {
                            if (backup.protected && BackupManagementRules.unprotectRequiresConfirmation(backup)) {
                                unprotectTarget = backup
                            } else {
                                onSetBackupProtected(backup, !backup.protected)
                            }
                        },
                        onDelete = { deleteTargets = listOf(backup) },
                    )
                }
            }
        }
    }

    renameTarget?.let { target ->
        RenameBackupDialog(
            backup = target,
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                onRenameBackup(target, name)
                renameTarget = null
            },
        )
    }

    unprotectTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { unprotectTarget = null },
            title = { Text(stringResource(R.string.dialog_unprotect_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.dialog_unprotect_message,
                        backupDisplayName(target),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSetBackupProtected(target, false)
                        unprotectTarget = null
                    },
                ) {
                    Text(stringResource(R.string.action_confirm_unprotect))
                }
            },
            dismissButton = {
                TextButton(onClick = { unprotectTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (deleteTargets != null) {
        DeleteBackupsDialog(
            selected = selectedBackupList,
            onDismiss = { deleteTargets = null },
            onConfirm = {
                onDeleteBackups(selectedBackupList)
                deleteTargets = null
                selectedPaths = emptySet()
                selectionMode = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackupCard(
    backup: StoredBackup,
    active: Boolean,
    canDelete: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    busy: Boolean,
    eligible: Boolean,
    onToggleSelected: (Boolean) -> Unit,
    deleteBlockedReason: String?,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onExport: () -> Unit,
    onToggleProtection: () -> Unit,
    onDelete: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val savedText = backup.savedAt?.let { formatBackupDate(it, locale) }
    val lastReadText = backup.lastReadAt?.let { formatBackupDate(it, locale) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (backup.protected) {
                MaterialTheme.colorScheme.surfaceVariant
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = backup.name ?: stringResource(R.string.backup_default_name, backup.model.displayName),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                if (selectionMode) {
                    Checkbox(
                        checked = selected && eligible,
                        onCheckedChange = onToggleSelected,
                        enabled = eligible && !busy,
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (active) MarkerBadge(stringResource(R.string.marker_active))
                if (BackupManagementRules.isOriginalProvenance(backup)) {
                    MarkerBadge(stringResource(R.string.marker_original))
                }
                if (backup.origin == BackupOrigin.CONFIGURATION_EDIT) {
                    MarkerBadge(stringResource(R.string.marker_local_edit))
                }
                if (backup.origin == BackupOrigin.LEGACY_UNKNOWN) {
                    MarkerBadge(stringResource(R.string.marker_legacy))
                }
                MarkerBadge(
                    stringResource(
                        if (backup.protected) R.string.marker_protected else R.string.marker_unprotected,
                    ),
                )
            }
            savedText?.let {
                Text(
                    text = stringResource(R.string.backup_saved_at, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (lastReadText != null && backup.readCount > 1) {
                Text(
                    text = stringResource(R.string.backup_last_read, lastReadText),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(
                    R.string.saved_backup_summary,
                    backup.imageFile.name,
                    backup.size,
                    backup.sha256.take(12),
                ),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (selectionMode) {
                if (!eligible && deleteBlockedReason != null) {
                    Text(
                        text = deleteBlockedReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = onOpen, enabled = !busy) {
                        Text(stringResource(R.string.action_open_backup))
                    }
                    OutlinedButton(onClick = onRename, enabled = !busy) {
                        Text(stringResource(R.string.action_rename_backup))
                    }
                    OutlinedButton(onClick = onExport, enabled = !busy) {
                        Text(stringResource(R.string.action_export_backup))
                    }
                    OutlinedButton(onClick = onToggleProtection, enabled = !busy) {
                        Text(
                            stringResource(
                                if (backup.protected) R.string.action_unprotect_backup
                                else R.string.action_protect_backup,
                            ),
                        )
                    }
                    OutlinedButton(
                        onClick = onDelete,
                        enabled = !busy && canDelete,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Text(stringResource(R.string.action_delete_backup))
                    }
                }
                if (!canDelete && deleteBlockedReason != null) {
                    Text(
                        text = deleteBlockedReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkerBadge(text: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun RenameBackupDialog(
    backup: StoredBackup,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(backup) { mutableStateOf(backup.name.orEmpty()) }
    val trimmed = name.trim()
    val valid = trimmed.isNotEmpty() &&
        trimmed.length <= RadioBackupStore.MAX_BACKUP_NAME_LENGTH &&
        trimmed.none { it.isISOControl() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_rename_backup_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.dialog_rename_backup_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.field_backup_name)) },
                    singleLine = true,
                    isError = name.isNotEmpty() && !valid,
                    supportingText = if (name.isNotEmpty() && !valid) {
                        {
                            Text(
                                stringResource(
                                    R.string.msg_backup_name_invalid,
                                    RadioBackupStore.MAX_BACKUP_NAME_LENGTH,
                                ),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(trimmed) },
                enabled = valid,
            ) {
                Text(stringResource(R.string.action_save_backup_name))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun DeleteBackupsDialog(
    selected: List<StoredBackup>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(24.dp).widthIn(max = 560.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(R.string.dialog_delete_backups_title)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.dialog_delete_backups_message, selected.size))
                selected.forEach { backup ->
                    Text(
                        text = backup.name ?: stringResource(
                            R.string.backup_default_name,
                            backup.model.displayName,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (BackupManagementRules.requiresOriginalWarning(selected)) {
                    Text(
                        text = stringResource(R.string.dialog_delete_backups_original_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = selected.isNotEmpty(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text(stringResource(R.string.action_confirm_delete_backups))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun backupDisplayName(backup: StoredBackup): String =
    backup.name ?: stringResource(R.string.backup_default_name, backup.model.displayName)

private fun formatBackupDate(instant: Instant, locale: java.util.Locale): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
        .format(Date.from(instant))
