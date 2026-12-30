package org.hamconfig.diagnostics

import android.Manifest
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.hamconfig.R
import org.hamconfig.config.ChirpCsv
import org.hamconfig.config.MaidenheadLocator
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioConfigurationCodecs
import org.hamconfig.config.RadioConfigurationException
import org.hamconfig.config.RadioConfigurationValidator
import org.hamconfig.radio.RadioBackupStore
import org.hamconfig.radio.RadioDriver
import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.RadioWritePhase
import org.hamconfig.radio.RadioWriteProgress
import org.hamconfig.radio.StoredBackup
import org.hamconfig.radio.rt85.Rt85Driver
import org.hamconfig.radio.uv5r.Uv5rDriver
import org.hamconfig.transport.ProbeOutcome
import org.hamconfig.transport.TransportProbe
import org.hamconfig.transport.UsbSerialTransport
import org.hamconfig.usb.UsbDeviceLister
import org.hamconfig.usb.UsbDeviceSummary
import org.hamconfig.usb.usbDeviceExtra
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

data class BackupSummary(
    val modelName: String,
    val firmwareLabel: String,
    val baseType: String,
    val size: Int,
    val sha256: String,
    val imageFileName: String,
    val metadataFileName: String,
    val directoryPath: String,
)

data class OperationProgress(
    val label: String,
    val completedBlocks: Int = 0,
    val totalBlocks: Int = 0,
)

data class DiagnosticUiState(
    val devices: List<UsbDeviceSummary> = emptyList(),
    val selectedDeviceId: Int? = null,
    val selectedRadioModel: RadioModel = RadioModel.BAOFENG_UV5R,
    val cableReadiness: CableReadiness = CableReadiness.DISCONNECTED,
    val operation: OperationState = OperationState(),
    val notice: StatusNotice? = null,
    val lastBackup: BackupSummary? = null,
    val savedBackups: List<StoredBackup> = emptyList(),
    val configuration: RadioConfiguration? = null,
    val configDirty: Boolean = false,
    val localImage: LocalImageState = LocalImageState(),
    val draftPrompt: DraftDecisionPrompt? = null,
    val writeConfirmation: WriteConfirmation? = null,
    val recoveryRequired: Boolean = false,
    val gridLocator: String? = null,
    val locating: Boolean = false,
    val locationPermissionGranted: Boolean = false,
    val simulated: Boolean = false,
) {
    val selectedDevice: UsbDeviceSummary?
        get() = devices.firstOrNull { it.deviceId == selectedDeviceId }

    val busy: Boolean
        get() = operation.isBusy

    val statusMessage: String?
        get() = if (operation.hasPriorityStatus) operation.message else notice?.message ?: operation.message

    val statusIsError: Boolean
        get() = if (operation.hasPriorityStatus) operation.error else notice?.error ?: false

    val progress: OperationProgress?
        get() = if (operation.isBusy) {
            OperationProgress(
                label = operation.message.orEmpty(),
                completedBlocks = operation.completedBlocks,
                totalBlocks = operation.totalBlocks,
            )
        } else {
            null
        }
}

private data class ReadOutcome(
    val image: RadioImage,
    val summary: BackupSummary,
    val configuration: RadioConfiguration,
)

private data class AppliedConfiguration(
    val image: RadioImage,
    val summary: BackupSummary,
)

private sealed interface PendingDraftAction {
    data class ReadRadio(val deviceId: Int, val model: RadioModel) : PendingDraftAction
    data class OpenBackup(val backup: StoredBackup) : PendingDraftAction
    data class ImportCsv(val uri: Uri) : PendingDraftAction
}

class DiagnosticsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val usbManager = app.getSystemService(Context.USB_SERVICE) as UsbManager
    private val deviceLister = UsbDeviceLister(usbManager)
    private val transportProbe = TransportProbe()
    private val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val uv5rDriver = Uv5rDriver()
    private val rt85Driver = Rt85Driver()
    private val drivers: Map<RadioModel, RadioDriver> = mapOf(
        RadioModel.BAOFENG_UV5R to uv5rDriver,
        RadioModel.RETE_VIS_RT85 to rt85Driver,
    )
    private val backupStore by lazy {
        val baseDirectory = app.getExternalFilesDir(null) ?: app.filesDir
        RadioBackupStore(File(baseDirectory, BACKUP_DIRECTORY))
    }
    private val draftJournalStore by lazy {
        DraftJournalStore(File(app.filesDir, DRAFT_JOURNAL_DIRECTORY))
    }
    private val writeIntentStore by lazy {
        WriteIntentStore(File(app.filesDir, WRITE_RECOVERY_DIRECTORY))
    }

    private val stateLock = Any()
    private var lastReadImage: RadioImage? = null
    private var operationCounter = 0L
    private var confirmationCounter = 0L
    private var draftActionCounter = 0L
    private var pendingDraftAction: PendingDraftAction? = null
    private var permissionPendingFor: Int? = null
    private var permissionDeniedFor: Int? = null

    private val _uiState = MutableStateFlow(DiagnosticUiState())
    val uiState: StateFlow<DiagnosticUiState> = _uiState.asStateFlow()

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> handlePermissionResult(intent)
                UsbManager.ACTION_USB_DEVICE_ATTACHED,
                UsbManager.ACTION_USB_DEVICE_DETACHED -> refresh()
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(app, usbReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        restoreWriteRecoveryState()
        restoreDraftJournal()
        refresh()
        refreshSavedBackups()
        if (hasLocationPermission()) {
            refreshGridLocator(showStatus = false)
        }
    }

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun restoreWriteRecoveryState() {
        if (!writeIntentStore.exists()) return
        val token = ++operationCounter
        _uiState.update { state ->
            state.copy(
                operation = OperationState(
                    phase = OperationPhase.RECOVERY_REQUIRED,
                    message = app.getString(R.string.msg_write_recovery_required),
                    token = token,
                    error = true,
                ),
                recoveryRequired = true,
            )
        }
    }

    private fun restoreDraftJournal() {
        if (!draftJournalStore.exists()) return
        val snapshot = runCatching { draftJournalStore.load() }.getOrNull()
        if (snapshot == null) {
            setNotice(app.getString(R.string.msg_draft_recovery_failed), isError = true)
            return
        }
        val entry = backupStore.verifySavedBackup(
            imageFileName = snapshot.source.imageFileName,
            expectedSha256 = snapshot.source.sha256,
            expectedModel = snapshot.source.model,
            expectedSize = snapshot.source.size,
        )
        if (entry == null) {
            setNotice(app.getString(R.string.msg_draft_recovery_source_invalid), isError = true)
            return
        }
        val image = runCatching { backupStore.loadSavedBackup(entry) }.getOrNull()
        if (image == null) {
            setNotice(app.getString(R.string.msg_draft_recovery_source_invalid), isError = true)
            return
        }
        lastReadImage = image
        val summary = entry.toSummary()
        _uiState.update { state ->
            state.copy(
                lastBackup = summary,
                configuration = snapshot.configuration,
                configDirty = true,
                localImage = LocalImageState(
                    hasSource = true,
                    hasDraft = true,
                    recoveredDraft = true,
                    sourceRevision = 1L,
                    sourceModel = image.model,
                    sourceSha256 = summary.sha256,
                    sourceFileName = summary.imageFileName,
                ),
                notice = StatusNotice(app.getString(R.string.msg_draft_recovered)),
            )
        }
    }

    private fun StoredBackup.toSummary(): BackupSummary = BackupSummary(
        modelName = identity.model.displayName,
        firmwareLabel = identity.firmwareLabel,
        baseType = identity.baseType,
        size = size,
        sha256 = sha256,
        imageFileName = imageFile.name,
        metadataFileName = metadataFile.name,
        directoryPath = imageFile.parentFile?.absolutePath.orEmpty(),
    )

    private fun beginOperation(
        phase: OperationPhase,
        message: String,
        totalBlocks: Int = 0,
    ): Long? = synchronized(stateLock) {
        val current = _uiState.value
        if (current.operation.isBusy) return null
        val token = ++operationCounter
        _uiState.update { state ->
            state.copy(
                operation = OperationTransitions.begin(phase, message, token, totalBlocks),
                notice = null,
                draftPrompt = null,
                writeConfirmation = null,
            )
        }
        token
    }

    private fun updateOperation(token: Long, transform: (OperationState) -> OperationState) {
        _uiState.update { state ->
            if (state.operation.token != token) state else state.copy(operation = transform(state.operation))
        }
    }

    private fun setNotice(message: String, isError: Boolean) {
        _uiState.update { it.copy(notice = StatusNotice(message, isError)) }
    }

    private fun setNoticePreservingOperation(message: String, isError: Boolean) {
        _uiState.update { state ->
            if (state.operation.hasPriorityStatus) state else state.copy(notice = StatusNotice(message, isError))
        }
    }

    private fun cableReadinessOf(state: DiagnosticUiState): CableReadiness =
        OperationalRules.cableReadiness(
            devices = state.devices,
            selectedDeviceId = state.selectedDeviceId,
            permissionPendingFor = permissionPendingFor,
            permissionDeniedFor = permissionDeniedFor,
        )

    private fun updateCableState(
        transform: (DiagnosticUiState) -> DiagnosticUiState,
        clearWriteConfirmation: Boolean = false,
    ) {
        _uiState.update { state ->
            val updated = transform(state)
            updated.copy(
                cableReadiness = cableReadinessOf(updated),
                writeConfirmation = if (clearWriteConfirmation) null else updated.writeConfirmation,
            )
        }
    }

    private fun clearWriteConfirmation() {
        _uiState.update { it.copy(writeConfirmation = null) }
    }

    private fun clearDraftJournal(): Boolean = try {
        draftJournalStore.clear()
        true
    } catch (error: Exception) {
        setNotice(
            app.getString(
                R.string.msg_draft_clear_failed,
                error.message ?: error.javaClass.simpleName,
            ),
            isError = true,
        )
        false
    }

    private fun clearDraftJournalForOperation(token: Long): Boolean {
        val error = runCatching { draftJournalStore.clear() }.exceptionOrNull() ?: return true
        val message = app.getString(
            R.string.msg_draft_clear_failed,
            error.message ?: error.javaClass.simpleName,
        )
        updateOperation(token) { current ->
            OperationTransitions.failed(current, token, message)
        }
        return false
    }

    private fun persistDraftSnapshot() {
        val state = _uiState.value
        val configuration = state.configuration ?: return
        val summary = state.lastBackup ?: return
        val source = DraftSource(
            model = configuration.model,
            firmwareLabel = summary.firmwareLabel,
            baseType = summary.baseType,
            size = summary.size,
            sha256 = summary.sha256,
            imageFileName = summary.imageFileName,
            metadataFileName = summary.metadataFileName,
            directoryPath = summary.directoryPath,
        )
        runCatching {
            draftJournalStore.save(DraftSnapshot(source, configuration))
        }.onFailure { error ->
            setNotice(
                app.getString(R.string.msg_draft_persist_failed, error.message ?: error.javaClass.simpleName),
                isError = true,
            )
        }
    }

    private fun promptIfDirty(action: PendingDraftAction, description: String): Boolean {
        if (!_uiState.value.configDirty) return false
        val id = ++draftActionCounter
        pendingDraftAction = action
        _uiState.update { state ->
            state.copy(
                draftPrompt = DraftDecisionPrompt(id, description),
                writeConfirmation = null,
            )
        }
        return true
    }

    fun resolveDraftDecision(decision: DraftDecision) {
        val prompt = _uiState.value.draftPrompt ?: return
        if (_uiState.value.operation.isBusy) return
        val action = pendingDraftAction
        pendingDraftAction = null
        _uiState.update { it.copy(draftPrompt = null) }
        when (decision) {
            DraftDecision.CANCEL -> setNotice(app.getString(R.string.msg_draft_kept), isError = false)
            DraftDecision.DISCARD_AND_CONTINUE -> {
                if (DraftDecisionRules.shouldContinue(decision, saveSucceeded = null)) {
                    action?.let { executePendingDraftAction(it) }
                }
            }
            DraftDecision.SAVE_DRAFT -> {
                viewModelScope.launch {
                    val saved = saveDraftOperation()
                    if (DraftDecisionRules.shouldContinue(decision, saveSucceeded = saved)) {
                        action?.let { executePendingDraftAction(it) }
                    }
                }
            }
        }
    }

    private fun executePendingDraftAction(action: PendingDraftAction) {
        when (action) {
            is PendingDraftAction.ReadRadio -> {
                _uiState.update { it.copy(selectedDeviceId = action.deviceId, selectedRadioModel = action.model) }
                updateCableState({ it }, clearWriteConfirmation = false)
                executeReadRadio(action.deviceId, action.model)
            }
            is PendingDraftAction.OpenBackup -> executeLoadSavedBackup(action.backup)
            is PendingDraftAction.ImportCsv -> executeImportCsv(action.uri)
        }
    }

    fun refreshGridLocator(showStatus: Boolean = true) {
        val granted = hasLocationPermission()
        if (!granted) {
            _uiState.update { it.copy(locationPermissionGranted = false) }
            if (showStatus) onGridLocatorPermissionDenied()
            return
        }
        if (_uiState.value.locating) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    locating = true,
                    locationPermissionGranted = true,
                )
            }
            if (showStatus) {
                setNoticePreservingOperation(app.getString(R.string.msg_grid_locating), isError = false)
            }
            val result = withContext(Dispatchers.IO) { runCatching { currentLocation() } }
            result.onSuccess { location ->
                if (location == null) {
                    _uiState.update { it.copy(locating = false, locationPermissionGranted = true) }
                    if (showStatus) {
                        setNoticePreservingOperation(app.getString(R.string.msg_grid_unavailable), isError = true)
                    }
                } else {
                    val grid = MaidenheadLocator.fromLatLon(location.latitude, location.longitude, 6)
                    _uiState.update {
                        it.copy(
                            locating = false,
                            locationPermissionGranted = true,
                            gridLocator = grid,
                        )
                    }
                    if (showStatus) {
                        setNoticePreservingOperation(app.getString(R.string.msg_grid_updated, grid), isError = false)
                    }
                }
            }.onFailure { error ->
                _uiState.update { it.copy(locating = false, locationPermissionGranted = true) }
                if (showStatus) {
                    setNoticePreservingOperation(
                        app.getString(
                            R.string.msg_grid_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        isError = true,
                    )
                }
            }
        }
    }

    fun onGridLocatorPermissionDenied() {
        _uiState.update { it.copy(locationPermissionGranted = false, locating = false) }
        setNoticePreservingOperation(app.getString(R.string.msg_grid_permission_denied), isError = true)
    }

    private suspend fun currentLocation(): Location? {
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
        ).filter { provider ->
            runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
        }
        for (provider in providers) {
            val location = withTimeoutOrNull(LOCATION_PROVIDER_TIMEOUT_MS) {
                requestSingleLocation(provider)
            }
            if (location != null) return location
        }
        return lastKnownLocation()
    }

    private suspend fun requestSingleLocation(provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val cancellation = CancellationSignal()
                continuation.invokeOnCancellation { cancellation.cancel() }
                try {
                    locationManager.getCurrentLocation(
                        provider,
                        cancellation,
                        ContextCompat.getMainExecutor(app),
                    ) { location ->
                        if (continuation.isActive) continuation.resume(location)
                    }
                } catch (_: SecurityException) {
                    if (continuation.isActive) continuation.resume(null)
                }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        locationManager.removeUpdates(this)
                        if (continuation.isActive) continuation.resume(location)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                    override fun onProviderEnabled(provider: String) = Unit
                    override fun onProviderDisabled(provider: String) = Unit
                }
                try {
                    locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    continuation.invokeOnCancellation { locationManager.removeUpdates(listener) }
                } catch (_: SecurityException) {
                    if (continuation.isActive) continuation.resume(null)
                } catch (_: IllegalArgumentException) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }

    private fun lastKnownLocation(): Location? = listOf(
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER,
    ).mapNotNull { provider ->
        runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
    }.maxByOrNull { it.time }

    fun refreshSavedBackups() {
        viewModelScope.launch {
            val backups = withContext(Dispatchers.IO) {
                runCatching { backupStore.listSavedBackups() }.getOrDefault(emptyList())
            }
            _uiState.update { it.copy(savedBackups = backups) }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { deviceLister.list() } }
            result.onSuccess { devices ->
                updateCableState(
                    transform = { state ->
                        val selected = state.selectedDeviceId
                            ?.takeIf { id -> devices.any { it.deviceId == id } }
                            ?: devices.firstOrNull { it.driverName != null }?.deviceId
                            ?: devices.firstOrNull()?.deviceId
                        state.copy(
                            devices = devices,
                            selectedDeviceId = selected,
                        )
                    },
                    clearWriteConfirmation = true,
                )
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        devices = emptyList(),
                        selectedDeviceId = null,
                        cableReadiness = CableReadiness.DISCONNECTED,
                        writeConfirmation = null,
                        notice = StatusNotice(
                            app.getString(
                                R.string.msg_list_failed,
                                error.message ?: error.javaClass.simpleName,
                            ),
                            error = true,
                        ),
                    )
                }
            }
        }
    }

    fun selectDevice(deviceId: Int) {
        updateCableState(
            transform = { state ->
                if (state.selectedDeviceId == deviceId) state
                else state.copy(selectedDeviceId = deviceId, notice = null)
            },
            clearWriteConfirmation = true,
        )
    }

    fun selectRadioModel(model: RadioModel) {
        if (_uiState.value.operation.isBusy || _uiState.value.selectedRadioModel == model) return
        updateCableState(
            transform = { state ->
                state.copy(selectedRadioModel = model, notice = null)
            },
            clearWriteConfirmation = true,
        )
    }

    fun onDeviceAttached(deviceId: Int) {
        permissionPendingFor = null
        permissionDeniedFor = null
        updateCableState(
            transform = { it.copy(selectedDeviceId = deviceId, notice = null) },
            clearWriteConfirmation = true,
        )
        refresh()
        requestPermission(deviceId)
    }

    fun requestPermission(deviceId: Int) {
        val device = usbManager.deviceList.values.firstOrNull { it.deviceId == deviceId } ?: return
        if (usbManager.hasPermission(device)) {
            permissionPendingFor = null
            permissionDeniedFor = null
            setNotice(app.getString(R.string.msg_permission_granted), isError = false)
            refresh()
            return
        }
        permissionPendingFor = deviceId
        permissionDeniedFor = null
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(app.packageName)
        val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        val pendingIntent = PendingIntent.getBroadcast(
            app,
            deviceId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag,
        )
        usbManager.requestPermission(device, pendingIntent)
        updateCableState(
            transform = { it.copy(notice = StatusNotice(app.getString(R.string.msg_waiting_permission))) },
            clearWriteConfirmation = true,
        )
    }

    fun checkTransport() {
        val device = selectedDeviceReadyForTransport() ?: return
        val token = beginOperation(
            OperationPhase.CHECKING_TRANSPORT,
            app.getString(R.string.msg_opening_port, device.driverName),
        ) ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val port = deviceLister.findPort(device.deviceId)
                        ?: throw IOException(app.getString(R.string.msg_no_port))
                    val transport = UsbSerialTransport(port, usbManager)
                    try {
                        transport.open()
                        app.getString(R.string.msg_port_opened, device.driverName, transport.description)
                    } finally {
                        runCatching { transport.close() }
                    }
                }
            }
            result.onSuccess { message ->
                _uiState.update { state ->
                    if (state.operation.token != token) state else state.copy(
                        operation = OperationState(),
                        notice = StatusNotice(message),
                        writeConfirmation = null,
                    )
                }
                refresh()
            }.onFailure { error ->
                updateOperation(token) {
                    OperationTransitions.failed(
                        it,
                        token,
                        app.getString(
                            R.string.msg_port_open_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    fun runLoopbackTest() {
        val device = selectedDeviceReadyForTransport() ?: return
        val token = beginOperation(
            OperationPhase.LOOPBACK,
            app.getString(R.string.msg_probe_running),
        ) ?: return
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val port = deviceLister.findPort(device.deviceId)
                if (port == null) {
                    ProbeOutcome.Failed(app.getString(R.string.msg_no_port))
                } else {
                    transportProbe.runLoopback(UsbSerialTransport(port, usbManager))
                }
            }
            val (message, isError) = when (outcome) {
                is ProbeOutcome.LoopbackVerified ->
                    app.getString(R.string.msg_loopback_ok, outcome.payloadHex) to false
                is ProbeOutcome.LoopbackMismatch ->
                    app.getString(
                        R.string.msg_loopback_mismatch,
                        outcome.expectedHex,
                        outcome.actualHex,
                    ) to true
                is ProbeOutcome.NoResponse ->
                    app.getString(R.string.msg_loopback_no_response) to true
                is ProbeOutcome.Failed ->
                    app.getString(R.string.msg_loopback_failed, outcome.message) to true
            }
            _uiState.update { state ->
                if (state.operation.token != token) state else state.copy(
                    operation = if (isError) {
                        OperationTransitions.failed(state.operation, token, message)
                    } else {
                        OperationState()
                    },
                    notice = if (isError) null else StatusNotice(message),
                )
            }
        }
    }

    fun readRadioAndSaveBackup() {
        val device = selectedDeviceReadyForTransport() ?: return
        if (_uiState.value.operation.isBusy) return
        val model = _uiState.value.selectedRadioModel
        val description = app.getString(R.string.draft_prompt_read)
        if (promptIfDirty(PendingDraftAction.ReadRadio(device.deviceId, model), description)) return
        executeReadRadio(device.deviceId, model)
    }

    private fun executeReadRadio(deviceId: Int, model: RadioModel) {
        val device = _uiState.value.devices.firstOrNull { it.deviceId == deviceId }
            ?: run {
                setNotice(app.getString(R.string.msg_no_device_selected), isError = true)
                return
            }
        if (!device.hasPermission || device.driverName == null || device.portCount <= 0) {
            updateCableState({ it }, clearWriteConfirmation = true)
            setNotice(
                transportBlockMessage(device) ?: app.getString(R.string.msg_permission_needed),
                isError = true,
            )
            return
        }
        val driver = driverFor(model)
        val token = beginOperation(
            OperationPhase.READING,
            app.getString(R.string.msg_radio_reading, driver.model.displayName),
        ) ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val port = deviceLister.findPort(deviceId)
                        ?: throw IOException(app.getString(R.string.msg_no_port))
                    val image = driver.read(UsbSerialTransport(port, usbManager, driver.baudRate))
                    val saved = backupStore.save(image)
                    val configuration = RadioConfigurationCodecs.forModel(image.model).decode(image)
                    ReadOutcome(
                        image = image,
                        summary = BackupSummary(
                            modelName = image.identity.model.displayName,
                            firmwareLabel = image.identity.firmwareLabel,
                            baseType = image.identity.baseType,
                            size = image.size,
                            sha256 = saved.sha256,
                            imageFileName = saved.imageFile.name,
                            metadataFileName = saved.metadataFile.name,
                            directoryPath = saved.imageFile.parentFile?.absolutePath.orEmpty(),
                        ),
                        configuration = configuration,
                    )
                }
            }
            result.onSuccess { outcome ->
                if (!clearDraftJournalForOperation(token)) {
                    return@onSuccess
                }
                lastReadImage = outcome.image
                val revision = _uiState.value.localImage.sourceRevision + 1L
                _uiState.update { state ->
                    if (state.operation.token != token) state else state.copy(
                        operation = OperationState(),
                        notice = StatusNotice(
                            app.getString(
                                R.string.msg_radio_read_ok,
                                outcome.summary.modelName,
                                outcome.summary.firmwareLabel,
                                outcome.summary.size,
                                outcome.summary.sha256,
                            ),
                        ),
                        lastBackup = outcome.summary,
                        configuration = outcome.configuration,
                        configDirty = false,
                        localImage = LocalImageState(
                            hasSource = true,
                            sourceRevision = revision,
                            sourceModel = outcome.image.model,
                            sourceSha256 = outcome.summary.sha256,
                            sourceFileName = outcome.summary.imageFileName,
                        ),
                        writeConfirmation = null,
                    )
                }
                refreshSavedBackups()
            }.onFailure { error ->
                updateOperation(token) {
                    OperationTransitions.failed(
                        it,
                        token,
                        app.getString(
                            R.string.msg_radio_read_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    fun requestWriteConfirmation() {
        val state = _uiState.value
        val reason = OperationalRules.canRequestWrite(writeEligibility(state))
        if (reason != null) {
            setNotice(writeBlockMessage(reason), isError = true)
            return
        }
        val summary = state.lastBackup ?: return
        val device = state.selectedDevice ?: return
        val id = ++confirmationCounter
        _uiState.update {
            it.copy(
                writeConfirmation = WriteConfirmation(
                    id = id,
                    deviceId = device.deviceId,
                    model = state.selectedRadioModel,
                    imageSha256 = summary.sha256,
                    imageFileName = summary.imageFileName,
                    firmwareLabel = summary.firmwareLabel,
                    sourceRevision = state.localImage.sourceRevision,
                ),
                notice = null,
            )
        }
    }

    fun cancelWriteConfirmation() {
        if (_uiState.value.operation.isBusy) return
        clearWriteConfirmation()
    }

    fun confirmWrite(confirmationId: Long) {
        val state = _uiState.value
        val confirmation = state.writeConfirmation?.takeIf { it.id == confirmationId }
        if (confirmation == null) {
            setNotice(app.getString(R.string.msg_write_confirmation_stale), isError = true)
            return
        }
        val image = lastReadImage
        val reason = OperationalRules.canExecuteWrite(confirmation, writeEligibility(state))
        if (image == null || reason != null) {
            clearWriteConfirmation()
            setNotice(
                if (image == null) app.getString(R.string.msg_write_no_backup)
                else writeBlockMessage(reason ?: WriteBlockReason.STALE_CONFIRMATION),
                isError = true,
            )
            return
        }
        val driver = driverFor(image.model)
        val token = beginOperation(
            OperationPhase.PREPARING_WRITE,
            app.getString(R.string.msg_write_preparing),
        ) ?: return
        viewModelScope.launch {
            val freshReason = OperationalRules.canExecuteWrite(
                confirmation,
                writeEligibility(_uiState.value, treatOperationAsIdle = true),
            )
            if (freshReason != null) {
                updateOperation(token) {
                    OperationTransitions.failed(it, token, writeBlockMessage(freshReason))
                }
                return@launch
            }
            try {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        if (image.sha256 != confirmation.imageSha256) {
                            throw RadioException(writeBlockMessage(WriteBlockReason.STALE_CONFIRMATION))
                        }
                        val transportReason = OperationalRules.canExecuteWrite(
                            confirmation,
                            writeEligibility(_uiState.value, treatOperationAsIdle = true),
                        )
                        if (transportReason != null) {
                            throw RadioException(writeBlockMessage(transportReason))
                        }
                        val port = deviceLister.findPort(confirmation.deviceId)
                            ?: throw IOException(app.getString(R.string.msg_no_port))
                        if (!usbManager.hasPermission(port.device)) {
                            throw IOException(app.getString(R.string.msg_permission_needed))
                        }
                        writeIntentStore.save(
                            sourceSha256 = confirmation.imageSha256,
                            imageFileName = confirmation.imageFileName,
                            model = confirmation.model,
                            deviceId = confirmation.deviceId,
                        )
                        val verified = driver.write(
                            transport = UsbSerialTransport(port, usbManager, driver.baudRate),
                            image = image,
                        ) { progress ->
                            val operationProgress = progress.toOperationProgress()
                            updateOperation(token) { current ->
                                OperationTransitions.progress(
                                    current = current,
                                    token = token,
                                    phase = operationProgress.phase,
                                    message = operationProgress.label,
                                    completedBlocks = operationProgress.completedBlocks,
                                    totalBlocks = operationProgress.totalBlocks,
                                )
                            }
                        }
                        if (!verified.bytes.contentEquals(image.bytes)) {
                            throw RadioException(
                                "Read-back image did not match the source backup. " +
                                    "Restore the known-good backup before relying on the radio.",
                            )
                        }
                        writeIntentStore.clear()
                        verified
                    }
                }
                result.onSuccess { verified ->
                    _uiState.update { state ->
                        if (state.operation.token != token) state else state.copy(
                            operation = OperationTransitions.verified(
                                state.operation,
                                token,
                                app.getString(
                                    R.string.msg_write_verified,
                                    verified.identity.model.displayName,
                                    verified.identity.firmwareLabel,
                                    verified.size,
                                    verified.sha256,
                                ),
                            ),
                            recoveryRequired = false,
                            notice = null,
                        )
                    }
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    val mayHaveWritten = writeIntentStore.exists()
                    _uiState.update { state ->
                        if (state.operation.token != token) state else state.copy(
                            operation = OperationTransitions.failed(
                                state.operation,
                                token,
                                app.getString(
                                    if (mayHaveWritten) {
                                        R.string.msg_write_failed_recovery
                                    } else {
                                        R.string.msg_write_failed_keep_original
                                    },
                                    error.message ?: error.javaClass.simpleName,
                                ),
                                recoveryRequired = mayHaveWritten,
                            ),
                            recoveryRequired = mayHaveWritten,
                            notice = null,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                val mayHaveWritten = writeIntentStore.exists()
                _uiState.update { state ->
                    state.copy(
                        operation = OperationTransitions.failed(
                            state.operation,
                            token,
                            if (mayHaveWritten) {
                                app.getString(R.string.msg_write_recovery_required)
                            } else {
                                app.getString(R.string.msg_write_failed_keep_original, "cancelled")
                            },
                            recoveryRequired = mayHaveWritten,
                        ),
                        recoveryRequired = mayHaveWritten,
                    )
                }
                throw cancelled
            }
        }
    }

    fun clearRecoveryWarning() {
        if (_uiState.value.operation.isBusy) return
        if (lastReadImage == null) {
            setNotice(app.getString(R.string.msg_recovery_source_required), isError = true)
            return
        }
        runCatching { writeIntentStore.clear() }.onFailure { error ->
            setNotice(
                app.getString(
                    R.string.msg_recovery_clear_failed,
                    error.message ?: error.javaClass.simpleName,
                ),
                isError = true,
            )
            return
        }
        _uiState.update { state ->
            state.copy(
                recoveryRequired = false,
                operation = OperationState(),
                notice = StatusNotice(app.getString(R.string.msg_recovery_cleared)),
                writeConfirmation = null,
            )
        }
    }

    fun loadSavedBackup(backup: StoredBackup) {
        if (_uiState.value.operation.isBusy) return
        val description = app.getString(R.string.draft_prompt_open_backup, backup.imageFile.name)
        if (promptIfDirty(PendingDraftAction.OpenBackup(backup), description)) return
        executeLoadSavedBackup(backup)
    }

    private fun executeLoadSavedBackup(backup: StoredBackup) {
        val token = beginOperation(
            OperationPhase.OPENING_BACKUP,
            app.getString(R.string.msg_backup_loading),
        ) ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val image = backupStore.loadSavedBackup(backup)
                    val configuration = RadioConfigurationCodecs.forModel(image.model).decode(image)
                    image to configuration
                }
            }
            result.onSuccess { (image, configuration) ->
                if (!clearDraftJournalForOperation(token)) {
                    return@onSuccess
                }
                lastReadImage = image
                val summary = backup.toSummary()
                val revision = _uiState.value.localImage.sourceRevision + 1L
                _uiState.update { state ->
                    if (state.operation.token != token) state else state.copy(
                        operation = OperationState(),
                        lastBackup = summary,
                        configuration = configuration,
                        configDirty = false,
                        localImage = LocalImageState(
                            hasSource = true,
                            sourceRevision = revision,
                            sourceModel = image.model,
                            sourceSha256 = summary.sha256,
                            sourceFileName = summary.imageFileName,
                        ),
                        notice = StatusNotice(
                            app.getString(R.string.msg_backup_loaded, backup.imageFile.name),
                        ),
                        writeConfirmation = null,
                    )
                }
            }.onFailure { error ->
                updateOperation(token) {
                    OperationTransitions.failed(
                        it,
                        token,
                        app.getString(
                            R.string.msg_backup_load_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    fun updateChannel(channel: RadioChannel) {
        val state = _uiState.value
        val configuration = state.configuration ?: run {
            setNotice(app.getString(R.string.msg_config_no_radio), isError = true)
            return
        }
        if (state.operation.isBusy) return
        val channels = configuration.channels
            .filterNot { it.location == channel.location }
            .plus(channel)
            .sortedBy { it.location }
        _uiState.update {
            it.copy(
                configuration = configuration.copy(channels = channels),
                configDirty = true,
                localImage = it.localImage.copy(hasSource = true, hasDraft = true, recoveredDraft = false),
                writeConfirmation = null,
            )
        }
        persistDraftSnapshot()
    }

    fun deleteChannel(location: Int) {
        val state = _uiState.value
        val configuration = state.configuration ?: return
        if (state.operation.isBusy) return
        _uiState.update {
            it.copy(
                configuration = configuration.copy(
                    channels = configuration.channels.filterNot { channel -> channel.location == location },
                ),
                configDirty = true,
                localImage = it.localImage.copy(hasSource = true, hasDraft = true, recoveredDraft = false),
                writeConfirmation = null,
            )
        }
        persistDraftSnapshot()
    }

    fun updateSetting(id: String, value: Int) {
        val state = _uiState.value
        val configuration = state.configuration ?: return
        if (state.operation.isBusy) return
        val settings = configuration.settings.map { setting ->
            if (setting.id == id) setting.copy(value = value) else setting
        }
        _uiState.update {
            it.copy(
                configuration = configuration.copy(settings = settings),
                configDirty = true,
                localImage = it.localImage.copy(hasSource = true, hasDraft = true, recoveredDraft = false),
                writeConfirmation = null,
            )
        }
        persistDraftSnapshot()
    }

    fun applyConfiguration() {
        if (_uiState.value.operation.isBusy) return
        viewModelScope.launch {
            saveDraftOperation()
        }
    }

    private suspend fun saveDraftOperation(): Boolean {
        val state = _uiState.value
        val image = lastReadImage
        val configuration = state.configuration
        if (image == null || configuration == null) {
            setNotice(app.getString(R.string.msg_config_no_radio), isError = true)
            return false
        }
        val token = beginOperation(
            OperationPhase.APPLYING_DRAFT,
            app.getString(R.string.msg_config_applying),
        ) ?: return false
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val codec = RadioConfigurationCodecs.forModel(image.model)
                val updated = codec.encode(image, configuration)
                val saved = backupStore.save(updated)
                AppliedConfiguration(
                    image = updated,
                    summary = BackupSummary(
                        modelName = updated.identity.model.displayName,
                        firmwareLabel = updated.identity.firmwareLabel,
                        baseType = updated.identity.baseType,
                        size = updated.size,
                        sha256 = saved.sha256,
                        imageFileName = saved.imageFile.name,
                        metadataFileName = saved.metadataFile.name,
                        directoryPath = saved.imageFile.parentFile?.absolutePath.orEmpty(),
                    ),
                )
            }
        }
        return result.fold(
            onSuccess = { applied ->
                if (!clearDraftJournalForOperation(token)) {
                    return@fold false
                }
                lastReadImage = applied.image
                val revision = _uiState.value.localImage.sourceRevision + 1L
                _uiState.update { current ->
                    if (current.operation.token != token) current else current.copy(
                        operation = OperationState(),
                        configDirty = false,
                        lastBackup = applied.summary,
                        localImage = LocalImageState(
                            hasSource = true,
                            sourceRevision = revision,
                            sourceModel = applied.image.model,
                            sourceSha256 = applied.summary.sha256,
                            sourceFileName = applied.summary.imageFileName,
                        ),
                        notice = StatusNotice(
                            app.getString(
                                R.string.msg_config_applied,
                                applied.summary.imageFileName,
                                applied.summary.size,
                                applied.summary.sha256,
                            ),
                        ),
                        writeConfirmation = null,
                    )
                }
                refreshSavedBackups()
                true
            },
            onFailure = { error ->
                updateOperation(token) {
                    OperationTransitions.failed(
                        it,
                        token,
                        app.getString(
                            R.string.msg_config_invalid,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
                false
            },
        )
    }

    fun discardConfigurationChanges() {
        val image = lastReadImage ?: return
        if (_uiState.value.operation.isBusy) return
        val configuration = runCatching {
            RadioConfigurationCodecs.forModel(image.model).decode(image)
        }.getOrNull() ?: return
        if (!clearDraftJournal()) return
        _uiState.update {
            it.copy(
                configuration = configuration,
                configDirty = false,
                localImage = it.localImage.copy(hasSource = true, hasDraft = false, recoveredDraft = false),
                notice = StatusNotice(app.getString(R.string.msg_config_discarded)),
                operation = OperationState(),
                writeConfirmation = null,
            )
        }
    }

    fun importCsv(uri: Uri) {
        val state = _uiState.value
        if (state.configuration == null) {
            setNotice(app.getString(R.string.msg_config_no_radio), isError = true)
            return
        }
        if (state.operation.isBusy) return
        if (promptIfDirty(PendingDraftAction.ImportCsv(uri), app.getString(R.string.draft_prompt_import_csv))) return
        executeImportCsv(uri)
    }

    private fun executeImportCsv(uri: Uri) {
        val configuration = _uiState.value.configuration ?: return
        val token = beginOperation(
            OperationPhase.IMPORTING_CSV,
            app.getString(R.string.msg_csv_importing),
        ) ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = app.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: throw IOException("Could not open the selected CSV file.")
                    val channels = ChirpCsv.parse(text, configuration.capabilities)
                    configuration.copy(channels = channels)
                }
            }
            result.onSuccess { imported ->
                _uiState.update { state ->
                    if (state.operation.token != token) state else state.copy(
                        operation = OperationState(),
                        configuration = imported,
                        configDirty = true,
                        localImage = state.localImage.copy(hasSource = true, hasDraft = true, recoveredDraft = false),
                        notice = StatusNotice(
                            app.getString(R.string.msg_csv_imported, imported.channels.size),
                        ),
                        writeConfirmation = null,
                    )
                }
                persistDraftSnapshot()
            }.onFailure { error ->
                updateOperation(token) {
                    OperationTransitions.failed(
                        it,
                        token,
                        app.getString(
                            R.string.msg_csv_import_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    fun exportCsv(uri: Uri) {
        val configuration = _uiState.value.configuration ?: run {
            setNotice(app.getString(R.string.msg_config_no_radio), isError = true)
            return
        }
        if (_uiState.value.operation.isBusy) return
        val token = beginOperation(
            OperationPhase.EXPORTING_CSV,
            app.getString(R.string.msg_csv_exporting),
        ) ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val issues = RadioConfigurationValidator.validate(configuration)
                    if (issues.isNotEmpty()) throw RadioConfigurationException(issues)
                    val csv = ChirpCsv.export(configuration)
                    app.contentResolver.openOutputStream(uri, "wt")
                        ?.bufferedWriter(Charsets.UTF_8)
                        ?.use { it.write(csv) }
                        ?: throw IOException("Could not open the selected export file.")
                    configuration.channels.size
                }
            }
            result.onSuccess { count ->
                _uiState.update { state ->
                    if (state.operation.token != token) state else state.copy(
                        operation = OperationState(),
                        notice = StatusNotice(app.getString(R.string.msg_csv_exported, count)),
                    )
                }
            }.onFailure { error ->
                updateOperation(token) {
                    OperationTransitions.failed(
                        it,
                        token,
                        app.getString(
                            R.string.msg_csv_export_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    fun deleteBackups(backups: List<StoredBackup>) {
        if (backups.isEmpty()) return
        if (_uiState.value.operation.isBusy) {
            setNotice(app.getString(R.string.msg_operation_in_progress), isError = true)
            return
        }
        val state = _uiState.value
        val recoverySource = if (state.recoveryRequired) {
            val marker = runCatching { writeIntentStore.load() }.getOrNull()
            val source = marker?.get("image")
            if (source == null) {
                setNotice(app.getString(R.string.msg_backup_protected), isError = true)
                return
            }
            source
        } else {
            null
        }
        val blocked = backups.any { backup ->
            !OperationalRules.canDeleteBackup(
                imageFileName = backup.imageFile.name,
                activeSourceFileName = state.lastBackup?.imageFileName,
                hasDraft = state.configDirty || state.localImage.hasDraft,
                recoveryRequired = state.recoveryRequired,
                recoverySourceFileName = recoverySource,
            )
        }
        if (blocked) {
            setNotice(app.getString(R.string.msg_backup_protected), isError = true)
            return
        }
        val token = beginOperation(
            OperationPhase.DELETING_BACKUPS,
            app.getString(R.string.msg_backups_removing),
        ) ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    backups.forEach { backup -> backupStore.deleteSavedBackup(backup) }
                    backups.size to backupStore.listSavedBackups()
                }
            }
            result.onSuccess { (removed, remaining) ->
                _uiState.update { state ->
                    if (state.operation.token != token) state else state.copy(
                        operation = OperationState(),
                        savedBackups = remaining,
                        notice = StatusNotice(app.getString(R.string.msg_backups_removed, removed)),
                    )
                }
            }.onFailure { error ->
                updateOperation(token) {
                    OperationTransitions.failed(
                        it,
                        token,
                        app.getString(
                            R.string.msg_backups_remove_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    private data class OperationProgressUpdate(
        val phase: OperationPhase,
        val label: String,
        val completedBlocks: Int = 0,
        val totalBlocks: Int = 0,
    )

    private fun RadioWriteProgress.toOperationProgress(): OperationProgressUpdate = when (phase) {
        RadioWritePhase.PREPARING -> OperationProgressUpdate(
            OperationPhase.PREPARING_WRITE,
            app.getString(R.string.msg_write_preparing),
        )
        RadioWritePhase.WRITING -> OperationProgressUpdate(
            OperationPhase.WRITING,
            app.getString(R.string.msg_write_progress, completedBlocks, totalBlocks),
            completedBlocks,
            totalBlocks,
        )
        RadioWritePhase.VERIFYING -> OperationProgressUpdate(
            OperationPhase.VERIFYING,
            app.getString(R.string.msg_write_verifying),
        )
        RadioWritePhase.DONE -> OperationProgressUpdate(
            OperationPhase.VERIFYING,
            app.getString(R.string.msg_write_done),
        )
    }

    private fun driverFor(model: RadioModel): RadioDriver =
        drivers[model] ?: throw RadioException("Unsupported radio model: ${model.displayName}")

    private fun selectedDeviceReadyForTransport(): UsbDeviceSummary? {
        val device = _uiState.value.selectedDevice
        if (device == null) {
            setNotice(app.getString(R.string.msg_no_device_selected), isError = true)
            return null
        }
        val blockMessage = transportBlockMessage(device)
        if (blockMessage != null) {
            setNotice(blockMessage, isError = true)
            return null
        }
        return device
    }

    private fun transportBlockMessage(device: UsbDeviceSummary): String? = when {
        !device.hasPermission -> app.getString(R.string.msg_permission_needed)
        device.driverName == null -> app.getString(R.string.msg_no_driver)
        device.portCount <= 0 -> app.getString(R.string.msg_no_port)
        else -> null
    }

    private fun writeEligibility(
        state: DiagnosticUiState,
        treatOperationAsIdle: Boolean = false,
    ): WriteEligibilityInput {
        val image = lastReadImage
        val device = state.selectedDevice
        return WriteEligibilityInput(
            busy = if (treatOperationAsIdle) false else state.operation.isBusy,
            hasSource = image != null && state.lastBackup != null,
            dirtyDraft = state.configDirty,
            recoveryRequired = state.recoveryRequired || state.operation.isRecoveryRequired,
            selectedModel = state.selectedRadioModel,
            imageModel = image?.model,
            imageSha256 = state.lastBackup?.sha256,
            sourceRevision = state.localImage.sourceRevision,
            device = device,
            portAvailable = device?.let { it.portCount > 0 } ?: false,
        )
    }

    private fun writeBlockMessage(reason: WriteBlockReason): String = when (reason) {
        WriteBlockReason.NO_SOURCE -> app.getString(R.string.msg_write_no_backup)
        WriteBlockReason.DIRTY_DRAFT -> app.getString(R.string.msg_config_apply_before_write)
        WriteBlockReason.RECOVERY_REQUIRED -> app.getString(R.string.msg_write_recovery_required)
        WriteBlockReason.NO_DEVICE -> app.getString(R.string.msg_no_device_selected)
        WriteBlockReason.PERMISSION_REQUIRED -> app.getString(R.string.msg_permission_needed)
        WriteBlockReason.UNSUPPORTED_DRIVER -> app.getString(R.string.msg_no_driver)
        WriteBlockReason.NO_PORT -> app.getString(R.string.msg_no_port)
        WriteBlockReason.MODEL_MISMATCH -> app.getString(R.string.msg_write_model_mismatch)
        WriteBlockReason.BUSY -> app.getString(R.string.msg_operation_in_progress)
        WriteBlockReason.STALE_CONFIRMATION -> app.getString(R.string.msg_write_confirmation_stale)
    }

    private fun handlePermissionResult(intent: Intent) {
        val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
        val deviceId = intent.usbDeviceExtra()?.deviceId
        permissionPendingFor = null
        if (granted) {
            permissionDeniedFor = null
            updateCableState(
                transform = {
                    it.copy(
                        selectedDeviceId = deviceId ?: it.selectedDeviceId,
                        notice = StatusNotice(app.getString(R.string.msg_permission_granted)),
                    )
                },
                clearWriteConfirmation = true,
            )
        } else {
            if (deviceId != null) permissionDeniedFor = deviceId
            updateCableState(
                transform = { it.copy(notice = StatusNotice(app.getString(R.string.msg_permission_denied), error = true)) },
                clearWriteConfirmation = true,
            )
        }
        refresh()
    }

    override fun onCleared() {
        runCatching { app.unregisterReceiver(usbReceiver) }
        super.onCleared()
    }

    companion object {
        const val ACTION_USB_PERMISSION = "org.hamconfig.action.USB_PERMISSION"
        private const val BACKUP_DIRECTORY = "backups"
        private const val DRAFT_JOURNAL_DIRECTORY = "draft-journal"
        private const val WRITE_RECOVERY_DIRECTORY = "write-recovery"
        private const val LOCATION_PROVIDER_TIMEOUT_MS = 4_000L
    }
}
