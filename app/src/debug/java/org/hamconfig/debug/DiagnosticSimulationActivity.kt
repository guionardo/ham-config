package org.hamconfig.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.hamconfig.R
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioSettingField
import org.hamconfig.diagnostics.BackupSummary
import org.hamconfig.diagnostics.CableReadiness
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
import org.hamconfig.radio.BackupSourceBinding
import org.hamconfig.radio.RadioModel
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
        val state = simulatedState(scenario)
        setContent {
            HamConfigTheme {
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
                    onRemoveBackups = {},
                    onUpdateChannel = {},
                    onDeleteChannel = {},
                    onUpdateSetting = { _, _ -> },
                    onRefreshGridLocator = {},
                )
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
    }
}
