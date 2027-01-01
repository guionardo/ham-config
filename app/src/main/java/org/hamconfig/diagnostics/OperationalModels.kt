package org.hamconfig.diagnostics

import org.hamconfig.config.ChannelEditorForm
import org.hamconfig.config.RadioChannel
import org.hamconfig.radio.BackupOrigin
import org.hamconfig.radio.BackupSourceBinding
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.StoredBackup
import org.hamconfig.usb.UsbDeviceSummary

enum class CableReadiness {
    DISCONNECTED,
    PERMISSION_REQUIRED,
    PERMISSION_PENDING,
    PERMISSION_DENIED,
    UNSUPPORTED_DEVICE,
    NO_PORT,
    READY,
}

enum class OperationPhase(val isBusy: Boolean = false) {
    IDLE,
    CHECKING_TRANSPORT(isBusy = true),
    LOOPBACK(isBusy = true),
    READING(isBusy = true),
    APPLYING_DRAFT(isBusy = true),
    OPENING_BACKUP(isBusy = true),
    IMPORTING_CSV(isBusy = true),
    EXPORTING_CSV(isBusy = true),
    EXPORTING_BACKUP(isBusy = true),
    UPDATING_BACKUP(isBusy = true),
    DELETING_BACKUPS(isBusy = true),
    PREPARING_WRITE(isBusy = true),
    WRITING(isBusy = true),
    VERIFYING(isBusy = true),
    VERIFIED,
    FAILED,
    RECOVERY_REQUIRED,
}

data class OperationState(
    val phase: OperationPhase = OperationPhase.IDLE,
    val message: String? = null,
    val completedBlocks: Int = 0,
    val totalBlocks: Int = 0,
    val token: Long = 0L,
    val error: Boolean = false,
) {
    val isBusy: Boolean
        get() = phase.isBusy
    val isRecoveryRequired: Boolean
        get() = phase == OperationPhase.RECOVERY_REQUIRED
    val hasPriorityStatus: Boolean
        get() = isBusy || error || phase == OperationPhase.RECOVERY_REQUIRED
    val indeterminateProgress: Boolean
        get() = isBusy && (phase == OperationPhase.WRITING || phase == OperationPhase.VERIFYING ||
            phase == OperationPhase.PREPARING_WRITE || totalBlocks <= 0)
}

data class StatusNotice(
    val message: String,
    val error: Boolean = false,
)

data class DraftDecisionPrompt(
    val actionId: Long,
    val description: String,
)

/** Detailed local commit result for UI surfaces that must not claim a durable save. */
enum class ChannelSaveResult {
    /** Local configuration updated and draft journal persisted. */
    PERSISTED,
    /** Local configuration updated in memory but draft journal persistence failed. */
    UNSAVED,
    /** Validation or journal barrier rejected the edit before mutation. */
    REJECTED,
    /** Operation was blocked by busy, missing configuration or journal recovery. */
    BLOCKED,
}

internal fun draftEditOutcomeToChannelSaveResult(outcome: DraftEditOutcome): ChannelSaveResult =
    when (outcome) {
        DraftEditOutcome.Persisted -> ChannelSaveResult.PERSISTED
        is DraftEditOutcome.Unsaved -> ChannelSaveResult.UNSAVED
        is DraftEditOutcome.Rejected -> ChannelSaveResult.REJECTED
    }

data class ChannelEditorSession(
    val originalLocation: Int?,
    val initialChannel: RadioChannel,
    val form: ChannelEditorForm,
    val initialForm: ChannelEditorForm,
) {
    val isDirty: Boolean
        get() = form != initialForm
}

data class WriteConfirmation(
    val id: Long,
    val deviceId: Int,
    val source: BackupSourceBinding,
    val sourceRevision: Long,
)

enum class RecoveryAction {
    WRITE_KNOWN_GOOD,
    ACKNOWLEDGE_EXTERNAL,
}

data class RecoveryRequirement(
    val source: BackupSourceBinding? = null,
    val sourceAvailable: Boolean = false,
    val deviceId: Int? = null,
    val markerValid: Boolean = true,
)

data class RecoveryConfirmation(
    val id: Long,
    val action: RecoveryAction,
    val source: BackupSourceBinding,
    val deviceId: Int?,
)

enum class DraftJournalIssueKind {
    PENDING_STALE,
    CORRUPT,
    SOURCE_INVALID,
}

data class DraftJournalIssue(
    val kind: DraftJournalIssueKind,
    val message: String,
)

enum class LocalImageStatus {
    NONE,
    SAVED,
    DIRTY,
    RECOVERED,
}

data class LocalImageState(
    val hasSource: Boolean = false,
    val hasDraft: Boolean = false,
    val recoveredDraft: Boolean = false,
    val sourceRevision: Long = 0L,
    val sourceModel: RadioModel? = null,
    val sourceSha256: String? = null,
    val sourceFileName: String? = null,
) {
    val status: LocalImageStatus
        get() = when {
            !hasSource -> LocalImageStatus.NONE
            recoveredDraft -> LocalImageStatus.RECOVERED
            hasDraft -> LocalImageStatus.DIRTY
            else -> LocalImageStatus.SAVED
        }
}

enum class DraftDecision {
    SAVE_DRAFT,
    DISCARD_AND_CONTINUE,
    CANCEL,
}

enum class WriteBlockReason {
    NO_SOURCE,
    DIRTY_DRAFT,
    RECOVERY_REQUIRED,
    NO_DEVICE,
    PERMISSION_REQUIRED,
    UNSUPPORTED_DRIVER,
    NO_PORT,
    MODEL_MISMATCH,
    BUSY,
    STALE_CONFIRMATION,
}

data class WriteEligibilityInput(
    val busy: Boolean,
    val hasSource: Boolean,
    val dirtyDraft: Boolean,
    val recoveryRequired: Boolean,
    val selectedModel: RadioModel,
    val imageModel: RadioModel?,
    val imageSha256: String?,
    val sourceRevision: Long,
    val device: UsbDeviceSummary?,
    val portAvailable: Boolean,
)

data class DisplayStatus(
    val message: String,
    val error: Boolean,
)

object DraftDecisionRules {
    fun shouldContinue(decision: DraftDecision, saveSucceeded: Boolean?): Boolean = when (decision) {
        DraftDecision.CANCEL -> false
        DraftDecision.DISCARD_AND_CONTINUE -> true
        DraftDecision.SAVE_DRAFT -> saveSucceeded == true
    }
}

object OperationalRules {
    fun displayStatus(
        operation: OperationState,
        notice: StatusNotice?,
        showNotice: Boolean = true,
    ): DisplayStatus? = when {
        operation.hasPriorityStatus -> operation.message?.let { DisplayStatus(it, operation.error) }
        showNotice && notice != null -> DisplayStatus(notice.message, notice.error)
        showNotice -> operation.message?.let { DisplayStatus(it, operation.error) }
        else -> null
    }

    fun canRequestWrite(input: WriteEligibilityInput): WriteBlockReason? {
        if (input.busy) return WriteBlockReason.BUSY
        if (!input.hasSource || input.imageModel == null || input.imageSha256.isNullOrBlank()) {
            return WriteBlockReason.NO_SOURCE
        }
        if (input.dirtyDraft) return WriteBlockReason.DIRTY_DRAFT
        if (input.recoveryRequired) return WriteBlockReason.RECOVERY_REQUIRED
        if (input.device == null) return WriteBlockReason.NO_DEVICE
        if (!input.device.hasPermission) return WriteBlockReason.PERMISSION_REQUIRED
        if (input.device.driverName == null) return WriteBlockReason.UNSUPPORTED_DRIVER
        if (!input.portAvailable || input.device.portCount <= 0) return WriteBlockReason.NO_PORT
        if (input.selectedModel != input.imageModel) return WriteBlockReason.MODEL_MISMATCH
        return null
    }

    fun canExecuteWrite(
        confirmation: WriteConfirmation?,
        input: WriteEligibilityInput,
    ): WriteBlockReason? {
        canRequestWrite(input)?.let { return it }
        if (confirmation == null) return WriteBlockReason.STALE_CONFIRMATION
        val deviceId = input.device?.deviceId
        val matches = confirmation.deviceId == deviceId &&
            confirmation.source.model == input.selectedModel &&
            confirmation.source.model == input.imageModel &&
            confirmation.source.sha256 == input.imageSha256 &&
            confirmation.sourceRevision == input.sourceRevision
        return if (matches) null else WriteBlockReason.STALE_CONFIRMATION
    }

    fun canDeleteBackup(
        imageFileName: String,
        activeSourceFileName: String?,
        hasDraft: Boolean,
        recoveryRequired: Boolean,
        recoverySourceFileName: String?,
        unresolvedDraftJournal: Boolean = false,
        protected: Boolean = false,
    ): Boolean {
        if (protected) return false
        if (unresolvedDraftJournal) return false
        if (imageFileName == activeSourceFileName) return false
        if (recoveryRequired && imageFileName == recoverySourceFileName) return false
        return true
    }

    fun cableReadiness(
        devices: List<UsbDeviceSummary>,
        selectedDeviceId: Int?,
        permissionPendingFor: Int?,
        permissionDeniedFor: Int?,
    ): CableReadiness {
        if (devices.isEmpty()) return CableReadiness.DISCONNECTED
        val selected = devices.firstOrNull { it.deviceId == selectedDeviceId }
            ?: return CableReadiness.DISCONNECTED
        if (!selected.hasPermission) {
            return when (selected.deviceId) {
                permissionPendingFor -> CableReadiness.PERMISSION_PENDING
                permissionDeniedFor -> CableReadiness.PERMISSION_DENIED
                else -> CableReadiness.PERMISSION_REQUIRED
            }
        }
        if (selected.driverName == null) return CableReadiness.UNSUPPORTED_DEVICE
        if (selected.portCount <= 0) return CableReadiness.NO_PORT
        return CableReadiness.READY
    }
}

object BackupManagementRules {
    fun isActive(backup: StoredBackup, activeSourceFileName: String?): Boolean =
        backup.imageFile.name == activeSourceFileName

    fun isOriginalProvenance(backup: StoredBackup): Boolean =
        backup.origin == BackupOrigin.RADIO_READ

    fun canDelete(
        backup: StoredBackup,
        activeSourceFileName: String?,
        hasDraft: Boolean,
        recoveryRequired: Boolean,
        recoverySourceFileName: String?,
        unresolvedDraftJournal: Boolean = false,
    ): Boolean = OperationalRules.canDeleteBackup(
        imageFileName = backup.imageFile.name,
        activeSourceFileName = activeSourceFileName,
        hasDraft = hasDraft,
        recoveryRequired = recoveryRequired,
        recoverySourceFileName = recoverySourceFileName,
        unresolvedDraftJournal = unresolvedDraftJournal,
        protected = backup.protected,
    )

    fun selectableForDeletion(
        backups: List<StoredBackup>,
        activeSourceFileName: String?,
        hasDraft: Boolean,
        recoveryRequired: Boolean,
        recoverySourceFileName: String?,
        unresolvedDraftJournal: Boolean = false,
    ): List<StoredBackup> = backups.filter {
        canDelete(
            backup = it,
            activeSourceFileName = activeSourceFileName,
            hasDraft = hasDraft,
            recoveryRequired = recoveryRequired,
            recoverySourceFileName = recoverySourceFileName,
            unresolvedDraftJournal = unresolvedDraftJournal,
        )
    }

    fun unprotectRequiresConfirmation(backup: StoredBackup): Boolean = backup.protected

    fun requiresOriginalWarning(selected: List<StoredBackup>): Boolean =
        selected.any(::isOriginalProvenance)

    fun groupByModel(backups: List<StoredBackup>): List<Pair<RadioModel, List<StoredBackup>>> =
        backups.groupBy { it.model }
            .entries
            .sortedBy { it.key.displayName }
            .map { it.key to it.value }
}

object OperationTransitions {
    fun begin(phase: OperationPhase, message: String, token: Long, totalBlocks: Int = 0): OperationState =
        OperationState(
            phase = phase,
            message = message,
            token = token,
            totalBlocks = totalBlocks,
            completedBlocks = 0,
        )

    fun progress(
        current: OperationState,
        token: Long,
        phase: OperationPhase,
        message: String,
        completedBlocks: Int = 0,
        totalBlocks: Int = 0,
    ): OperationState {
        if (current.token != token || !current.isBusy) return current
        val safeTotal = totalBlocks.coerceAtLeast(0)
        val safeCompleted = completedBlocks.coerceIn(0, safeTotal)
        return current.copy(
            phase = phase,
            message = message,
            completedBlocks = safeCompleted,
            totalBlocks = safeTotal,
        )
    }

    fun verified(current: OperationState, token: Long, message: String): OperationState {
        if (current.token != token) return current
        return current.copy(
            phase = OperationPhase.VERIFIED,
            message = message,
            error = false,
            completedBlocks = current.totalBlocks,
        )
    }

    fun failed(
        current: OperationState,
        token: Long,
        message: String,
        recoveryRequired: Boolean = false,
    ): OperationState {
        if (current.token != token) return current
        return current.copy(
            phase = if (recoveryRequired) OperationPhase.RECOVERY_REQUIRED else OperationPhase.FAILED,
            message = message,
            error = true,
        )
    }

    fun stale(current: OperationState, token: Long): Boolean = current.token != 0L && current.token != token
}
