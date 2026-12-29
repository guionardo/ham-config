package org.hamconfig.diagnostics

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Build
import android.app.PendingIntent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.hamconfig.R
import org.hamconfig.radio.RadioBackupStore
import org.hamconfig.radio.RadioDriver
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.RadioWritePhase
import org.hamconfig.radio.RadioWriteProgress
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
    val progress: OperationProgress? = null,
) {
    val selectedDevice: UsbDeviceSummary?
        get() = devices.firstOrNull { it.deviceId == selectedDeviceId }
}

private data class ReadOutcome(
    val image: RadioImage,
    val summary: BackupSummary,
)

class DiagnosticsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val usbManager = app.getSystemService(Context.USB_SERVICE) as UsbManager
    private val deviceLister = UsbDeviceLister(usbManager)
    private val transportProbe = TransportProbe()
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
                    )
                }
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
    }
}
