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
import org.hamconfig.config.ChannelEditorForm
import org.hamconfig.config.ChannelListRules
import org.hamconfig.config.ChannelSaveOutcome
import org.hamconfig.config.ChirpCsv
import org.hamconfig.config.MaidenheadLocator
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioConfigurationCodecs
import org.hamconfig.config.RadioConfigurationException
import org.hamconfig.config.RadioConfigurationValidator
import org.hamconfig.config.withSettingValue
import org.hamconfig.radio.BackupSourceBinding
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
    val model: RadioModel,
    val modelName: String,
    val firmwareLabel: String,
    val baseType: String,
    val size: Int,
    val sha256: String,
    val imageFileName: String,
    val metadataFileName: String,
    val directoryPath: String,
) {
    fun toSourceBinding(): BackupSourceBinding = BackupSourceBinding(
        model = model,
        firmwareLabel = firmwareLabel,
        baseType = baseType,
        size = size,
        sha256 = sha256,
        imageFileName = imageFileName,
        metadataFileName = metadataFileName,
        directoryPath = directoryPath,
    )
}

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
    val recovery: RecoveryRequirement? = null,
    val recoveryConfirmation: RecoveryConfirmation? = null,
    val draftPersistenceError: String? = null,
    val draftRecoveryIssue: DraftJournalIssue? = null,
    val channelEditor: ChannelEditorSession? = null,
    val gridLocator: String? = null,
    val locating: Boolean = false,
    val locationPermissionGranted: Boolean = false,
    val simulated: Boolean = false,
) {
    val selectedDevice: UsbDeviceSummary?
        get() = devices.firstOrNull { it.deviceId == selectedDeviceId }

    val recoveryRequired: Boolean
        get() = recovery != null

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
    data object CloseActiveImage : PendingDraftAction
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
    private val draftJournalCoordinator by lazy {
        DraftJournalCoordinator(draftJournalStore, backupStore)
    }
    private val writeOrchestrator by lazy {
        WriteOrchestrator(backupStore, writeIntentStore, drivers)
    }
    private val recoveryCoordinator by lazy {
        RecoveryCoordinator(backupStore, writeIntentStore, writeOrchestrator)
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
        val requirement = recoveryCoordinator.loadRequirement() ?: return
        _uiState.update { state -> state.copy(recovery = requirement) }
    }

    private fun restoreDraftJournal() {
        when (val outcome = draftJournalCoordinator.restore()) {
            DraftRestoreOutcome.Empty -> Unit
            is DraftRestoreOutcome.Restored -> {
                lastReadImage = outcome.image
                val summary = outcome.entry.toSummary()
                _uiState.update { state ->
                    state.copy(
                        lastBackup = summary,
                        configuration = outcome.snapshot.configuration,
                        configDirty = true,
                        localImage = LocalImageState(
                            hasSource = true,
                            hasDraft = true,
                            recoveredDraft = true,
                            sourceRevision = 1L,
                            sourceModel = outcome.image.model,
                            sourceSha256 = summary.sha256,
                            sourceFileName = summary.imageFileName,
                        ),
                        notice = StatusNotice(app.getString(R.string.msg_draft_recovered)),
                        draftRecoveryIssue = null,
                        draftPersistenceError = null,
                    )
                }
            }
            is DraftRestoreOutcome.Unrecoverable -> {
                val message = when (outcome.kind) {
                    DraftJournalIssueKind.PENDING_STALE -> app.getString(R.string.msg_draft_recovery_pending)
                    DraftJournalIssueKind.CORRUPT -> app.getString(R.string.msg_draft_recovery_failed)
                    DraftJournalIssueKind.SOURCE_INVALID -> app.getString(R.string.msg_draft_recovery_source_invalid)
                }
                _uiState.update { state ->
                    state.copy(
                        draftRecoveryIssue = DraftJournalIssue(outcome.kind, message),
                    )
                }
            }
        }
    }

    private fun StoredBackup.toSummary(): BackupSummary = BackupSummary(
        model = identity.model,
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
                recoveryConfirmation = null,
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

    private fun clearDraftJournalForOperation(token: Long): Boolean {
        val error = draftJournalCoordinator.clearForReplacement().exceptionOrNull() ?: return true
        val message = app.getString(
            R.string.msg_draft_clear_failed,
            error.message ?: error.javaClass.simpleName,
        )
        _uiState.update { state ->
            if (state.operation.token != token) state else state.copy(
                operation = OperationTransitions.failed(state.operation, token, message),
                draftPersistenceError = if (state.draftRecoveryIssue == null) message else state.draftPersistenceError,
            )
        }
        return false
    }

    private fun ensureDraftJournalWritable(): Boolean {
        if (_uiState.value.draftRecoveryIssue != null || draftJournalCoordinator.hasUnresolvedIssue()) {
            setNotice(app.getString(R.string.msg_draft_journal_unresolved_action_blocked), isError = true)
            return false
        }
        return true
    }

    private fun persistDraftSnapshot(): Boolean {
        val state = _uiState.value
        val configuration = state.configuration ?: return false
        val summary = state.lastBackup ?: return false
        if (state.draftRecoveryIssue != null || draftJournalCoordinator.hasUnresolvedIssue()) {
            return false
        }
        val source = DraftSource(
            model = summary.model,
            firmwareLabel = summary.firmwareLabel,
            baseType = summary.baseType,
            size = summary.size,
            sha256 = summary.sha256,
            imageFileName = summary.imageFileName,
            metadataFileName = summary.metadataFileName,
            directoryPath = summary.directoryPath,
        )
        return draftJournalCoordinator.persist(DraftSnapshot(source, configuration)).fold(
            onSuccess = {
                _uiState.update { it.copy(draftPersistenceError = null) }
                true
            },
            onFailure = { error ->
                _uiState.update {
                    it.copy(
                        draftPersistenceError = app.getString(
                            R.string.msg_draft_persist_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
                false
            },
        )
    }

    fun retryDraftPersistence() {
        if (_uiState.value.operation.isBusy) return
        if (_uiState.value.draftRecoveryIssue != null) return
        val state = _uiState.value
        if (state.configuration == null || !state.configDirty) return
        if (persistDraftSnapshot()) {
            setNotice(app.getString(R.string.msg_draft_persisted_retry), isError = false)
        }
    }

    fun discardUnresolvedDraftJournal() {
        if (_uiState.value.operation.isBusy) return
        draftJournalCoordinator.discardUnresolvedJournal().fold(
            onSuccess = {
                _uiState.update {
                    it.copy(
                        draftRecoveryIssue = null,
                        draftPersistenceError = null,
                        notice = StatusNotice(app.getString(R.string.msg_draft_journal_discarded)),
                    )
                }
            },
            onFailure = { error ->
                setNotice(
                    app.getString(
                        R.string.msg_draft_clear_failed,
                        error.message ?: error.javaClass.simpleName,
                    ),
                    isError = true,
                )
            },
        )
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
                    action?.let { executePendingDraftAction(it, decision) }
                }
            }
            DraftDecision.SAVE_DRAFT -> {
                viewModelScope.launch {
                    val saved = saveDraftOperation()
                    if (DraftDecisionRules.shouldContinue(decision, saveSucceeded = saved)) {
                        action?.let { executePendingDraftAction(it, decision) }
                    }
                }
            }
        }
    }

    private fun executePendingDraftAction(action: PendingDraftAction, decision: DraftDecision? = null) {
        when (action) {
            is PendingDraftAction.ReadRadio -> {
                _uiState.update { it.copy(selectedDeviceId = action.deviceId, selectedRadioModel = action.model) }
                updateCableState({ it }, clearWriteConfirmation = false)
                executeReadRadio(action.deviceId, action.model)
            }
            is PendingDraftAction.OpenBackup -> executeLoadSavedBackup(action.backup)
            PendingDraftAction.CloseActiveImage -> executeCloseActiveImage()
            is PendingDraftAction.ImportCsv -> {
                val state = _uiState.value
                val current = state.configuration ?: return
                val source = if (decision == DraftDecision.DISCARD_AND_CONTINUE) {
                    val image = lastReadImage ?: run {
                        setNotice(app.getString(R.string.msg_csv_import_failed, "Source image unavailable."), isError = true)
                        return
                    }
                    runCatching { RadioConfigurationCodecs.forModel(image.model).decode(image) }.getOrNull()
                        ?: run {
                            setNotice(
                                app.getString(R.string.msg_csv_import_failed, "Source configuration could not be decoded."),
                                isError = true,
                            )
                            return
                        }
                } else {
                    null
                }
                val base = runCatching {
                    CsvImportPlanner.baseConfigurationForDecision(decision, current, source)
                }.getOrElse { error ->
                    setNotice(
                        app.getString(
                            R.string.msg_csv_import_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        isError = true,
                    )
                    return
                }
                executeImportCsv(action.uri, base)
            }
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
        if (!ensureDraftJournalWritable()) return
        val model = _uiState.value.selectedRadioModel
        val description = app.getString(R.string.draft_prompt_read)
        if (promptIfDirty(PendingDraftAction.ReadRadio(device.deviceId, model), description)) return
        executeReadRadio(device.deviceId, model)
    }

    private fun executeReadRadio(deviceId: Int, model: RadioModel) {
        if (!ensureDraftJournalWritable()) return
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
                    // Current radio protocols do not establish per-unit physical identity:
                    // fail closed and persist a separate automatic backup.
                    val saved = backupStore.saveAutomaticRead(image)
                    val configuration = RadioConfigurationCodecs.forModel(image.model).decode(image)
                    ReadOutcome(
                        image = image,
                        summary = BackupSummary(
                            model = image.model,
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
                val successNotice = app.getString(
                    R.string.msg_radio_read_ok,
                    outcome.summary.modelName,
                    outcome.summary.firmwareLabel,
                    outcome.summary.size,
                    outcome.summary.sha256,
                )
                _uiState.update { state ->
                    DiagnosticStateTransitions.sourceLoaded(
                        state = state,
                        token = token,
                        image = outcome.image,
                        summary = outcome.summary,
                        configuration = outcome.configuration,
                        revision = revision,
                        notice = successNotice,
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
        if (state.recovery != null) {
            setNotice(writeBlockMessage(WriteBlockReason.RECOVERY_REQUIRED), isError = true)
            return
        }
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
                    source = summary.toSourceBinding(),
                    sourceRevision = state.localImage.sourceRevision,
                ),
                recoveryConfirmation = null,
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
        val reason = OperationalRules.canExecuteWrite(confirmation, writeEligibility(state))
        if (reason != null || lastReadImage == null) {
            clearWriteConfirmation()
            setNotice(
                if (lastReadImage == null) app.getString(R.string.msg_write_no_backup)
                else writeBlockMessage(reason ?: WriteBlockReason.STALE_CONFIRMATION),
                isError = true,
            )
            return
        }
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
            runWriteJob(
                token = token,
                fallbackRecovery = null,
                execute = { onProgress ->
                    writeOrchestrator.executeWrite(
                        expected = confirmation.source,
                        deviceId = confirmation.deviceId,
                        preflight = {
                            val current = _uiState.value
                            if (current.recovery != null) {
                                throw RadioException(writeBlockMessage(WriteBlockReason.RECOVERY_REQUIRED))
                            }
                            val reasonNow = OperationalRules.canExecuteWrite(
                                confirmation,
                                writeEligibility(current, treatOperationAsIdle = true),
                            )
                            if (reasonNow != null) {
                                throw RadioException(writeBlockMessage(reasonNow))
                            }
                            if (current.lastBackup?.toSourceBinding() != confirmation.source) {
                                throw RadioException(writeBlockMessage(WriteBlockReason.STALE_CONFIRMATION))
                            }
                        },
                        prepareTransport = { _, baudRate ->
                            prepareWriteTransport(confirmation.deviceId, baudRate)
                        },
                        onProgress = onProgress,
                    )
                },
                onSuccess = { verified, operation ->
                    operation.copy(
                        operation = OperationTransitions.verified(
                            operation.operation,
                            token,
                            app.getString(
                                R.string.msg_write_verified,
                                verified.identity.model.displayName,
                                verified.identity.firmwareLabel,
                                verified.size,
                                verified.sha256,
                            ),
                        ),
                        recovery = null,
                        recoveryConfirmation = null,
                        writeConfirmation = null,
                        notice = null,
                    )
                },
            )
        }
    }

    fun requestRecoveryWriteConfirmation() {
        val state = _uiState.value
        if (state.operation.isBusy) {
            setNotice(app.getString(R.string.msg_operation_in_progress), isError = true)
            return
        }
        val requirement = state.recovery ?: return
        if (state.configDirty) {
            setNotice(writeBlockMessage(WriteBlockReason.DIRTY_DRAFT), isError = true)
            return
        }
        if (!requirement.markerValid || requirement.source == null) {
            setNotice(app.getString(R.string.msg_recovery_write_unavailable), isError = true)
            return
        }
        val validated = recoveryCoordinator.validateKnownGoodSource(requirement.source)
        if (validated == null) {
            _uiState.update {
                it.copy(
                    recovery = requirement.copy(sourceAvailable = false),
                    notice = StatusNotice(app.getString(R.string.msg_recovery_source_required), error = true),
                )
            }
            return
        }
        val device = selectedDeviceReadyForTransport() ?: return
        if (_uiState.value.selectedRadioModel != validated.model) {
            setNotice(writeBlockMessage(WriteBlockReason.MODEL_MISMATCH), isError = true)
            return
        }
        val id = ++confirmationCounter
        _uiState.update {
            it.copy(
                recoveryConfirmation = RecoveryConfirmation(
                    id = id,
                    action = RecoveryAction.WRITE_KNOWN_GOOD,
                    source = validated,
                    deviceId = device.deviceId,
                ),
                writeConfirmation = null,
                notice = null,
            )
        }
    }

    fun requestRecoveryAcknowledgment() {
        val state = _uiState.value
        if (state.operation.isBusy) {
            setNotice(app.getString(R.string.msg_operation_in_progress), isError = true)
            return
        }
        val requirement = state.recovery ?: return
        val currentSource = if (lastReadImage != null) state.lastBackup?.toSourceBinding() else null
        val validated = runCatching {
            recoveryCoordinator.validateExternalAcknowledgementSource(
                requirement = requirement,
                currentSource = currentSource,
                currentDraftDirty = state.configDirty,
            )
        }.getOrElse { error ->
            setNotice(
                error.message ?: app.getString(R.string.msg_recovery_source_required),
                isError = true,
            )
            return
        }
        val id = ++confirmationCounter
        _uiState.update {
            it.copy(
                recoveryConfirmation = RecoveryConfirmation(
                    id = id,
                    action = RecoveryAction.ACKNOWLEDGE_EXTERNAL,
                    source = validated,
                    deviceId = null,
                ),
                writeConfirmation = null,
                notice = null,
            )
        }
    }

    fun cancelRecoveryConfirmation() {
        if (_uiState.value.operation.isBusy) return
        _uiState.update { it.copy(recoveryConfirmation = null) }
    }

    fun confirmRecoveryWrite(confirmationId: Long) {
        val state = _uiState.value
        if (state.operation.isBusy) return
        val confirmation = state.recoveryConfirmation?.takeIf {
            it.id == confirmationId && it.action == RecoveryAction.WRITE_KNOWN_GOOD
        } ?: run {
            setNotice(app.getString(R.string.msg_recovery_confirmation_stale), isError = true)
            return
        }
        val requirement = state.recovery ?: run {
            setNotice(app.getString(R.string.msg_recovery_confirmation_stale), isError = true)
            return
        }
        val blockMessage = recoveryWriteBlockMessage(requirement, confirmation, state)
        if (blockMessage != null) {
            setNotice(blockMessage, isError = true)
            return
        }
        val deviceId = confirmation.deviceId ?: run {
            setNotice(app.getString(R.string.msg_recovery_confirmation_stale), isError = true)
            return
        }
        val token = beginOperation(
            OperationPhase.PREPARING_WRITE,
            app.getString(R.string.msg_recovery_write_preparing),
        ) ?: return
        viewModelScope.launch {
            val freshBlock = recoveryWriteBlockMessage(requirement, confirmation, _uiState.value)
            if (freshBlock != null) {
                updateOperation(token) {
                    OperationTransitions.failed(it, token, freshBlock)
                }
                return@launch
            }
            runWriteJob(
                token = token,
                fallbackRecovery = requirement,
                execute = { onProgress ->
                    recoveryCoordinator.executeRecoveryWrite(
                        requirement = requirement,
                        confirmation = confirmation,
                        deviceId = deviceId,
                        preflight = {
                            val current = _uiState.value
                            val reason = recoveryWriteBlockMessage(requirement, confirmation, current)
                            if (reason != null) throw RadioException(reason)
                        },
                        prepareTransport = { _, baudRate ->
                            prepareWriteTransport(deviceId, baudRate)
                        },
                        onProgress = onProgress,
                    )
                },
                onSuccess = { verified, operation ->
                    operation.copy(
                        operation = OperationTransitions.verified(
                            operation.operation,
                            token,
                            app.getString(
                                R.string.msg_write_verified,
                                verified.identity.model.displayName,
                                verified.identity.firmwareLabel,
                                verified.size,
                                verified.sha256,
                            ),
                        ),
                        recovery = null,
                        recoveryConfirmation = null,
                        writeConfirmation = null,
                        notice = StatusNotice(app.getString(R.string.msg_recovery_cleared)),
                    )
                },
            )
        }
    }

    fun confirmRecoveryAcknowledgment(confirmationId: Long) {
        val state = _uiState.value
        if (state.operation.isBusy) return
        val confirmation = state.recoveryConfirmation?.takeIf {
            it.id == confirmationId && it.action == RecoveryAction.ACKNOWLEDGE_EXTERNAL
        } ?: run {
            setNotice(app.getString(R.string.msg_recovery_confirmation_stale), isError = true)
            return
        }
        val requirement = state.recovery ?: run {
            setNotice(app.getString(R.string.msg_recovery_confirmation_stale), isError = true)
            return
        }
        val currentSource = if (lastReadImage != null) state.lastBackup?.toSourceBinding() else null
        val result = runCatching {
            recoveryCoordinator.acknowledgeExternal(
                requirement = requirement,
                confirmation = confirmation,
                currentSource = currentSource,
                currentDraftDirty = state.configDirty,
            )
        }
        result.onSuccess {
            _uiState.update { current ->
                current.copy(
                    recovery = null,
                    recoveryConfirmation = null,
                    operation = OperationState(),
                    writeConfirmation = null,
                    notice = StatusNotice(app.getString(R.string.msg_recovery_cleared)),
                )
            }
        }.onFailure { error ->
            _uiState.update { current ->
                current.copy(
                    recovery = recoveryCoordinator.loadRequirement() ?: requirement,
                    recoveryConfirmation = null,
                    notice = StatusNotice(
                        app.getString(
                            R.string.msg_recovery_clear_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        error = true,
                    ),
                )
            }
        }
    }

    private suspend fun runWriteJob(
        token: Long,
        fallbackRecovery: RecoveryRequirement?,
        execute: ((RadioWriteProgress) -> Unit) -> org.hamconfig.radio.RadioImage,
        onSuccess: (org.hamconfig.radio.RadioImage, DiagnosticUiState) -> DiagnosticUiState,
    ) {
        try {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    execute { progress ->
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
                }
            }
            result.onSuccess { verified ->
                _uiState.update { state ->
                    if (state.operation.token != token) state else onSuccess(verified, state)
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
                applyWriteFailure(token, error, fallbackRecovery)
            }
        } catch (cancelled: CancellationException) {
            handleWriteCancellation(token, fallbackRecovery)
            throw cancelled
        }
    }

    private fun applyWriteFailure(
        token: Long,
        error: Throwable,
        fallbackRecovery: RecoveryRequirement?,
    ) {
        val mayHaveWritten = writeIntentStore.exists()
        val requirement = if (mayHaveWritten) {
            recoveryCoordinator.loadRequirement() ?: fallbackRecovery
        } else {
            fallbackRecovery
        }
        _uiState.update { state ->
            if (state.operation.token != token) state else state.copy(
                operation = OperationTransitions.failed(
                    state.operation,
                    token,
                    app.getString(
                        if (requirement != null) {
                            R.string.msg_write_failed_recovery
                        } else {
                            R.string.msg_write_failed_keep_original
                        },
                        error.message ?: error.javaClass.simpleName,
                    ),
                    recoveryRequired = requirement != null,
                ),
                recovery = requirement ?: state.recovery,
                recoveryConfirmation = null,
                writeConfirmation = null,
                notice = null,
            )
        }
    }

    private fun handleWriteCancellation(
        token: Long,
        fallbackRecovery: RecoveryRequirement?,
    ) {
        val requirement = if (writeIntentStore.exists() || fallbackRecovery != null) {
            recoveryCoordinator.loadRequirement() ?: fallbackRecovery
        } else {
            null
        }
        _uiState.update { state ->
            if (state.operation.token != token) state else state.copy(
                operation = OperationTransitions.failed(
                    state.operation,
                    token,
                    if (requirement != null) {
                        app.getString(R.string.msg_write_recovery_required)
                    } else {
                        app.getString(R.string.msg_write_failed_keep_original, "cancelled")
                    },
                    recoveryRequired = requirement != null,
                ),
                recovery = requirement ?: state.recovery,
                recoveryConfirmation = null,
                writeConfirmation = null,
            )
        }
    }

    private fun recoveryWriteBlockMessage(
        requirement: RecoveryRequirement,
        confirmation: RecoveryConfirmation,
        state: DiagnosticUiState,
    ): String? {
        if (state.recovery == null || state.recovery.source != confirmation.source) {
            return app.getString(R.string.msg_recovery_confirmation_stale)
        }
        if (!requirement.markerValid || requirement.source != confirmation.source) {
            return app.getString(R.string.msg_recovery_write_unavailable)
        }
        if (state.configDirty) return writeBlockMessage(WriteBlockReason.DIRTY_DRAFT)
        if (state.selectedRadioModel != confirmation.source.model) {
            return writeBlockMessage(WriteBlockReason.MODEL_MISMATCH)
        }
        val device = state.selectedDevice
        if (device == null || device.deviceId != confirmation.deviceId) {
            return app.getString(R.string.msg_write_confirmation_stale)
        }
        return transportBlockMessage(device)
    }

    private fun prepareWriteTransport(deviceId: Int, baudRate: Int): UsbSerialTransport {
        val selected = _uiState.value.selectedDevice
        if (selected?.deviceId != deviceId) {
            throw RadioException(writeBlockMessage(WriteBlockReason.STALE_CONFIRMATION))
        }
        transportBlockMessage(selected)?.let { throw RadioException(it) }
        val port = deviceLister.findPort(deviceId)
            ?: throw IOException(app.getString(R.string.msg_no_port))
        if (!usbManager.hasPermission(port.device)) {
            throw IOException(app.getString(R.string.msg_permission_needed))
        }
        return UsbSerialTransport(port, usbManager, baudRate)
    }

    fun loadSavedBackup(backup: StoredBackup) {
        if (_uiState.value.operation.isBusy) return
        if (!ensureDraftJournalWritable()) return
        val description = app.getString(R.string.draft_prompt_open_backup, backup.imageFile.name)
        if (promptIfDirty(PendingDraftAction.OpenBackup(backup), description)) return
        executeLoadSavedBackup(backup)
    }

    private fun executeLoadSavedBackup(backup: StoredBackup) {
        if (!ensureDraftJournalWritable()) return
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
                val successNotice = app.getString(R.string.msg_backup_loaded, backup.imageFile.name)
                _uiState.update { state ->
                    DiagnosticStateTransitions.sourceLoaded(
                        state = state,
                        token = token,
                        image = image,
                        summary = summary,
                        configuration = configuration,
                        revision = revision,
                        notice = successNotice,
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

    private fun commitDraftEdit(
        updatedConfiguration: RadioConfiguration,
        applyInMemory: () -> Unit,
    ): DraftEditOutcome {
        val summary = _uiState.value.lastBackup
            ?: return DraftEditOutcome.Rejected(IOException("No source backup is available."))
        val source = DraftSource(
            model = summary.model,
            firmwareLabel = summary.firmwareLabel,
            baseType = summary.baseType,
            size = summary.size,
            sha256 = summary.sha256,
            imageFileName = summary.imageFileName,
            metadataFileName = summary.metadataFileName,
            directoryPath = summary.directoryPath,
        )
        return draftJournalCoordinator.updateDraft(
            snapshot = DraftSnapshot(source, updatedConfiguration),
            applyInMemory = applyInMemory,
        )
    }

    private fun handleDraftEditOutcome(outcome: DraftEditOutcome): Boolean = when (outcome) {
        DraftEditOutcome.Persisted -> {
            _uiState.update { it.copy(draftPersistenceError = null, notice = null) }
            true
        }
        is DraftEditOutcome.Rejected -> {
            setNotice(
                app.getString(
                    R.string.msg_draft_barrier_failed,
                    outcome.error.message ?: outcome.error.javaClass.simpleName,
                ),
                isError = true,
            )
            false
        }
        is DraftEditOutcome.Unsaved -> {
            _uiState.update {
                it.copy(
                    draftPersistenceError = app.getString(
                        R.string.msg_draft_persist_failed,
                        outcome.error.message ?: outcome.error.javaClass.simpleName,
                    ),
                    notice = null,
                )
            }
            true
        }
    }

    private fun deviceLocale(): java.util.Locale =
        app.resources.configuration.locales[0]

    fun openChannelEditor(channel: RadioChannel, originalLocation: Int?) {
        val configuration = _uiState.value.configuration ?: run {
            setNotice(app.getString(R.string.msg_config_no_radio), isError = true)
            return
        }
        val form = ChannelEditorForm.fromChannel(channel, configuration.capabilities, deviceLocale())
        _uiState.update {
            it.copy(
                channelEditor = ChannelEditorSession(
                    originalLocation = originalLocation,
                    initialChannel = channel,
                    form = form,
                    initialForm = form,
                ),
            )
        }
    }

    fun updateChannelEditorForm(form: ChannelEditorForm) {
        _uiState.update { state ->
            val session = state.channelEditor ?: return@update state
            state.copy(channelEditor = session.copy(form = form))
        }
    }

    fun closeChannelEditor() {
        _uiState.update { it.copy(channelEditor = null) }
    }

    fun saveChannel(originalLocation: Int?, channel: RadioChannel): Boolean = when (
        saveChannelDetailed(originalLocation, channel)
    ) {
        ChannelSaveResult.PERSISTED, ChannelSaveResult.UNSAVED -> true
        ChannelSaveResult.REJECTED, ChannelSaveResult.BLOCKED -> false
    }

    /**
     * Same commit path and guards as [saveChannel], but preserves the existing
     * journal outcome so callers never present an in-memory Unsaved edit as
     * durable. [saveChannel] retains its historical Boolean contract.
     */
    fun saveChannelDetailed(originalLocation: Int?, channel: RadioChannel): ChannelSaveResult {
        val state = _uiState.value
        val configuration = state.configuration ?: run {
            setNotice(app.getString(R.string.msg_config_no_radio), isError = true)
            return ChannelSaveResult.BLOCKED
        }
        if (state.operation.isBusy) return ChannelSaveResult.BLOCKED
        if (!ensureDraftJournalWritable()) return ChannelSaveResult.BLOCKED
        return when (val result = ChannelListRules.saveChannel(configuration, originalLocation, channel)) {
            is ChannelSaveOutcome.Saved -> {
                val outcome = commitDraftEdit(result.configuration) {
                    _uiState.update { current ->
                        current.copy(
                            configuration = result.configuration,
                            configDirty = true,
                            localImage = current.localImage.copy(
                                hasSource = true,
                                hasDraft = true,
                                recoveredDraft = false,
                            ),
                            writeConfirmation = null,
                            channelEditor = null,
                        )
                    }
                }
                val accepted = handleDraftEditOutcome(outcome)
                val result = draftEditOutcomeToChannelSaveResult(outcome)
                if (!accepted) ChannelSaveResult.REJECTED else result
            }
            is ChannelSaveOutcome.Rejected -> {
                setNotice(
                    app.getString(
                        R.string.msg_config_invalid,
                        result.issues.joinToString("; ") { it.message },
                    ),
                    isError = true,
                )
                ChannelSaveResult.REJECTED
            }
        }
    }

    /**
     * Applies an explicit assistant frequency proposal to the existing channel
     * editor session without saving. No configuration, backup, journal marker
     * or physical radio state is mutated; the user still reviews and saves from
     * the contextual editor through the normal journal path.
     */
    fun applySimplexPreview(
        originalLocation: Int?,
        initialChannel: RadioChannel,
        initialForm: ChannelEditorForm,
        form: ChannelEditorForm,
    ): Boolean {
        if (_uiState.value.configuration == null || _uiState.value.operation.isBusy) return false
        var applied = false
        _uiState.update { state ->
            val session = state.channelEditor
            when {
                session != null && session.originalLocation == originalLocation -> {
                    applied = true
                    state.copy(channelEditor = session.copy(form = form))
                }
                session == null && originalLocation == null -> {
                    applied = true
                    state.copy(
                        channelEditor = ChannelEditorSession(
                            originalLocation = null,
                            initialChannel = initialChannel,
                            form = form,
                            initialForm = initialForm,
                        ),
                    )
                }
                else -> state
            }
        }
        return applied
    }

    fun duplicateChannel(sourceChannel: RadioChannel): Boolean {
        val state = _uiState.value
        val configuration = state.configuration ?: run {
            setNotice(app.getString(R.string.msg_config_no_radio), isError = true)
            return false
        }
        if (state.operation.isBusy) return false
        if (!ensureDraftJournalWritable()) return false
        return when (
            val result = ChannelListRules.duplicateChannel(configuration, sourceChannel)
        ) {
            is ChannelSaveOutcome.Saved -> {
                val outcome = commitDraftEdit(result.configuration) {
                    _uiState.update { current ->
                        current.copy(
                            configuration = result.configuration,
                            configDirty = true,
                            localImage = current.localImage.copy(
                                hasSource = true,
                                hasDraft = true,
                                recoveredDraft = false,
                            ),
                            writeConfirmation = null,
                        )
                    }
                }
                val applied = handleDraftEditOutcome(outcome)
                if (applied) {
                    setNotice(
                        app.getString(
                            R.string.msg_channel_duplicated,
                            ChannelListRules.formatPosition(
                                result.channel.location,
                                configuration.capabilities,
                            ),
                        ),
                        isError = false,
                    )
                }
                applied
            }
            is ChannelSaveOutcome.Rejected -> {
                setNotice(
                    app.getString(
                        R.string.msg_channel_duplicate_failed,
                        result.issues.joinToString("; ") { it.message },
                    ),
                    isError = true,
                )
                false
            }
        }
    }

    fun deleteChannel(location: Int): Boolean {
        val state = _uiState.value
        val configuration = state.configuration ?: return false
        if (state.operation.isBusy) return false
        if (!ensureDraftJournalWritable()) return false
        val updated = ChannelListRules.deleteChannel(configuration, location)
        val outcome = commitDraftEdit(updated) {
            _uiState.update { current ->
                current.copy(
                    configuration = updated,
                    configDirty = true,
                    localImage = current.localImage.copy(hasSource = true, hasDraft = true, recoveredDraft = false),
                    writeConfirmation = null,
                    channelEditor = null,
                )
            }
        }
        return handleDraftEditOutcome(outcome)
    }

    fun updateSetting(id: String, value: Int) {
        val state = _uiState.value
        val configuration = state.configuration ?: return
        if (state.operation.isBusy) return
        val updated = configuration.withSettingValue(id, value) ?: return
        if (!ensureDraftJournalWritable()) return
        val outcome = commitDraftEdit(updated) {
            _uiState.update { current ->
                current.copy(
                    configuration = updated,
                    configDirty = true,
                    localImage = current.localImage.copy(hasSource = true, hasDraft = true, recoveredDraft = false),
                    writeConfirmation = null,
                )
            }
        }
        handleDraftEditOutcome(outcome)
    }

    fun applyConfiguration() {
        if (_uiState.value.operation.isBusy) return
        if (!ensureDraftJournalWritable()) return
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
        if (!ensureDraftJournalWritable()) return false
        val token = beginOperation(
            OperationPhase.APPLYING_DRAFT,
            app.getString(R.string.msg_config_applying),
        ) ?: return false
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val codec = RadioConfigurationCodecs.forModel(image.model)
                val updated = codec.encode(image, configuration)
                val saved = backupStore.saveLocalEdit(updated)
                AppliedConfiguration(
                    image = updated,
                    summary = BackupSummary(
                        model = updated.model,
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
                        draftPersistenceError = null,
                        draftRecoveryIssue = null,
                        channelEditor = null,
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
        if (!ensureDraftJournalWritable()) return
        val configuration = runCatching {
            RadioConfigurationCodecs.forModel(image.model).decode(image)
        }.getOrNull() ?: return
        val clearError = draftJournalCoordinator.clearForReplacement().exceptionOrNull()
        if (clearError != null) {
            setNotice(
                app.getString(
                    R.string.msg_draft_clear_failed,
                    clearError.message ?: clearError.javaClass.simpleName,
                ),
                isError = true,
            )
            return
        }
        val discardedNotice = app.getString(R.string.msg_config_discarded)
        _uiState.update { state ->
            DiagnosticStateTransitions.draftDiscarded(state, configuration, discardedNotice)
        }
    }

    fun importCsv(uri: Uri) {
        val state = _uiState.value
        if (state.configuration == null) {
            setNotice(app.getString(R.string.msg_config_no_radio), isError = true)
            return
        }
        if (state.operation.isBusy) return
        if (!ensureDraftJournalWritable()) return
        if (promptIfDirty(PendingDraftAction.ImportCsv(uri), app.getString(R.string.draft_prompt_import_csv))) return
        executeImportCsv(uri, state.configuration)
    }

    private fun executeImportCsv(uri: Uri, baseConfiguration: RadioConfiguration) {
        if (!ensureDraftJournalWritable()) return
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
                    CsvImportPlanner.buildImportedConfiguration(text, baseConfiguration)
                }
            }
            result.onSuccess { imported ->
                if (_uiState.value.operation.token != token) return@onSuccess
                val outcome = commitDraftEdit(imported) {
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
                }
                when (outcome) {
                    DraftEditOutcome.Persisted -> _uiState.update { it.copy(draftPersistenceError = null) }
                    is DraftEditOutcome.Rejected -> updateOperation(token) {
                        OperationTransitions.failed(
                            it,
                            token,
                            app.getString(
                                R.string.msg_draft_barrier_failed,
                                outcome.error.message ?: outcome.error.javaClass.simpleName,
                            ),
                        )
                    }
                    is DraftEditOutcome.Unsaved -> _uiState.update {
                        it.copy(
                            draftPersistenceError = app.getString(
                                R.string.msg_draft_persist_failed,
                                outcome.error.message ?: outcome.error.javaClass.simpleName,
                            ),
                        )
                    }
                }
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

    fun requestCloseActiveImage() {
        if (_uiState.value.operation.isBusy) return
        if (_uiState.value.lastBackup == null) return
        if (!ensureDraftJournalWritable()) return
        val description = app.getString(R.string.draft_prompt_close_image)
        if (promptIfDirty(PendingDraftAction.CloseActiveImage, description)) return
        executeCloseActiveImage()
    }

    private fun executeCloseActiveImage() {
        if (_uiState.value.operation.isBusy) return
        if (!ensureDraftJournalWritable()) return
        val clearError = draftJournalCoordinator.clearForReplacement().exceptionOrNull()
        if (clearError != null) {
            setNotice(
                app.getString(
                    R.string.msg_draft_clear_failed,
                    clearError.message ?: clearError.javaClass.simpleName,
                ),
                isError = true,
            )
            return
        }
        lastReadImage = null
        _uiState.update { state ->
            state.copy(
                lastBackup = null,
                configuration = null,
                configDirty = false,
                localImage = LocalImageState(),
                channelEditor = null,
                writeConfirmation = null,
                draftPersistenceError = null,
                draftRecoveryIssue = null,
                notice = StatusNotice(app.getString(R.string.msg_active_image_closed)),
            )
        }
    }

    fun renameBackup(backup: StoredBackup, name: String) {
        if (_uiState.value.operation.isBusy) {
            setNotice(app.getString(R.string.msg_operation_in_progress), isError = true)
            return
        }
        val token = beginOperation(
            OperationPhase.UPDATING_BACKUP,
            app.getString(R.string.msg_backup_updating),
        ) ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val fresh = backupStore.listSavedBackups()
                        .firstOrNull { it.imageFile.name == backup.imageFile.name }
                        ?: throw RadioException("The selected backup no longer exists.")
                    backupStore.renameSavedBackup(fresh, name)
                    backupStore.listSavedBackups()
                }
            }
            result.onSuccess { backups ->
                _uiState.update { state ->
                    if (state.operation.token != token) state else state.copy(
                        operation = OperationState(),
                        savedBackups = backups,
                        notice = StatusNotice(app.getString(R.string.msg_backup_renamed)),
                    )
                }
            }.onFailure { error ->
                updateOperation(token) {
                    OperationTransitions.failed(
                        it,
                        token,
                        app.getString(
                            R.string.msg_backup_rename_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    fun setBackupProtected(backup: StoredBackup, protected: Boolean) {
        if (_uiState.value.operation.isBusy) {
            setNotice(app.getString(R.string.msg_operation_in_progress), isError = true)
            return
        }
        val token = beginOperation(
            OperationPhase.UPDATING_BACKUP,
            app.getString(R.string.msg_backup_updating),
        ) ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val fresh = backupStore.listSavedBackups()
                        .firstOrNull { it.imageFile.name == backup.imageFile.name }
                        ?: throw RadioException("The selected backup no longer exists.")
                    backupStore.setBackupProtected(fresh, protected)
                    backupStore.listSavedBackups()
                }
            }
            result.onSuccess { backups ->
                _uiState.update { state ->
                    if (state.operation.token != token) state else state.copy(
                        operation = OperationState(),
                        savedBackups = backups,
                        notice = StatusNotice(
                            app.getString(
                                if (protected) R.string.msg_backup_protected_set
                                else R.string.msg_backup_unprotected_set,
                            ),
                        ),
                    )
                }
            }.onFailure { error ->
                updateOperation(token) {
                    OperationTransitions.failed(
                        it,
                        token,
                        app.getString(
                            R.string.msg_backup_protection_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    fun exportBackup(backup: StoredBackup, uri: Uri) {
        if (_uiState.value.operation.isBusy) {
            setNotice(app.getString(R.string.msg_operation_in_progress), isError = true)
            return
        }
        val token = beginOperation(
            OperationPhase.EXPORTING_BACKUP,
            app.getString(R.string.msg_backup_exporting),
        ) ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val fresh = backupStore.listSavedBackups()
                        .firstOrNull { it.imageFile.name == backup.imageFile.name }
                        ?: throw RadioException("The selected backup no longer exists.")
                    val output = app.contentResolver.openOutputStream(uri, "w")
                        ?: throw IOException("Could not open the selected export file.")
                    output.use { stream -> backupStore.exportBackupArchive(fresh, stream) }
                    fresh.metadataFile.name
                }
            }
            result.onSuccess {
                _uiState.update { state ->
                    if (state.operation.token != token) state else state.copy(
                        operation = OperationState(),
                        notice = StatusNotice(app.getString(R.string.msg_backup_exported)),
                    )
                }
            }.onFailure { error ->
                updateOperation(token) {
                    OperationTransitions.failed(
                        it,
                        token,
                        app.getString(
                            R.string.msg_backup_export_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                    )
                }
            }
        }
    }

    private fun recoverySourceFileName(state: DiagnosticUiState): String? {
        if (!state.recoveryRequired) return null
        val requirement = state.recovery ?: recoveryCoordinator.loadRequirement()
        return requirement?.source?.imageFileName
            ?: runCatching { writeIntentStore.load()["image"] }.getOrNull()
    }

    fun deleteBackups(backups: List<StoredBackup>) {
        if (backups.isEmpty()) return
        if (_uiState.value.operation.isBusy) {
            setNotice(app.getString(R.string.msg_operation_in_progress), isError = true)
            return
        }
        val state = _uiState.value
        val requestedNames = backups.map { it.imageFile.name }
        val activeSourceFileName = state.lastBackup?.imageFileName
        val hasDraft = state.configDirty || state.localImage.hasDraft
        val recoveryRequired = state.recoveryRequired || state.operation.isRecoveryRequired
        val recoverySource = recoverySourceFileName(state)
        if (recoveryRequired && recoverySource == null) {
            setNotice(app.getString(R.string.msg_backup_protected), isError = true)
            return
        }
        val unresolvedJournal = state.draftRecoveryIssue != null ||
            draftJournalCoordinator.hasUnresolvedIssue()
        val blocked = backups.any { backup ->
            !BackupManagementRules.canDelete(
                backup = backup,
                activeSourceFileName = activeSourceFileName,
                hasDraft = hasDraft,
                recoveryRequired = recoveryRequired,
                recoverySourceFileName = recoverySource,
                unresolvedDraftJournal = unresolvedJournal,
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
        val blockedMessage = app.getString(R.string.msg_backup_protected)
        val missingMessage = app.getString(R.string.msg_backup_missing_recheck)
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                try {
                    val latest = backupStore.listSavedBackups()
                    val fresh = mutableListOf<StoredBackup>()
                    for (name in requestedNames) {
                        val entry = latest.firstOrNull { it.imageFile.name == name }
                        if (entry == null) {
                            return@withContext BackupDeleteOutcome.Blocked(missingMessage)
                        }
                        if (!BackupManagementRules.canDelete(
                                backup = entry,
                                activeSourceFileName = activeSourceFileName,
                                hasDraft = hasDraft,
                                recoveryRequired = recoveryRequired,
                                recoverySourceFileName = recoverySource,
                                unresolvedDraftJournal = unresolvedJournal,
                            )
                        ) {
                            return@withContext BackupDeleteOutcome.Blocked(blockedMessage)
                        }
                        fresh += entry
                    }
                    var removed = 0
                    try {
                        fresh.forEach { backup ->
                            backupStore.deleteSavedBackup(backup)
                            removed++
                        }
                        BackupDeleteOutcome.Success(
                            removed = removed,
                            remaining = backupStore.listSavedBackups(),
                        )
                    } catch (error: Exception) {
                        BackupDeleteOutcome.Partial(
                            removed = removed,
                            requested = fresh.size,
                            remaining = runCatching { backupStore.listSavedBackups() }.getOrDefault(emptyList()),
                            error = error,
                        )
                    }
                } catch (error: Exception) {
                    BackupDeleteOutcome.Failed(
                        remaining = runCatching { backupStore.listSavedBackups() }.getOrDefault(emptyList()),
                        error = error,
                    )
                }
            }
            when (outcome) {
                is BackupDeleteOutcome.Success -> _uiState.update { current ->
                    if (current.operation.token != token) current else current.copy(
                        operation = OperationState(),
                        savedBackups = outcome.remaining,
                        notice = StatusNotice(app.getString(R.string.msg_backups_removed, outcome.removed)),
                    )
                }
                is BackupDeleteOutcome.Blocked -> {
                    updateOperation(token) {
                        OperationTransitions.failed(it, token, outcome.message)
                    }
                    _uiState.update { it.copy(savedBackups = backupStore.listSavedBackups()) }
                }
                is BackupDeleteOutcome.Partial -> {
                    updateOperation(token) {
                        OperationTransitions.failed(
                            it,
                            token,
                            app.getString(
                                R.string.msg_backups_remove_partial,
                                outcome.removed,
                                outcome.requested,
                                outcome.error.message ?: outcome.error.javaClass.simpleName,
                            ),
                        )
                    }
                    _uiState.update { it.copy(savedBackups = outcome.remaining) }
                }
                is BackupDeleteOutcome.Failed -> {
                    updateOperation(token) {
                        OperationTransitions.failed(
                            it,
                            token,
                            app.getString(
                                R.string.msg_backups_remove_failed,
                                outcome.error.message ?: outcome.error.javaClass.simpleName,
                            ),
                        )
                    }
                    _uiState.update { it.copy(savedBackups = outcome.remaining) }
                }
            }
        }
    }

    private sealed interface BackupDeleteOutcome {
        data class Success(val removed: Int, val remaining: List<StoredBackup>) : BackupDeleteOutcome
        data class Blocked(val message: String) : BackupDeleteOutcome
        data class Partial(
            val removed: Int,
            val requested: Int,
            val remaining: List<StoredBackup>,
            val error: Throwable,
        ) : BackupDeleteOutcome
        data class Failed(val remaining: List<StoredBackup>, val error: Throwable) : BackupDeleteOutcome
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
