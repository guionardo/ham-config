package org.hamconfig.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MenuAnchorType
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import org.hamconfig.R
import org.hamconfig.config.ChannelEditorAnalysis
import org.hamconfig.config.ChannelEditorField
import org.hamconfig.config.ChannelEditorForm
import org.hamconfig.config.ChannelEditorRules
import org.hamconfig.config.ChannelFilter
import org.hamconfig.config.ChannelListRules
import org.hamconfig.config.ChannelMode
import org.hamconfig.config.ChannelSort
import org.hamconfig.config.Duplex
import org.hamconfig.config.PowerLevel
import org.hamconfig.config.RadioCapabilities
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.ToneMode
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChannelListControlsCard(
    query: String,
    onQueryChange: (String) -> Unit,
    filter: ChannelFilter,
    onFilterChange: (ChannelFilter) -> Unit,
    sort: ChannelSort,
    onSortChange: (ChannelSort) -> Unit,
    ascending: Boolean,
    onToggleDirection: () -> Unit,
    totalCount: Int,
    shownCount: Int,
    busy: Boolean,
) {
    val filterOptions = listOf(
        ChannelFilter.ALL to stringResource(R.string.channel_filter_all),
        ChannelFilter.VHF to stringResource(R.string.channel_filter_vhf),
        ChannelFilter.UHF to stringResource(R.string.channel_filter_uhf),
        ChannelFilter.REPEATER to stringResource(R.string.channel_filter_repeater),
    )
    val sortOptions = listOf(
        ChannelSort.POSITION to stringResource(R.string.channel_sort_position),
        ChannelSort.NAME to stringResource(R.string.channel_sort_name),
        ChannelSort.FREQUENCY to stringResource(R.string.channel_sort_frequency),
    )
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                label = { Text(stringResource(R.string.channel_search_label)) },
                placeholder = { Text(stringResource(R.string.channel_search_hint)) },
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(R.string.channel_filter_label),
                style = MaterialTheme.typography.labelMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                filterOptions.forEach { (value, label) ->
                    FilterChip(
                        selected = filter == value,
                        onClick = { onFilterChange(value) },
                        enabled = !busy,
                        label = { Text(label) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.channel_sort_label),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = onToggleDirection, enabled = !busy) {
                    Text(
                        stringResource(
                            if (ascending) {
                                R.string.channel_sort_ascending
                            } else {
                                R.string.channel_sort_descending
                            },
                        ),
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sortOptions.forEach { (value, label) ->
                    FilterChip(
                        selected = sort == value,
                        onClick = { onSortChange(value) },
                        enabled = !busy,
                        label = { Text(label) },
                    )
                }
            }
            if (shownCount != totalCount) {
                Text(
                    text = stringResource(R.string.channel_showing_count, shownCount, totalCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> DropdownField(
    label: String,
    selectedLabel: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            isError = isError,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { (value, optionLabel) ->
                DropdownMenuItem(
                    text = { Text(optionLabel) },
                    onClick = {
                        onSelect(value)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun FieldIssues(
    messages: List<String>,
    modifier: Modifier = Modifier,
) {
    if (messages.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        messages.forEach { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChannelEditorScreen(
    configuration: RadioConfiguration,
    form: ChannelEditorForm,
    originalLocation: Int?,
    busy: Boolean,
    onFormChange: (ChannelEditorForm) -> Unit,
    onBack: () -> Unit,
    onSave: (RadioChannel) -> Unit,
    onDuplicate: (RadioChannel) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSimplexAssistant: (() -> Unit)? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val capabilities = configuration.capabilities
    val analysis = ChannelEditorRules.analyze(form, configuration, originalLocation, locale)
    val isNew = originalLocation == null
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var showCsvAdvanced by rememberSaveable { mutableStateOf(form.comment.isNotEmpty()) }

    val duplexOptions = Duplex.entries.map { duplex ->
        duplex to when (duplex) {
            Duplex.SIMPLEX -> stringResource(R.string.duplex_simplex)
            Duplex.PLUS -> stringResource(R.string.duplex_plus)
            Duplex.MINUS -> stringResource(R.string.duplex_minus)
            Duplex.SPLIT -> stringResource(R.string.duplex_split)
            Duplex.OFF -> stringResource(R.string.duplex_off)
        }
    }
    val toneModeOptions = ToneMode.entries.map { toneMode ->
        toneMode to when (toneMode) {
            ToneMode.NONE -> stringResource(R.string.tone_none)
            ToneMode.TONE -> stringResource(R.string.tone_tone)
            ToneMode.TSQL -> stringResource(R.string.tone_tsql)
            ToneMode.DTCS -> stringResource(R.string.tone_dtcs)
            ToneMode.CROSS -> stringResource(R.string.tone_cross)
        }
    }
    val toneOptions = capabilities.tonesHz.map { hz ->
        hz to ChannelEditorRules.formatToneLabel(hz, locale)
    }
    val dtcsOptions = capabilities.dtcsCodes.map { code ->
        code to String.format(Locale.ROOT, "%03d", code)
    }
    val polarityOptions = listOf("NN", "NR", "RN", "RR").map { it to it }
    val modeOptions = capabilities.modes.map { it to it.csvValue }
    val powerOptions = capabilities.powerOptions.map { option ->
        option.level to "${option.level.csvLabel} " +
            "${org.hamconfig.config.LocalizedDecimal.formatFixed(option.watts, 1, locale)} W"
    }
    val stepOptions = capabilities.tuningStepsKhz.map { step ->
        step to ChannelEditorRules.formatStepLabel(step, locale)
    }
    val crossModeOptions = capabilities.crossModes.map { it to it }
    val toneVisibility = ChannelEditorRules.toneFields(form.toneMode, form.crossMode)
    val positionLabel = analysis.positionDisplay
    val selectedDuplexLabel = duplexOptions.first { it.first == form.duplex }.second
    val selectedToneLabel = toneModeOptions.first { it.first == form.toneMode }.second
    val selectedModeLabel = modeOptions.firstOrNull { it.first == form.mode }?.second
        ?: form.mode.csvValue
    val selectedPowerLabel = powerOptions.firstOrNull { it.first == form.power }?.second
        ?: form.power.csvLabel
    val selectedStepLabel = stepOptions.firstOrNull {
        kotlin.math.abs(it.first - form.tuningStepKhz) < 0.001
    }?.second ?: ChannelEditorRules.formatStepLabel(form.tuningStepKhz, locale)
    val selectedCrossLabel = form.crossMode
    val selectedTxToneLabel = ChannelEditorRules.formatToneLabel(form.txToneHz, locale)
    val selectedRxToneLabel = ChannelEditorRules.formatToneLabel(form.rxToneHz, locale)
    val selectedTxDtcsLabel = String.format(Locale.ROOT, "%03d", form.dtcsCode)
    val selectedRxDtcsLabel = String.format(Locale.ROOT, "%03d", form.rxDtcsCode)
    val displayName = form.name.ifBlank { stringResource(R.string.channel_unnamed) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = onBack, enabled = true) {
                    Text(stringResource(R.string.action_back_to_channels))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(
                        if (isNew) R.string.dialog_add_channel else R.string.dialog_edit_channel,
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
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

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.channel_editor_identity_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    OutlinedTextField(
                        value = form.locationText,
                        onValueChange = { value ->
                            onFormChange(form.copy(locationText = value))
                        },
                        label = { Text(stringResource(R.string.field_memory_position)) },
                        singleLine = true,
                        enabled = !busy,
                        isError = analysis.issuesFor(ChannelEditorField.POSITION).isNotEmpty(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = {
                            Text(
                                stringResource(
                                    R.string.field_memory_position_hint,
                                    capabilities.locationRange.first,
                                    capabilities.locationRange.last,
                                    positionLabel,
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FieldIssues(analysis.issuesFor(ChannelEditorField.POSITION))
                    OutlinedTextField(
                        value = form.name,
                        onValueChange = { onFormChange(form.copy(name = it)) },
                        label = { Text(stringResource(R.string.field_display_name)) },
                        singleLine = true,
                        enabled = !busy,
                        isError = analysis.issuesFor(ChannelEditorField.NAME).isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.field_display_name_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(
                                R.string.channel_name_counter,
                                analysis.nameLength,
                                analysis.nameMaxLength,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (analysis.nameLength > analysis.nameMaxLength) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontWeight = if (analysis.nameLength > analysis.nameMaxLength) {
                                FontWeight.Medium
                            } else {
                                null
                            },
                        )
                    }
                    FieldIssues(analysis.issuesFor(ChannelEditorField.NAME))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.field_display_preview),
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Text(
                                text = "$positionLabel  $displayName",
                                style = MaterialTheme.typography.headlineSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(R.string.field_display_preview_hint),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.field_frequency_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    OutlinedTextField(
                        value = form.rxFrequencyText,
                        onValueChange = { onFormChange(form.copy(rxFrequencyText = it)) },
                        label = { Text(stringResource(R.string.field_rx_frequency_mhz)) },
                        singleLine = true,
                        enabled = !busy,
                        isError = analysis.issuesFor(ChannelEditorField.RX_FREQUENCY).isNotEmpty() ||
                            analysis.issuesFor(ChannelEditorField.DUPLEX).isNotEmpty(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FieldIssues(
                        analysis.issuesFor(ChannelEditorField.RX_FREQUENCY) +
                            analysis.issuesFor(ChannelEditorField.DUPLEX),
                    )
                    DropdownField(
                        label = stringResource(R.string.field_duplex),
                        selectedLabel = selectedDuplexLabel,
                        options = duplexOptions,
                        onSelect = { duplex ->
                            val offsetText = if (duplex == Duplex.OFF) {
                                org.hamconfig.config.LocalizedDecimal.formatMhz(0L, locale)
                            } else {
                                form.offsetFrequencyText
                            }
                            onFormChange(
                                form.copy(
                                    duplex = duplex,
                                    offsetFrequencyText = offsetText,
                                ),
                            )
                        },
                        enabled = !busy,
                    )
                    if (ChannelEditorRules.showsOffsetField(form.duplex)) {
                        OutlinedTextField(
                            value = form.offsetFrequencyText,
                            onValueChange = { onFormChange(form.copy(offsetFrequencyText = it)) },
                            label = { Text(stringResource(R.string.field_offset_mhz)) },
                            singleLine = true,
                            enabled = !busy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (ChannelEditorRules.showsSplitField(form.duplex)) {
                        OutlinedTextField(
                            value = form.offsetFrequencyText,
                            onValueChange = { onFormChange(form.copy(offsetFrequencyText = it)) },
                            label = { Text(stringResource(R.string.field_split_tx_mhz)) },
                            singleLine = true,
                            enabled = !busy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.channel_computed_rx,
                                analysis.computedRxText ?: "—",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = if (analysis.txDisabled) {
                                stringResource(R.string.channel_computed_tx_disabled)
                            } else {
                                stringResource(
                                    R.string.channel_computed_tx,
                                    analysis.computedTxText ?: "—",
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.channel_editor_tone_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    DropdownField(
                        label = stringResource(R.string.field_tone_mode),
                        selectedLabel = selectedToneLabel,
                        options = toneModeOptions,
                        onSelect = { toneMode ->
                            onFormChange(form.copy(toneMode = toneMode))
                        },
                        enabled = !busy,
                        isError = analysis.issuesFor(ChannelEditorField.TONE).isNotEmpty(),
                    )
                    if (form.toneMode == ToneMode.CROSS) {
                        DropdownField(
                            label = stringResource(R.string.field_cross_mode),
                            selectedLabel = selectedCrossLabel,
                            options = crossModeOptions,
                            onSelect = { crossMode ->
                                onFormChange(form.copy(crossMode = crossMode))
                            },
                            enabled = !busy,
                            isError = analysis.issuesFor(ChannelEditorField.TONE).isNotEmpty(),
                        )
                    }
                    if (toneVisibility.showTxTone) {
                        DropdownField(
                            label = stringResource(R.string.field_tx_tone_hz),
                            selectedLabel = selectedTxToneLabel,
                            options = toneOptions,
                            onSelect = { hz -> onFormChange(form.copy(txToneHz = hz)) },
                            enabled = !busy,
                            isError = analysis.issuesFor(ChannelEditorField.TONE).isNotEmpty(),
                        )
                    }
                    if (toneVisibility.showRxTone) {
                        DropdownField(
                            label = stringResource(R.string.field_rx_tone_hz),
                            selectedLabel = selectedRxToneLabel,
                            options = toneOptions,
                            onSelect = { hz -> onFormChange(form.copy(rxToneHz = hz)) },
                            enabled = !busy,
                            isError = analysis.issuesFor(ChannelEditorField.TONE).isNotEmpty(),
                        )
                    }
                    if (toneVisibility.showTxDtcs) {
                        DropdownField(
                            label = stringResource(R.string.field_tx_dtcs_code),
                            selectedLabel = selectedTxDtcsLabel,
                            options = dtcsOptions,
                            onSelect = { code -> onFormChange(form.copy(dtcsCode = code)) },
                            enabled = !busy,
                            isError = analysis.issuesFor(ChannelEditorField.TONE).isNotEmpty(),
                        )
                    }
                    if (toneVisibility.showRxDtcs) {
                        DropdownField(
                            label = stringResource(R.string.field_rx_dtcs_code),
                            selectedLabel = selectedRxDtcsLabel,
                            options = dtcsOptions,
                            onSelect = { code -> onFormChange(form.copy(rxDtcsCode = code)) },
                            enabled = !busy,
                            isError = analysis.issuesFor(ChannelEditorField.TONE).isNotEmpty(),
                        )
                    }
                    if (toneVisibility.showPolarity) {
                        DropdownField(
                            label = stringResource(R.string.field_dtcs_polarity),
                            selectedLabel = form.dtcsPolarity,
                            options = polarityOptions,
                            onSelect = { polarity ->
                                onFormChange(form.copy(dtcsPolarity = polarity))
                            },
                            enabled = !busy,
                            isError = analysis.issuesFor(ChannelEditorField.TONE).isNotEmpty(),
                        )
                    }
                    FieldIssues(analysis.issuesFor(ChannelEditorField.TONE))
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.channel_editor_behavior_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    DropdownField(
                        label = stringResource(R.string.field_mode),
                        selectedLabel = selectedModeLabel,
                        options = modeOptions,
                        onSelect = { mode -> onFormChange(form.copy(mode = mode)) },
                        enabled = !busy,
                        isError = analysis.issuesFor(ChannelEditorField.MODE).isNotEmpty(),
                    )
                    FieldIssues(analysis.issuesFor(ChannelEditorField.MODE))
                    DropdownField(
                        label = stringResource(R.string.field_power),
                        selectedLabel = selectedPowerLabel,
                        options = powerOptions,
                        onSelect = { power -> onFormChange(form.copy(power = power)) },
                        enabled = !busy,
                        isError = analysis.issuesFor(ChannelEditorField.POWER).isNotEmpty(),
                    )
                    FieldIssues(analysis.issuesFor(ChannelEditorField.POWER))
                    DropdownField(
                        label = stringResource(R.string.field_tuning_step_khz),
                        selectedLabel = selectedStepLabel,
                        options = stepOptions,
                        onSelect = { step -> onFormChange(form.copy(tuningStepKhz = step)) },
                        enabled = !busy,
                        isError = analysis.issuesFor(ChannelEditorField.STEP).isNotEmpty(),
                    )
                    FieldIssues(analysis.issuesFor(ChannelEditorField.STEP))
                    Text(
                        text = stringResource(R.string.field_skip),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !form.skip,
                            onClick = { onFormChange(form.copy(skip = false)) },
                            enabled = !busy,
                            label = { Text(stringResource(R.string.skip_scan)) },
                        )
                        FilterChip(
                            selected = form.skip,
                            onClick = { onFormChange(form.copy(skip = true)) },
                            enabled = !busy,
                            label = { Text(stringResource(R.string.skip_skip)) },
                        )
                    }
                    TextButton(onClick = { showCsvAdvanced = !showCsvAdvanced }) {
                        Text(
                            stringResource(
                                if (showCsvAdvanced) {
                                    R.string.action_hide_csv_fields
                                } else {
                                    R.string.action_show_csv_fields
                                },
                            ),
                        )
                    }
                    if (showCsvAdvanced) {
                        OutlinedTextField(
                            value = form.comment,
                            onValueChange = { onFormChange(form.copy(comment = it)) },
                            label = { Text(stringResource(R.string.field_comment)) },
                            singleLine = true,
                            enabled = !busy,
                            isError = analysis.issuesFor(ChannelEditorField.COMMENT).isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FieldIssues(analysis.issuesFor(ChannelEditorField.COMMENT))
                    }
                }
            }

            if (analysis.issues.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.channel_validation_failed),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        analysis.issues.forEach { issue ->
                            Text(
                                text = "• ${issue.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { analysis.candidate?.let(onSave) },
                    enabled = !busy && analysis.isValid,
                ) {
                    Text(stringResource(R.string.action_save_channel))
                }
                if (!isNew) {
                    OutlinedButton(
                        onClick = { analysis.candidate?.let(onDuplicate) },
                        enabled = !busy && analysis.isValid,
                    ) {
                        Text(stringResource(R.string.action_duplicate_channel))
                    }
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        enabled = !busy,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Text(stringResource(R.string.action_delete))
                    }
                }
                OutlinedButton(onClick = onBack, enabled = !busy) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.dialog_delete_channel)) },
            text = {
                Text(
                    stringResource(
                        R.string.dialog_delete_channel_message,
                        ChannelListRules.formatPosition(originalLocation ?: 0, capabilities),
                    ),
                )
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
