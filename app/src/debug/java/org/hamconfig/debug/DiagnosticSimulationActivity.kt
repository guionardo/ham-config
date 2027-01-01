package org.hamconfig.debug

import android.Manifest
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import org.hamconfig.R
import org.hamconfig.config.ChannelEditorForm
import org.hamconfig.config.ChannelListRules
import org.hamconfig.config.ChannelMode
import org.hamconfig.config.ChannelSaveOutcome
import org.hamconfig.config.Duplex
import org.hamconfig.config.PowerLevel
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioSettingField
import org.hamconfig.config.ToneMode
import org.hamconfig.config.withSettingValue
import org.hamconfig.diagnostics.BackupSummary
import org.hamconfig.diagnostics.CableReadiness
import org.hamconfig.diagnostics.ChannelEditorSession
import org.hamconfig.diagnostics.ChannelSaveResult
import org.hamconfig.diagnostics.DiagnosticUiState
import org.hamconfig.diagnostics.DraftDecisionPrompt
import org.hamconfig.diagnostics.DraftJournalIssue
import org.hamconfig.diagnostics.DraftJournalIssueKind
import org.hamconfig.diagnostics.LocalImageState
import org.hamconfig.diagnostics.OperationPhase
import org.hamconfig.diagnostics.OperationState
import org.hamconfig.diagnostics.RecoveryAction
import org.hamconfig.diagnostics.RecoveryConfirmation
import org.hamconfig.diagnostics.RecoveryRequirement
import org.hamconfig.diagnostics.StatusNotice
import org.hamconfig.radio.BackupOrigin
import org.hamconfig.radio.BackupSourceBinding
import org.hamconfig.radio.RadioIdentity
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.StoredBackup
import java.io.File
import java.time.Instant
import java.util.Locale
import org.hamconfig.ui.DiagnosticScreen
import org.hamconfig.ui.theme.HamConfigTheme
import org.hamconfig.usb.UsbDeviceSummary

/**
 * Debug-only visual qualification harness. Renders synthetic UI states without
 * touching USB, backups, drafts, or radio hardware. Never included in release builds.
 */
class DiagnosticSimulationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val scenario = intent.getStringExtra(EXTRA_SCENARIO) ?: SCENARIO_DISCONNECTED
        val assistantScenario = scenario.startsWith("simplex-assistant")
        val interactive = scenario == SCENARIO_GUIDE || scenario == SCENARIO_RT85 || assistantScenario
        val simplexEnvironment = when {
            scenario == SCENARIO_SIMPLEX_ASSISTANT_UNAVAILABLE ||
                scenario == SCENARIO_SIMPLEX_ASSISTANT_UNAVAILABLE_EDITOR ->
                SimplexDebugFixture.unavailableEnvironment()
            assistantScenario -> SimplexDebugFixture.environment()
            else -> null
        }
        setContent {
            var state by remember { mutableStateOf(simulatedState(scenario)) }
            fun edit(configuration: RadioConfiguration) {
                state = state.copy(
                    configuration = configuration,
                    configDirty = true,
                    localImage = state.localImage.copy(hasDraft = true),
                )
            }
            val permission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions(),
            ) { result ->
                state = state.copy(locationPermissionGranted = result.values.any { it })
            }
            val dark = intent.getBooleanExtra("dark", false) || isSystemInDarkTheme()
            val localeTag = intent.getStringExtra("locale")
            val currentContext = LocalContext.current
            val localizedContext = remember(localeTag, currentContext) {
                if (localeTag.isNullOrBlank()) {
                    currentContext
                } else {
                    val configuration = Configuration(applicationContext.resources.configuration)
                    configuration.setLocale(Locale.forLanguageTag(localeTag))
                    applicationContext.createConfigurationContext(configuration)
                }
            }
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
            ) {
            HamConfigTheme(darkTheme = dark) {
                DiagnosticScreen(
                    state = state,
                    onRefresh = {},
                    onSelectDevice = {},
                    onSelectRadioModel = {},
                    onRequestPermission = {},
                    onCheckTransport = {},
                    onLoopbackTest = {},
                    onReadRadio = {},
                    onWriteBackup = {},
                    onConfirmWrite = {},
                    onCancelWriteConfirmation = {},
                    onResolveDraftDecision = {},
                    onRetryDraftPersistence = {},
                    onDiscardUnresolvedDraftJournal = {},
                    onRequestRecoveryWrite = {},
                    onRequestRecoveryAcknowledgment = {},
                    onConfirmRecoveryWrite = {},
                    onConfirmRecoveryAcknowledgment = {},
                    onCancelRecoveryConfirmation = {},
                    onImportCsv = {},
                    onExportCsv = {},
                    onApplyConfiguration = {},
                    onDiscardConfiguration = {},
                    onLoadBackup = {},
                    onRefreshBackups = {},
                    onRequestCloseActiveImage = {},
                    onRenameBackup = { _, _ -> },
                    onSetBackupProtected = { _, _ -> },
                    onExportBackup = {},
                    onDeleteBackups = {},
                    onOpenChannelEditor = { _, _ -> },
                    onUpdateChannelEditorForm = {},
                    onCloseChannelEditor = {},
                    onSaveChannel = { original, channel ->
                        val current = state.configuration
                        if (!interactive || current == null) {
                            false
                        } else {
                            when (val result = ChannelListRules.saveChannel(current, original, channel)) {
                                is ChannelSaveOutcome.Rejected -> false
                                is ChannelSaveOutcome.Saved -> {
                                    edit(result.configuration)
                                    state = state.copy(channelEditor = null)
                                    true
                                }
                            }
                        }
                    },
                    onSaveChannelDetailed = { original, channel ->
                        val current = state.configuration
                        if (!interactive || current == null) {
                            ChannelSaveResult.BLOCKED
                        } else {
                            when (val result = ChannelListRules.saveChannel(current, original, channel)) {
                                is ChannelSaveOutcome.Rejected -> ChannelSaveResult.REJECTED
                                is ChannelSaveOutcome.Saved -> {
                                    edit(result.configuration)
                                    state = state.copy(channelEditor = null)
                                    ChannelSaveResult.PERSISTED
                                }
                            }
                        }
                    },
                    onApplySimplexPreview = { original, initialChannel, initialForm, form ->
                        val current = state.configuration
                        if (!interactive || current == null) {
                            false
                        } else {
                            val session = state.channelEditor
                            when {
                                session != null && session.originalLocation == original -> {
                                    state = state.copy(channelEditor = session.copy(form = form))
                                    true
                                }
                                session == null && original == null -> {
                                    state = state.copy(
                                        channelEditor = ChannelEditorSession(
                                            originalLocation = null,
                                            initialChannel = initialChannel,
                                            form = form,
                                            initialForm = initialForm,
                                        ),
                                    )
                                    true
                                }
                                else -> false
                            }
                        }
                    },
                    simplexEnvironment = simplexEnvironment,
                    initialSimplexAssistantOpen = assistantScenario &&
                        scenario != SCENARIO_SIMPLEX_ASSISTANT_ENTRY,
                    onDuplicateChannel = { false },
                    onDeleteChannel = { false },
                    onUpdateSetting = { id, value ->
                        if (interactive) state.configuration?.withSettingValue(id, value)?.let(::edit)
                    },
                    onRefreshGridLocator = {
                        if (interactive) permission.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                        )
                    },
                    initialTab = when {
                        scenario == SCENARIO_RT85 -> "settings"
                        scenario.startsWith("backups") -> "backups"
                        scenario.startsWith("channels") ||
                            scenario.startsWith("channel-editor") ||
                            assistantScenario -> "channels"
                        else -> "radio"
                    },
                )
            }
            }
        }
    }

    private fun simulatedState(scenario: String): DiagnosticUiState {
        val base = sampleBase()
        return when (scenario) {
            SCENARIO_DISCONNECTED -> base.copy(
                devices = emptyList(),
                selectedDeviceId = null,
                cableReadiness = CableReadiness.DISCONNECTED,
            )
            SCENARIO_PERMISSION_REQUIRED -> base.copy(
                devices = listOf(sampleDevice(permission = false)),
                selectedDeviceId = SIMULATED_DEVICE_ID,
                cableReadiness = CableReadiness.PERMISSION_REQUIRED,
            )
            SCENARIO_PERMISSION_DENIED -> base.copy(
                devices = listOf(sampleDevice(permission = false)),
                selectedDeviceId = SIMULATED_DEVICE_ID,
                cableReadiness = CableReadiness.PERMISSION_DENIED,
                notice = StatusNotice(getString(R.string.msg_permission_denied), error = true),
            )
            SCENARIO_DRAFT_DIRTY -> base.copy(
                configDirty = true,
                localImage = base.localImage.copy(hasDraft = true),
            )
            SCENARIO_DRAFT_RECOVERED -> base.copy(
                configDirty = true,
                localImage = base.localImage.copy(hasDraft = true, recoveredDraft = true),
            )
            SCENARIO_DRAFT_GUARD -> base.copy(
                configDirty = true,
                localImage = base.localImage.copy(hasDraft = true),
                draftPrompt = DraftDecisionPrompt(
                    actionId = 1,
                    description = getString(R.string.draft_prompt_open_backup, "uv5r-simulated.img"),
                ),
            )
            SCENARIO_WRITE_PROGRESS -> base.copy(
                operation = OperationState(
                    phase = OperationPhase.WRITING,
                    message = getString(R.string.msg_write_progress, 120, 402),
                    completedBlocks = 120,
                    totalBlocks = 402,
                    token = 1,
                ),
            )
            SCENARIO_WRITE_RECOVERY -> base.copy(
                recovery = RecoveryRequirement(
                    source = sampleBinding(),
                    sourceAvailable = true,
                    deviceId = SIMULATED_DEVICE_ID,
                    markerValid = true,
                ),
            )
            SCENARIO_RECOVERY_SOURCE_MISSING -> base.copy(
                recovery = RecoveryRequirement(
                    source = sampleBinding(),
                    sourceAvailable = false,
                    deviceId = SIMULATED_DEVICE_ID,
                    markerValid = true,
                ),
            )
            SCENARIO_RECOVERY_WRITE_CONFIRM -> base.copy(
                recovery = RecoveryRequirement(
                    source = sampleBinding(),
                    sourceAvailable = true,
                    deviceId = SIMULATED_DEVICE_ID,
                    markerValid = true,
                ),
                recoveryConfirmation = RecoveryConfirmation(
                    id = 2,
                    action = RecoveryAction.WRITE_KNOWN_GOOD,
                    source = sampleBinding(),
                    deviceId = SIMULATED_DEVICE_ID,
                ),
            )
            SCENARIO_RECOVERY_EXTERNAL_CONFIRM -> base.copy(
                recovery = RecoveryRequirement(
                    source = sampleBinding(),
                    sourceAvailable = true,
                    deviceId = SIMULATED_DEVICE_ID,
                    markerValid = true,
                ),
                recoveryConfirmation = RecoveryConfirmation(
                    id = 3,
                    action = RecoveryAction.ACKNOWLEDGE_EXTERNAL,
                    source = sampleBinding(),
                    deviceId = null,
                ),
            )
            SCENARIO_DRAFT_PERSIST_FAILED -> base.copy(
                configDirty = true,
                localImage = base.localImage.copy(hasDraft = true),
                draftPersistenceError = getString(
                    R.string.msg_draft_persist_failed,
                    "Simulated private storage failure.",
                ),
            )
            SCENARIO_DRAFT_UNRECOVERABLE -> base.copy(
                configDirty = true,
                localImage = base.localImage.copy(hasDraft = true, recoveredDraft = true),
                draftRecoveryIssue = DraftJournalIssue(
                    DraftJournalIssueKind.CORRUPT,
                    getString(R.string.msg_draft_recovery_failed),
                ),
            )
            SCENARIO_READ_FAILED -> base.copy(
                operation = OperationState(
                    phase = OperationPhase.FAILED,
                    message = getString(R.string.msg_radio_read_failed, "Simulated timeout."),
                    token = 1,
                    error = true,
                ),
            )
            SCENARIO_WRITE_VERIFIED -> base.copy(
                operation = OperationState(
                    phase = OperationPhase.VERIFIED,
                    message = getString(
                        R.string.msg_write_verified,
                        "Baofeng UV-5R",
                        "HN5RV011",
                        6472,
                        "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                    ),
                    token = 1,
                ),
            )
            SCENARIO_GUIDE -> base.copy(
                configuration = sampleChannelsConfiguration(),
                configDirty = true,
                localImage = base.localImage.copy(hasDraft = true),
                gridLocator = intent.getStringExtra("locator"),
            )
            SCENARIO_RT85 -> {
                val model = RadioModel.RETE_VIS_RT85
                val configuration = RadioConfiguration(
                    model = model,
                    capabilities = RadioCapabilitiesCatalog.forModel(model),
                    channels = emptyList(),
                    settings = listOf(
                        RadioSettingField("squelch", "Squelch", 3, 0, 9),
                        RadioSettingField("beep", "Keypad beep", 1, 0, 1),
                    ),
                )
                base.copy(
                    selectedRadioModel = model,
                    configuration = configuration,
                    lastBackup = null,
                    localImage = base.localImage.copy(sourceModel = model),
                )
            }
            SCENARIO_CHANNELS_LIST -> base.copy(
                configuration = sampleChannelsConfiguration(),
            )
            SCENARIO_CHANNELS_FULL -> base.copy(
                configuration = sampleFullConfiguration(),
            )
            SCENARIO_CHANNEL_EDITOR -> {
                val configuration = sampleChannelsConfiguration()
                val channel = configuration.channelByLocation.getValue(12)
                val form = ChannelEditorForm.fromChannel(channel, configuration.capabilities)
                base.copy(
                    configuration = configuration,
                    configDirty = true,
                    localImage = base.localImage.copy(hasDraft = true),
                    channelEditor = ChannelEditorSession(
                        originalLocation = 12,
                        initialChannel = channel,
                        form = form,
                        initialForm = form,
                    ),
                )
            }
            SCENARIO_CHANNEL_EDITOR_CONFLICT -> {
                val configuration = sampleChannelsConfiguration()
                val channel = configuration.channelByLocation.getValue(12)
                val form = ChannelEditorForm.fromChannel(channel, configuration.capabilities)
                base.copy(
                    configuration = configuration,
                    configDirty = true,
                    localImage = base.localImage.copy(hasDraft = true),
                    channelEditor = ChannelEditorSession(
                        originalLocation = 12,
                        initialChannel = channel,
                        form = form.copy(locationText = "4", name = "TOO-LONG-NAME"),
                        initialForm = form,
                    ),
                )
            }
            SCENARIO_CHANNEL_EDITOR_INVALID_INPUT -> {
                val configuration = sampleChannelsConfiguration()
                val channel = configuration.channelByLocation.getValue(12)
                val form = ChannelEditorForm.fromChannel(channel, configuration.capabilities)
                base.copy(
                    configuration = configuration,
                    configDirty = true,
                    localImage = base.localImage.copy(hasDraft = true),
                    channelEditor = ChannelEditorSession(
                        originalLocation = 12,
                        initialChannel = channel,
                        form = form.copy(
                            locationText = "1.2",
                            rxFrequencyText = "18446744073856.071616",
                        ),
                        initialForm = form,
                    ),
                )
            }
            SCENARIO_SIMPLEX_ASSISTANT_ENTRY,
            SCENARIO_SIMPLEX_ASSISTANT,
            SCENARIO_SIMPLEX_ASSISTANT_UNAVAILABLE -> {
                val configuration = SimplexDebugFixture.configuration()
                base.copy(
                    configuration = configuration,
                    configDirty = true,
                    localImage = base.localImage.copy(hasDraft = true),
                )
            }
            SCENARIO_SIMPLEX_ASSISTANT_EDITOR,
            SCENARIO_SIMPLEX_ASSISTANT_UNAVAILABLE_EDITOR -> {
                val configuration = SimplexDebugFixture.configuration()
                val channel = configuration.channelByLocation.getValue(0)
                val form = ChannelEditorForm.fromChannel(channel, configuration.capabilities)
                base.copy(
                    configuration = configuration,
                    configDirty = true,
                    localImage = base.localImage.copy(hasDraft = true),
                    channelEditor = ChannelEditorSession(
                        originalLocation = 0,
                        initialChannel = channel,
                        form = form,
                        initialForm = form,
                    ),
                )
            }
            SCENARIO_SIMPLEX_ASSISTANT_CONVERSION -> {
                val configuration = SimplexDebugFixture.configuration()
                val channel = configuration.channelByLocation.getValue(5)
                val form = ChannelEditorForm.fromChannel(channel, configuration.capabilities)
                base.copy(
                    configuration = configuration,
                    configDirty = true,
                    localImage = base.localImage.copy(hasDraft = true),
                    channelEditor = ChannelEditorSession(
                        originalLocation = 5,
                        initialChannel = channel,
                        form = form,
                        initialForm = form,
                    ),
                )
            }
            SCENARIO_SIMPLEX_ASSISTANT_FULL -> {
                val fixture = SimplexDebugFixture.configuration()
                val template = fixture.channels.first()
                val configuration = fixture.copy(
                    channels = fixture.capabilities.locationRange.map { location ->
                        template.copy(
                            location = location,
                            name = "T$location",
                        )
                    },
                )
                base.copy(
                    configuration = configuration,
                    configDirty = true,
                    localImage = base.localImage.copy(hasDraft = true),
                )
            }
            SCENARIO_BACKUPS_LIST,
            SCENARIO_BACKUPS_UNPROTECT,
            SCENARIO_BACKUPS_DELETE_CONFIRM,
            SCENARIO_BACKUPS_RENAME -> base.copy(
                savedBackups = sampleBackups(),
            )
            else -> base
        }
    }

    private fun sampleBase(): DiagnosticUiState {
        val model = RadioModel.BAOFENG_UV5R
        val summary = sampleSummary()
        val configuration = RadioConfiguration(
            model = model,
            capabilities = RadioCapabilitiesCatalog.forModel(model),
            channels = listOf(
                RadioChannel(
                    location = 1,
                    name = "SIMCHAN",
                    rxFrequencyHz = 462_125_000L,
                ),
            ),
            settings = listOf(
                RadioSettingField("squelch", "Squelch", 3, 0, 9),
            ),
        )
        return DiagnosticUiState(
            devices = listOf(sampleDevice(permission = true)),
            selectedDeviceId = SIMULATED_DEVICE_ID,
            selectedRadioModel = model,
            cableReadiness = CableReadiness.READY,
            lastBackup = summary,
            configuration = configuration,
            localImage = LocalImageState(
                hasSource = true,
                sourceRevision = 1,
                sourceModel = model,
                sourceSha256 = summary.sha256,
                sourceFileName = summary.imageFileName,
            ),
            simulated = true,
        )
    }

    private fun sampleChannelsConfiguration(): RadioConfiguration {
        val model = RadioModel.BAOFENG_UV5R
        val capabilities = RadioCapabilitiesCatalog.forModel(model)
        return RadioConfiguration(
            model = model,
            capabilities = capabilities,
            channels = listOf(
                RadioChannel(
                    location = 0,
                    name = "CALL146",
                    rxFrequencyHz = 146_520_000L,
                    mode = ChannelMode.FM,
                    tuningStepKhz = 5.0,
                    power = PowerLevel.HIGH,
                    comment = "Simplex calling",
                ),
                RadioChannel(
                    location = 1,
                    name = "RPT2M",
                    rxFrequencyHz = 147_000_000L,
                    duplex = Duplex.PLUS,
                    offsetHz = 600_000L,
                    toneMode = ToneMode.TONE,
                    txToneHz = 100.0,
                    mode = ChannelMode.NFM,
                    tuningStepKhz = 5.0,
                    power = PowerLevel.LOW,
                    skip = true,
                ),
                RadioChannel(
                    location = 4,
                    name = "UHF446",
                    rxFrequencyHz = 446_000_000L,
                    duplex = Duplex.MINUS,
                    offsetHz = 5_000_000L,
                    toneMode = ToneMode.TSQL,
                    txToneHz = 88.5,
                    rxToneHz = 88.5,
                    mode = ChannelMode.FM,
                    tuningStepKhz = 12.5,
                    power = PowerLevel.HIGH,
                    comment = "UHF repeater",
                ),
                RadioChannel(
                    location = 7,
                    name = "DCS445",
                    rxFrequencyHz = 445_000_000L,
                    toneMode = ToneMode.DTCS,
                    dtcsCode = 23,
                    rxDtcsCode = 23,
                    dtcsPolarity = "NR",
                    mode = ChannelMode.NFM,
                    tuningStepKhz = 12.5,
                    power = PowerLevel.LOW,
                ),
                RadioChannel(
                    location = 12,
                    name = "SPLIT",
                    rxFrequencyHz = 145_500_000L,
                    duplex = Duplex.SPLIT,
                    offsetHz = 445_500_000L,
                    toneMode = ToneMode.CROSS,
                    crossMode = "Tone->DTCS",
                    txToneHz = 88.5,
                    rxToneHz = 88.5,
                    dtcsCode = 23,
                    rxDtcsCode = 25,
                    dtcsPolarity = "NN",
                    mode = ChannelMode.FM,
                    tuningStepKhz = 5.0,
                    power = PowerLevel.HIGH,
                ),
                RadioChannel(
                    location = 127,
                    name = "END",
                    rxFrequencyHz = 439_000_000L,
                    duplex = Duplex.OFF,
                    mode = ChannelMode.NFM,
                    tuningStepKhz = 5.0,
                    power = PowerLevel.LOW,
                ),
            ),
            settings = listOf(
                RadioSettingField("squelch", "Squelch", 3, 0, 9),
                RadioSettingField("backlight_timeout", "Backlight timeout", 5, 0, 24, "s"),
                RadioSettingField("beep", "Keypad beep", 1, 0, 1),
            ),
        )
    }

    private fun sampleFullConfiguration(): RadioConfiguration {
        val model = RadioModel.BAOFENG_UV5R
        val capabilities = RadioCapabilitiesCatalog.forModel(model)
        val channels = capabilities.locationRange.map { location ->
            RadioChannel(
                location = location,
                name = "CH${location.toString().padStart(3, '0')}",
                rxFrequencyHz = if (location % 2 == 0) 146_520_000L else 446_000_000L,
                mode = ChannelMode.FM,
                tuningStepKhz = 5.0,
                power = PowerLevel.HIGH,
            )
        }
        return RadioConfiguration(
            model = model,
            capabilities = capabilities,
            channels = channels,
            settings = listOf(RadioSettingField("squelch", "Squelch", 3, 0, 9)),
        )
    }

    private fun sampleBackups(): List<StoredBackup> {
        fun identity(model: RadioModel, firmware: String, base: String) = RadioIdentity(
            model = model,
            identHex = if (model == RadioModel.BAOFENG_UV5R) "AA 42 46 42 32 39 31 DD"
            else "FE FE EF EE E1 55 56 38 38 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 FD",
            firmwareLabel = firmware,
            firmwareHex = if (model == RadioModel.BAOFENG_UV5R) "20 20 56 65 72 20 20 42 46 42 32 39 31 20"
            else "55 56 38 38",
            baseType = base,
            isOriginalFirmware = if (model == RadioModel.BAOFENG_UV5R) false else null,
        )
        return listOf(
            StoredBackup(
                imageFile = File("/simulated/uv5r-simulated.img"),
                metadataFile = File("/simulated/uv5r-simulated.txt"),
                model = RadioModel.BAOFENG_UV5R,
                identity = identity(RadioModel.BAOFENG_UV5R, "HN5RV011", "N5RV"),
                sha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                size = 0x1948,
                name = "Field HT",
                protected = true,
                origin = BackupOrigin.RADIO_READ,
                savedAt = Instant.parse("2027-01-01T10:15:00Z"),
                lastReadAt = Instant.parse("2027-01-01T11:30:00Z"),
                readCount = 2,
                sequence = 2L,
            ),
            StoredBackup(
                imageFile = File("/simulated/uv5r-before-edit.img"),
                metadataFile = File("/simulated/uv5r-before-edit.txt"),
                model = RadioModel.BAOFENG_UV5R,
                identity = identity(RadioModel.BAOFENG_UV5R, "Ver  BFB291", "BFB"),
                sha256 = "2222222222222222222222222222222222222222222222222222222222222222",
                size = 0x1948,
                name = "Before repeater edit",
                protected = true,
                origin = BackupOrigin.RADIO_READ,
                savedAt = Instant.parse("2026-12-30T18:20:00Z"),
                lastReadAt = Instant.parse("2026-12-30T18:20:00Z"),
                readCount = 1,
                sequence = 1L,
            ),
            StoredBackup(
                imageFile = File("/simulated/uv5r-local-edit.img"),
                metadataFile = File("/simulated/uv5r-local-edit.txt"),
                model = RadioModel.BAOFENG_UV5R,
                identity = identity(RadioModel.BAOFENG_UV5R, "Ver  BFB291", "BFB"),
                sha256 = "3333333333333333333333333333333333333333333333333333333333333333",
                size = 0x1948,
                name = "Local edit",
                protected = false,
                origin = BackupOrigin.CONFIGURATION_EDIT,
                savedAt = Instant.parse("2026-12-31T09:05:00Z"),
                lastReadAt = null,
                readCount = 0,
                sequence = 3L,
            ),
            StoredBackup(
                imageFile = File("/simulated/rt85-bench.img"),
                metadataFile = File("/simulated/rt85-bench.txt"),
                model = RadioModel.RETE_VIS_RT85,
                identity = identity(RadioModel.RETE_VIS_RT85, "UV88", "UV88"),
                sha256 = "4444444444444444444444444444444444444444444444444444444444444444",
                size = 0x22A0,
                name = "RT85 bench",
                protected = false,
                origin = BackupOrigin.RADIO_READ,
                savedAt = Instant.parse("2026-12-29T14:40:00Z"),
                lastReadAt = Instant.parse("2026-12-29T14:40:00Z"),
                readCount = 1,
                sequence = 4L,
            ),
            StoredBackup(
                imageFile = File("/simulated/legacy.img"),
                metadataFile = File("/simulated/legacy.txt"),
                model = RadioModel.BAOFENG_UV5R,
                identity = identity(RadioModel.BAOFENG_UV5R, "Ver  BFB291", "BFB"),
                sha256 = "5555555555555555555555555555555555555555555555555555555555555555",
                size = 0x1948,
                name = null,
                protected = true,
                origin = BackupOrigin.LEGACY_UNKNOWN,
                savedAt = Instant.parse("2026-12-28T08:00:00Z"),
                lastReadAt = Instant.parse("2026-12-28T08:00:00Z"),
                readCount = 0,
                sequence = 0L,
            ),
        )
    }

    private fun sampleSummary(): BackupSummary {
        val model = RadioModel.BAOFENG_UV5R
        return BackupSummary(
            model = model,
            modelName = model.displayName,
            firmwareLabel = "HN5RV011",
            baseType = "N5RV",
            size = 6472,
            sha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            imageFileName = "uv5r-simulated.img",
            metadataFileName = "uv5r-simulated.txt",
            directoryPath = "/simulated",
        )
    }

    private fun sampleBinding(): BackupSourceBinding {
        val summary = sampleSummary()
        return BackupSourceBinding(
            model = summary.model,
            firmwareLabel = summary.firmwareLabel,
            baseType = summary.baseType,
            size = summary.size,
            sha256 = summary.sha256,
            imageFileName = summary.imageFileName,
            metadataFileName = summary.metadataFileName,
            directoryPath = summary.directoryPath,
        )
    }

    private fun sampleDevice(permission: Boolean): UsbDeviceSummary = UsbDeviceSummary(
        deviceId = SIMULATED_DEVICE_ID,
        vendorId = 0x1a86,
        productId = 0x7523,
        productName = "Simulated USB serial cable",
        manufacturerName = null,
        driverName = "CH34x",
        portCount = 1,
        hasPermission = permission,
        interfaceSummary = null,
        endpointSummary = null,
    )

    companion object {
        private const val EXTRA_SCENARIO = "scenario"
        private const val SIMULATED_DEVICE_ID = 42
        private const val SCENARIO_DISCONNECTED = "disconnected"
        private const val SCENARIO_PERMISSION_REQUIRED = "permission-required"
        private const val SCENARIO_PERMISSION_DENIED = "permission-denied"
        private const val SCENARIO_DRAFT_DIRTY = "draft-dirty"
        private const val SCENARIO_DRAFT_RECOVERED = "draft-recovered"
        private const val SCENARIO_DRAFT_GUARD = "draft-guard"
        private const val SCENARIO_WRITE_PROGRESS = "write-progress"
        private const val SCENARIO_WRITE_RECOVERY = "write-recovery"
        private const val SCENARIO_RECOVERY_SOURCE_MISSING = "recovery-source-missing"
        private const val SCENARIO_RECOVERY_WRITE_CONFIRM = "recovery-write-confirm"
        private const val SCENARIO_RECOVERY_EXTERNAL_CONFIRM = "recovery-external-confirm"
        private const val SCENARIO_DRAFT_PERSIST_FAILED = "draft-persist-failed"
        private const val SCENARIO_DRAFT_UNRECOVERABLE = "draft-unrecoverable"
        private const val SCENARIO_READ_FAILED = "read-failed"
        private const val SCENARIO_WRITE_VERIFIED = "write-verified"
        private const val SCENARIO_GUIDE = "channels-guide"
        private const val SCENARIO_RT85 = "settings-rt85"
        private const val SCENARIO_CHANNELS_LIST = "channels-list"
        private const val SCENARIO_CHANNELS_FULL = "channels-full"
        private const val SCENARIO_CHANNEL_EDITOR = "channel-editor"
        private const val SCENARIO_CHANNEL_EDITOR_CONFLICT = "channel-editor-conflict"
        private const val SCENARIO_CHANNEL_EDITOR_INVALID_INPUT = "channel-editor-invalid-input"
        private const val SCENARIO_BACKUPS_LIST = "backups-list"
        private const val SCENARIO_BACKUPS_UNPROTECT = "backups-unprotect"
        private const val SCENARIO_BACKUPS_DELETE_CONFIRM = "backups-delete-confirm"
        private const val SCENARIO_BACKUPS_RENAME = "backups-rename"
        private const val SCENARIO_SIMPLEX_ASSISTANT_ENTRY = "simplex-assistant-entry"
        private const val SCENARIO_SIMPLEX_ASSISTANT = "simplex-assistant"
        private const val SCENARIO_SIMPLEX_ASSISTANT_UNAVAILABLE = "simplex-assistant-unavailable"
        private const val SCENARIO_SIMPLEX_ASSISTANT_EDITOR = "simplex-assistant-editor"
        private const val SCENARIO_SIMPLEX_ASSISTANT_UNAVAILABLE_EDITOR = "simplex-assistant-unavailable-editor"
        private const val SCENARIO_SIMPLEX_ASSISTANT_CONVERSION = "simplex-assistant-conversion"
        private const val SCENARIO_SIMPLEX_ASSISTANT_FULL = "simplex-assistant-full"
    }
}
