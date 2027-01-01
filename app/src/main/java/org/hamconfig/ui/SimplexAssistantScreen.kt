package org.hamconfig.ui

import android.view.WindowManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import java.util.Locale
import org.hamconfig.R
import org.hamconfig.config.ChannelEditorForm
import org.hamconfig.config.ChannelEditorRules
import org.hamconfig.config.ChannelListRules
import org.hamconfig.config.ChannelMode
import org.hamconfig.config.Duplex
import org.hamconfig.config.LocalizedDecimal
import org.hamconfig.config.RadioCapabilities
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.simplex.AdviceKind
import org.hamconfig.simplex.ApplicationPurpose
import org.hamconfig.simplex.CandidatePage
import org.hamconfig.simplex.ConfigurationStatus
import org.hamconfig.simplex.CoverageStatus
import org.hamconfig.simplex.CredentialConfidence
import org.hamconfig.simplex.EvaluationResult
import org.hamconfig.simplex.FindingStatus
import org.hamconfig.simplex.NormativeSummary
import org.hamconfig.simplex.PolicySnapshot
import org.hamconfig.simplex.ReasonCode
import org.hamconfig.simplex.RuleDimension
import org.hamconfig.simplex.SearchPageEmptyKind
import org.hamconfig.simplex.SearchStatus
import org.hamconfig.simplex.SimplexApplyBlock
import org.hamconfig.simplex.SimplexApplicationPreview
import org.hamconfig.simplex.SimplexAssistantConfig
import org.hamconfig.simplex.SimplexAssistantEnvironment
import org.hamconfig.simplex.SimplexAssistantLogic
import org.hamconfig.simplex.SimplexAssistantQuery
import org.hamconfig.simplex.SimplexAssistantSessionController
import org.hamconfig.simplex.SimplexAssistantSessionState
import org.hamconfig.simplex.SimplexAssistantTarget
import org.hamconfig.simplex.SimplexManualResult
import org.hamconfig.simplex.SimplexPolicySupply
import org.hamconfig.simplex.SimplexQueryMode
import org.hamconfig.simplex.SimplexSearchResult
import org.hamconfig.simplex.SimplexSelectionResult
import org.hamconfig.simplex.SuggestionEligibility

private val SimplexQuerySaver = listSaver<SimplexAssistantQuery, String>(
    save = { query ->
        listOf(
            query.mode.name,
            query.manualFrequencyText,
            query.rangeStartText,
            query.rangeEndText,
            query.radioMode?.name.orEmpty(),
            query.application.name,
            query.tuningStepKhz?.toString().orEmpty(),
            query.allowSimplexConversion.toString(),
        )
    },
    restore = { values ->
        SimplexAssistantQuery(
            mode = SimplexQueryMode.valueOf(values[0]),
            manualFrequencyText = values[1],
            rangeStartText = values[2],
            rangeEndText = values[3],
            radioMode = values[4].takeIf { it.isNotEmpty() }?.let(ChannelMode::valueOf),
            application = ApplicationPurpose.valueOf(values[5]),
            tuningStepKhz = values[6].toDoubleOrNull(),
            allowSimplexConversion = values[7].toBoolean(),
        )
    },
)

@Suppress("DEPRECATION")
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun SimplexAssistantHost(
    target: SimplexAssistantTarget,
    environment: SimplexAssistantEnvironment,
    operatorAccess: SimplexOperatorAccess,
    locale: Locale,
    busy: Boolean,
    onDismiss: () -> Unit,
    onApplyPreview: (SimplexApplicationPreview) -> Boolean,
) {
    val config = environment.config(operatorAccess.context)
    var query by rememberSaveable(stateSaver = SimplexQuerySaver) {
        mutableStateOf(SimplexAssistantQuery())
    }
    var session by remember {
        mutableStateOf(
            SimplexAssistantSessionController.start(config, target, query),
        )
    }
    var applyFailed by rememberSaveable { mutableStateOf(false) }
    val display = SimplexAssistantSessionController.sync(session, config, target, query)
    LaunchedEffect(display) {
        if (display != session) session = display
    }
    val resultsBringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(
        display.selection,
        display.manualResult,
        display.searchResult,
        display.candidates.size,
    ) {
        if (display.hasResult) resultsBringIntoView.bringIntoView()
    }
    if (operatorAccess.setupOpen) return

    fun current(): SimplexAssistantSessionState =
        SimplexAssistantSessionController.sync(session, config, target, query)

    fun updateQuery(next: SimplexAssistantQuery) {
        val base = current()
        query = next
        session = SimplexAssistantSessionController.updateQuery(base, next)
        applyFailed = false
    }

    fun evaluateManual() {
        session = SimplexAssistantSessionController.evaluateManual(
            current(),
            config,
            target,
            locale,
        )
        applyFailed = false
    }

    fun search(loadMore: Boolean = false) {
        session = SimplexAssistantSessionController.search(
            current(),
            config,
            target,
            locale,
            loadMore = loadMore,
        )
        applyFailed = false
    }

    fun select(frequencyHz: Long) {
        session = SimplexAssistantSessionController.selectCandidate(
            current(),
            config,
            target,
            locale,
            frequencyHz,
        )
        applyFailed = false
    }

    fun clearSelection() {
        session = SimplexAssistantSessionController.clearSelection(current())
        applyFailed = false
    }

    fun applySelection() {
        val base = current()
        val (next, result) = SimplexAssistantSessionController.revalidateSelection(
            base,
            config,
            target,
            locale,
        )
        session = next
        if (result is SimplexSelectionResult.Ready) {
            if (onApplyPreview(result.preview)) {
                onDismiss()
            } else {
                applyFailed = true
            }
        }
    }

    val policyAvailable = config.policy as? SimplexPolicySupply.Available
    val snapshot = policyAvailable?.snapshot
    val testFixture = config.testFixture || policyAvailable?.testOnly == true
    val testBadge = testFixture || operatorAccess.fixedTestContext
    val analysis = ChannelEditorRules.analyze(
        form = target.baseForm,
        configuration = target.configuration,
        originalLocation = target.originalLocation,
        locale = locale,
    )

    fun reevaluateCurrentMode() {
        if (display.query.mode == SimplexQueryMode.MANUAL) evaluateManual() else search()
    }

    val titleFocus = remember { FocusRequester() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
        ),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            // Resize instead of platform pan so the fixed header stays below
            // the status bar while the IME is visible; content scrolls inside.
            dialogWindow?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        LaunchedEffect(Unit) {
            runCatching { titleFocus.requestFocus() }
        }
        Surface(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= 840.dp
                Box(
                    modifier = Modifier.safeDrawingPadding().imePadding(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 1180.dp)
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.simplex_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier
                                        .semantics { heading() }
                                        .focusRequester(titleFocus)
                                        .focusable(),
                                )
                                if (testBadge) {
                                    Text(
                                        text = stringResource(R.string.simplex_test_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                            if (operatorAccess.setupEnabled) {
                                TextButton(
                                    onClick = operatorAccess.openSetup,
                                    enabled = operatorAccess.setupEnabled && !operatorAccess.setupOpen,
                                ) {
                                    Text(stringResource(R.string.action_complete_profile))
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = onDismiss) {
                                Text(stringResource(R.string.action_close_assistant))
                            }
                        }
                        if (config.testFixture) {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Text(
                                    text = stringResource(R.string.simplex_test_banner),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                        SimplexPersistentDisclosure()
                        HorizontalDivider()

                        val queryContent: @Composable () -> Unit = {
                            SimplexQueryPanel(
                                configuration = target.configuration,
                                target = target,
                                analysis = analysis,
                                query = query,
                                state = display,
                                locale = locale,
                                onQueryChange = ::updateQuery,
                                onEvaluateManual = ::evaluateManual,
                                onSearch = { search() },
                                onRetry = ::reevaluateCurrentMode,
                            )
                        }
                        val infoContent: @Composable () -> Unit = {
                            SimplexContextCard(
                                configuration = target.configuration,
                                target = target,
                                snapshot = snapshot,
                                config = config,
                                testFixture = testFixture,
                                operatorAccess = operatorAccess,
                                locale = locale,
                            )
                            SimplexLimitationsCard()
                        }
                        val rightContent: @Composable () -> Unit = {
                            SimplexResultsPanel(
                                state = display,
                                config = config,
                                snapshot = snapshot,
                                target = target,
                                locale = locale,
                                busy = busy,
                                applyFailed = applyFailed,
                                onSelect = ::select,
                                onLoadMore = { search(loadMore = true) },
                                onClearSelection = ::clearSelection,
                                onApply = ::applySelection,
                                onRetry = ::reevaluateCurrentMode,
                            )
                        }

                        if (wide) {
                            Row(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(0.46f)
                                        .verticalScroll(rememberScrollState())
                                        .padding(vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    queryContent()
                                    infoContent()
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(0.54f)
                                        .verticalScroll(rememberScrollState())
                                        .bringIntoViewRequester(resultsBringIntoView)
                                        .padding(vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rightContent()
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                queryContent()
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .bringIntoViewRequester(resultsBringIntoView),
                                ) {
                                    rightContent()
                                }
                                HorizontalDivider()
                                infoContent()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimplexPersistentDisclosure() {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = stringResource(R.string.simplex_persistent_disclosure),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimplexQueryPanel(
    configuration: RadioConfiguration,
    target: SimplexAssistantTarget,
    analysis: org.hamconfig.config.ChannelEditorAnalysis,
    query: SimplexAssistantQuery,
    state: SimplexAssistantSessionState,
    locale: Locale,
    onQueryChange: (SimplexAssistantQuery) -> Unit,
    onEvaluateManual: () -> Unit,
    onSearch: () -> Unit,
    onRetry: () -> Unit,
) {
    val capabilities = configuration.capabilities
    if (state.staleNotice) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.simplex_stale_context),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Text(
                    text = stringResource(R.string.simplex_stale_result),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = onRetry) {
                    Text(stringResource(R.string.action_evaluate_again))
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
                text = stringResource(R.string.simplex_query_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = query.mode == SimplexQueryMode.MANUAL,
                    onClick = { onQueryChange(query.copy(mode = SimplexQueryMode.MANUAL)) },
                    label = { Text(stringResource(R.string.simplex_mode_manual)) },
                )
                FilterChip(
                    selected = query.mode == SimplexQueryMode.SEARCH,
                    onClick = { onQueryChange(query.copy(mode = SimplexQueryMode.SEARCH)) },
                    label = { Text(stringResource(R.string.simplex_mode_search)) },
                )
            }
            if (query.mode == SimplexQueryMode.MANUAL) {
                OutlinedTextField(
                    value = query.manualFrequencyText,
                    onValueChange = { onQueryChange(query.copy(manualFrequencyText = it)) },
                    label = { Text(stringResource(R.string.simplex_manual_field)) },
                    supportingText = { Text(stringResource(R.string.simplex_manual_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = onEvaluateManual,
                    enabled = query.manualFrequencyText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.action_evaluate_frequency))
                }
            } else {
                OutlinedTextField(
                    value = query.rangeStartText,
                    onValueChange = { onQueryChange(query.copy(rangeStartText = it)) },
                    label = { Text(stringResource(R.string.simplex_range_start)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = query.rangeEndText,
                    onValueChange = { onQueryChange(query.copy(rangeEndText = it)) },
                    label = { Text(stringResource(R.string.simplex_range_end)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.simplex_range_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val selectedStep = query.tuningStepKhz
                    ?: capabilities.tuningStepsKhz.firstOrNull()
                    ?: 5.0
                val stepOptions = capabilities.tuningStepsKhz.map { step ->
                    step to ChannelEditorRules.formatStepLabel(step, locale)
                }
                DropdownField(
                    label = stringResource(R.string.simplex_search_step_label),
                    selectedLabel = ChannelEditorRules.formatStepLabel(selectedStep, locale),
                    options = stepOptions,
                    onSelect = { step -> onQueryChange(query.copy(tuningStepKhz = step)) },
                )
                Text(
                    text = stringResource(R.string.simplex_search_step_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onSearch,
                    enabled = query.rangeStartText.isNotBlank() && query.rangeEndText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.action_search_candidates))
                }
            }

            Text(
                text = stringResource(R.string.simplex_mode_label),
                style = MaterialTheme.typography.labelMedium,
            )
            val selectedMode = query.radioMode ?: target.baseForm.mode
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                capabilities.modes.forEach { mode ->
                    FilterChip(
                        selected = selectedMode == mode,
                        onClick = { onQueryChange(query.copy(radioMode = mode)) },
                        label = { Text(mode.csvValue) },
                    )
                }
            }
            Text(
                text = stringResource(R.string.simplex_application_label),
                style = MaterialTheme.typography.labelMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = query.application == ApplicationPurpose.SIMPLEX_CONVERSATION,
                    onClick = {
                        onQueryChange(query.copy(application = ApplicationPurpose.SIMPLEX_CONVERSATION))
                    },
                    label = { Text(stringResource(R.string.simplex_application_conversation)) },
                )
                FilterChip(
                    selected = query.application == ApplicationPurpose.CALLING,
                    onClick = { onQueryChange(query.copy(application = ApplicationPurpose.CALLING)) },
                    label = { Text(stringResource(R.string.simplex_application_calling)) },
                )
            }
        }
    }

    if (target.baseForm.duplex != Duplex.SIMPLEX) {
        val duplexLabel = stringResource(simplexDuplexRes(target.baseForm.duplex))
        val beforeRx = analysis.computedRxText
            ?: target.baseForm.rxFrequencyText.ifBlank { "—" }
        val beforeTx = if (analysis.txDisabled) {
            stringResource(R.string.simplex_preview_tx_disabled)
        } else {
            analysis.computedTxText ?: "—"
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.simplex_conversion_required_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(
                        R.string.simplex_conversion_required_message,
                        duplexLabel,
                        beforeRx,
                        beforeTx,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                FilterChip(
                    selected = query.allowSimplexConversion,
                    onClick = {
                        onQueryChange(query.copy(allowSimplexConversion = !query.allowSimplexConversion))
                    },
                    label = { Text(stringResource(R.string.simplex_conversion_toggle)) },
                )
            }
        }
    }
    if (target.isNewChannel && ChannelListRules.firstFreeLocation(configuration) == null) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            shape = MaterialTheme.shapes.medium,
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.simplex_read_only_inspection),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(R.string.simplex_block_memory_full),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    Text(
        text = stringResource(R.string.simplex_manual_editor_preserved),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SimplexContextCard(
    configuration: RadioConfiguration,
    target: SimplexAssistantTarget,
    snapshot: PolicySnapshot?,
    config: SimplexAssistantConfig,
    testFixture: Boolean,
    operatorAccess: SimplexOperatorAccess,
    locale: Locale,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.simplex_context_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            ContextLine(
                label = stringResource(R.string.simplex_context_radio),
                value = configuration.model.displayName,
            )
            if (testFixture) {
                Text(
                    text = stringResource(R.string.simplex_fixture_capabilities_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ContextLine(
                label = stringResource(R.string.simplex_context_package),
                value = if (snapshot == null) {
                    stringResource(R.string.simplex_context_package_unavailable)
                } else {
                    stringResource(
                        R.string.simplex_context_package_value,
                        snapshot.manifest.rulesetId,
                        snapshot.manifest.revision,
                        config.evaluationDate.toString(),
                    )
                },
            )
            snapshot?.let { policy ->
                Text(
                    text = stringResource(
                        R.string.simplex_context_package_status,
                        stringResource(
                            when (policy.manifest.qualificationStatus) {
                                org.hamconfig.simplex.PolicyQualificationStatus.QUALIFIED ->
                                    R.string.simplex_qualification_qualified
                                org.hamconfig.simplex.PolicyQualificationStatus.RESEARCH ->
                                    R.string.simplex_qualification_research
                                org.hamconfig.simplex.PolicyQualificationStatus.UNQUALIFIED ->
                                    R.string.simplex_qualification_unqualified
                            },
                        ),
                        stringResource(
                            when (policy.manifest.editorialStatus) {
                                org.hamconfig.simplex.PolicyEditorialStatus.CURRENT ->
                                    R.string.simplex_editorial_current
                                org.hamconfig.simplex.PolicyEditorialStatus.STALE ->
                                    R.string.simplex_editorial_stale
                                org.hamconfig.simplex.PolicyEditorialStatus.WITHDRAWN ->
                                    R.string.simplex_editorial_withdrawn
                            },
                        ),
                        stringResource(
                            when (policy.activation) {
                                org.hamconfig.simplex.PolicyActivation.PRODUCTION ->
                                    R.string.simplex_activation_production
                                org.hamconfig.simplex.PolicyActivation.TEST_ONLY ->
                                    R.string.simplex_activation_test_only
                            },
                        ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = stringResource(
                        R.string.simplex_context_coverage,
                        policy.coverage.size,
                        policy.manifest.jurisdictionIds.joinToString(", ").ifEmpty { "—" },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (testFixture) {
                Text(
                    text = stringResource(R.string.simplex_policy_test_fixture_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            HorizontalDivider()
            Text(
                text = stringResource(R.string.simplex_context_operator),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val context = operatorAccess.context
            when {
                !operatorAccess.loaded -> Text(stringResource(R.string.simplex_context_loading))
                context == null -> {
                    Text(stringResource(R.string.simplex_context_missing))
                    if (operatorAccess.setupEnabled) {
                        Text(
                            text = stringResource(R.string.simplex_operator_setup_return_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    Text(
                        text = if (context.qualifications.isEmpty()) {
                            stringResource(R.string.simplex_context_no_qualification)
                        } else {
                            stringResource(R.string.simplex_context_declared)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(
                            R.string.simplex_context_route,
                            context.issuingJurisdictionId ?: "—",
                            context.operatingJurisdictionId ?: "—",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = stringResource(
                            when (context.presence) {
                                org.hamconfig.simplex.OperatingPresence.DOMESTIC ->
                                    R.string.simplex_context_presence_domestic
                                org.hamconfig.simplex.OperatingPresence.VISITOR ->
                                    R.string.simplex_context_presence_visitor
                                org.hamconfig.simplex.OperatingPresence.UNKNOWN ->
                                    R.string.simplex_context_presence_unknown
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (operatorAccess.fixedTestContext) {
                        Text(
                            text = stringResource(R.string.simplex_context_fixed_test),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    if (operatorAccess.setupEnabled) {
                        Text(
                            text = stringResource(R.string.simplex_operator_setup_return_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            HorizontalDivider()
            Text(
                text = stringResource(R.string.simplex_target_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (target.originalLocation == null) {
                    stringResource(R.string.simplex_target_new)
                } else {
                    stringResource(
                        R.string.simplex_target_existing,
                        ChannelListRules.formatPosition(
                            target.originalLocation,
                            target.configuration.capabilities,
                        ),
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(R.string.simplex_target_default_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (target.originalLocation != null) {
                val before = ChannelEditorRules.analyze(
                    form = target.baseForm,
                    configuration = target.configuration,
                    originalLocation = target.originalLocation,
                    locale = locale,
                )
                before.computedRxText?.let { rx ->
                    Text(
                        text = stringResource(R.string.simplex_frequency_mhz, "$rx"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun ContextLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SimplexLimitationsCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.simplex_limitations_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = "• " + stringResource(R.string.simplex_limitation_power),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = "• " + stringResource(R.string.simplex_limitation_spectrum),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = "• " + stringResource(R.string.simplex_limitation_occupancy),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = "• " + stringResource(R.string.simplex_limitation_no_tx_auth),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = "• " + stringResource(R.string.simplex_limitation_no_conformity),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = stringResource(R.string.simplex_older_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SimplexResultsPanel(
    state: SimplexAssistantSessionState,
    config: SimplexAssistantConfig,
    snapshot: PolicySnapshot?,
    target: SimplexAssistantTarget,
    locale: Locale,
    busy: Boolean,
    applyFailed: Boolean,
    onSelect: (Long) -> Unit,
    onLoadMore: () -> Unit,
    onClearSelection: () -> Unit,
    onApply: () -> Unit,
    onRetry: () -> Unit,
) {
    val selection = state.selection
    if (selection != null) {
        SimplexSelectionReview(
            state = state,
            selection = selection,
            config = config,
            snapshot = snapshot,
            target = target,
            locale = locale,
            busy = busy,
            applyFailed = applyFailed,
            onApply = onApply,
            onClearSelection = onClearSelection,
            onRetry = onRetry,
        )
        return
    }
    val manual = state.manualResult
    when (manual) {
        SimplexManualResult.Empty -> {}
        is SimplexManualResult.InvalidInput -> {
            ResultMessageCard(
                text = stringResource(
                    if (manual.parseFailed) {
                        R.string.simplex_result_invalid_parse
                    } else {
                        R.string.simplex_result_invalid_value
                    },
                ),
                reasons = manual.reasons,
                isError = true,
            )
        }
        is SimplexManualResult.Unavailable -> {
            ResultMessageCard(
                text = stringResource(R.string.simplex_status_unavailable),
                reasons = manual.reasons,
                isError = false,
            )
        }
        is SimplexManualResult.Evaluated -> {
            EvaluationCard(
                frequencyHz = manual.frequencyHz,
                evaluation = manual.evaluation,
                config = config,
                snapshot = snapshot,
                locale = locale,
                eligibleAction = if (manual.evaluation.eligibility == SuggestionEligibility.ELIGIBLE) {
                    {
                        OutlinedButton(
                            onClick = { onSelect(manual.frequencyHz) },
                            enabled = !busy,
                        ) {
                            Text(stringResource(R.string.action_select_review))
                        }
                    }
                } else {
                    null
                },
            )
        }
    }

    val search = state.searchResult
    when (search) {
        null -> {}
        is SimplexSearchResult.InvalidInput -> {
            ResultMessageCard(
                text = stringResource(R.string.simplex_search_invalid_range),
                reasons = search.reasons,
                isError = true,
            )
        }
        is SimplexSearchResult.Unavailable -> {
            ResultMessageCard(
                text = stringResource(R.string.simplex_status_unavailable),
                reasons = search.reasons,
                isError = false,
            )
        }
        is SimplexSearchResult.Page -> {
            SimplexSearchPageCard(
                state = state,
                page = search.page,
                config = config,
                snapshot = snapshot,
                locale = locale,
                busy = busy,
                onSelect = onSelect,
                onLoadMore = onLoadMore,
            )
        }
    }
    if (!state.hasResult) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.simplex_no_result_yet),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun SimplexSearchPageCard(
    state: SimplexAssistantSessionState,
    page: CandidatePage,
    config: SimplexAssistantConfig,
    snapshot: PolicySnapshot?,
    locale: Locale,
    busy: Boolean,
    onSelect: (Long) -> Unit,
    onLoadMore: () -> Unit,
) {
    val statusRes = simplexSearchStatusRes(page.status)
    val emptyKind = SimplexAssistantLogic.searchPageEmptyKind(state.candidates, page)
    val emptyPartial = emptyKind == SearchPageEmptyKind.PARTIAL_EMPTY
    val limited = state.candidateLimitReached ||
        SimplexAssistantLogic.isCandidateListLimitReached(state.candidates, page)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(statusRes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text(
                text = stringResource(
                    R.string.simplex_search_summary,
                    page.examinedCount,
                    page.evaluationsUsed,
                    stringResource(statusRes),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (emptyKind == SearchPageEmptyKind.WHOLE_SEARCH_EMPTY) {
                Text(
                    text = stringResource(R.string.simplex_search_empty_complete),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (emptyKind == SearchPageEmptyKind.FINAL_PAGE_EMPTY) {
                Text(
                    text = stringResource(R.string.simplex_search_final_empty),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (emptyPartial) {
                Text(
                    text = stringResource(R.string.simplex_search_empty_partial),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.simplex_search_partial_explanation),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (page.status == SearchStatus.PARTIAL && page.candidates.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.simplex_search_partial_explanation),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ReasonsList(reasons = SimplexAssistantLogic.pageReasonsForDisplay(state.candidates, page))
            if (limited) {
                Text(
                    text = stringResource(
                        R.string.simplex_search_limit_reached,
                        SimplexAssistantLogic.MAX_ACCUMULATED_CANDIDATES,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (SimplexAssistantLogic.canLoadMore(state.candidates, page)) {
                Button(
                    onClick = onLoadMore,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            if (emptyPartial) {
                                R.string.simplex_search_continues_action
                            } else {
                                R.string.action_load_more
                            },
                        ),
                    )
                }
            }
        }
    }
    if (state.candidates.isNotEmpty()) {
        Text(
            text = stringResource(R.string.simplex_candidates_title, state.candidates.size),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        state.candidates.forEach { candidate ->
            CandidateCard(
                frequencyHz = candidate.frequencyHz,
                evaluation = candidate.evaluation,
                config = config,
                snapshot = snapshot,
                locale = locale,
                busy = busy,
                onSelect = onSelect,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidateCard(
    frequencyHz: Long,
    evaluation: EvaluationResult,
    config: SimplexAssistantConfig,
    snapshot: PolicySnapshot?,
    locale: Locale,
    busy: Boolean,
    onSelect: (Long) -> Unit,
) {
    var expanded by rememberSaveable(frequencyHz) { mutableStateOf(false) }
    val frequency = LocalizedDecimal.formatMhz(frequencyHz, locale)
    val detailsDescription = stringResource(
        if (expanded) {
            R.string.simplex_candidate_collapse_action
        } else {
            R.string.simplex_candidate_expand_action
        },
        frequency,
    )
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.simplex_frequency_mhz, frequency),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(simplexSummaryRes(evaluation)),
                style = MaterialTheme.typography.bodyMedium,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (evaluation.eligibility == SuggestionEligibility.ELIGIBLE) {
                    Button(
                        onClick = { onSelect(frequencyHz) },
                        enabled = !busy,
                    ) {
                        Text(
                            stringResource(
                                R.string.simplex_candidate_frequency_action,
                                frequency,
                            ),
                        )
                    }
                }
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.semantics { contentDescription = detailsDescription },
                ) {
                    Text(
                        stringResource(
                            if (expanded) R.string.simplex_collapse_details else R.string.simplex_candidate_details,
                        ),
                    )
                }
            }
            if (expanded) {
                EvaluationDetails(
                    evaluation = evaluation,
                    config = config,
                    snapshot = snapshot,
                    locale = locale,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimplexSelectionReview(
    state: SimplexAssistantSessionState,
    selection: SimplexSelectionResult,
    config: SimplexAssistantConfig,
    snapshot: PolicySnapshot?,
    target: SimplexAssistantTarget,
    locale: Locale,
    busy: Boolean,
    applyFailed: Boolean,
    onApply: () -> Unit,
    onClearSelection: () -> Unit,
    onRetry: () -> Unit,
) {
    val selectedFrequency = state.selectedFrequencyHz
    when (selection) {
        is SimplexSelectionResult.Ready -> {
            val preview = selection.preview
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.simplex_preview_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    selectedFrequency?.let { hz ->
                        Text(
                            text = stringResource(
                                R.string.simplex_frequency_evaluated,
                                LocalizedDecimal.formatMhz(hz, locale),
                            ),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    Text(
                        text = stringResource(R.string.simplex_preview_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = stringResource(R.string.simplex_preview_before_after_title),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        text = stringResource(
                            R.string.simplex_preview_rx,
                            preview.beforeRxText,
                            preview.afterRxText,
                        ),
                    )
                    Text(
                        text = stringResource(
                            R.string.simplex_preview_tx,
                            preview.beforeTxText
                                ?: stringResource(R.string.simplex_preview_tx_disabled),
                            preview.afterTxText,
                        ),
                    )
                    Text(
                        text = stringResource(
                            R.string.simplex_preview_mode,
                            target.baseForm.mode.csvValue,
                            preview.form.mode.csvValue,
                        ),
                    )
                    if (preview.newChannel) {
                        Text(
                            text = stringResource(
                                R.string.simplex_preview_new_position,
                                ChannelListRules.formatPosition(
                                    preview.channel.location,
                                    target.configuration.capabilities,
                                ),
                            ),
                        )
                    } else {
                        Text(
                            text = stringResource(
                                R.string.simplex_preview_position,
                                ChannelListRules.formatPosition(
                                    preview.originalLocation ?: 0,
                                    target.configuration.capabilities,
                                ),
                                ChannelListRules.formatPosition(
                                    preview.channel.location,
                                    target.configuration.capabilities,
                                ),
                            ),
                        )
                    }
                    if (preview.conversionRequired) {
                        Text(
                            text = stringResource(R.string.simplex_preview_conversion),
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Text(
                        text = stringResource(R.string.simplex_preview_preserved),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (preview.issues.isEmpty()) {
                        Text(
                            text = stringResource(R.string.simplex_preview_no_issues),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.simplex_preview_issues),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        preview.issues.forEach { issue ->
                            Text(
                                text = "• ${issue.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    if (applyFailed) {
                        Text(
                            text = stringResource(R.string.simplex_preview_apply_failed),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onApply,
                            enabled = !busy,
                        ) {
                            Text(stringResource(R.string.action_use_frequency_no_save))
                        }
                        OutlinedButton(onClick = onClearSelection) {
                            Text(stringResource(R.string.action_clear_selection))
                        }
                    }
                    ContextLine(
                        label = stringResource(R.string.simplex_section_normative),
                        value = stringResource(simplexSummaryRes(selection.evaluation)),
                    )
                }
            }
            EvaluationCard(
                frequencyHz = selectedFrequency,
                evaluation = selection.evaluation,
                config = config,
                snapshot = snapshot,
                locale = locale,
            )
        }
        is SimplexSelectionResult.Stale -> {
            ResultMessageCard(
                text = stringResource(R.string.simplex_stale_context),
                reasons = selection.reasons,
                isError = false,
                actionLabel = stringResource(R.string.action_evaluate_again),
                onAction = onRetry,
                secondaryLabel = stringResource(R.string.action_clear_selection),
                onSecondary = onClearSelection,
            )
        }
        is SimplexSelectionResult.Blocked -> {
            val blockText = stringResource(simplexBlockRes(selection.block))
            ResultMessageCard(
                text = blockText,
                reasons = selection.reasons,
                issueMessages = selection.issues.map { it.message },
                isError = true,
                actionLabel = stringResource(R.string.action_clear_selection),
                onAction = onClearSelection,
            )
            selection.evaluation?.let { evaluation ->
                EvaluationCard(
                    frequencyHz = selectedFrequency,
                    evaluation = evaluation,
                    config = config,
                    snapshot = snapshot,
                    locale = locale,
                )
            }
        }
        is SimplexSelectionResult.NotEligible -> {
            ResultMessageCard(
                text = stringResource(R.string.simplex_block_not_eligible),
                reasons = selection.evaluation.reasons,
                isError = true,
                actionLabel = stringResource(R.string.action_clear_selection),
                onAction = onClearSelection,
            )
            EvaluationCard(
                frequencyHz = selectedFrequency,
                evaluation = selection.evaluation,
                config = config,
                snapshot = snapshot,
                locale = locale,
            )
        }
    }
}

@Composable
private fun EvaluationCard(
    frequencyHz: Long?,
    evaluation: EvaluationResult,
    config: SimplexAssistantConfig,
    snapshot: PolicySnapshot?,
    locale: Locale,
    eligibleAction: (@Composable () -> Unit)? = null,
) {
    var expanded by rememberSaveable {
        mutableStateOf(false)
    }
    val summary = stringResource(simplexSummaryRes(evaluation))
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.simplex_result_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            frequencyHz?.let {
                Text(
                    text = stringResource(
                        R.string.simplex_frequency_evaluated,
                        LocalizedDecimal.formatMhz(it, locale),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics {
                    contentDescription = summary
                    liveRegion = LiveRegionMode.Polite
                },
            )
            ReasonsList(reasons = evaluation.reasons)
            if (eligibleAction != null) eligibleAction()
            TextButton(
                onClick = { expanded = !expanded },
            ) {
                Text(
                    stringResource(
                        if (expanded) R.string.simplex_details_hide else R.string.simplex_details_show,
                    ),
                )
            }
            if (expanded) {
                EvaluationDetails(
                    evaluation = evaluation,
                    config = config,
                    snapshot = snapshot,
                    locale = locale,
                )
            }
        }
    }
}

@Composable
private fun EvaluationDetails(
    evaluation: EvaluationResult,
    config: SimplexAssistantConfig,
    snapshot: PolicySnapshot?,
    locale: Locale,
) {
    val yes = stringResource(R.string.simplex_yes)
    val no = stringResource(R.string.simplex_no)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.simplex_section_normative),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(simplexNormativeRes(evaluation.normativeSummary)),
            style = MaterialTheme.typography.bodyMedium,
        )
        evaluation.findings.forEach { finding ->
            val dimension = stringResource(simplexDimensionRes(finding.dimension))
            val status = stringResource(simplexFindingStatusRes(finding.status))
            val reason = stringResource(simplexReasonRes(finding.reasonCode))
            Text(
                text = stringResource(R.string.simplex_finding_item, dimension, status, reason),
                style = MaterialTheme.typography.bodySmall,
            )
            if (finding.ruleIds.isNotEmpty()) {
                Text(
                    text = stringResource(
                        R.string.simplex_rule_ids,
                        finding.ruleIds.joinToString(", "),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        HorizontalDivider()
        Text(
            text = stringResource(R.string.simplex_section_credentials),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(
                R.string.simplex_credential_confidence,
                stringResource(simplexConfidenceRes(evaluation.credentialContext.confidence)),
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = stringResource(
                R.string.simplex_credential_sufficient,
                if (evaluation.credentialContext.credentialSufficient) yes else no,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = stringResource(
                R.string.simplex_context_sufficient,
                if (evaluation.credentialContext.contextSufficient) yes else no,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        ReasonListBlock(evaluation.credentialContext.reasons)

        HorizontalDivider()
        Text(
            text = stringResource(R.string.simplex_section_configuration),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(simplexConfigRes(evaluation.configuration.status)),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = stringResource(
                R.string.simplex_adapter_revision,
                evaluation.configuration.adapterRevision,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        ReasonListBlock(evaluation.configuration.reasons)

        HorizontalDivider()
        Text(
            text = stringResource(R.string.simplex_section_advice),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(simplexAdviceRes(evaluation.advice.kind)),
            style = MaterialTheme.typography.bodyMedium,
        )
        ReasonListBlock(evaluation.advice.reasons)

        HorizontalDivider()
        Text(
            text = stringResource(R.string.simplex_section_coverage),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(simplexCoverageRes(evaluation.coverage.status)),
            style = MaterialTheme.typography.bodyMedium,
        )
        ReasonListBlock(evaluation.coverage.reasons)
        Text(
            text = stringResource(R.string.simplex_section_version),
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            text = stringResource(
                R.string.simplex_version_line,
                evaluation.rulesetId,
                evaluation.rulesetRevision,
                evaluation.evaluationDate.toString(),
                evaluation.payloadSha256.take(12),
            ),
            style = MaterialTheme.typography.bodySmall,
        )

        HorizontalDivider()
        Text(
            text = stringResource(R.string.simplex_section_occupancy),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(R.string.simplex_occupancy_unknown),
            style = MaterialTheme.typography.bodyMedium,
        )
        evaluation.notEvaluated.forEach { item ->
            val dimension = stringResource(simplexDimensionRes(item.dimension))
            val reason = stringResource(simplexReasonRes(item.reasonCode))
            Text(
                text = "• " + stringResource(R.string.simplex_not_evaluated, dimension) + " — $reason",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        ReasonListBlock(evaluation.limitations)

        val sourceRefs = evaluation.findings
            .flatMap { it.sourceRefs }
            .distinct()
        if (sourceRefs.isNotEmpty()) {
            Text(
                text = stringResource(R.string.simplex_source_refs, sourceRefs.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (snapshot != null && snapshot.sources.isNotEmpty()) {
            HorizontalDivider()
            Text(
                text = stringResource(R.string.simplex_section_sources),
                style = MaterialTheme.typography.titleSmall,
            )
            snapshot.sources.forEach { source ->
                Text(
                    text = stringResource(
                        R.string.simplex_source_item,
                        source.id,
                        source.document,
                        source.revision,
                        source.locator,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ResultMessageCard(
    text: String,
    reasons: List<ReasonCode>,
    isError: Boolean,
    issueMessages: List<String> = emptyList(),
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            ReasonsList(reasons = reasons)
            issueMessages.forEach { message ->
                Text(
                    text = "• $message",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (actionLabel != null && onAction != null) {
                OutlinedButton(onClick = onAction) {
                    Text(actionLabel)
                }
            }
            if (secondaryLabel != null && onSecondary != null) {
                TextButton(onClick = onSecondary) {
                    Text(secondaryLabel)
                }
            }
        }
    }
}

@Composable
private fun ReasonsList(reasons: List<ReasonCode>) {
    val unique = reasons.distinct()
    if (unique.isEmpty()) return
    val labels = unique.map { stringResource(simplexReasonRes(it)) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        labels.forEach { label ->
            Text(
                text = "• $label",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ReasonListBlock(reasons: List<ReasonCode>) {
    ReasonsList(reasons)
}

private fun simplexDuplexRes(duplex: Duplex): Int = when (duplex) {
    Duplex.SIMPLEX -> R.string.duplex_simplex
    Duplex.PLUS -> R.string.duplex_plus
    Duplex.MINUS -> R.string.duplex_minus
    Duplex.SPLIT -> R.string.duplex_split
    Duplex.OFF -> R.string.duplex_off
}

private fun simplexSummaryRes(evaluation: EvaluationResult): Int = when {
    evaluation.eligibility == SuggestionEligibility.ELIGIBLE &&
        evaluation.advice.kind == AdviceKind.CALLING -> R.string.simplex_status_calling
    evaluation.eligibility == SuggestionEligibility.ELIGIBLE -> R.string.simplex_status_eligible
    evaluation.configuration.status == ConfigurationStatus.UNSUPPORTED ->
        R.string.simplex_status_hardware
    evaluation.normativeSummary in setOf(NormativeSummary.DENIED, NormativeSummary.RESTRICTED) ->
        R.string.simplex_status_restricted
    evaluation.eligibility == SuggestionEligibility.OUTSIDE_SCOPE ||
        evaluation.coverage.status == CoverageStatus.OUTSIDE_SCOPE ->
        R.string.simplex_status_outside_scope
    evaluation.coverage.status in setOf(
        CoverageStatus.NOT_QUALIFIED,
        CoverageStatus.RESEARCH_ONLY,
        CoverageStatus.STALE,
        CoverageStatus.WITHDRAWN,
        CoverageStatus.NOT_YET_EFFECTIVE,
        CoverageStatus.EFFECTIVE_ENDED,
        CoverageStatus.PACKAGE_UNAVAILABLE,
    ) || evaluation.eligibility == SuggestionEligibility.UNAVAILABLE ->
        R.string.simplex_status_unavailable
    evaluation.eligibility == SuggestionEligibility.NEEDS_INFORMATION ->
        R.string.simplex_status_needs_info
    evaluation.advice.kind == AdviceKind.CALLING -> R.string.simplex_status_calling
    evaluation.eligibility == SuggestionEligibility.NOT_ELIGIBLE ->
        R.string.simplex_status_incompatible
    else -> R.string.simplex_status_unknown_eligibility
}

private fun simplexFindingStatusRes(status: FindingStatus): Int = when (status) {
    FindingStatus.PASS -> R.string.simplex_finding_status_pass
    FindingStatus.DENY -> R.string.simplex_finding_status_deny
    FindingStatus.RESTRICTED -> R.string.simplex_finding_status_restricted
    FindingStatus.UNKNOWN -> R.string.simplex_finding_status_unknown
    FindingStatus.CONFLICT -> R.string.simplex_finding_status_conflict
    FindingStatus.NOT_APPLICABLE -> R.string.simplex_finding_status_not_applicable
    FindingStatus.NOT_EVALUATED -> R.string.simplex_finding_status_not_evaluated
    FindingStatus.OUTSIDE_SCOPE -> R.string.simplex_finding_status_outside_scope
}

private fun simplexDimensionRes(dimension: RuleDimension): Int = when (dimension) {
    RuleDimension.ATTRIBUTION -> R.string.simplex_dimension_attribution
    RuleDimension.PRIVILEGE -> R.string.simplex_dimension_privilege
    RuleDimension.EMISSION -> R.string.simplex_dimension_emission
    RuleDimension.APPLICATION -> R.string.simplex_dimension_application
    RuleDimension.CONDITIONS -> R.string.simplex_dimension_conditions
    RuleDimension.RASTER -> R.string.simplex_dimension_raster
    RuleDimension.POWER -> R.string.simplex_dimension_power
    RuleDimension.OCCUPIED_SPECTRUM -> R.string.simplex_dimension_spectrum
    RuleDimension.ADVICE -> R.string.simplex_dimension_advice
}

private fun simplexAdviceRes(kind: AdviceKind): Int = when (kind) {
    AdviceKind.ORDINARY -> R.string.simplex_advice_ordinary
    AdviceKind.RECOMMENDED -> R.string.simplex_advice_recommended
    AdviceKind.CALLING -> R.string.simplex_advice_calling
    AdviceKind.PRIORITY -> R.string.simplex_advice_priority
    AdviceKind.AVOID -> R.string.simplex_advice_avoid
    AdviceKind.UNKNOWN -> R.string.simplex_advice_unknown
}

private fun simplexNormativeRes(summary: NormativeSummary): Int = when (summary) {
    NormativeSummary.ALLOWED -> R.string.simplex_normative_allowed
    NormativeSummary.DENIED -> R.string.simplex_normative_denied
    NormativeSummary.RESTRICTED -> R.string.simplex_normative_restricted
    NormativeSummary.UNKNOWN -> R.string.simplex_normative_unknown
    NormativeSummary.OUTSIDE_SCOPE -> R.string.simplex_normative_outside
    NormativeSummary.UNAVAILABLE -> R.string.simplex_normative_unavailable
}

private fun simplexCoverageRes(status: CoverageStatus): Int = when (status) {
    CoverageStatus.CURRENT_QUALIFIED -> R.string.simplex_coverage_status_current_qualified
    CoverageStatus.CURRENT_PARTIAL -> R.string.simplex_coverage_status_current_partial
    CoverageStatus.OUTSIDE_SCOPE -> R.string.simplex_coverage_status_outside
    CoverageStatus.UNKNOWN -> R.string.simplex_coverage_status_unknown
    CoverageStatus.NOT_QUALIFIED -> R.string.simplex_coverage_status_not_qualified
    CoverageStatus.RESEARCH_ONLY -> R.string.simplex_coverage_status_research
    CoverageStatus.STALE -> R.string.simplex_coverage_status_stale
    CoverageStatus.WITHDRAWN -> R.string.simplex_coverage_status_withdrawn
    CoverageStatus.NOT_YET_EFFECTIVE -> R.string.simplex_coverage_status_not_yet_effective
    CoverageStatus.EFFECTIVE_ENDED -> R.string.simplex_coverage_status_ended
    CoverageStatus.PACKAGE_UNAVAILABLE -> R.string.simplex_coverage_status_unavailable
}

private fun simplexConfigRes(status: ConfigurationStatus): Int = when (status) {
    ConfigurationStatus.SUPPORTED -> R.string.simplex_config_supported
    ConfigurationStatus.UNSUPPORTED -> R.string.simplex_config_unsupported
    ConfigurationStatus.UNKNOWN -> R.string.simplex_config_unknown
}

private fun simplexConfidenceRes(confidence: CredentialConfidence): Int = when (confidence) {
    CredentialConfidence.DECLARED -> R.string.simplex_confidence_declared
    CredentialConfidence.VERIFIED -> R.string.simplex_confidence_verified
    CredentialConfidence.INFERRED -> R.string.simplex_confidence_inferred
    CredentialConfidence.UNKNOWN -> R.string.simplex_confidence_unknown
    CredentialConfidence.EXPIRED -> R.string.simplex_confidence_expired
    CredentialConfidence.INVALID -> R.string.simplex_confidence_invalid
    CredentialConfidence.MISSING -> R.string.simplex_confidence_missing
}

private fun simplexSearchStatusRes(status: SearchStatus): Int = when (status) {
    SearchStatus.COMPLETE -> R.string.simplex_search_status_complete
    SearchStatus.CONTINUABLE -> R.string.simplex_search_status_continuable
    SearchStatus.PARTIAL -> R.string.simplex_search_status_partial
    SearchStatus.OUTSIDE_SCOPE -> R.string.simplex_search_status_outside
    SearchStatus.UNAVAILABLE -> R.string.simplex_search_status_unavailable
    SearchStatus.INVALID_QUERY, SearchStatus.INVALID_CURSOR -> R.string.simplex_search_status_invalid
}

private fun simplexBlockRes(block: SimplexApplyBlock): Int = when (block) {
    SimplexApplyBlock.STALE_CONTEXT -> R.string.simplex_block_stale_context
    SimplexApplyBlock.STALE_CURSOR -> R.string.simplex_block_stale_cursor
    SimplexApplyBlock.TARGET_REMOVED -> R.string.simplex_block_target_removed
    SimplexApplyBlock.TARGET_CHANGED -> R.string.simplex_block_target_changed
    SimplexApplyBlock.MEMORY_FULL -> R.string.simplex_block_memory_full
    SimplexApplyBlock.POSITION_CONFLICT -> R.string.simplex_block_position_conflict
    SimplexApplyBlock.INVALID_FIELD -> R.string.simplex_block_invalid_field
    SimplexApplyBlock.NOT_ELIGIBLE -> R.string.simplex_block_not_eligible
    SimplexApplyBlock.POLICY_UNAVAILABLE -> R.string.simplex_block_policy_unavailable
    SimplexApplyBlock.SIMPLEX_CONVERSION_REQUIRED -> R.string.simplex_block_conversion
}

/**
 * Builds the contextual assistant target without mutating the editor session
 * or creating a second configuration source of truth.
 */
internal fun simplexAssistantTarget(
    configuration: RadioConfiguration,
    sourceRevision: Long,
    sourceSha256: String?,
    sourceFileName: String?,
    editor: org.hamconfig.diagnostics.ChannelEditorSession?,
    locale: Locale,
): SimplexAssistantTarget {
    if (editor != null) {
        return SimplexAssistantTarget(
            configuration = configuration,
            originalLocation = editor.originalLocation,
            baseForm = editor.form,
            capturedInitialChannel = editor.initialChannel,
            sourceRevision = sourceRevision,
            sourceSha256 = sourceSha256,
            sourceFileName = sourceFileName,
        )
    }
    val capabilities = configuration.capabilities
    val default = ChannelListRules.defaultChannel(configuration)
    val baseChannel = default ?: RadioChannel(
        location = capabilities.locationRange.first,
        name = "",
        rxFrequencyHz = 146_520_000L,
        mode = capabilities.modes.firstOrNull { it == ChannelMode.FM } ?: capabilities.modes.first(),
        tuningStepKhz = capabilities.tuningStepsKhz.firstOrNull {
            kotlin.math.abs(it - 5.0) < 0.001
        } ?: capabilities.tuningStepsKhz.first(),
        power = capabilities.powerOptions.first().level,
    )
    val form = ChannelEditorForm.fromChannel(baseChannel, capabilities, locale)
    return SimplexAssistantTarget(
        configuration = configuration,
        originalLocation = null,
        baseForm = form,
        capturedInitialChannel = null,
        sourceRevision = sourceRevision,
        sourceSha256 = sourceSha256,
        sourceFileName = sourceFileName,
    )
}
