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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.hamconfig.R
import org.hamconfig.diagnostics.DraftJournalIssue
import org.hamconfig.config.Duplex
import org.hamconfig.config.LocalizedDecimal
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.ToneMode
import org.hamconfig.radio.StoredBackup
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorActionsCard(
    configuration: RadioConfiguration,
    dirty: Boolean,
    busy: Boolean,
    recoveredDraft: Boolean = false,
    draftPersistenceError: String? = null,
    draftJournalIssue: DraftJournalIssue? = null,
    onRetryDraftSave: () -> Unit = {},
    onDiscardUnresolvedJournal: () -> Unit = {},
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
            if (recoveredDraft) {
                Text(
                    text = stringResource(R.string.config_recovered_draft),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium,
                )
            }
            draftJournalIssue?.let { issue ->
                Text(
                    text = stringResource(R.string.draft_journal_issue_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = issue.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium,
                )
            }
            draftPersistenceError?.let { message ->
                Text(
                    text = stringResource(R.string.draft_safety_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium,
                )
            }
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
            if (draftPersistenceError != null) {
                OutlinedButton(onClick = onRetryDraftSave, enabled = !busy) {
                    Text(stringResource(R.string.action_retry_draft_save))
                }
            }
            if (draftJournalIssue != null) {
                OutlinedButton(onClick = onDiscardUnresolvedJournal, enabled = !busy) {
                    Text(stringResource(R.string.action_discard_unresolved_journal))
                }
            }
        }
    }
}

@Composable
fun EditorChannelsHeader(
    channelCount: Int,
    capacity: Int,
    canAddChannel: Boolean,
    busy: Boolean,
    onAddChannel: () -> Unit,
    onAddRepeater: () -> Unit,
    onOpenSimplexAssistant: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.section_channels_capacity, channelCount, capacity),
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
        if (!canAddChannel) {
            Text(
                text = stringResource(R.string.channel_memory_full, capacity),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        OutlinedButton(
            onClick = onAddRepeater,
            enabled = !busy && canAddChannel,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.action_add_repeater))
        }
        if (onOpenSimplexAssistant != null) {
            OutlinedButton(
                onClick = onOpenSimplexAssistant,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_simplex_assistant))
            }
        }
    }
}

@Composable
fun EditorChannelRow(
    channel: RadioChannel,
    positionLabel: String,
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
                    positionLabel,
                    channel.name.ifBlank {
                        stringResource(R.string.channel_unnamed)
                    },
                ),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = channelSummary(channel, LocalConfiguration.current.locales[0]),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun channelSummary(channel: RadioChannel, locale: Locale = Locale.getDefault()): String {
    val frequency = "${LocalizedDecimal.formatMhz(channel.rxFrequencyHz, locale)} MHz"
    val tone = when (channel.toneMode) {
        ToneMode.NONE -> ""
        ToneMode.TONE -> "Tone ${LocalizedDecimal.formatFixed(channel.txToneHz, 1, locale)}"
        ToneMode.TSQL -> "TSQL ${LocalizedDecimal.formatFixed(channel.txToneHz, 1, locale)}"
        ToneMode.DTCS -> "DTCS ${channel.dtcsCode}"
        ToneMode.CROSS -> channel.crossMode
    }
    val duplex = when (channel.duplex) {
        Duplex.SIMPLEX -> ""
        Duplex.PLUS -> "+${LocalizedDecimal.formatMhz(channel.offsetHz, locale)} MHz"
        Duplex.MINUS -> "-${LocalizedDecimal.formatMhz(channel.offsetHz, locale)} MHz"
        Duplex.SPLIT -> "split ${LocalizedDecimal.formatMhz(channel.offsetHz, locale)} MHz"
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

