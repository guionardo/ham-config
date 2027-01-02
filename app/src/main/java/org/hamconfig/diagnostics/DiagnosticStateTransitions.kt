package org.hamconfig.diagnostics

import org.hamconfig.config.RadioConfiguration
import org.hamconfig.radio.RadioImage

/**
 * Production UI-state transitions for source replacement/discard. These keep
 * durable safety state (recovery barrier and draft-journal issues) independent
 * of ordinary operation and notice status.
 */
object DiagnosticStateTransitions {
    fun sourceLoaded(
        state: DiagnosticUiState,
        token: Long,
        image: RadioImage,
        summary: BackupSummary,
        configuration: RadioConfiguration,
        revision: Long,
        notice: String,
    ): DiagnosticUiState {
        if (state.operation.token != token) return state
        return state.copy(
            operation = OperationState(),
            notice = StatusNotice(notice),
            lastBackup = summary,
            configuration = configuration,
            reviewSource = configuration,
            importPreview = null,
            configDirty = false,
            localImage = LocalImageState(
                hasSource = true,
                sourceRevision = revision,
                sourceModel = image.model,
                sourceSha256 = summary.sha256,
                sourceFileName = summary.imageFileName,
            ),
            writeConfirmation = null,
            draftPersistenceError = null,
            channelEditor = null,
        )
    }

    fun draftDiscarded(
        state: DiagnosticUiState,
        configuration: RadioConfiguration,
        notice: String,
    ): DiagnosticUiState = state.copy(
        configuration = configuration,
        importPreview = null,
        configDirty = false,
        localImage = state.localImage.copy(hasSource = true, hasDraft = false, recoveredDraft = false),
        notice = StatusNotice(notice),
        operation = OperationState(),
        writeConfirmation = null,
        draftPersistenceError = null,
        channelEditor = null,
    )
}
