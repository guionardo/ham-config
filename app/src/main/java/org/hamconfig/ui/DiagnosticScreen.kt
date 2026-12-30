package org.hamconfig.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    onUpdateChannel: (RadioChannel) -> Unit,
    onDeleteChannel: (Int) -> Unit,
    onUpdateSetting: (String, Int) -> Unit,
) {
    var showWriteConfirmation by remember { mutableStateOf(false) }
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
            TopAppBar(title = { Text(stringResource(R.string.diagnostics_title)) })
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.diagnostics_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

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
                StatusBanner(message = message, isError = state.statusIsError)
            }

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
                OutlinedButton(onClick = onRefresh, enabled = !state.busy) {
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
                SelectedDeviceCard(
                    device = selected,
                    busy = state.busy,
                    selectedRadioModel = state.selectedRadioModel,
                    onSelectRadioModel = onSelectRadioModel,
                    onRequestPermission = { onRequestPermission(selected.deviceId) },
                    onCheckTransport = onCheckTransport,
                    onLoopbackTest = onLoopbackTest,
                    onReadRadio = onReadRadio,
                )
            }

            state.lastBackup?.let { backup ->
                BackupCard(
                    backup = backup,
                    writeEnabled = writeEnabled,
                    onWriteBackup = { showWriteConfirmation = true },
                )
            }

            state.configuration?.let { configuration ->
                ConfigurationSection(
                    configuration = configuration,
                    dirty = state.configDirty,
                    busy = state.busy,
                    onImportCsv = onImportCsv,
                    onExportCsv = onExportCsv,
                    onApply = onApplyConfiguration,
                    onDiscard = onDiscardConfiguration,
                    onEditChannel = { editingChannel = it },
                    onAddChannel = {
                        defaultChannel(configuration)?.let { editingChannel = it }
                    },
                    onEditSetting = { editingSetting = it },
                )
            }

            SavedBackupsCard(
                backups = state.savedBackups,
                busy = state.busy,
                onLoad = onLoadBackup,
            )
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
private fun StatusBanner(message: String, isError: Boolean) {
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
        modifier = Modifier.fillMaxWidth(),
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(16.dp),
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
                BadgeLabel(
                    device.driverName
                        ?: stringResource(R.string.unsupported_driver),
                )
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
private fun SelectedDeviceCard(
    device: UsbDeviceSummary,
    busy: Boolean,
    selectedRadioModel: RadioModel,
    onSelectRadioModel: (RadioModel) -> Unit,
    onRequestPermission: () -> Unit,
    onCheckTransport: () -> Unit,
    onLoopbackTest: () -> Unit,
    onReadRadio: () -> Unit,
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

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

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
                    val selectedModel = model == selectedRadioModel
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
            if (device.hasPermission && device.driverName != null) {
                Text(
                    text = stringResource(R.string.radio_read_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BackupCard(
    backup: BackupSummary,
    writeEnabled: Boolean,
    onWriteBackup: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.section_last_backup),
                style = MaterialTheme.typography.titleMedium,
            )
            InfoRow(
                label = stringResource(R.string.info_model),
                value = backup.modelName,
            )
            InfoRow(
                label = stringResource(R.string.info_firmware),
                value = backup.firmwareLabel,
            )
            InfoRow(
                label = stringResource(R.string.info_firmware_type),
                value = backup.baseType,
            )
            InfoRow(
                label = stringResource(R.string.info_size),
                value = stringResource(R.string.bytes_value, backup.size),
            )
            InfoRow(
                label = stringResource(R.string.info_sha256),
                value = backup.sha256,
            )
            InfoRow(
                label = stringResource(R.string.info_image_file),
                value = backup.imageFileName,
            )
            InfoRow(
                label = stringResource(R.string.info_metadata_file),
                value = backup.metadataFileName,
            )
            InfoRow(
                label = stringResource(R.string.info_backup_folder),
                value = backup.directoryPath,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Text(
                text = stringResource(R.string.write_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onWriteBackup,
                enabled = writeEnabled,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_write_backup))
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
