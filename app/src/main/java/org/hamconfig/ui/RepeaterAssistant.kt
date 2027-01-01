package org.hamconfig.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.hamconfig.R
import org.hamconfig.config.ChannelEditorAnalysis
import org.hamconfig.config.ChannelEditorField
import org.hamconfig.config.ChannelEditorRules
import org.hamconfig.config.ChannelListRules
import org.hamconfig.config.Duplex
import org.hamconfig.config.LocalizedDecimal
import org.hamconfig.config.PowerLevel
import org.hamconfig.config.RadioCapabilities
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RepeaterDraft
import org.hamconfig.config.ToneMode
import java.util.Locale

private enum class Step(val title: Int) {
    FREQUENCY(R.string.guide_frequency),
    ACCESS(R.string.guide_access),
    REVIEW(R.string.guide_review),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepeaterAssistant(
    configuration: RadioConfiguration,
    gridLocator: String?,
    locationGranted: Boolean,
    simulated: Boolean,
    busy: Boolean,
    gridLocatorLoading: Boolean,
    onRefreshGridLocator: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (RadioChannel) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val capabilities = configuration.capabilities
    var draft by rememberSaveable(capabilities.model) {
        mutableStateOf(RepeaterDraft.start(configuration, locale))
    }
    val current = draft ?: return
    var step by rememberSaveable(capabilities.model) { mutableStateOf(Step.FREQUENCY) }
    val review = step == Step.REVIEW
    val analysis = current.analyze(configuration, locale)
    val preview = if (analysis.candidate == null && analysis.issuesFor(ChannelEditorField.POSITION).isNotEmpty()) {
        current.copy(position = capabilities.locationRange.first.toString()).analyze(configuration, locale)
    } else analysis
    val frequencyIssues = analysis.fieldIssues.keys.any {
        it == ChannelEditorField.RX_FREQUENCY || it == ChannelEditorField.DUPLEX
    }
    val canAdvance = when (step) {
        Step.FREQUENCY -> !frequencyIssues
        Step.ACCESS -> !frequencyIssues && analysis.issuesFor(ChannelEditorField.TONE).isEmpty()
        Step.REVIEW -> analysis.isValid
    }

    fun back() {
        when (step) {
            Step.FREQUENCY -> onDismiss()
            Step.ACCESS -> step = Step.FREQUENCY
            Step.REVIEW -> step = Step.ACCESS
        }
    }

    Dialog(
        onDismissRequest = ::back,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier.safeDrawingPadding().imePadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                    Text(
                        stringResource(R.string.dialog_repeater_helper),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    if (simulated) {
                        Text(
                            stringResource(R.string.simulation_banner),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Step.entries.forEach { item ->
                            Text(
                                stringResource(item.title),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (item == step) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider()
                    key(step) {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth()
                                .verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (step == Step.FREQUENCY) {
                                FrequencyFields(current, capabilities, analysis, locale) { draft = it }
                            }
                            FrequencyPreview(preview, current, locale)
                            if (step == Step.ACCESS) {
                                AccessFields(current, capabilities, locale) { draft = it }
                                LocatorFields(
                                    current, gridLocator, locationGranted, gridLocatorLoading,
                                    onRefreshGridLocator,
                                ) { draft = it }
                            }
                            if (review) {
                                ReviewFields(current, capabilities, analysis, preview.candidate, locale) { draft = it }
                            }
                            if (!canAdvance) {
                                ValidationMessage(analysis, configuration)
                            }
                        }
                    }
                    HorizontalDivider()
                    key(step) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                            if (step != Step.FREQUENCY) {
                                TextButton(onClick = ::back) { Text(stringResource(R.string.guide_back)) }
                            }
                            Button(
                                enabled = !busy && canAdvance,
                                onClick = {
                                    when (step) {
                                        Step.FREQUENCY -> step = Step.ACCESS
                                        Step.ACCESS -> step = Step.REVIEW
                                        Step.REVIEW -> analysis.candidate?.let(onSave)
                                    }
                                },
                            ) {
                                val label = if (step == Step.REVIEW) R.string.action_save_repeater else R.string.guide_next
                                Text(stringResource(label))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FrequencyFields(
    draft: RepeaterDraft,
    capabilities: RadioCapabilities,
    analysis: ChannelEditorAnalysis,
    locale: Locale,
    onEdit: (RepeaterDraft) -> Unit,
) {
    val bands = capabilities.frequencyBandsHz.joinToString(" · ") {
        "${it.first / 1_000_000}–${it.last / 1_000_000} MHz"
    }
    Text("${capabilities.model.displayName} · $bands", style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(
        value = draft.frequency,
        onValueChange = { onEdit(draft.withFrequency(it, locale)) },
        label = { Text(stringResource(R.string.field_repeater_output_mhz)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = analysis.issuesFor(ChannelEditorField.RX_FREQUENCY).isNotEmpty(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    FilterChip(
        selected = draft.automatic,
        onClick = { onEdit(if (draft.automatic) draft.copy(automatic = false) else draft.withSuggestion(locale)) },
        label = { Text(stringResource(R.string.repeater_auto_shift)) },
    )
    Text(stringResource(R.string.guide_advisory), style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Duplex.SIMPLEX to R.string.duplex_simplex,
            Duplex.MINUS to R.string.duplex_minus,
            Duplex.PLUS to R.string.duplex_plus,
        ).forEach { (direction, label) ->
            FilterChip(
                selected = draft.direction == direction,
                onClick = { onEdit(draft.copy(direction = direction, automatic = false)) },
                label = { Text(stringResource(label)) },
            )
        }
    }
    if (draft.direction != Duplex.SIMPLEX) {
        OutlinedTextField(
            value = draft.offset,
            onValueChange = { onEdit(draft.copy(offset = it, automatic = false)) },
            label = { Text(stringResource(R.string.guide_offset)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = analysis.issuesFor(ChannelEditorField.DUPLEX).isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(600_000L, 5_000_000L).forEach { hz ->
                val value = LocalizedDecimal.formatMhz(hz, locale)
                FilterChip(
                    selected = LocalizedDecimal.parseMhz(draft.offset, locale) == hz,
                    onClick = { onEdit(draft.copy(offset = value, automatic = false)) },
                    label = { Text("$value MHz") },
                )
            }
        }
    }
}

@Composable
private fun FrequencyPreview(analysis: ChannelEditorAnalysis, draft: RepeaterDraft, locale: Locale) {
    val channel = analysis.candidate ?: return
    val shift = if (draft.direction == Duplex.SIMPLEX) stringResource(R.string.duplex_simplex)
        else "${draft.direction.csvValue}${LocalizedDecimal.formatMhz(channel.offsetHz, locale)} MHz"
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("RX  ${analysis.computedRxText} MHz", style = MaterialTheme.typography.titleMedium)
            Text("TX  ${analysis.computedTxText} MHz", style = MaterialTheme.typography.titleMedium)
            Text(shift, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun AccessFields(
    draft: RepeaterDraft,
    capabilities: RadioCapabilities,
    locale: Locale,
    onEdit: (RepeaterDraft) -> Unit,
) {
    val options = listOf(
        ToneMode.NONE to stringResource(R.string.tone_none),
        ToneMode.TONE to stringResource(R.string.repeater_tone_ctcss),
        ToneMode.TSQL to stringResource(R.string.tone_tsql),
        ToneMode.DTCS to stringResource(R.string.tone_dtcs),
    )
    DropdownField(
        label = stringResource(R.string.field_tone_mode),
        selectedLabel = options.first { it.first == draft.toneMode }.second,
        options = options,
        onSelect = { onEdit(draft.copy(toneMode = it)) },
    )
    if (draft.toneMode == ToneMode.TONE || draft.toneMode == ToneMode.TSQL) {
        DropdownField(
            label = stringResource(R.string.field_repeater_tone_hz),
            selectedLabel = ChannelEditorRules.formatToneLabel(draft.tone, locale),
            options = capabilities.tonesHz.map { it to ChannelEditorRules.formatToneLabel(it, locale) },
            onSelect = { onEdit(draft.copy(tone = it)) },
        )
        if (draft.toneMode == ToneMode.TSQL) Text(stringResource(R.string.repeater_tsql_hint))
    }
    if (draft.toneMode == ToneMode.DTCS) {
        DropdownField(
            label = stringResource(R.string.field_dtcs_code),
            selectedLabel = draft.code.toString().padStart(3, '0'),
            options = capabilities.dtcsCodes.map { it to it.toString().padStart(3, '0') },
            onSelect = { onEdit(draft.copy(code = it)) },
        )
        DropdownField(
            label = stringResource(R.string.field_dtcs_polarity),
            selectedLabel = draft.polarity,
            options = listOf("NN", "NR", "RN", "RR").map { it to it },
            onSelect = { onEdit(draft.copy(polarity = it)) },
        )
    }
    var advanced by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { advanced = !advanced }) {
        Text(stringResource(if (advanced) R.string.guide_hide_advanced else R.string.guide_advanced))
    }
    if (advanced) {
        DropdownField(
            label = stringResource(R.string.field_mode),
            selectedLabel = draft.mode.csvValue,
            options = capabilities.modes.map { it to it.csvValue },
            onSelect = { onEdit(draft.copy(mode = it)) },
        )
        DropdownField(
            label = stringResource(R.string.field_power),
            selectedLabel = powerLabel(draft.power),
            options = capabilities.powerOptions.map { it.level to powerLabel(it.level) },
            onSelect = { onEdit(draft.copy(power = it)) },
        )
        DropdownField(
            label = stringResource(R.string.field_tuning_step_khz),
            selectedLabel = ChannelEditorRules.formatStepLabel(draft.step, locale),
            options = capabilities.tuningStepsKhz.map { it to ChannelEditorRules.formatStepLabel(it, locale) },
            onSelect = { onEdit(draft.copy(step = it)) },
        )
        FilterChip(
            selected = draft.skip,
            onClick = { onEdit(draft.copy(skip = !draft.skip)) },
            label = { Text(stringResource(R.string.field_skip)) },
        )
    }
}

@Composable
private fun powerLabel(level: PowerLevel): String = stringResource(
    when (level) {
        PowerLevel.HIGH -> R.string.guide_high
        PowerLevel.MEDIUM -> R.string.guide_medium
        PowerLevel.LOW -> R.string.guide_low
    },
)

@Composable
private fun LocatorFields(
    draft: RepeaterDraft,
    gridLocator: String?,
    locationGranted: Boolean,
    loading: Boolean,
    onRefresh: () -> Unit,
    onEdit: (RepeaterDraft) -> Unit,
) {
    HorizontalDivider()
    Text(stringResource(R.string.guide_locator), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(R.string.guide_locator_hint), style = MaterialTheme.typography.bodySmall)
    val locator = draft.handsetLocator ?: gridLocator
    if (locator != null) {
        FilterChip(
            selected = draft.handsetLocator != null,
            onClick = { onEdit(draft.copy(handsetLocator = if (draft.handsetLocator == null) locator else null)) },
            label = { Text(stringResource(R.string.guide_include, locator)) },
        )
    } else {
        Text(stringResource(if (locationGranted) R.string.grid_locator_unavailable_short
            else R.string.grid_locator_permission_required))
    }
    OutlinedButton(onClick = onRefresh, enabled = !loading) {
        Text(stringResource(if (loading) R.string.action_get_grid_locator_loading else R.string.action_get_grid_locator))
    }
    OutlinedTextField(
        value = draft.comment,
        onValueChange = { onEdit(draft.copy(comment = it)) },
        label = { Text(stringResource(R.string.field_comment)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ReviewFields(
    draft: RepeaterDraft,
    capabilities: RadioCapabilities,
    analysis: ChannelEditorAnalysis,
    preview: RadioChannel?,
    locale: Locale,
    onEdit: (RepeaterDraft) -> Unit,
) {
    val access = when (draft.toneMode) {
        ToneMode.NONE -> stringResource(R.string.tone_none)
        ToneMode.TONE -> stringResource(R.string.repeater_tone_ctcss) + " " +
            ChannelEditorRules.formatToneLabel(draft.tone, locale)
        ToneMode.TSQL -> "TSQL " + ChannelEditorRules.formatToneLabel(draft.tone, locale)
        ToneMode.DTCS -> "DTCS ${draft.code.toString().padStart(3, '0')} ${draft.polarity}"
        ToneMode.CROSS -> error("Cross mode belongs to the manual editor")
    }
    Text(stringResource(R.string.repeater_tone_label, access))
    val step = ChannelEditorRules.formatStepLabel(draft.step, locale)
    Text("${draft.mode.csvValue} · ${powerLabel(draft.power)} · $step")
    if (draft.skip) Text(stringResource(R.string.field_skip))
    preview?.comment?.takeIf { it.isNotEmpty() }?.let {
        Text("${stringResource(R.string.field_comment)} · $it")
    }
    OutlinedTextField(
        value = draft.position,
        onValueChange = { onEdit(draft.copy(position = it)) },
        label = { Text(stringResource(R.string.field_memory_position)) },
        supportingText = {
            val range = capabilities.locationRange
            Text(stringResource(R.string.field_memory_position_hint, range.first, range.last, analysis.positionDisplay))
        },
        isError = analysis.issuesFor(ChannelEditorField.POSITION).isNotEmpty(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = draft.name,
        onValueChange = { onEdit(draft.copy(name = it)) },
        label = { Text(stringResource(R.string.field_display_name)) },
        supportingText = {
            Text(stringResource(R.string.channel_name_counter, analysis.nameLength, analysis.nameMaxLength))
        },
        isError = analysis.issuesFor(ChannelEditorField.NAME).isNotEmpty(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(stringResource(R.string.guide_confirm), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun ValidationMessage(analysis: ChannelEditorAnalysis, configuration: RadioConfiguration) {
    val candidate = analysis.candidate
    val message = when {
        analysis.issuesFor(ChannelEditorField.RX_FREQUENCY).isNotEmpty() -> stringResource(R.string.guide_rx_error)
        analysis.issuesFor(ChannelEditorField.DUPLEX).isNotEmpty() -> stringResource(R.string.guide_tx_error)
        analysis.issuesFor(ChannelEditorField.POSITION).isNotEmpty() -> {
            if (candidate != null && ChannelListRules.isPositionOccupied(configuration, candidate.location)) {
                stringResource(R.string.guide_occupied)
            } else stringResource(R.string.guide_position_error)
        }
        analysis.issuesFor(ChannelEditorField.NAME).isNotEmpty() -> stringResource(R.string.guide_name_error)
        else -> stringResource(R.string.guide_invalid)
    }
    Text(message, color = MaterialTheme.colorScheme.error)
}
