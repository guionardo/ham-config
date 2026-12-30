package org.hamconfig.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.hamconfig.R
import org.hamconfig.config.ChannelMode
import org.hamconfig.config.ConfigSettingIds
import org.hamconfig.config.ConfigValidationIssue
import org.hamconfig.config.Duplex
import org.hamconfig.config.PowerLevel
import org.hamconfig.config.RadioCapabilities
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioConfigurationValidator
import org.hamconfig.config.RadioSettingField
import org.hamconfig.config.ToneMode
import org.hamconfig.radio.StoredBackup
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorActionsCard(
    configuration: RadioConfiguration,
    dirty: Boolean,
    busy: Boolean,
    onImportCsv: () -> Unit,
    onExportCsv: () -> Unit,
    onApply: () -> Unit,
    onDiscard: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.section_configuration),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.config_editor_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (dirty) {
                Text(
                    text = stringResource(R.string.config_dirty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium,
                )
            }
            Text(
                text = stringResource(
                    R.string.config_summary,
                    configuration.channels.size,
                    configuration.settings.size,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = onImportCsv, enabled = !busy) {
                    Text(stringResource(R.string.action_import_csv))
                }
                OutlinedButton(onClick = onExportCsv, enabled = !busy) {
                    Text(stringResource(R.string.action_export_csv))
                }
                Button(onClick = onApply, enabled = dirty && !busy) {
                    Text(stringResource(R.string.action_apply_config))
                }
                OutlinedButton(onClick = onDiscard, enabled = dirty && !busy) {
                    Text(stringResource(R.string.action_discard_config))
                }
            }
        }
    }
}

@Composable
fun EditorSettingsCard(
    settings: List<RadioSettingField>,
    busy: Boolean,
    onEditSetting: (RadioSettingField) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.section_settings),
                style = MaterialTheme.typography.titleMedium,
            )
            settings.forEach { setting ->
                OutlinedButton(
                    onClick = { onEditSetting(setting) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = setting.label,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = settingValueLabel(setting),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EditorChannelsHeader(
    channelCount: Int,
    canAddChannel: Boolean,
    busy: Boolean,
    onAddChannel: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.section_channels, channelCount),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        OutlinedButton(
            onClick = onAddChannel,
            enabled = !busy && canAddChannel,
        ) {
            Text(stringResource(R.string.action_add_channel))
        }
    }
}

@Composable
fun EditorChannelRow(
    channel: RadioChannel,
    busy: Boolean,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(
                    R.string.channel_row_title,
                    channel.location,
                    channel.name.ifBlank {
                        stringResource(R.string.channel_unnamed)
                    },
                ),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = channelSummary(channel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChannelEditDialog(
    channel: RadioChannel,
    isNew: Boolean,
    allChannels: List<RadioChannel>,
    capabilities: RadioCapabilities,
    onDismiss: () -> Unit,
    onSave: (RadioChannel) -> Unit,
    onDelete: () -> Unit,
) {
    var locationText by rememberSaveable { mutableStateOf(channel.location.toString()) }
    var name by rememberSaveable { mutableStateOf(channel.name) }
    var rxMhz by rememberSaveable { mutableStateOf(formatMhz(channel.rxFrequencyHz)) }
    var offsetMhz by rememberSaveable { mutableStateOf(formatMhz(channel.offsetHz)) }
    var txToneText by rememberSaveable { mutableStateOf(formatTone(channel.txToneHz)) }
    var rxToneText by rememberSaveable { mutableStateOf(formatTone(channel.rxToneHz)) }
    var dtcsText by rememberSaveable { mutableStateOf(channel.dtcsCode.toString()) }
    var rxDtcsText by rememberSaveable { mutableStateOf(channel.rxDtcsCode.toString()) }
    var polarity by rememberSaveable { mutableStateOf(channel.dtcsPolarity) }
    var crossMode by rememberSaveable { mutableStateOf(channel.crossMode) }
    var stepText by rememberSaveable { mutableStateOf(formatStep(channel.tuningStepKhz)) }
    var comment by rememberSaveable { mutableStateOf(channel.comment) }
    var duplex by remember { mutableStateOf(channel.duplex) }
    var toneMode by remember { mutableStateOf(channel.toneMode) }
    var mode by remember { mutableStateOf(channel.mode) }
    var power by remember { mutableStateOf(channel.power) }
    var skip by remember { mutableStateOf(channel.skip) }
    var errorText by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    val duplexOptions = listOf(
        Duplex.SIMPLEX to stringResource(R.string.duplex_simplex),
        Duplex.PLUS to stringResource(R.string.duplex_plus),
        Duplex.MINUS to stringResource(R.string.duplex_minus),
        Duplex.SPLIT to stringResource(R.string.duplex_split),
        Duplex.OFF to stringResource(R.string.duplex_off),
    )
    val toneOptions = listOf(
        ToneMode.NONE to stringResource(R.string.tone_none),
        ToneMode.TONE to stringResource(R.string.tone_tone),
        ToneMode.TSQL to stringResource(R.string.tone_tsql),
        ToneMode.DTCS to stringResource(R.string.tone_dtcs),
        ToneMode.CROSS to stringResource(R.string.tone_cross),
    )
    val polarityOptions = listOf("NN", "NR", "RN", "RR")
    val modeOptions = capabilities.modes.map { it to it.csvValue }
    val powerOptions = capabilities.powerOptions.map { option ->
        option.level to "${option.level.csvLabel} ${option.watts} W"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isNew) R.string.dialog_add_channel else R.string.dialog_edit_channel,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = locationText,
                    onValueChange = { locationText = it },
                    label = { Text(stringResource(R.string.field_location)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.field_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rxMhz,
                    onValueChange = { rxMhz = it },
                    label = { Text(stringResource(R.string.field_rx_frequency_mhz)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.field_duplex),
                    style = MaterialTheme.typography.labelMedium,
                )
                ChoiceChips(options = duplexOptions, selected = duplex, onSelect = { duplex = it })
                OutlinedTextField(
                    value = offsetMhz,
                    onValueChange = { offsetMhz = it },
                    label = { Text(stringResource(R.string.field_offset_mhz)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.field_tone_mode),
                    style = MaterialTheme.typography.labelMedium,
                )
                ChoiceChips(options = toneOptions, selected = toneMode, onSelect = { toneMode = it })
                OutlinedTextField(
                    value = txToneText,
                    onValueChange = { txToneText = it },
                    label = { Text(stringResource(R.string.field_tx_tone_hz)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rxToneText,
                    onValueChange = { rxToneText = it },
                    label = { Text(stringResource(R.string.field_rx_tone_hz)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = dtcsText,
                    onValueChange = { dtcsText = it },
                    label = { Text(stringResource(R.string.field_dtcs_code)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rxDtcsText,
                    onValueChange = { rxDtcsText = it },
                    label = { Text(stringResource(R.string.field_rx_dtcs_code)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.field_dtcs_polarity),
                    style = MaterialTheme.typography.labelMedium,
                )
                ChoiceChips(
                    options = polarityOptions.map { it to it },
                    selected = polarity,
                    onSelect = { polarity = it },
                )
                OutlinedTextField(
                    value = crossMode,
                    onValueChange = { crossMode = it },
                    label = { Text(stringResource(R.string.field_cross_mode)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.field_mode),
                    style = MaterialTheme.typography.labelMedium,
                )
                ChoiceChips(options = modeOptions, selected = mode, onSelect = { mode = it })
                OutlinedTextField(
                    value = stepText,
                    onValueChange = { stepText = it },
                    label = { Text(stringResource(R.string.field_tuning_step_khz)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.field_power),
                    style = MaterialTheme.typography.labelMedium,
                )
                ChoiceChips(options = powerOptions, selected = power, onSelect = { power = it })
                Text(
                    text = stringResource(R.string.field_skip),
                    style = MaterialTheme.typography.labelMedium,
                )
                val scanLabel = stringResource(R.string.skip_scan)
                val skipLabel = stringResource(R.string.skip_skip)
                ChoiceChips(
                    options = listOf(false to scanLabel, true to skipLabel),
                    selected = skip,
                    onSelect = { skip = it },
                )
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text(stringResource(R.string.field_comment)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorText?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (!isNew) {
                    TextButton(
                        onClick = { confirmDelete = true },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Text(stringResource(R.string.action_delete))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    errorText = null
                    val location = locationText.trim().toIntOrNull()
                    val rx = parseMhz(rxMhz)
                    val offset = parseMhz(offsetMhz)
                    val txTone = txToneText.trim().toDoubleOrNull()
                    val rxTone = rxToneText.trim().toDoubleOrNull()
                    val dtcs = dtcsText.trim().toIntOrNull()
                    val rxDtcs = rxDtcsText.trim().toIntOrNull()
                    val step = stepText.trim().toDoubleOrNull()
                    if (location == null || rx == null || offset == null || txTone == null ||
                        rxTone == null || dtcs == null || rxDtcs == null || step == null
                    ) {
                        errorText = "Enter valid numbers for location, frequency, offset, tones, DTCS, and step."
                        return@TextButton
                    }
                    val candidate = channel.copy(
                        location = location,
                        name = name.trimEnd(),
                        rxFrequencyHz = rx,
                        duplex = duplex,
                        offsetHz = offset,
                        toneMode = toneMode,
                        txToneHz = txTone,
                        rxToneHz = rxTone,
                        dtcsCode = dtcs,
                        rxDtcsCode = rxDtcs,
                        dtcsPolarity = polarity,
                        crossMode = crossMode.trim(),
                        mode = mode,
                        tuningStepKhz = step,
                        skip = skip,
                        power = power,
                        comment = comment.trim(),
                    )
                    val issues = mutableListOf<ConfigValidationIssue>()
                    issues += RadioConfigurationValidator.validateChannels(
                        capabilities,
                        listOf(candidate),
                    )
                    if (location != channel.location &&
                        allChannels.any { it.location == location }
                    ) {
                        issues += ConfigValidationIssue(
                            "Channel $location",
                            "location is already in use",
                        )
                    }
                    if (issues.isNotEmpty()) {
                        errorText = issues.joinToString("\n") { it.message }
                    } else {
                        onSave(candidate)
                    }
                },
            ) {
                Text(stringResource(R.string.action_save_channel))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.dialog_delete_channel)) },
            text = {
                Text(stringResource(R.string.dialog_delete_channel_message, channel.location))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(stringResource(R.string.action_confirm_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.action_cancel_delete))
                }
            },
        )
    }
}

@Composable
fun SettingEditDialog(
    setting: RadioSettingField,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var valueText by rememberSaveable { mutableStateOf(setting.value.toString()) }
    var errorText by rememberSaveable { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_edit_setting, setting.label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    label = { Text(stringResource(R.string.field_setting_value)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(
                        R.string.setting_range,
                        setting.minValue,
                        setting.maxValue,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                errorText?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val value = valueText.trim().toIntOrNull()
                    if (value == null || value !in setting.minValue..setting.maxValue) {
                        errorText = "Value must be an integer between ${setting.minValue} and ${setting.maxValue}."
                    } else {
                        onSave(value)
                    }
                },
            ) {
                Text(stringResource(R.string.action_save_setting))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceChips(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = { Text(label) },
            )
        }
    }
}

fun defaultChannel(configuration: RadioConfiguration): RadioChannel? {
    val location = configuration.capabilities.locationRange.firstOrNull {
        it !in configuration.channelByLocation
    } ?: return null
    val capabilities = configuration.capabilities
    val defaultMode = capabilities.modes.firstOrNull { it == ChannelMode.FM }
        ?: capabilities.modes.first()
    val defaultStep = capabilities.tuningStepsKhz.firstOrNull { kotlin.math.abs(it - 5.0) < 0.001 }
        ?: capabilities.tuningStepsKhz.first()
    return RadioChannel(
        location = location,
        name = "",
        rxFrequencyHz = 146_520_000L,
        mode = defaultMode,
        tuningStepKhz = defaultStep,
        power = capabilities.powerOptions.first().level,
    )
}

private fun settingValueLabel(setting: RadioSettingField): String = when {
    setting.isBoolean -> if (setting.value != 0) "On" else "Off"
    setting.unit != null -> "${setting.value} ${setting.unit}"
    else -> setting.value.toString()
}

private fun channelSummary(channel: RadioChannel): String {
    val frequency = String.format(Locale.ROOT, "%.6f MHz", channel.rxFrequencyHz / 1_000_000.0)
    val tone = when (channel.toneMode) {
        ToneMode.NONE -> ""
        ToneMode.TONE -> "Tone ${formatTone(channel.txToneHz)}"
        ToneMode.TSQL -> "TSQL ${formatTone(channel.txToneHz)}"
        ToneMode.DTCS -> "DTCS ${channel.dtcsCode}"
        ToneMode.CROSS -> channel.crossMode
    }
    val duplex = when (channel.duplex) {
        Duplex.SIMPLEX -> ""
        Duplex.PLUS -> "+${formatMhz(channel.offsetHz)} MHz"
        Duplex.MINUS -> "-${formatMhz(channel.offsetHz)} MHz"
        Duplex.SPLIT -> "split ${formatMhz(channel.offsetHz)} MHz"
        Duplex.OFF -> "TX off"
    }
    return buildList {
        add(frequency)
        add(channel.mode.csvValue)
        add(channel.power.csvLabel)
        if (duplex.isNotEmpty()) add(duplex)
        if (tone.isNotEmpty()) add(tone)
        if (channel.skip) add("skip")
    }.joinToString(" · ")
}

private fun formatMhz(hz: Long): String =
    String.format(Locale.ROOT, "%.6f", hz / 1_000_000.0)

private fun formatTone(hz: Double): String =
    String.format(Locale.ROOT, "%.1f", hz)

private fun formatStep(step: Double): String =
    String.format(Locale.ROOT, "%.2f", step)

private fun parseMhz(text: String): Long? {
    val value = text.trim()
    if (value.isEmpty()) return 0L
    val parts = value.split(".")
    if (parts.size > 2) return null
    val mhzText = parts[0].ifEmpty { "0" }
    if (!mhzText.all { it.isDigit() }) return null
    val mhz = mhzText.toLongOrNull() ?: return null
    val fraction = if (parts.size == 2) parts[1] else ""
    if (!fraction.all { it.isDigit() } || fraction.length > 6) return null
    val hz = fraction.padEnd(6, '0').toLongOrNull() ?: return null
    return mhz * 1_000_000L + hz
}

@Composable
fun SavedBackupsCard(
    backups: List<StoredBackup>,
    busy: Boolean,
    onLoad: (StoredBackup) -> Unit,
    onRefresh: () -> Unit,
    onManageBackups: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                OutlinedButton(onClick = onRefresh, enabled = !busy) {
                    Text(stringResource(R.string.action_refresh))
                }
            }
            Text(
                text = stringResource(R.string.saved_backups_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (backups.isEmpty()) {
                Text(
                    text = stringResource(R.string.backups_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                OutlinedButton(
                    onClick = onManageBackups,
                    enabled = !busy,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.action_remove_backups))
                }
                backups.forEach { backup ->
                    OutlinedButton(
                        onClick = { onLoad(backup) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.saved_backup_title,
                                    backup.identity.model.displayName,
                                    backup.identity.firmwareLabel,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                            )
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
                            Text(
                                text = stringResource(R.string.action_load_backup),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RemoveBackupsDialog(
    backups: List<StoredBackup>,
    onDismiss: () -> Unit,
    onRemoveSelected: (List<StoredBackup>) -> Unit,
) {
    var selectedPaths by remember { mutableStateOf(setOf<String>()) }
    val selectedBackups = backups.filter { it.imageFile.absolutePath in selectedPaths }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_remove_backups_title)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.dialog_remove_backups_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                backups.forEach { backup ->
                    val path = backup.imageFile.absolutePath
                    val checked = path in selectedPaths
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedPaths = if (checked) {
                                    selectedPaths - path
                                } else {
                                    selectedPaths + path
                                }
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedPaths = if (isChecked) {
                                    selectedPaths + path
                                } else {
                                    selectedPaths - path
                                }
                            },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(
                                    R.string.saved_backup_title,
                                    backup.identity.model.displayName,
                                    backup.identity.firmwareLabel,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                            )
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
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onRemoveSelected(selectedBackups) },
                enabled = selectedBackups.isNotEmpty(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text(stringResource(R.string.action_remove_selected, selectedBackups.size))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
