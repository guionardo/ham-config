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
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioException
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
    val busy: Boolean = false,
    val statusMessage: String? = null,
    val statusIsError: Boolean = false,
    val lastBackup: BackupSummary? = null,
    val savedBackups: List<StoredBackup> = emptyList(),
    val configuration: RadioConfiguration? = null,
    val configDirty: Boolean = false,
    val gridLocator: String? = null,
    val locating: Boolean = false,
    val locationPermissionGranted: Boolean = false,
    val progress: OperationProgress? = null,
) {
    val selectedDevice: UsbDeviceSummary?
        get() = devices.firstOrNull { it.deviceId == selectedDeviceId }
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
    private var lastReadImage: RadioImage? = null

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
        refresh()
        refreshSavedBackups()
        if (hasLocationPermission()) {
            refreshGridLocator(showStatus = false)
        }
    }


    fun deleteBackups(backups: List<StoredBackup>) {
        if (backups.isEmpty() || _uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busy = true,
                    statusMessage = app.getString(R.string.msg_backups_removing),
                    statusIsError = false,
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    backups.forEach { backup -> backupStore.deleteSavedBackup(backup) }
                    backups.size to backupStore.listSavedBackups()
                }
            }
            result.onSuccess { (removed, remaining) ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        savedBackups = remaining,
                        statusMessage = app.getString(R.string.msg_backups_removed, removed),
                        statusIsError = false,
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        statusMessage = app.getString(
                            R.string.msg_backups_remove_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        statusIsError = true,
                    )
                }
            }
        }
    }

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun onGridLocatorPermissionDenied() {
        _uiState.update {
            it.copy(
                locationPermissionGranted = false,
                locating = false,
                statusMessage = app.getString(R.string.msg_grid_permission_denied),
                statusIsError = true,
            )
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
            _uiState.update { state ->
                state.copy(
                    locating = true,
                    locationPermissionGranted = true,
                    statusMessage = if (showStatus) {
                        app.getString(R.string.msg_grid_locating)
                    } else {
                        state.statusMessage
                    },
                    statusIsError = if (showStatus) false else state.statusIsError,
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching { currentLocation() }
            }
            result.onSuccess { location ->
                if (location == null) {
                    _uiState.update { state ->
                        state.copy(
                            locating = false,
                            locationPermissionGranted = true,
                            statusMessage = if (showStatus) {
                                app.getString(R.string.msg_grid_unavailable)
                            } else {
                                state.statusMessage
                            },
                            statusIsError = if (showStatus) true else state.statusIsError,
                        )
                    }
                } else {
                    val grid = MaidenheadLocator.fromLatLon(location.latitude, location.longitude, 6)
                    _uiState.update { state ->
                        state.copy(
                            locating = false,
                            locationPermissionGranted = true,
                            gridLocator = grid,
                            statusMessage = if (showStatus) {
                                app.getString(R.string.msg_grid_updated, grid)
                            } else {
                                state.statusMessage
                            },
                            statusIsError = if (showStatus) false else state.statusIsError,
                        )
                    }
                }
            }.onFailure { error ->
                _uiState.update { state ->
                    state.copy(
                        locating = false,
                        locationPermissionGranted = true,
                        statusMessage = if (showStatus) {
                            app.getString(
                                R.string.msg_grid_failed,
                                error.message ?: error.javaClass.simpleName,
                            )
                        } else {
                            state.statusMessage
                        },
                        statusIsError = if (showStatus) true else state.statusIsError,
                    )
                }
            }
        }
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
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
                        // No-op.
                    }

                    override fun onProviderEnabled(provider: String) {
                        // No-op.
                    }

                    override fun onProviderDisabled(provider: String) {
                        // No-op.
                    }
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
                _uiState.update { state ->
                    val selected = state.selectedDeviceId
                        ?.takeIf { id -> devices.any { it.deviceId == id } }
                        ?: devices.firstOrNull { it.driverName != null }?.deviceId
                        ?: devices.firstOrNull()?.deviceId
                    val selectionChanged = selected != state.selectedDeviceId
                    state.copy(
                        devices = devices,
                        selectedDeviceId = selected,
                        statusMessage = if (selectionChanged) null else state.statusMessage,
                        statusIsError = if (selectionChanged) false else state.statusIsError,
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        devices = emptyList(),
                        selectedDeviceId = null,
                        statusMessage = app.getString(
                            R.string.msg_list_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        statusIsError = true,
                    )
                }
            }
        }
    }

    fun selectDevice(deviceId: Int) {
        _uiState.update { state ->
            if (state.selectedDeviceId == deviceId) {
                state
            } else {
                state.copy(
                    selectedDeviceId = deviceId,
                    statusMessage = null,
                    statusIsError = false,
                )
            }
        }
    }

    fun selectRadioModel(model: RadioModel) {
        _uiState.update { state ->
            if (state.busy || state.selectedRadioModel == model) {
                state
            } else {
                state.copy(
                    selectedRadioModel = model,
                    statusMessage = null,
                    statusIsError = false,
                )
            }
        }
    }

    fun onDeviceAttached(deviceId: Int) {
        _uiState.update {
            it.copy(
                selectedDeviceId = deviceId,
                statusMessage = null,
                statusIsError = false,
            )
        }
        refresh()
        requestPermission(deviceId)
    }

    fun requestPermission(deviceId: Int) {
        val device = usbManager.deviceList.values.firstOrNull { it.deviceId == deviceId } ?: return
        if (usbManager.hasPermission(device)) {
            setStatus(app.getString(R.string.msg_permission_granted), isError = false)
            refresh()
            return
        }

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
        setStatus(app.getString(R.string.msg_waiting_permission), isError = false)
    }

    fun checkTransport() {
        val device = selectedDeviceReadyForTransport() ?: return
        if (_uiState.value.busy) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busy = true,
                    statusMessage = app.getString(R.string.msg_opening_port, device.driverName),
                    statusIsError = false,
                )
            }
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
                _uiState.update {
                    it.copy(busy = false, statusMessage = message, statusIsError = false)
                }
                refresh()
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        statusMessage = app.getString(
                            R.string.msg_port_open_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        statusIsError = true,
                    )
                }
            }
        }
    }

    fun runLoopbackTest() {
        val device = selectedDeviceReadyForTransport() ?: return
        if (_uiState.value.busy) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busy = true,
                    statusMessage = app.getString(R.string.msg_probe_running),
                    statusIsError = false,
                )
            }
            val outcome = withContext(Dispatchers.IO) {
                val port = deviceLister.findPort(device.deviceId)
                if (port == null) {
                    ProbeOutcome.Failed(app.getString(R.string.msg_no_port))
                } else {
                    transportProbe.runLoopback(UsbSerialTransport(port, usbManager))
                }
            }
            val message: String
            val isError: Boolean
            when (outcome) {
                is ProbeOutcome.LoopbackVerified -> {
                    message = app.getString(R.string.msg_loopback_ok, outcome.payloadHex)
                    isError = false
                }
                is ProbeOutcome.LoopbackMismatch -> {
                    message = app.getString(
                        R.string.msg_loopback_mismatch,
                        outcome.expectedHex,
                        outcome.actualHex,
                    )
                    isError = true
                }
                is ProbeOutcome.NoResponse -> {
                    message = app.getString(R.string.msg_loopback_no_response)
                    isError = true
                }
                is ProbeOutcome.Failed -> {
                    message = app.getString(R.string.msg_loopback_failed, outcome.message)
                    isError = true
                }
            }
            _uiState.update {
                it.copy(busy = false, statusMessage = message, statusIsError = isError)
            }
        }
    }

    fun readRadioAndSaveBackup() {
        val device = selectedDeviceReadyForTransport() ?: return
        if (_uiState.value.busy) return
        val driver = driverFor(_uiState.value.selectedRadioModel)

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busy = true,
                    progress = null,
                    statusMessage = app.getString(R.string.msg_radio_reading, driver.model.displayName),
                    statusIsError = false,
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val port = deviceLister.findPort(device.deviceId)
                        ?: throw IOException(app.getString(R.string.msg_no_port))
                    val image = driver.read(
                        UsbSerialTransport(port, usbManager, driver.baudRate),
                    )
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
                lastReadImage = outcome.image
                _uiState.update {
                    it.copy(
                        busy = false,
                        progress = null,
                        statusMessage = app.getString(
                            R.string.msg_radio_read_ok,
                            outcome.summary.modelName,
                            outcome.summary.firmwareLabel,
                            outcome.summary.size,
                            outcome.summary.sha256,
                        ),
                        statusIsError = false,
                        lastBackup = outcome.summary,
                        configuration = outcome.configuration,
                        configDirty = false,
                    )
                }
                refreshSavedBackups()
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        progress = null,
                        statusMessage = app.getString(
                            R.string.msg_radio_read_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        statusIsError = true,
                    )
                }
            }
        }
    }

    fun writeLastBackup() {
        val image = lastReadImage
        if (image == null) {
            setStatus(app.getString(R.string.msg_write_no_backup), isError = true)
            return
        }
        if (_uiState.value.configDirty) {
            setStatus(app.getString(R.string.msg_config_apply_before_write), isError = true)
            return
        }
        val device = selectedDeviceReadyForTransport() ?: return
        if (_uiState.value.busy) return
        val driver = driverFor(image.model)

        viewModelScope.launch {
            val preparing = OperationProgress(app.getString(R.string.msg_write_preparing))
            _uiState.update {
                it.copy(
                    busy = true,
                    progress = preparing,
                    statusMessage = preparing.label,
                    statusIsError = false,
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val port = deviceLister.findPort(device.deviceId)
                        ?: throw IOException(app.getString(R.string.msg_no_port))
                    driver.write(
                        transport = UsbSerialTransport(port, usbManager, driver.baudRate),
                        image = image,
                    ) { progress ->
                        val operation = progress.toOperationProgress()
                        _uiState.update {
                            it.copy(
                                progress = operation,
                                statusMessage = operation.label,
                            )
                        }
                    }
                }
            }
            result.onSuccess { verified ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        progress = null,
                        statusMessage = app.getString(
                            R.string.msg_write_verified,
                            verified.identity.model.displayName,
                            verified.identity.firmwareLabel,
                            verified.size,
                            verified.sha256,
                        ),
                        statusIsError = false,
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        progress = null,
                        statusMessage = app.getString(
                            R.string.msg_write_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        statusIsError = true,
                    )
                }
            }
        }
    }



    fun loadSavedBackup(backup: StoredBackup) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busy = true,
                    statusMessage = app.getString(R.string.msg_backup_loading),
                    statusIsError = false,
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val image = backupStore.loadSavedBackup(backup)
                    val configuration = RadioConfigurationCodecs.forModel(image.model).decode(image)
                    image to configuration
                }
            }
            result.onSuccess { (image, configuration) ->
                lastReadImage = image
                val summary = BackupSummary(
                    modelName = backup.identity.model.displayName,
                    firmwareLabel = backup.identity.firmwareLabel,
                    baseType = backup.identity.baseType,
                    size = backup.size,
                    sha256 = backup.sha256,
                    imageFileName = backup.imageFile.name,
                    metadataFileName = backup.metadataFile.name,
                    directoryPath = backup.imageFile.parentFile?.absolutePath.orEmpty(),
                )
                _uiState.update {
                    it.copy(
                        busy = false,
                        lastBackup = summary,
                        configuration = configuration,
                        configDirty = false,
                        statusMessage = app.getString(
                            R.string.msg_backup_loaded,
                            backup.imageFile.name,
                        ),
                        statusIsError = false,
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        statusMessage = app.getString(
                            R.string.msg_backup_load_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        statusIsError = true,
                    )
                }
            }
        }
    }

    fun updateChannel(channel: RadioChannel) {
        val state = _uiState.value
        val configuration = state.configuration ?: run {
            setStatus(app.getString(R.string.msg_config_no_radio), isError = true)
            return
        }
        if (state.busy) return
        val channels = configuration.channels
            .filterNot { it.location == channel.location }
            .plus(channel)
            .sortedBy { it.location }
        _uiState.update {
            it.copy(
                configuration = configuration.copy(channels = channels),
                configDirty = true,
                statusIsError = false,
            )
        }
    }

    fun deleteChannel(location: Int) {
        val state = _uiState.value
        val configuration = state.configuration ?: return
        if (state.busy) return
        _uiState.update {
            it.copy(
                configuration = configuration.copy(
                    channels = configuration.channels.filterNot { channel ->
                        channel.location == location
                    },
                ),
                configDirty = true,
                statusIsError = false,
            )
        }
    }

    fun updateSetting(id: String, value: Int) {
        val state = _uiState.value
        val configuration = state.configuration ?: return
        if (state.busy) return
        val settings = configuration.settings.map { setting ->
            if (setting.id == id) setting.copy(value = value) else setting
        }
        _uiState.update {
            it.copy(
                configuration = configuration.copy(settings = settings),
                configDirty = true,
                statusIsError = false,
            )
        }
    }

    fun applyConfiguration() {
        val image = lastReadImage ?: run {
            setStatus(app.getString(R.string.msg_config_no_radio), isError = true)
            return
        }
        val configuration = _uiState.value.configuration ?: return
        if (_uiState.value.busy) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busy = true,
                    statusMessage = app.getString(R.string.msg_config_applying),
                    statusIsError = false,
                )
            }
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
            result.onSuccess { applied ->
                lastReadImage = applied.image
                _uiState.update {
                    it.copy(
                        busy = false,
                        configDirty = false,
                        lastBackup = applied.summary,
                        statusMessage = app.getString(
                            R.string.msg_config_applied,
                            applied.summary.imageFileName,
                            applied.summary.size,
                            applied.summary.sha256,
                        ),
                        statusIsError = false,
                    )
                }
                refreshSavedBackups()
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        statusMessage = app.getString(
                            R.string.msg_config_invalid,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        statusIsError = true,
                    )
                }
            }
        }
    }

    fun discardConfigurationChanges() {
        val image = lastReadImage ?: return
        if (_uiState.value.busy) return
        val configuration = runCatching {
            RadioConfigurationCodecs.forModel(image.model).decode(image)
        }.getOrNull() ?: return
        _uiState.update {
            it.copy(
                configuration = configuration,
                configDirty = false,
                statusMessage = app.getString(R.string.msg_config_discarded),
                statusIsError = false,
            )
        }
    }

    fun importCsv(uri: Uri) {
        val state = _uiState.value
        val configuration = state.configuration ?: run {
            setStatus(app.getString(R.string.msg_config_no_radio), isError = true)
            return
        }
        if (state.busy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busy = true,
                    statusMessage = app.getString(R.string.msg_csv_importing),
                    statusIsError = false,
                )
            }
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
                _uiState.update {
                    it.copy(
                        busy = false,
                        configuration = imported,
                        configDirty = true,
                        statusMessage = app.getString(
                            R.string.msg_csv_imported,
                            imported.channels.size,
                        ),
                        statusIsError = false,
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        statusMessage = app.getString(
                            R.string.msg_csv_import_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        statusIsError = true,
                    )
                }
            }
        }
    }

    fun exportCsv(uri: Uri) {
        val state = _uiState.value
        val configuration = state.configuration ?: run {
            setStatus(app.getString(R.string.msg_config_no_radio), isError = true)
            return
        }
        if (state.busy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busy = true,
                    statusMessage = app.getString(R.string.msg_csv_exporting),
                    statusIsError = false,
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val issues = RadioConfigurationValidator.validate(configuration)
                    if (issues.isNotEmpty()) {
                        throw RadioConfigurationException(issues)
                    }
                    val csv = ChirpCsv.export(configuration)
                    app.contentResolver.openOutputStream(uri, "wt")
                        ?.bufferedWriter(Charsets.UTF_8)
                        ?.use { it.write(csv) }
                        ?: throw IOException("Could not open the selected export file.")
                    configuration.channels.size
                }
            }
            result.onSuccess { count ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        statusMessage = app.getString(R.string.msg_csv_exported, count),
                        statusIsError = false,
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        busy = false,
                        statusMessage = app.getString(
                            R.string.msg_csv_export_failed,
                            error.message ?: error.javaClass.simpleName,
                        ),
                        statusIsError = true,
                    )
                }
            }
        }
    }

    private fun RadioWriteProgress.toOperationProgress(): OperationProgress = when (phase) {
        RadioWritePhase.PREPARING -> OperationProgress(
            label = app.getString(R.string.msg_write_preparing),
        )
        RadioWritePhase.WRITING -> OperationProgress(
            label = app.getString(R.string.msg_write_progress, completedBlocks, totalBlocks),
            completedBlocks = completedBlocks,
            totalBlocks = totalBlocks,
        )
        RadioWritePhase.VERIFYING -> OperationProgress(
            label = app.getString(R.string.msg_write_verifying),
        )
        RadioWritePhase.DONE -> OperationProgress(
            label = app.getString(R.string.msg_write_done),
            completedBlocks = completedBlocks,
            totalBlocks = totalBlocks,
        )
    }

    private fun driverFor(model: RadioModel): RadioDriver =
        drivers[model] ?: throw RadioException("Unsupported radio model: ${model.displayName}")

    private fun selectedDeviceReadyForTransport(): UsbDeviceSummary? {
        val device = _uiState.value.selectedDevice ?: return null
        if (!device.hasPermission) {
            setStatus(app.getString(R.string.msg_permission_needed), isError = true)
            return null
        }
        if (device.driverName == null) {
            setStatus(app.getString(R.string.msg_no_driver), isError = true)
            return null
        }
        return device
    }

    private fun handlePermissionResult(intent: Intent) {
        val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
        val deviceId = intent.usbDeviceExtra()?.deviceId
        if (granted) {
            _uiState.update {
                it.copy(
                    selectedDeviceId = deviceId ?: it.selectedDeviceId,
                    statusMessage = app.getString(R.string.msg_permission_granted),
                    statusIsError = false,
                )
            }
        } else {
            setStatus(app.getString(R.string.msg_permission_denied), isError = true)
        }
        refresh()
    }

    private fun setStatus(message: String, isError: Boolean) {
        _uiState.update { it.copy(statusMessage = message, statusIsError = isError) }
    }

    override fun onCleared() {
        runCatching { app.unregisterReceiver(usbReceiver) }
        super.onCleared()
    }

    companion object {
        const val ACTION_USB_PERMISSION = "org.hamconfig.action.USB_PERMISSION"
        private const val BACKUP_DIRECTORY = "backups"
        private const val LOCATION_PROVIDER_TIMEOUT_MS = 4_000L
    }
}
