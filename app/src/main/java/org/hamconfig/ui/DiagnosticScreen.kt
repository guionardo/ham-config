package org.hamconfig.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.hamconfig.R
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioSettingField
import org.hamconfig.diagnostics.BackupSummary
import org.hamconfig.diagnostics.DiagnosticUiState
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.StoredBackup
import org.hamconfig.usb.UsbDeviceSummary

private enum class AppTab(val labelRes: Int) {
    RADIO(R.string.tab_radio),
    EDITOR(R.string.tab_editor),
    BACKUPS(R.string.tab_backups),
    DIAGNOSTICS(R.string.tab_diagnostics),
    ABOUT(R.string.tab_about),
}

@OptIn(ExperimentalMaterial3Api::class)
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
    onImportCsv: () -> Unit,
    onExportCsv: () -> Unit,
    onApplyConfiguration: () -> Unit,
    onDiscardConfiguration: () -> Unit,
    onLoadBackup: (StoredBackup) -> Unit,
    onRefreshBackups: () -> Unit,
    onRemoveBackups: (List<StoredBackup>) -> Unit,
    onUpdateChannel: (RadioChannel) -> Unit,
    onDeleteChannel: (Int) -> Unit,
    onUpdateSetting: (String, Int) -> Unit,
    onRefreshGridLocator: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableStateOf(AppTab.RADIO) }
    val radioScrollState = rememberScrollState()
    val editorListState = rememberLazyGridState()
    val backupsScrollState = rememberScrollState()
    val diagnosticsScrollState = rememberScrollState()
    val aboutScrollState = rememberScrollState()
    var showWriteConfirmation by rememberSaveable { mutableStateOf(false) }
    var showRemoveBackups by rememberSaveable { mutableStateOf(false) }
    var showRepeaterHelper by rememberSaveable { mutableStateOf(false) }
    var editingChannel by remember { mutableStateOf<RadioChannel?>(null) }
    var editingSetting by remember { mutableStateOf<RadioSettingField?>(null) }
    val selected = state.selectedDevice
    val writeEnabled = !state.busy &&
        !state.configDirty &&
        selected != null &&
        selected.hasPermission &&
        selected.driverName != null &&
        state.lastBackup != null

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.app_name)) })
        },
    ) { contentPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) {
            val wideLayout = maxWidth >= 840.dp
            val tabContent: @Composable (Modifier) -> Unit = { modifier ->
                when (selectedTab) {
                    AppTab.RADIO -> RadioTabContent(
                        state = state,
                        selected = selected,
                        busy = state.busy,
                        writeEnabled = writeEnabled,
                        onRefresh = onRefresh,
                        onRequestPermission = onRequestPermission,
                        onSelectRadioModel = onSelectRadioModel,
                        onReadRadio = onReadRadio,
                        onWriteBackup = { showWriteConfirmation = true },
                        onOpenDiagnostics = { selectedTab = AppTab.DIAGNOSTICS },
                        onOpenEditor = { selectedTab = AppTab.EDITOR },
                        onRefreshGridLocator = onRefreshGridLocator,
                        scrollState = radioScrollState,
                        modifier = modifier,
                    )
                    AppTab.EDITOR -> EditorTabContent(
                        state = state,
                        onImportCsv = onImportCsv,
                        onExportCsv = onExportCsv,
                        onApplyConfiguration = onApplyConfiguration,
                        onDiscardConfiguration = onDiscardConfiguration,
                        onEditChannel = { editingChannel = it },
                        onAddChannel = {
                            state.configuration?.let { configuration ->
                                defaultChannel(configuration)?.let { editingChannel = it }
                            }
                        },
                        onEditSetting = { editingSetting = it },
                        onAddRepeater = { showRepeaterHelper = true },
                        onOpenRadio = { selectedTab = AppTab.RADIO },
                        onOpenBackups = { selectedTab = AppTab.BACKUPS },
                        listState = editorListState,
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

            if (wideLayout) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        modifier = Modifier
                            .width(176.dp)
                            .fillMaxHeight(),
                        tonalElevation = 2.dp,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AppTab.entries.forEach { tab ->
                                if (selectedTab == tab) {
                                    Button(
                                        onClick = { selectedTab = tab },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(stringResource(tab.labelRes))
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { selectedTab = tab },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(stringResource(tab.labelRes))
                                    }
                                }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        GlobalStatus(state)
                        tabContent(Modifier.weight(1f))
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    TabRow(selectedTabIndex = selectedTab.ordinal) {
                        AppTab.entries.forEach { tab ->
                            Tab(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                text = { Text(stringResource(tab.labelRes)) },
                            )
                        }
                    }
                    GlobalStatus(state)
                    tabContent(Modifier.weight(1f))
                }
            }
        }
    }

    val configuration = state.configuration
    editingChannel?.let { channel ->
        if (configuration != null) {
            ChannelEditDialog(
                channel = channel,
                isNew = configuration.channelByLocation[channel.location] == null,
                allChannels = configuration.channels,
                capabilities = configuration.capabilities,
                onDismiss = { editingChannel = null },
                onSave = { updated ->
                    onUpdateChannel(updated)
                    editingChannel = null
                },
                onDelete = {
                    onDeleteChannel(channel.location)
                    editingChannel = null
                },
            )
        }
    }
    editingSetting?.let { setting ->
        SettingEditDialog(
            setting = setting,
            onDismiss = { editingSetting = null },
            onSave = { value ->
                onUpdateSetting(setting.id, value)
                editingSetting = null
            },
        )
    }

    if (showRepeaterHelper) {
        if (configuration == null) {
            showRepeaterHelper = false
        } else {
            RepeaterHelperDialog(
                configuration = configuration,
                gridLocator = state.gridLocator,
                gridLocatorLoading = state.locating,
                onRefreshGridLocator = onRefreshGridLocator,
                onDismiss = { showRepeaterHelper = false },
                onSave = { channel ->
                    onUpdateChannel(channel)
                    showRepeaterHelper = false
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

    if (showWriteConfirmation) {
        val backup = state.lastBackup
        if (backup != null) {
            AlertDialog(
                onDismissRequest = {
                    if (!state.busy) showWriteConfirmation = false
                },
                title = { Text(stringResource(R.string.write_confirm_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.write_confirm_message,
                            backup.modelName,
                            backup.firmwareLabel,
                            backup.imageFileName,
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showWriteConfirmation = false
                            onWriteBackup()
                        },
                        enabled = !state.busy,
                    ) {
                        Text(stringResource(R.string.action_confirm_write))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showWriteConfirmation = false },
                        enabled = !state.busy,
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun RadioTabContent(
    state: DiagnosticUiState,
    selected: UsbDeviceSummary?,
    busy: Boolean,
    writeEnabled: Boolean,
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
                busy = busy,
                onRequestPermission = { onRequestPermission(selected.deviceId) },
                onOpenDiagnostics = onOpenDiagnostics,
            )
        }

        GridLocatorCard(
            gridLocator = state.gridLocator,
            locating = state.locating,
            permissionGranted = state.locationPermissionGranted,
            onRefresh = onRefreshGridLocator,
        )

        val transportEnabled = !busy &&
            selected != null &&
            selected.hasPermission &&
            selected.driverName != null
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
                canEdit = state.configuration != null && !busy,
                onWriteBackup = onWriteBackup,
                onOpenEditor = onOpenEditor,
            )
        }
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
            Text(
                text = stringResource(R.string.radio_connection_ready),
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
    onImportCsv: () -> Unit,
    onExportCsv: () -> Unit,
    onApplyConfiguration: () -> Unit,
    onDiscardConfiguration: () -> Unit,
    onEditChannel: (RadioChannel) -> Unit,
    onAddChannel: () -> Unit,
    onEditSetting: (RadioSettingField) -> Unit,
    onAddRepeater: () -> Unit,
    onOpenRadio: () -> Unit,
    onOpenBackups: () -> Unit,
    listState: LazyGridState,
    modifier: Modifier = Modifier,
) {
    val configuration = state.configuration
    if (configuration == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onOpenRadio, enabled = !state.busy) {
                            Text(stringResource(R.string.action_go_radio))
                        }
                        OutlinedButton(onClick = onOpenBackups, enabled = !state.busy) {
                            Text(stringResource(R.string.action_go_backups))
                        }
                    }
                }
            }
        }
        return
    }

    val channels = configuration.channels.sortedBy { it.location }
    val canAddChannel = configuration.capabilities.locationRange.any {
        it !in configuration.channelByLocation
    }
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
                onImportCsv = onImportCsv,
                onExportCsv = onExportCsv,
                onApply = onApplyConfiguration,
                onDiscard = onDiscardConfiguration,
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            EditorSettingsCard(
                settings = configuration.settings,
                busy = state.busy,
                onEditSetting = onEditSetting,
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            EditorChannelsHeader(
                channelCount = channels.size,
                canAddChannel = canAddChannel,
                busy = state.busy,
                onAddChannel = onAddChannel,
                onAddRepeater = onAddRepeater,
            )
        }
        if (channels.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.config_no_channels),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(
                items = channels,
                key = { it.location },
                contentType = { "channel" },
            ) { channel ->
                EditorChannelRow(
                    channel = channel,
                    busy = state.busy,
                    onClick = { onEditChannel(channel) },
                )
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(8.dp)) }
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
private fun AboutTabContent(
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
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.section_author),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.author_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.about_callsign_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BadgeLabel(stringResource(R.string.author_callsign))
                }
                Text(
                    text = stringResource(R.string.author_location),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.about_app_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.about_license),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun GlobalStatus(state: DiagnosticUiState) {
    if (state.busy) {
        val progress = state.progress
        if (progress != null && progress.totalBlocks > 0) {
            LinearProgressIndicator(
                progress = {
                    (progress.completedBlocks.toFloat() / progress.totalBlocks)
                        .coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
    state.statusMessage?.let { message ->
        StatusBanner(
            message = message,
            isError = state.statusIsError,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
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
