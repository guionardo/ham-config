package org.hamconfig.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.hamconfig.R
import org.hamconfig.config.ChannelEditorForm
import org.hamconfig.config.ChannelEditorRules
import org.hamconfig.config.ChannelFilter
import org.hamconfig.config.ChannelListRules
import org.hamconfig.config.ChannelSort
import org.hamconfig.config.RadioChannel
import org.hamconfig.diagnostics.BackupSummary
import org.hamconfig.diagnostics.ChannelSaveResult
import org.hamconfig.diagnostics.DiagnosticUiState
import org.hamconfig.diagnostics.CableReadiness
import org.hamconfig.diagnostics.DraftDecision
import org.hamconfig.diagnostics.OperationalRules
import org.hamconfig.diagnostics.RecoveryAction
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.StoredBackup
import org.hamconfig.simplex.SimplexAssistantEnvironment
import org.hamconfig.simplex.SimplexProductionAssistant
import org.hamconfig.usb.UsbDeviceSummary

@Composable
fun DiagnosticScreen(
    state: DiagnosticUiState,
    onRefresh: () -> Unit,
    onSelectDevice: (Int) -> Unit,
    onSelectRadioModel: (RadioModel) -> Unit,
    onRequestPermission: (Int) -> Unit,
    onCheckTransport: () -> Unit,
    onLoopbackTest: () -> Unit,
    onReadRadio: () -> Unit,
    onWriteBackup: () -> Unit,
    onConfirmWrite: (Long) -> Unit,
    onCancelWriteConfirmation: () -> Unit,
    onResolveDraftDecision: (DraftDecision) -> Unit,
    onRetryDraftPersistence: () -> Unit,
    onDiscardUnresolvedDraftJournal: () -> Unit,
    onRequestRecoveryWrite: () -> Unit,
    onRequestRecoveryAcknowledgment: () -> Unit,
    onConfirmRecoveryWrite: (Long) -> Unit,
    onConfirmRecoveryAcknowledgment: (Long) -> Unit,
    onCancelRecoveryConfirmation: () -> Unit,
    onImportCsv: () -> Unit,
    onExportCsv: () -> Unit,
    onApplyConfiguration: () -> Unit,
    onDiscardConfiguration: () -> Unit,
    onLoadBackup: (StoredBackup) -> Unit,
    onRefreshBackups: () -> Unit,
    onRemoveBackups: (List<StoredBackup>) -> Unit,
    onOpenChannelEditor: (RadioChannel, Int?) -> Unit,
    onUpdateChannelEditorForm: (ChannelEditorForm) -> Unit,
    onCloseChannelEditor: () -> Unit,
    onSaveChannel: (Int?, RadioChannel) -> Boolean,
    onDuplicateChannel: (RadioChannel) -> Boolean,
    onDeleteChannel: (Int) -> Boolean,
    onUpdateSetting: (String, Int) -> Unit,
    onRefreshGridLocator: () -> Unit,
    onSaveChannelDetailed: ((Int?, RadioChannel) -> ChannelSaveResult)? = null,
    onApplySimplexPreview: ((Int?, RadioChannel, ChannelEditorForm, ChannelEditorForm) -> Boolean)? = null,
    simplexEnvironment: SimplexAssistantEnvironment? = null,
    initialSimplexAssistantOpen: Boolean = false,
    initialTab: String = "radio",
) {
    val locale = LocalConfiguration.current.locales[0]
    val assistantEnvironment = simplexEnvironment ?: remember {
        SimplexProductionAssistant.environment()
    }
    val simplexOperatorAccess = rememberSimplexOperatorAccess(
        fixedContext = assistantEnvironment.fixedOperator,
        fixedTestContext = assistantEnvironment.fixedOperator != null,
        setupEnabled = assistantEnvironment.profileSetupEnabled,
    )
    var selectedTab by rememberSaveable { mutableStateOf(tabFromKey(initialTab)) }
    val radioScrollState = rememberScrollState()
    val editorListState = rememberLazyGridState()
    val settingsScrollState = rememberScrollState()
    val backupsScrollState = rememberScrollState()
    val diagnosticsScrollState = rememberScrollState()
    val aboutScrollState = rememberScrollState()
    var showRemoveBackups by rememberSaveable { mutableStateOf(false) }
    var showRepeaterHelper by rememberSaveable { mutableStateOf(false) }
    var showSimplexAssistant by rememberSaveable { mutableStateOf(initialSimplexAssistantOpen) }
    var channelSaveResult by remember { mutableStateOf<ChannelSaveResult?>(null) }
    var channelQuery by rememberSaveable { mutableStateOf("") }
    var channelFilterName by rememberSaveable { mutableStateOf(ChannelFilter.ALL.name) }
    var channelSortName by rememberSaveable { mutableStateOf(ChannelSort.POSITION.name) }
    var channelSortAscending by rememberSaveable { mutableStateOf(true) }
    var showEditorDiscardDialog by rememberSaveable { mutableStateOf(false) }
    var pendingEditorExitTabName by rememberSaveable { mutableStateOf<String?>(null) }
    val channelFilter = ChannelFilter.valueOf(channelFilterName)
    val channelSort = ChannelSort.valueOf(channelSortName)
    val editorSession = state.channelEditor

    fun saveChannelWithOutcome(originalLocation: Int?, channel: RadioChannel): ChannelSaveResult {
        val detailed = onSaveChannelDetailed
        if (detailed == null) {
            // Historical Boolean callback cannot distinguish in-memory Unsaved
            // from persisted drafts; never show a durable-save banner for it.
            channelSaveResult = null
            return if (onSaveChannel(originalLocation, channel)) {
                ChannelSaveResult.UNSAVED
            } else {
                ChannelSaveResult.REJECTED
            }
        }
        val result = detailed(originalLocation, channel)
        channelSaveResult = result
        return result
    }

    fun requestEditorExit(targetTab: AppTab? = null) {
        val session = state.channelEditor
        if (session == null || !session.isDirty) {
            if (session != null) onCloseChannelEditor()
            if (targetTab != null) selectedTab = targetTab
        } else {
            pendingEditorExitTabName = targetTab?.name
            showEditorDiscardDialog = true
        }
    }

    BackHandler(enabled = selectedTab == AppTab.EDITOR && state.channelEditor != null) {
        requestEditorExit()
    }
    val selected = state.selectedDevice
    val writeEnabled = !state.busy &&
        !state.configDirty &&
        !state.recoveryRequired &&
        selected != null &&
        selected.hasPermission &&
        selected.driverName != null &&
        selected.portCount > 0 &&
        state.lastBackup != null &&
        state.localImage.sourceModel == state.selectedRadioModel

    HamConfigScaffold(
        selectedTab = selectedTab,
        onSelectTab = { target ->
            if (selectedTab == AppTab.EDITOR && state.channelEditor != null && target != AppTab.EDITOR) {
                requestEditorExit(target)
            } else {
                selectedTab = target
            }
        },
        globalStatus = {
            Column(modifier = Modifier.fillMaxWidth()) {
                channelSaveResult?.let { result ->
                    ChannelSaveOutcomeBanner(result)
                }
                GlobalStatus(
                    state = state,
                    showNotice = selectedTab != AppTab.ABOUT,
                    onRetryDraftPersistence = onRetryDraftPersistence,
                    onDiscardUnresolvedDraftJournal = onDiscardUnresolvedDraftJournal,
                )
            }
        },
    ) { modifier ->
        when (selectedTab) {
            AppTab.RADIO -> RadioTabContent(
                state = state,
                selected = selected,
                busy = state.busy,
                writeEnabled = writeEnabled,
                recoveryRequired = state.recoveryRequired,
                onRetryDraftPersistence = onRetryDraftPersistence,
                onDiscardUnresolvedDraftJournal = onDiscardUnresolvedDraftJournal,
                onRequestRecoveryWrite = onRequestRecoveryWrite,
                onRequestRecoveryAcknowledgment = onRequestRecoveryAcknowledgment,
                onRefresh = onRefresh,
                onRequestPermission = onRequestPermission,
                onSelectRadioModel = onSelectRadioModel,
                onReadRadio = onReadRadio,
                onWriteBackup = onWriteBackup,
                onOpenDiagnostics = { selectedTab = AppTab.DIAGNOSTICS },
                onOpenEditor = { selectedTab = AppTab.EDITOR },
                onRefreshGridLocator = onRefreshGridLocator,
                scrollState = radioScrollState,
                modifier = modifier,
            )
            AppTab.EDITOR -> {
                val configuration = state.configuration
                if (editorSession != null && configuration != null) {
                    ChannelEditorScreen(
                        configuration = configuration,
                        form = editorSession.form,
                        originalLocation = editorSession.originalLocation,
                        busy = state.busy,
                        onFormChange = { form ->
                            channelSaveResult = null
                            onUpdateChannelEditorForm(form)
                        },
                        onBack = { requestEditorExit() },
                        onSave = { candidate ->
                            saveChannelWithOutcome(editorSession.originalLocation, candidate)
                        },
                        onDuplicate = { candidate ->
                            if (onDuplicateChannel(candidate)) onCloseChannelEditor()
                        },
                        onDelete = {
                            editorSession.originalLocation?.let { location ->
                                if (onDeleteChannel(location)) onCloseChannelEditor()
                            }
                        },
                        modifier = modifier,
                        onOpenSimplexAssistant = { showSimplexAssistant = true },
                    )
                } else {
                    EditorTabContent(
                        state = state,
                        query = channelQuery,
                        onQueryChange = { channelQuery = it },
                        filter = channelFilter,
                        onFilterChange = { channelFilterName = it.name },
                        sort = channelSort,
                        onSortChange = { channelSortName = it.name },
                        ascending = channelSortAscending,
                        onToggleSortDirection = { channelSortAscending = !channelSortAscending },
                        onRetryDraftPersistence = onRetryDraftPersistence,
                        onDiscardUnresolvedDraftJournal = onDiscardUnresolvedDraftJournal,
                        onImportCsv = onImportCsv,
                        onExportCsv = onExportCsv,
                        onApplyConfiguration = onApplyConfiguration,
                        onDiscardConfiguration = onDiscardConfiguration,
                        onEditChannel = { channel ->
                            channelSaveResult = null
                            onOpenChannelEditor(channel, channel.location)
                        },
                        onAddChannel = {
                            configuration?.let { current ->
                                ChannelListRules.defaultChannel(current)?.let { channel ->
                                    channelSaveResult = null
                                    onOpenChannelEditor(channel, null)
                                }
                            }
                        },
                        onAddRepeater = { showRepeaterHelper = true },
                        onOpenSimplexAssistant = { showSimplexAssistant = true },
                        onOpenRadio = { selectedTab = AppTab.RADIO },
                        onOpenBackups = { selectedTab = AppTab.BACKUPS },
                        listState = editorListState,
                        modifier = modifier,
                    )
                }
            }
            AppTab.SETTINGS -> SettingsTabContent(
                state = state,
                onRetryDraftPersistence = onRetryDraftPersistence,
                onDiscardUnresolvedDraftJournal = onDiscardUnresolvedDraftJournal,
                onImportCsv = onImportCsv,
                onExportCsv = onExportCsv,
                onApplyConfiguration = onApplyConfiguration,
                onDiscardConfiguration = onDiscardConfiguration,
                onUpdateSetting = onUpdateSetting,
                onOpenRadio = { selectedTab = AppTab.RADIO },
                onOpenBackups = { selectedTab = AppTab.BACKUPS },
                scrollState = settingsScrollState,
                modifier = modifier,
            )
            AppTab.BACKUPS -> BackupsTabContent(
                state = state,
                onLoadBackup = { backup ->
                    onLoadBackup(backup)
                    selectedTab = AppTab.RADIO
                },
                onRefreshBackups = onRefreshBackups,
                onManageBackups = { showRemoveBackups = true },
                scrollState = backupsScrollState,
                modifier = modifier,
            )
            AppTab.DIAGNOSTICS -> DiagnosticsTabContent(
                state = state,
                selected = selected,
                busy = state.busy,
                onRefresh = onRefresh,
                onSelectDevice = onSelectDevice,
                onRequestPermission = onRequestPermission,
                onCheckTransport = onCheckTransport,
                onLoopbackTest = onLoopbackTest,
                scrollState = diagnosticsScrollState,
                modifier = modifier,
            )
            AppTab.ABOUT -> AboutTabContent(
                scrollState = aboutScrollState,
                modifier = modifier,
            )
        }
    }

    val configuration = state.configuration
    if (showRepeaterHelper) {
        if (configuration == null) {
            showRepeaterHelper = false
        } else {
            RepeaterAssistant(
                configuration = configuration,
                gridLocator = state.gridLocator,
                locationGranted = state.locationPermissionGranted,
                simulated = state.simulated,
                busy = state.busy || state.draftRecoveryIssue != null,
                gridLocatorLoading = state.locating,
                onRefreshGridLocator = onRefreshGridLocator,
                onDismiss = { showRepeaterHelper = false },
                onSave = { channel ->
                    val result = saveChannelWithOutcome(null, channel)
                    if (result == ChannelSaveResult.PERSISTED || result == ChannelSaveResult.UNSAVED) {
                        showRepeaterHelper = false
                    }
                },
            )
        }
    }

    if (showSimplexAssistant) {
        if (configuration == null) {
            showSimplexAssistant = false
        } else {
            val assistantTarget = simplexAssistantTarget(
                configuration = configuration,
                sourceRevision = state.localImage.sourceRevision,
                sourceSha256 = state.localImage.sourceSha256,
                sourceFileName = state.localImage.sourceFileName,
                editor = state.channelEditor,
                locale = locale,
            )
            SimplexAssistantHost(
                target = assistantTarget,
                environment = assistantEnvironment,
                operatorAccess = simplexOperatorAccess,
                locale = locale,
                busy = state.busy,
                onDismiss = { showSimplexAssistant = false },
                onApplyPreview = { preview ->
                    val apply = onApplySimplexPreview
                    val applied = apply != null && apply(
                        preview.originalLocation,
                        assistantTarget.capturedInitialChannel ?: preview.channel,
                        assistantTarget.baseForm,
                        preview.form,
                    )
                    if (applied) {
                        channelSaveResult = null
                        showSimplexAssistant = false
                    }
                    applied
                },
            )
        }
    }

    if (showRemoveBackups) {
        if (state.savedBackups.isEmpty()) {
            showRemoveBackups = false
        } else {
            RemoveBackupsDialog(
                backups = state.savedBackups,
                onDismiss = { showRemoveBackups = false },
                onRemoveSelected = { selected ->
                    onRemoveBackups(selected)
                    showRemoveBackups = false
                },
            )
        }
    }

    state.draftPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = {
                if (!state.busy) onResolveDraftDecision(DraftDecision.CANCEL)
            },
            title = { Text(stringResource(R.string.draft_prompt_title)) },
            text = { Text(prompt.description) },
            confirmButton = {
                TextButton(
                    onClick = { onResolveDraftDecision(DraftDecision.SAVE_DRAFT) },
                    enabled = !state.busy,
                ) {
                    Text(stringResource(R.string.action_save_draft))
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = { onResolveDraftDecision(DraftDecision.CANCEL) },
                        enabled = !state.busy,
                    ) {
                        Text(stringResource(R.string.action_keep_draft))
                    }
                    TextButton(
                        onClick = { onResolveDraftDecision(DraftDecision.DISCARD_AND_CONTINUE) },
                        enabled = !state.busy,
                    ) {
                        Text(stringResource(R.string.action_discard_and_continue))
                    }
                }
            },
        )
    }

    state.writeConfirmation?.let { confirmation ->
        AlertDialog(
            onDismissRequest = {
                if (!state.busy) onCancelWriteConfirmation()
            },
            title = { Text(stringResource(R.string.write_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.write_confirm_message,
                        confirmation.source.model.displayName,
                        confirmation.source.firmwareLabel,
                        confirmation.source.imageFileName,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onConfirmWrite(confirmation.id) },
                    enabled = !state.busy,
                ) {
                    Text(stringResource(R.string.action_confirm_write))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onCancelWriteConfirmation,
                    enabled = !state.busy,
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    state.recoveryConfirmation?.let { confirmation ->
        val isRecoveryWrite = confirmation.action == RecoveryAction.WRITE_KNOWN_GOOD
        AlertDialog(
            onDismissRequest = {
                if (!state.busy) onCancelRecoveryConfirmation()
            },
            title = {
                Text(
                    stringResource(
                        if (isRecoveryWrite) {
                            R.string.recovery_write_confirm_title
                        } else {
                            R.string.recovery_external_confirm_title
                        },
                    ),
                )
            },
            text = {
                Text(
                    if (isRecoveryWrite) {
                        stringResource(
                            R.string.recovery_write_confirm_message,
                            confirmation.source.model.displayName,
                            confirmation.source.firmwareLabel,
                            confirmation.source.imageFileName,
                            confirmation.source.sha256,
                        )
                    } else {
                        stringResource(
                            R.string.recovery_external_confirm_message,
                            confirmation.source.model.displayName,
                            confirmation.source.firmwareLabel,
                            confirmation.source.sha256,
                        )
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (isRecoveryWrite) {
                            onConfirmRecoveryWrite(confirmation.id)
                        } else {
                            onConfirmRecoveryAcknowledgment(confirmation.id)
                        }
                    },
                    enabled = !state.busy,
                ) {
                    Text(
                        stringResource(
                            if (isRecoveryWrite) {
                                R.string.action_confirm_recovery_write
                            } else {
                                R.string.action_confirm_recovery_external
                            },
                        ),
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onCancelRecoveryConfirmation,
                    enabled = !state.busy,
                ) {
                    Text(stringResource(R.string.action_cancel_recovery))
                }
            },
        )
    }

    if (showEditorDiscardDialog && state.channelEditor != null && configuration != null) {
        val locale = LocalConfiguration.current.locales[0]
        val session = state.channelEditor
        val analysis = ChannelEditorRules.analyze(
            form = session.form,
            configuration = configuration,
            originalLocation = session.originalLocation,
            locale = locale,
        )
        AlertDialog(
            onDismissRequest = {
                showEditorDiscardDialog = false
                pendingEditorExitTabName = null
            },
            title = { Text(stringResource(R.string.editor_discard_title)) },
            text = { Text(stringResource(R.string.editor_discard_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = pendingEditorExitTabName?.let { AppTab.valueOf(it) }
                        showEditorDiscardDialog = false
                        pendingEditorExitTabName = null
                        onCloseChannelEditor()
                        if (target != null) selectedTab = target
                    },
                    enabled = !state.busy,
                ) {
                    Text(stringResource(R.string.action_discard_and_leave))
                }
            },
            dismissButton = {
                Row {
                    if (analysis.isValid) {
                        TextButton(
                            onClick = {
                                val candidate = analysis.candidate
                                if (candidate != null &&
                                    onSaveChannel(session.originalLocation, candidate)
                                ) {
                                    val target = pendingEditorExitTabName?.let { AppTab.valueOf(it) }
                                    showEditorDiscardDialog = false
                                    pendingEditorExitTabName = null
                                    if (target != null) selectedTab = target
                                }
                            },
                            enabled = !state.busy,
                        ) {
                            Text(stringResource(R.string.action_save_and_leave))
                        }
                    }
                    TextButton(
                        onClick = {
                            showEditorDiscardDialog = false
                            pendingEditorExitTabName = null
                        },
                    ) {
                        Text(stringResource(R.string.action_keep_editing))
                    }
                }
            },
        )
    }
}

@Composable
private fun RadioTabContent(
    state: DiagnosticUiState,
    selected: UsbDeviceSummary?,
    busy: Boolean,
    writeEnabled: Boolean,
    recoveryRequired: Boolean,
    onRetryDraftPersistence: () -> Unit,
    onDiscardUnresolvedDraftJournal: () -> Unit,
    onRequestRecoveryWrite: () -> Unit,
    onRequestRecoveryAcknowledgment: () -> Unit,
    onRefresh: () -> Unit,
    onRequestPermission: (Int) -> Unit,
    onSelectRadioModel: (RadioModel) -> Unit,
    onReadRadio: () -> Unit,
    onWriteBackup: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenEditor: () -> Unit,
    onRefreshGridLocator: () -> Unit,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (state.devices.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.no_devices),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(onClick = onRefresh, enabled = !busy) {
                        Text(stringResource(R.string.action_refresh))
                    }
                }
            }
        } else if (selected == null) {
            Text(
                text = stringResource(R.string.select_device_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            RadioConnectionCard(
                device = selected,
                readiness = state.cableReadiness,
                busy = busy,
                onRequestPermission = { onRequestPermission(selected.deviceId) },
                onOpenDiagnostics = onOpenDiagnostics,
            )
        }

        state.recovery?.let { recovery ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.recovery_required_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        text = stringResource(R.string.recovery_required_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    val source = recovery.source
                    Text(
                        text = when {
                            source == null -> stringResource(R.string.recovery_source_unknown)
                            recovery.sourceAvailable -> stringResource(
                                R.string.recovery_source_available,
                                source.model.displayName,
                                source.firmwareLabel,
                                source.imageFileName,
                            )
                            else -> stringResource(
                                R.string.recovery_source_unavailable,
                                source.imageFileName,
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Button(
                        onClick = onRequestRecoveryWrite,
                        enabled = !busy &&
                            !state.configDirty &&
                            recovery.markerValid &&
                            recovery.sourceAvailable,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.action_recovery_write))
                    }
                    OutlinedButton(
                        onClick = onRequestRecoveryAcknowledgment,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.action_recovery_external))
                    }
                }
            }
        }

        if (state.draftRecoveryIssue != null || state.draftPersistenceError != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.draftRecoveryIssue?.let { issue ->
                        Text(
                            text = stringResource(R.string.draft_journal_issue_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = issue.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        OutlinedButton(
                            onClick = onDiscardUnresolvedDraftJournal,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.action_discard_unresolved_journal))
                        }
                    }
                    state.draftPersistenceError?.let { message ->
                        Text(
                            text = stringResource(R.string.draft_safety_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        OutlinedButton(
                            onClick = onRetryDraftPersistence,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.action_retry_draft_save))
                        }
                    }
                }
            }
        }

        val transportEnabled = !busy &&
            selected != null &&
            selected.hasPermission &&
            selected.driverName != null &&
            selected.portCount > 0
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.section_radio),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.radio_model_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RadioModel.entries.forEach { model ->
                        val selectedModel = model == state.selectedRadioModel
                        val label: @Composable () -> Unit = {
                            Text(
                                text = model.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (selectedModel) {
                            Button(
                                onClick = { onSelectRadioModel(model) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) { label() }
                        } else {
                            OutlinedButton(
                                onClick = { onSelectRadioModel(model) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) { label() }
                        }
                    }
                }
                Button(
                    onClick = onReadRadio,
                    enabled = transportEnabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.action_read_radio))
                }
                Text(
                    text = stringResource(R.string.radio_read_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        state.lastBackup?.let { backup ->
            CurrentBackupCard(
                backup = backup,
                writeEnabled = writeEnabled,
                dirty = state.configDirty,
                recoveredDraft = state.localImage.recoveredDraft,
                canEdit = state.configuration != null && !busy,
                onWriteBackup = onWriteBackup,
                onOpenEditor = onOpenEditor,
            )
        }

        GridLocatorCard(
            gridLocator = state.gridLocator,
            locating = state.locating,
            permissionGranted = state.locationPermissionGranted,
            onRefresh = onRefreshGridLocator,
        )
    }
}

@Composable
private fun GridLocatorCard(
    gridLocator: String?,
    locating: Boolean,
    permissionGranted: Boolean,
    onRefresh: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.section_current_location),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !locating,
                ) {
                    Text(
                        stringResource(
                            when {
                                !permissionGranted -> R.string.action_enable_location
                                locating -> R.string.action_get_grid_locator_loading
                                else -> R.string.action_refresh_location
                            },
                        ),
                    )
                }
            }
            val displayValue = when {
                gridLocator != null -> gridLocator
                locating -> stringResource(R.string.grid_locator_locating)
                !permissionGranted -> stringResource(R.string.grid_locator_permission_required)
                else -> stringResource(R.string.grid_locator_unavailable_short)
            }
            Text(
                text = displayValue,
                style = if (gridLocator != null) {
                    MaterialTheme.typography.headlineSmall
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                fontFamily = if (gridLocator != null) FontFamily.Monospace else null,
                fontWeight = if (gridLocator != null) FontWeight.Medium else null,
            )
            Text(
                text = stringResource(R.string.grid_locator_on_device_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RadioConnectionCard(
    device: UsbDeviceSummary,
    readiness: CableReadiness,
    busy: Boolean,
    onRequestPermission: () -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = device.displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BadgeLabel(device.driverName ?: stringResource(R.string.unsupported_driver))
                BadgeLabel(
                    if (device.hasPermission) {
                        stringResource(R.string.permission_granted)
                    } else {
                        stringResource(R.string.permission_required)
                    },
                )
            }
            if (!device.hasPermission) {
                Button(
                    onClick = onRequestPermission,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.action_grant_permission))
                }
            }
            val readinessText = when (readiness) {
                CableReadiness.READY -> stringResource(R.string.radio_connection_ready)
                CableReadiness.PERMISSION_REQUIRED -> stringResource(R.string.radio_connection_permission_required)
                CableReadiness.PERMISSION_PENDING -> stringResource(R.string.radio_connection_permission_pending)
                CableReadiness.PERMISSION_DENIED -> stringResource(R.string.radio_connection_permission_denied)
                CableReadiness.UNSUPPORTED_DEVICE -> stringResource(R.string.radio_connection_unsupported_driver)
                CableReadiness.NO_PORT -> stringResource(R.string.radio_connection_no_port)
                CableReadiness.DISCONNECTED -> stringResource(R.string.select_device_hint)
            }
            Text(
                text = readinessText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onOpenDiagnostics,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_open_diagnostics))
            }
        }
    }
}

@Composable
private fun CurrentBackupCard(
    backup: BackupSummary,
    writeEnabled: Boolean,
    dirty: Boolean,
    recoveredDraft: Boolean,
    canEdit: Boolean,
    onWriteBackup: () -> Unit,
    onOpenEditor: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.radio_backup_section),
                style = MaterialTheme.typography.titleMedium,
            )
            InfoRow(label = stringResource(R.string.info_model), value = backup.modelName)
            InfoRow(
                label = stringResource(R.string.info_firmware),
                value = backup.firmwareLabel,
            )
            InfoRow(
                label = stringResource(R.string.info_size),
                value = stringResource(R.string.bytes_value, backup.size),
            )
            InfoRow(label = stringResource(R.string.info_sha256), value = backup.sha256)
            InfoRow(
                label = stringResource(R.string.info_image_file),
                value = backup.imageFileName,
            )
            if (recoveredDraft) {
                Text(
                    text = stringResource(R.string.write_recovered_draft_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (dirty) {
                Text(
                    text = stringResource(R.string.write_dirty_disabled),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenEditor,
                    enabled = canEdit,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_edit_channels))
                }
                OutlinedButton(
                    onClick = onWriteBackup,
                    enabled = writeEnabled,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_write_backup))
                }
            }
            Text(
                text = stringResource(R.string.write_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EditorTabContent(
    state: DiagnosticUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    filter: ChannelFilter,
    onFilterChange: (ChannelFilter) -> Unit,
    sort: ChannelSort,
    onSortChange: (ChannelSort) -> Unit,
    ascending: Boolean,
    onToggleSortDirection: () -> Unit,
    onRetryDraftPersistence: () -> Unit,
    onDiscardUnresolvedDraftJournal: () -> Unit,
    onImportCsv: () -> Unit,
    onExportCsv: () -> Unit,
    onApplyConfiguration: () -> Unit,
    onDiscardConfiguration: () -> Unit,
    onEditChannel: (RadioChannel) -> Unit,
    onAddChannel: () -> Unit,
    onAddRepeater: () -> Unit,
    onOpenSimplexAssistant: () -> Unit,
    onOpenRadio: () -> Unit,
    onOpenBackups: () -> Unit,
    listState: LazyGridState,
    modifier: Modifier = Modifier,
) {
    val configuration = state.configuration
    if (configuration == null) {
        EmptyConfiguration(state.busy, onOpenRadio, onOpenBackups, modifier)
        return
    }

    val channels = configuration.channels
    val filteredChannels = ChannelListRules.filterChannels(
        capabilities = configuration.capabilities,
        channels = channels,
        query = query,
        filter = filter,
        sort = sort,
        ascending = ascending,
    )
    val capacity = ChannelListRules.capacity(configuration.capabilities)
    val canAddChannel = ChannelListRules.firstFreeLocation(configuration) != null
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 280.dp),
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            EditorActionsCard(
                configuration = configuration,
                dirty = state.configDirty,
                busy = state.busy,
                recoveredDraft = state.localImage.recoveredDraft,
                draftPersistenceError = state.draftPersistenceError,
                draftJournalIssue = state.draftRecoveryIssue,
                onRetryDraftSave = onRetryDraftPersistence,
                onDiscardUnresolvedJournal = onDiscardUnresolvedDraftJournal,
                onImportCsv = onImportCsv,
                onExportCsv = onExportCsv,
                onApply = onApplyConfiguration,
                onDiscard = onDiscardConfiguration,
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            EditorChannelsHeader(
                channelCount = channels.size,
                capacity = capacity,
                canAddChannel = canAddChannel,
                busy = state.busy,
                onAddChannel = onAddChannel,
                onAddRepeater = onAddRepeater,
                onOpenSimplexAssistant = onOpenSimplexAssistant,
            )
        }
        if (channels.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ChannelListControlsCard(
                    query = query,
                    onQueryChange = onQueryChange,
                    filter = filter,
                    onFilterChange = onFilterChange,
                    sort = sort,
                    onSortChange = onSortChange,
                    ascending = ascending,
                    onToggleDirection = onToggleSortDirection,
                    totalCount = channels.size,
                    shownCount = filteredChannels.size,
                    busy = state.busy,
                )
            }
        }
        if (channels.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.config_no_channels),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (filteredChannels.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.channel_no_matches),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(
                items = filteredChannels,
                key = { it.location },
                contentType = { "channel" },
            ) { channel ->
                EditorChannelRow(
                    channel = channel,
                    positionLabel = ChannelListRules.formatPosition(
                        channel.location,
                        configuration.capabilities,
                    ),
                    busy = state.busy,
                    onClick = { onEditChannel(channel) },
                )
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(8.dp)) }
    }
}

private fun tabFromKey(key: String): AppTab = when (key.trim().lowercase()) {
    "channels", "editor" -> AppTab.EDITOR
    "settings" -> AppTab.SETTINGS
    "backups" -> AppTab.BACKUPS
    "diagnostics" -> AppTab.DIAGNOSTICS
    "about" -> AppTab.ABOUT
    else -> AppTab.RADIO
}

@Composable
private fun EmptyConfiguration(
    busy: Boolean,
    onOpenRadio: () -> Unit,
    onOpenBackups: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(UiSpacing.screen),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(UiSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.editor_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.editor_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenRadio, enabled = !busy) {
                        Text(stringResource(R.string.action_go_radio))
                    }
                    OutlinedButton(onClick = onOpenBackups, enabled = !busy) {
                        Text(stringResource(R.string.action_go_backups))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTabContent(
    state: DiagnosticUiState,
    onRetryDraftPersistence: () -> Unit,
    onDiscardUnresolvedDraftJournal: () -> Unit,
    onImportCsv: () -> Unit,
    onExportCsv: () -> Unit,
    onApplyConfiguration: () -> Unit,
    onDiscardConfiguration: () -> Unit,
    onUpdateSetting: (String, Int) -> Unit,
    onOpenRadio: () -> Unit,
    onOpenBackups: () -> Unit,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    val configuration = state.configuration
    if (configuration == null) {
        EmptyConfiguration(state.busy, onOpenRadio, onOpenBackups, modifier)
        return
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(UiSpacing.screen),
        verticalArrangement = Arrangement.spacedBy(UiSpacing.section),
    ) {
        RadioSettingsCard(
            configuration = configuration,
            enabled = !state.busy && state.draftRecoveryIssue == null,
            onUpdate = onUpdateSetting,
        )
        EditorActionsCard(
            configuration = configuration,
            dirty = state.configDirty,
            busy = state.busy,
            recoveredDraft = state.localImage.recoveredDraft,
            draftPersistenceError = state.draftPersistenceError,
            draftJournalIssue = state.draftRecoveryIssue,
            onRetryDraftSave = onRetryDraftPersistence,
            onDiscardUnresolvedJournal = onDiscardUnresolvedDraftJournal,
            onImportCsv = onImportCsv,
            onExportCsv = onExportCsv,
            onApply = onApplyConfiguration,
            onDiscard = onDiscardConfiguration,
        )
    }
}

@Composable
private fun BackupsTabContent(
    state: DiagnosticUiState,
    onLoadBackup: (StoredBackup) -> Unit,
    onRefreshBackups: () -> Unit,
    onManageBackups: () -> Unit,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SavedBackupsCard(
            backups = state.savedBackups,
            busy = state.busy,
            onLoad = onLoadBackup,
            onRefresh = onRefreshBackups,
            onManageBackups = onManageBackups,
        )
    }
}

@Composable
private fun DiagnosticsTabContent(
    state: DiagnosticUiState,
    selected: UsbDeviceSummary?,
    busy: Boolean,
    onRefresh: () -> Unit,
    onSelectDevice: (Int) -> Unit,
    onRequestPermission: (Int) -> Unit,
    onCheckTransport: () -> Unit,
    onLoopbackTest: () -> Unit,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.diagnostics_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.section_devices, state.devices.size),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onRefresh, enabled = !busy) {
                Text(stringResource(R.string.action_refresh))
            }
        }
        if (state.devices.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
            ) {
                Text(
                    text = stringResource(R.string.no_devices),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            state.devices.forEach { device ->
                DeviceCard(
                    device = device,
                    selected = device.deviceId == state.selectedDeviceId,
                    onClick = { onSelectDevice(device.deviceId) },
                )
            }
        }
        if (selected == null && state.devices.isNotEmpty()) {
            Text(
                text = stringResource(R.string.select_device_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (selected != null) {
            DiagnosticsDeviceCard(
                device = selected,
                busy = busy,
                onRequestPermission = { onRequestPermission(selected.deviceId) },
                onCheckTransport = onCheckTransport,
                onLoopbackTest = onLoopbackTest,
            )
        }
    }
}

@Composable
private fun ChannelSaveOutcomeBanner(result: ChannelSaveResult) {
    val (messageRes, isError) = when (result) {
        ChannelSaveResult.PERSISTED -> R.string.simplex_channel_save_persisted to false
        ChannelSaveResult.UNSAVED -> R.string.simplex_channel_save_unsaved to true
        ChannelSaveResult.REJECTED -> R.string.simplex_channel_save_rejected to true
        ChannelSaveResult.BLOCKED -> R.string.simplex_channel_save_blocked to true
    }
    StatusBanner(
        message = stringResource(messageRes),
        isError = isError,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun GlobalStatus(
    state: DiagnosticUiState,
    showNotice: Boolean,
    onRetryDraftPersistence: () -> Unit,
    onDiscardUnresolvedDraftJournal: () -> Unit,
) {
    if (state.simulated) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            shape = RoundedCornerShape(8.dp),
        ) {
            Text(
                text = stringResource(R.string.simulation_banner),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
    if (state.recovery != null) {
        PersistentWarningBanner(
            title = stringResource(R.string.recovery_global_title),
            message = stringResource(R.string.recovery_global_message),
        )
    }
    state.draftRecoveryIssue?.let { issue ->
        PersistentWarningBanner(
            title = stringResource(R.string.draft_journal_issue_title),
            message = issue.message,
            actionLabel = stringResource(R.string.action_discard_unresolved_journal),
            onAction = onDiscardUnresolvedDraftJournal,
        )
    }
    state.draftPersistenceError?.let { message ->
        PersistentWarningBanner(
            title = stringResource(R.string.draft_safety_title),
            message = message,
            actionLabel = stringResource(R.string.action_retry_draft_save),
            onAction = onRetryDraftPersistence,
        )
    }
    if (state.operation.isBusy) {
        val operation = state.operation
        if (operation.totalBlocks > 0 && operation.phase == org.hamconfig.diagnostics.OperationPhase.WRITING) {
            LinearProgressIndicator(
                progress = {
                    (operation.completedBlocks.toFloat() / operation.totalBlocks)
                        .coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
    OperationalRules.displayStatus(state.operation, state.notice, showNotice)?.let { status ->
        StatusBanner(
            message = status.message,
            isError = status.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun PersistentWarningBanner(
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
            )
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction) {
                    Text(
                        text = actionLabel,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(
    message: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    val container = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val content = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
private fun DeviceCard(
    device: UsbDeviceSummary,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.selected = selected },
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = device.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Spacer(Modifier.width(8.dp))
                    BadgeLabel(stringResource(R.string.device_selected_badge))
                }
            }
            Text(
                text = "${stringResource(R.string.info_vid_pid)} ${device.vidPid}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BadgeLabel(device.driverName ?: stringResource(R.string.unsupported_driver))
                BadgeLabel(
                    if (device.hasPermission) {
                        stringResource(R.string.permission_granted)
                    } else {
                        stringResource(R.string.permission_required)
                    },
                )
            }
        }
    }
}

@Composable
private fun BadgeLabel(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun DiagnosticsDeviceCard(
    device: UsbDeviceSummary,
    busy: Boolean,
    onRequestPermission: () -> Unit,
    onCheckTransport: () -> Unit,
    onLoopbackTest: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.section_selected),
                style = MaterialTheme.typography.titleMedium,
            )
            InfoRow(
                label = stringResource(R.string.info_manufacturer),
                value = device.manufacturerName
                    ?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.value_not_available),
            )
            InfoRow(
                label = stringResource(R.string.info_driver),
                value = device.driverName ?: stringResource(R.string.value_none),
            )
            InfoRow(
                label = stringResource(R.string.info_ports),
                value = device.portCount.toString(),
            )
            InfoRow(
                label = stringResource(R.string.info_permission),
                value = if (device.hasPermission) {
                    stringResource(R.string.permission_granted)
                } else {
                    stringResource(R.string.permission_required)
                },
            )
            device.interfaceSummary?.let { summary ->
                InfoRow(label = stringResource(R.string.info_interface), value = summary)
            }
            device.endpointSummary?.let { summary ->
                InfoRow(label = stringResource(R.string.info_endpoints), value = summary)
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            if (!device.hasPermission) {
                Button(
                    onClick = onRequestPermission,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.action_grant_permission))
                }
            }
            val transportEnabled = !busy && device.hasPermission && device.driverName != null
            Button(
                onClick = onCheckTransport,
                enabled = transportEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_check_transport))
            }
            OutlinedButton(
                onClick = onLoopbackTest,
                enabled = transportEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_loopback))
            }
            if (device.hasPermission && device.driverName != null) {
                Text(
                    text = stringResource(R.string.loopback_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(104.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}
