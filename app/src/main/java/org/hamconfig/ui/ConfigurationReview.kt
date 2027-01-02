package org.hamconfig.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.hamconfig.R
import org.hamconfig.config.ChannelChange
import org.hamconfig.config.ChannelEditorField
import org.hamconfig.config.ChannelEditorRules
import org.hamconfig.config.ChannelListRules
import org.hamconfig.config.ConfigSettingIds
import org.hamconfig.config.ConfigValidationIssue
import org.hamconfig.config.ConfigurationDiff
import org.hamconfig.config.Duplex
import org.hamconfig.config.LocalizedDecimal
import org.hamconfig.config.RadioCapabilities
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioConfigurationValidator
import org.hamconfig.config.RadioSettingField
import org.hamconfig.config.ToneMode
import org.hamconfig.diagnostics.CsvImportMode
import org.hamconfig.diagnostics.CsvImportPreview
import org.hamconfig.diagnostics.WriteConfirmation

@Composable
internal fun CsvPreviewDialog(
    preview: CsvImportPreview,
    simulated: Boolean,
    onFinish: (CsvImportMode?) -> Unit,
) {
    var mode by rememberSaveable(preview) { mutableStateOf<CsvImportMode?>(null) }
    val configuration = preview.current
    val selected = mode
    val candidate = remember(preview, selected) {
        selected?.let { preview.candidate(it, configuration, preview.sourceRevision) }
    }
    val diff = remember(candidate) { candidate?.let { ConfigurationDiff.between(configuration, it) } }
    val title = if (selected == null) R.string.csv_title else R.string.review_title
    val cancel = { onFinish(null) }
    key(selected) {
        ReviewDialog(
            title = title,
            simulated = simulated,
            onDismiss = cancel,
            onBack = if (selected != null) ({ mode = null }) else null,
            confirmLabel = if (candidate != null) R.string.csv_confirm else null,
            onConfirm = { onFinish(selected) },
        ) {
            if (selected != null) {
                item {
                    val modeLabel = if (selected == CsvImportMode.MERGE) R.string.csv_merge else R.string.csv_replace
                    SectionTitle(stringResource(modeLabel))
                    Text(stringResource(R.string.review_draft))
                }
                if (candidate == null) {
                    item { Text(stringResource(R.string.review_invalid), color = MaterialTheme.colorScheme.error) }
                } else {
                    changes(diff, configuration.capabilities)
                }
            } else if (preview.issues.isNotEmpty()) {
                item { Text(stringResource(R.string.csv_invalid), color = MaterialTheme.colorScheme.error) }
                items(preview.issues) { issue -> CsvIssue(issue) }
            } else {
                item {
                    SectionTitle(stringResource(R.string.csv_count, preview.imported.size))
                    Text(stringResource(R.string.csv_conflicts, preview.conflicts.size))
                }
                item {
                    ImportChoice(R.string.csv_merge, R.string.csv_merge_hint) { mode = CsvImportMode.MERGE }
                }
                item {
                    ImportChoice(R.string.csv_replace, R.string.csv_replace_hint) { mode = CsvImportMode.REPLACE }
                }
                val conflicts = preview.conflicts.associateBy { it.location }
                items(preview.imported) { channel ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val previous = conflicts[channel.location]
                            if (previous != null) {
                                Text(stringResource(R.string.csv_occupied), color = MaterialTheme.colorScheme.error)
                                ChannelSummary(previous, configuration.capabilities, R.string.review_before)
                            }
                            ChannelSummary(channel, configuration.capabilities, R.string.review_after)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportChoice(label: Int, hint: Int, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(label))
        }
        Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CsvIssue(issue: ConfigValidationIssue) {
    val scope = when {
        issue.scope.startsWith("CSV line ") -> stringResource(R.string.csv_line, issue.scope.substringAfterLast(' '))
        issue.scope.startsWith("Channel ") -> stringResource(R.string.csv_channel, issue.scope.substringAfterLast(' '))
        else -> issue.scope
    }
    val message = issue.message
    val description = when {
        message.startsWith("header") -> stringResource(R.string.csv_header)
        message.startsWith("duplicate") -> stringResource(R.string.csv_duplicate)
        message.startsWith("location must") -> stringResource(R.string.csv_range)
        message.startsWith("CSV file is empty") || message.startsWith("no channels") -> stringResource(R.string.csv_empty)
        message.startsWith("unterminated") -> stringResource(R.string.csv_quote)
        issue.scope.startsWith("CSV line ") -> stringResource(R.string.csv_field, message.substringBefore(' '))
        else -> when (ChannelEditorRules.fieldForIssue(message)) {
            ChannelEditorField.RX_FREQUENCY -> stringResource(R.string.guide_rx_error)
            ChannelEditorField.DUPLEX -> stringResource(R.string.guide_tx_error)
            ChannelEditorField.NAME -> stringResource(R.string.guide_name_error)
            ChannelEditorField.COMMENT -> stringResource(R.string.csv_comment_error)
            ChannelEditorField.MODE -> stringResource(R.string.csv_field, stringResource(R.string.field_mode))
            ChannelEditorField.POWER -> stringResource(R.string.csv_field, stringResource(R.string.field_power))
            ChannelEditorField.STEP -> stringResource(R.string.csv_field, stringResource(R.string.field_tuning_step_khz))
            ChannelEditorField.TONE -> stringResource(R.string.csv_field, stringResource(R.string.field_tone_mode))
            else -> stringResource(R.string.csv_unsupported)
        }
    }
    Text("$scope · $description")
}

@Composable
internal fun DraftReviewDialog(
    source: RadioConfiguration?,
    candidate: RadioConfiguration,
    simulated: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    val diff = remember(source, candidate) { ConfigurationDiff.between(source, candidate) }
    val valid = remember(candidate) { RadioConfigurationValidator.validate(candidate).isEmpty() }
    ReviewDialog(
        title = R.string.review_title,
        simulated = simulated,
        onDismiss = onDismiss,
        confirmLabel = R.string.action_apply_config,
        enabled = valid,
        onConfirm = onSave,
    ) {
        item {
            SectionTitle(stringResource(R.string.review_model, candidate.model.displayName, candidate.channels.size))
            if (!valid) Text(stringResource(R.string.review_invalid), color = MaterialTheme.colorScheme.error)
            if (diff != null) Text(stringResource(R.string.review_source))
        }
        changes(diff, candidate.capabilities)
    }
}

@Composable
internal fun WriteReviewDialog(
    confirmation: WriteConfirmation,
    simulated: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val source = confirmation.source
    ReviewDialog(
        title = R.string.write_confirm_title,
        simulated = simulated,
        onDismiss = onDismiss,
        confirmLabel = R.string.action_confirm_write,
        enabled = !busy,
        onConfirm = onConfirm,
    ) {
        item {
            SectionTitle(
                stringResource(
                    R.string.review_write_source,
                    source.model.displayName,
                    source.firmwareLabel,
                    confirmation.deviceId,
                ),
            )
            Text(source.imageFileName)
            Text("SHA-256  ${source.sha256}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
        item {
            Text(stringResource(R.string.review_write_warning), color = MaterialTheme.colorScheme.error)
            Text(stringResource(R.string.review_write_scope), style = MaterialTheme.typography.bodyMedium)
            if (confirmation.review != null) Text(stringResource(R.string.review_source))
        }
        changes(confirmation.review, RadioCapabilitiesCatalog.forModel(source.model))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewDialog(
    title: Int,
    simulated: Boolean,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    confirmLabel: Int? = null,
    enabled: Boolean = true,
    onConfirm: () -> Unit,
    content: LazyListScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onBack ?: onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                    Text(
                        stringResource(title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                    if (simulated) Text(
                        stringResource(R.string.simulation_banner),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    HorizontalDivider()
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = content,
                    )
                    HorizontalDivider()
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                        if (onBack != null) TextButton(onClick = onBack) { Text(stringResource(R.string.guide_back)) }
                        if (confirmLabel != null) {
                            Button(onClick = onConfirm, enabled = enabled) { Text(stringResource(confirmLabel)) }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.changes(diff: ConfigurationDiff?, capabilities: RadioCapabilities) {
    if (diff == null) {
        item { Text(stringResource(R.string.review_unknown)) }
        return
    }
    if (diff.channels.isEmpty() && diff.settings.isEmpty()) {
        item { Text(stringResource(R.string.review_empty)) }
        return
    }
    val groups = diff.channels.groupBy { it.kind }
    if (diff.settings.isNotEmpty()) {
        item { SectionTitle(stringResource(R.string.review_settings)) }
        items(diff.settings) { change ->
            val name = when (change.before.id) {
                ConfigSettingIds.SQUELCH -> stringResource(R.string.setting_squelch)
                ConfigSettingIds.BACKLIGHT_TIMEOUT -> stringResource(R.string.setting_backlight)
                ConfigSettingIds.BEEP -> stringResource(R.string.setting_beep)
                else -> change.before.label
            }
            Text(stringResource(R.string.review_setting, name, settingValue(change.before), settingValue(change.after)))
        }
    }
    for (kind in ChannelChange.Kind.entries) {
        val channels = groups[kind].orEmpty()
        if (channels.isEmpty()) continue
        val label = when (kind) {
            ChannelChange.Kind.ADDED -> R.string.review_added
            ChannelChange.Kind.MODIFIED -> R.string.review_modified
            ChannelChange.Kind.MOVED -> R.string.review_moved
            ChannelChange.Kind.DELETED -> R.string.review_deleted
        }
        item { SectionTitle(stringResource(R.string.review_count, stringResource(label), channels.size)) }
        items(channels) { change ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    change.before?.let { ChannelSummary(it, capabilities, R.string.review_before) }
                    change.after?.let { ChannelSummary(it, capabilities, R.string.review_after) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun settingValue(field: RadioSettingField): String = when {
    field.value == 0 -> stringResource(R.string.setting_off)
    field.isBoolean -> stringResource(R.string.review_enabled)
    field.unit == "s" -> stringResource(R.string.setting_seconds, field.value)
    else -> field.value.toString()
}

@Composable
private fun ChannelSummary(channel: RadioChannel, capabilities: RadioCapabilities, label: Int) {
    val locale = LocalConfiguration.current.locales[0]
    val position = ChannelListRules.formatPosition(channel.location, capabilities)
    val name = channel.name.ifBlank { stringResource(R.string.channel_unnamed) }
    val rx = LocalizedDecimal.formatMhz(channel.rxFrequencyHz, locale)
    val tx = if (channel.duplex == Duplex.OFF) stringResource(R.string.review_tx_off)
        else "TX ${LocalizedDecimal.formatMhz(channel.txFrequencyHz, locale)} MHz"
    Text(stringResource(R.string.review_channel, stringResource(label), position, name), style = MaterialTheme.typography.titleSmall)
    Text("RX $rx MHz · $tx · ${channel.mode.csvValue}", style = MaterialTheme.typography.bodyMedium)
    var expanded by rememberSaveable(channel.location, label) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(stringResource(if (expanded) R.string.review_hide else R.string.review_details))
    }
    if (expanded) {
        val duplex = if (channel.duplex == Duplex.SIMPLEX) stringResource(R.string.duplex_simplex)
            else channel.duplex.csvValue
        val offset = LocalizedDecimal.formatMhz(channel.offsetHz, locale)
        val power = capabilities.powerOption(channel.power)?.watts?.let {
            "${LocalizedDecimal.formatFixed(it, 1, locale)} W"
        } ?: channel.power.csvLabel
        val step = ChannelEditorRules.formatStepLabel(channel.tuningStepKhz, locale)
        val scan = stringResource(if (channel.skip) R.string.review_skip else R.string.review_scan)
        Text("$duplex · $offset MHz · $power · $step · $scan")
        val tone = when (channel.toneMode) {
            ToneMode.NONE -> stringResource(R.string.tone_none)
            ToneMode.TONE, ToneMode.TSQL -> "${channel.toneMode.csvValue} · " +
                ChannelEditorRules.formatToneLabel(channel.txToneHz, locale)
            ToneMode.DTCS -> "DTCS · ${channel.dtcsCode.toString().padStart(3, '0')} · ${channel.dtcsPolarity}"
            ToneMode.CROSS -> {
                val txTone = LocalizedDecimal.formatFixed(channel.txToneHz, 1, locale)
                val rxTone = LocalizedDecimal.formatFixed(channel.rxToneHz, 1, locale)
                "${channel.crossMode} · $txTone/$rxTone Hz · " +
                    "${channel.dtcsCode}/${channel.rxDtcsCode} · ${channel.dtcsPolarity}"
            }
        }
        Text(tone)
        if (channel.comment.isNotEmpty()) Text("${stringResource(R.string.review_csv_only)} · ${channel.comment}")
    }
}
