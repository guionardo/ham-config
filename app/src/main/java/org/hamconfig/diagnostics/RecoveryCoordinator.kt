package org.hamconfig.diagnostics

import org.hamconfig.radio.BackupSourceBinding
import org.hamconfig.radio.RadioBackupStore
import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.RadioWriteProgress
import org.hamconfig.radio.toSourceBinding
import org.hamconfig.transport.SerialTransport

/**
 * Durable write-recovery barrier. The marker on disk is authoritative; cached
 * in-memory images or later reads cannot silently clear an unresolved marker.
 */
class RecoveryCoordinator(
    private val backupStore: RadioBackupStore,
    private val writeIntentStore: WriteIntentStore,
    private val writeOrchestrator: WriteOrchestrator,
) {
    fun loadRequirement(): RecoveryRequirement? {
        if (!writeIntentStore.exists()) return null
        val values = runCatching { writeIntentStore.load() }.getOrNull()
            ?: return RecoveryRequirement(
                source = null,
                sourceAvailable = false,
                deviceId = null,
                markerValid = false,
            )
        val deviceId = values["device_id"]?.toIntOrNull()
        val binding = bindingFromMarker(values)
        val sourceAvailable = binding != null &&
            runCatching { writeOrchestrator.validatePersistedSource(binding) }.isSuccess
        return RecoveryRequirement(
            source = binding,
            sourceAvailable = sourceAvailable,
            deviceId = deviceId,
            markerValid = true,
        )
    }

    fun validateKnownGoodSource(binding: BackupSourceBinding?): BackupSourceBinding? {
        if (binding == null) return null
        return runCatching { writeOrchestrator.validatePersistedSource(binding) }
            .getOrNull()
            ?.binding
    }

    fun validateExternalAcknowledgementSource(
        requirement: RecoveryRequirement,
        currentSource: BackupSourceBinding?,
        currentDraftDirty: Boolean,
    ): BackupSourceBinding {
        requirement.source?.let { binding ->
            if (runCatching { writeOrchestrator.validatePersistedSource(binding) }.isSuccess) {
                return binding
            }
        }
        if (currentSource != null && !currentDraftDirty &&
            runCatching { writeOrchestrator.validatePersistedSource(currentSource) }.isSuccess
        ) {
            return currentSource
        }
        throw RadioException(
            "A separately verified known-good backup is required before clearing recovery. " +
                "Load or read a backup and try again.",
        )
    }

    fun executeRecoveryWrite(
        requirement: RecoveryRequirement,
        confirmation: RecoveryConfirmation,
        deviceId: Int,
        preflight: () -> Unit,
        prepareTransport: (RadioModel, Int) -> SerialTransport,
        onProgress: (RadioWriteProgress) -> Unit = {},
    ): org.hamconfig.radio.RadioImage {
        if (confirmation.action != RecoveryAction.WRITE_KNOWN_GOOD) {
            throw RadioException("The recovery confirmation does not authorize a recovery write.")
        }
        if (!writeIntentStore.exists()) {
            throw RadioException("The write recovery marker is missing. Reload recovery state before continuing.")
        }
        val marker = loadRequirement()
            ?: throw RadioException("The write recovery marker is missing. Reload recovery state before continuing.")
        if (!marker.markerValid || marker.source == null) {
            throw RadioException(
                "The write recovery marker is unreadable. Load a verified backup and use the external " +
                    "restoration acknowledgment instead.",
            )
        }
        if (marker.source != confirmation.source) {
            throw RadioException("The recovery source changed. Review and confirm the recovery write again.")
        }
        return writeOrchestrator.executeWrite(
            expected = confirmation.source,
            deviceId = deviceId,
            preflight = {
                preflight()
                val current = loadRequirement()
                if (current == null || !current.markerValid || current.source != confirmation.source) {
                    throw RadioException(
                        "The write recovery marker changed before the write. Review recovery again.",
                    )
                }
            },
            prepareTransport = prepareTransport,
            onProgress = onProgress,
        )
    }

    fun acknowledgeExternal(
        requirement: RecoveryRequirement,
        confirmation: RecoveryConfirmation,
        currentSource: BackupSourceBinding?,
        currentDraftDirty: Boolean,
    ): BackupSourceBinding {
        if (confirmation.action != RecoveryAction.ACKNOWLEDGE_EXTERNAL) {
            throw RadioException("The recovery confirmation does not authorize external restoration.")
        }
        if (!writeIntentStore.exists()) {
            throw RadioException("The write recovery marker is missing. Reload recovery state before continuing.")
        }
        val validated = validateExternalAcknowledgementSource(
            requirement = requirement,
            currentSource = currentSource,
            currentDraftDirty = currentDraftDirty,
        )
        if (validated != confirmation.source) {
            throw RadioException("The known-good recovery source changed. Review recovery again.")
        }
        writeOrchestrator.validatePersistedSource(validated)
        writeIntentStore.clear()
        return validated
    }

    private fun bindingFromMarker(values: Map<String, String>): BackupSourceBinding? {
        val model = RadioModel.entries.firstOrNull { it.id == values["model"] } ?: return null
        val sha256 = values["sha256"]?.takeIf { it.isNotBlank() } ?: return null
        val imageFileName = values["image"]?.takeIf { it.isNotBlank() } ?: return null
        val metadataFileName = values["metadata"]?.takeIf { it.isNotBlank() }
        val directoryPath = values["directory"]?.takeIf { it.isNotBlank() }
        val size = values["size"]?.toIntOrNull()
        val firmwareLabel = values["firmware"]?.takeIf { it.isNotBlank() }
        val baseType = values["base_type"]?.takeIf { it.isNotBlank() }
        if (metadataFileName != null &&
            directoryPath != null &&
            size != null &&
            firmwareLabel != null &&
            baseType != null
        ) {
            return BackupSourceBinding(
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
        // Backward-compatible recovery for version 1 markers written before
        // the complete source binding was embedded.
        val entry = backupStore.listSavedBackups().firstOrNull { candidate ->
            candidate.imageFile.name == imageFileName &&
                candidate.sha256 == sha256 &&
                candidate.model == model
        } ?: return null
        return entry.toSourceBinding()
    }
}
