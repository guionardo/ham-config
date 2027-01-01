package org.hamconfig

import android.Manifest
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.hamconfig.diagnostics.DiagnosticsViewModel
import org.hamconfig.diagnostics.DraftDecision
import org.hamconfig.radio.StoredBackup
import org.hamconfig.ui.DiagnosticScreen
import org.hamconfig.ui.theme.HamConfigTheme
import org.hamconfig.usb.usbDeviceExtra

class MainActivity : ComponentActivity() {
    private val viewModel: DiagnosticsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleUsbIntent(intent)
        setContent {
            HamConfigTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val importCsvLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument(),
                ) { uri -> uri?.let(viewModel::importCsv) }
                val exportCsvLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("text/csv"),
                ) { uri -> uri?.let(viewModel::exportCsv) }
                var pendingBackupExport by remember { mutableStateOf<StoredBackup?>(null) }
                val exportBackupLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/zip"),
                ) { uri ->
                    val backup = pendingBackupExport
                    pendingBackupExport = null
                    if (uri != null && backup != null) {
                        viewModel.exportBackup(backup, uri)
                    }
                }
                val locationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions(),
                ) { results ->
                    if (results.values.any { it }) {
                        viewModel.refreshGridLocator()
                    } else {
                        viewModel.onGridLocatorPermissionDenied()
                    }
                }
                DiagnosticScreen(
                    state = uiState,
                    onRefresh = viewModel::refresh,
                    onSelectDevice = viewModel::selectDevice,
                    onSelectRadioModel = viewModel::selectRadioModel,
                    onRequestPermission = viewModel::requestPermission,
                    onCheckTransport = viewModel::checkTransport,
                    onLoopbackTest = viewModel::runLoopbackTest,
                    onReadRadio = viewModel::readRadioAndSaveBackup,
                    onWriteBackup = viewModel::requestWriteConfirmation,
                    onConfirmWrite = viewModel::confirmWrite,
                    onCancelWriteConfirmation = viewModel::cancelWriteConfirmation,
                    onResolveDraftDecision = viewModel::resolveDraftDecision,
                    onRetryDraftPersistence = viewModel::retryDraftPersistence,
                    onDiscardUnresolvedDraftJournal = viewModel::discardUnresolvedDraftJournal,
                    onRequestRecoveryWrite = viewModel::requestRecoveryWriteConfirmation,
                    onRequestRecoveryAcknowledgment = viewModel::requestRecoveryAcknowledgment,
                    onConfirmRecoveryWrite = viewModel::confirmRecoveryWrite,
                    onConfirmRecoveryAcknowledgment = viewModel::confirmRecoveryAcknowledgment,
                    onCancelRecoveryConfirmation = viewModel::cancelRecoveryConfirmation,
                    onImportCsv = {
                        importCsvLauncher.launch(
                            arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"),
                        )
                    },
                    onExportCsv = { exportCsvLauncher.launch("ham-config-channels.csv") },
                    onApplyConfiguration = viewModel::applyConfiguration,
                    onDiscardConfiguration = viewModel::discardConfigurationChanges,
                    onLoadBackup = viewModel::loadSavedBackup,
                    onRefreshBackups = viewModel::refreshSavedBackups,
                    onRequestCloseActiveImage = viewModel::requestCloseActiveImage,
                    onRenameBackup = viewModel::renameBackup,
                    onSetBackupProtected = viewModel::setBackupProtected,
                    onExportBackup = { backup ->
                        pendingBackupExport = backup
                        exportBackupLauncher.launch("${backup.imageFile.nameWithoutExtension}-backup.zip")
                    },
                    onDeleteBackups = viewModel::deleteBackups,
                    onOpenChannelEditor = viewModel::openChannelEditor,
                    onUpdateChannelEditorForm = viewModel::updateChannelEditorForm,
                    onCloseChannelEditor = viewModel::closeChannelEditor,
                    onSaveChannel = viewModel::saveChannel,
                    onSaveChannelDetailed = viewModel::saveChannelDetailed,
                    onApplySimplexPreview = viewModel::applySimplexPreview,
                    onDuplicateChannel = viewModel::duplicateChannel,
                    onDeleteChannel = viewModel::deleteChannel,
                    onUpdateSetting = viewModel::updateSetting,
                    onRefreshGridLocator = {
                        if (viewModel.hasLocationPermission()) {
                            viewModel.refreshGridLocator()
                        } else {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUsbIntent(intent)
    }

    private fun handleUsbIntent(intent: Intent?) {
        if (intent?.action != UsbManager.ACTION_USB_DEVICE_ATTACHED) return
        val device = intent.usbDeviceExtra() ?: return
        viewModel.onDeviceAttached(device.deviceId)
    }
}
