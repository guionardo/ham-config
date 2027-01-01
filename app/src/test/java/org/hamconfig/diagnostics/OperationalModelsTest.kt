package org.hamconfig.diagnostics

import org.hamconfig.radio.BackupSourceBinding
import org.hamconfig.radio.RadioModel
import org.hamconfig.usb.UsbDeviceSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OperationalModelsTest {
    private fun device(
        id: Int = 5,
        permission: Boolean = true,
        driver: String? = "CH34x",
        ports: Int = 1,
    ) = UsbDeviceSummary(
        deviceId = id,
        vendorId = 0x1a86,
        productId = 0x7523,
        productName = "USB2.0-Serial",
        manufacturerName = null,
        driverName = driver,
        portCount = ports,
        hasPermission = permission,
        interfaceSummary = null,
        endpointSummary = null,
    )

    @Test
    fun `cable readiness is independent and never implies identified radio`() {
        assertEquals(CableReadiness.DISCONNECTED, OperationalRules.cableReadiness(emptyList(), null, null, null))
        assertEquals(CableReadiness.PERMISSION_REQUIRED, OperationalRules.cableReadiness(listOf(device(permission = false)), 5, null, null))
        assertEquals(CableReadiness.PERMISSION_PENDING, OperationalRules.cableReadiness(listOf(device(permission = false)), 5, 5, null))
        assertEquals(CableReadiness.PERMISSION_DENIED, OperationalRules.cableReadiness(listOf(device(permission = false)), 5, null, 5))
        assertEquals(CableReadiness.UNSUPPORTED_DEVICE, OperationalRules.cableReadiness(listOf(device(driver = null)), 5, null, null))
        assertEquals(CableReadiness.NO_PORT, OperationalRules.cableReadiness(listOf(device(ports = 0)), 5, null, null))
        assertEquals(CableReadiness.READY, OperationalRules.cableReadiness(listOf(device()), 5, null, null))
    }

    @Test
    fun `write authorization blocks dirty mismatch permission database and recovery cases`() {
        val ready = WriteEligibilityInput(
            busy = false, hasSource = true, dirtyDraft = false, recoveryRequired = false,
            selectedModel = RadioModel.BAOFENG_UV5R, imageModel = RadioModel.BAOFENG_UV5R,
            imageSha256 = "abc", sourceRevision = 3, device = device(), portAvailable = true,
        )
        assertNull(OperationalRules.canRequestWrite(ready))
        assertEquals(WriteBlockReason.BUSY, OperationalRules.canRequestWrite(ready.copy(busy = true)))
        assertEquals(WriteBlockReason.NO_SOURCE, OperationalRules.canRequestWrite(ready.copy(hasSource = false)))
        assertEquals(WriteBlockReason.DIRTY_DRAFT, OperationalRules.canRequestWrite(ready.copy(dirtyDraft = true)))
        assertEquals(WriteBlockReason.RECOVERY_REQUIRED, OperationalRules.canRequestWrite(ready.copy(recoveryRequired = true)))
        assertEquals(WriteBlockReason.NO_DEVICE, OperationalRules.canRequestWrite(ready.copy(device = null)))
        assertEquals(WriteBlockReason.PERMISSION_REQUIRED, OperationalRules.canRequestWrite(ready.copy(device = device(permission = false))))
        assertEquals(WriteBlockReason.UNSUPPORTED_DRIVER, OperationalRules.canRequestWrite(ready.copy(device = device(driver = null))))
        assertEquals(WriteBlockReason.NO_PORT, OperationalRules.canRequestWrite(ready.copy(device = device(ports = 0))))
        assertEquals(WriteBlockReason.MODEL_MISMATCH, OperationalRules.canRequestWrite(ready.copy(selectedModel = RadioModel.RETE_VIS_RT85)))
    }

    @Test
    fun `confirmation is invalidated by device model image hash revision or dirty state changes`() {
        val input = WriteEligibilityInput(
            busy = false, hasSource = true, dirtyDraft = false, recoveryRequired = false,
            selectedModel = RadioModel.BAOFENG_UV5R, imageModel = RadioModel.BAOFENG_UV5R,
            imageSha256 = "abc", sourceRevision = 3, device = device(), portAvailable = true,
        )
        val source = BackupSourceBinding(
            model = RadioModel.BAOFENG_UV5R,
            firmwareLabel = "HN5RV011",
            baseType = "N5RV",
            size = 6472,
            sha256 = "abc",
            imageFileName = "backup.img",
            metadataFileName = "backup.txt",
            directoryPath = "/backups",
        )
        val confirmation = WriteConfirmation(1, 5, source, 3)
        assertNull(OperationalRules.canExecuteWrite(confirmation, input))
        assertEquals(WriteBlockReason.STALE_CONFIRMATION, OperationalRules.canExecuteWrite(null, input))
        assertEquals(WriteBlockReason.STALE_CONFIRMATION, OperationalRules.canExecuteWrite(confirmation.copy(deviceId = 6), input))
        assertEquals(WriteBlockReason.STALE_CONFIRMATION, OperationalRules.canExecuteWrite(confirmation.copy(source = source.copy(sha256 = "new")), input))
        assertEquals(WriteBlockReason.STALE_CONFIRMATION, OperationalRules.canExecuteWrite(confirmation.copy(sourceRevision = 4), input))
        assertEquals(WriteBlockReason.STALE_CONFIRMATION, OperationalRules.canExecuteWrite(confirmation, input.copy(device = device(id = 6))))
        assertEquals(WriteBlockReason.DIRTY_DRAFT, OperationalRules.canExecuteWrite(confirmation, input.copy(dirtyDraft = true)))
    }



    @Test
    fun `active image draft and recovery source backups cannot be deleted`() {
        assertFalse(OperationalRules.canDeleteBackup("draft.img", "draft.img", true, false, null))
        assertTrue(OperationalRules.canDeleteBackup("other.img", "draft.img", true, false, null))
        assertFalse(OperationalRules.canDeleteBackup("active.img", "active.img", false, false, null))
        assertFalse(OperationalRules.canDeleteBackup("recovery.img", null, false, true, "recovery.img"))
        assertTrue(OperationalRules.canDeleteBackup("other.img", null, false, true, "recovery.img"))
    }


    @Test
    fun `local image state distinguishes none saved dirty and recovered without implying programmed radio`() {
        assertEquals(LocalImageStatus.NONE, LocalImageState().status)
        val saved = LocalImageState(
            hasSource = true,
            hasDraft = false,
            sourceModel = RadioModel.BAOFENG_UV5R,
            sourceSha256 = "abc",
            sourceFileName = "backup.img",
            sourceRevision = 2,
        )
        assertEquals(LocalImageStatus.SAVED, saved.status)
        assertEquals(LocalImageStatus.DIRTY, saved.copy(hasDraft = true).status)
        assertEquals(LocalImageStatus.RECOVERED, saved.copy(hasDraft = true, recoveredDraft = true).status)
        // Saving or opening a local image only updates the source; operation starts idle, never verified.
        assertFalse(OperationState().phase == OperationPhase.VERIFIED)
        assertFalse(OperationState().isBusy)
    }

    @Test
    fun `disconnect reconnect and selection changes update cable readiness without identifying a radio`() {
        val first = device(id = 5)
        val second = device(id = 6, permission = false)
        assertEquals(
            CableReadiness.READY,
            OperationalRules.cableReadiness(listOf(first), selectedDeviceId = 5, permissionPendingFor = null, permissionDeniedFor = null),
        )
        // Selected device disappears: cable is disconnected, even if another device remains.
        assertEquals(
            CableReadiness.DISCONNECTED,
            OperationalRules.cableReadiness(listOf(second), selectedDeviceId = 5, permissionPendingFor = null, permissionDeniedFor = null),
        )
        // Reconnect/selection of an unpermitted device requires permission, not radio identity.
        assertEquals(
            CableReadiness.PERMISSION_REQUIRED,
            OperationalRules.cableReadiness(listOf(second), selectedDeviceId = 6, permissionPendingFor = null, permissionDeniedFor = null),
        )
        assertEquals(
            CableReadiness.READY,
            OperationalRules.cableReadiness(listOf(second.copy(hasPermission = true)), selectedDeviceId = 6, permissionPendingFor = null, permissionDeniedFor = null),
        )
    }

    @Test
    fun `read failure and driver done callback never look verified`() {
        val reading = OperationTransitions.begin(OperationPhase.READING, "Reading radio…", token = 21)
        assertTrue(reading.indeterminateProgress)
        val readFailed = OperationTransitions.failed(reading, 21, "Radio read failed")
        assertEquals(OperationPhase.FAILED, readFailed.phase)
        assertTrue(readFailed.error)
        assertFalse(readFailed.isBusy)
        assertFalse(readFailed.phase == OperationPhase.VERIFIED)

        val writing = OperationTransitions.begin(OperationPhase.WRITING, "Writing", token = 22, totalBlocks = 402)
        val doneCallback = OperationTransitions.progress(
            writing, 22, OperationPhase.VERIFYING, "Write transferred; finishing verification…",
        )
        assertTrue(doneCallback.isBusy)
        assertFalse(doneCallback.phase == OperationPhase.VERIFIED)
        val verified = OperationTransitions.verified(doneCallback, 22, "Write verified")
        assertEquals(OperationPhase.VERIFIED, verified.phase)
        assertFalse(verified.error)
        assertFalse(verified.isBusy)
    }

    @Test
    fun `concurrent or repeated action is blocked and stale completion cannot overwrite new state`() {
        val input = WriteEligibilityInput(
            busy = true, hasSource = true, dirtyDraft = false, recoveryRequired = false,
            selectedModel = RadioModel.BAOFENG_UV5R, imageModel = RadioModel.BAOFENG_UV5R,
            imageSha256 = "abc", sourceRevision = 1, device = device(), portAvailable = true,
        )
        assertEquals(WriteBlockReason.BUSY, OperationalRules.canRequestWrite(input))
        val active = OperationTransitions.begin(OperationPhase.WRITING, "Writing", token = 30, totalBlocks = 10)
        val otherProgress = OperationTransitions.progress(active, 31, OperationPhase.WRITING, "other", 5, 10)
        assertEquals(active, otherProgress)
        assertEquals(OperationPhase.RECOVERY_REQUIRED, OperationTransitions.failed(active, 30, "interrupted", recoveryRequired = true).phase)
        assertEquals(OperationPhase.WRITING, OperationTransitions.verified(active, 31, "stale").phase)
    }

    @Test
    fun `gps or usb notices do not mask active failure or recovery operation status`() {
        val active = OperationState(phase = OperationPhase.WRITING, message = "Writing 10/100", token = 4, completedBlocks = 10, totalBlocks = 100)
        val notice = StatusNotice("USB permission granted.")
        assertEquals(DisplayStatus("Writing 10/100", false), OperationalRules.displayStatus(active, notice, showNotice = true))
        assertEquals(DisplayStatus("Writing 10/100", false), OperationalRules.displayStatus(active, notice, showNotice = false))

        val failed = OperationState(phase = OperationPhase.RECOVERY_REQUIRED, message = "Restore backup", token = 4, error = true)
        assertEquals(DisplayStatus("Restore backup", true), OperationalRules.displayStatus(failed, notice, showNotice = false))

        assertEquals(DisplayStatus("USB permission granted.", false), OperationalRules.displayStatus(OperationState(), notice, showNotice = true))
        assertNull(OperationalRules.displayStatus(OperationState(), notice, showNotice = false))
    }

    @Test
    fun `draft replacement decisions save discard cancel and failed save semantics`() {
        assertFalse(DraftDecisionRules.shouldContinue(DraftDecision.CANCEL, saveSucceeded = null))
        assertTrue(DraftDecisionRules.shouldContinue(DraftDecision.DISCARD_AND_CONTINUE, saveSucceeded = null))
        assertTrue(DraftDecisionRules.shouldContinue(DraftDecision.SAVE_DRAFT, saveSucceeded = true))
        assertFalse(DraftDecisionRules.shouldContinue(DraftDecision.SAVE_DRAFT, saveSucceeded = false))
        assertFalse(DraftDecisionRules.shouldContinue(DraftDecision.SAVE_DRAFT, saveSucceeded = null))
    }

    @Test
    fun `channel save outcomes preserve persisted unsaved and rejected journal semantics`() {
        assertEquals(
            ChannelSaveResult.PERSISTED,
            draftEditOutcomeToChannelSaveResult(DraftEditOutcome.Persisted),
        )
        assertEquals(
            ChannelSaveResult.UNSAVED,
            draftEditOutcomeToChannelSaveResult(DraftEditOutcome.Unsaved(java.io.IOException("storage unavailable"))),
        )
        assertEquals(
            ChannelSaveResult.REJECTED,
            draftEditOutcomeToChannelSaveResult(DraftEditOutcome.Rejected(java.io.IOException("denied"))),
        )
        assertEquals(ChannelSaveResult.PERSISTED, ChannelSaveResult.valueOf("PERSISTED"))
        assertEquals(ChannelSaveResult.UNSAVED, ChannelSaveResult.valueOf("UNSAVED"))
        assertEquals(ChannelSaveResult.REJECTED, ChannelSaveResult.valueOf("REJECTED"))
        assertEquals(ChannelSaveResult.BLOCKED, ChannelSaveResult.valueOf("BLOCKED"))
    }

    @Test
    fun `operation transitions expose progress only from the active token`() {
        val started = OperationTransitions.begin(OperationPhase.READING, "Reading", token = 7)
        assertTrue(started.isBusy)
        assertTrue(started.indeterminateProgress)
        assertFalse(started.error)

        val writing = OperationTransitions.begin(OperationPhase.WRITING, "Writing", token = 8, totalBlocks = 100)
        val progress = OperationTransitions.progress(writing, 8, OperationPhase.WRITING, "Writing 25/100", 25, 100)
        assertEquals(25, progress.completedBlocks)
        assertEquals(100, progress.totalBlocks)
        assertEquals(progress, OperationTransitions.progress(progress, 7, OperationPhase.WRITING, "stale", 99, 100))
        assertEquals(OperationPhase.WRITING, OperationTransitions.failed(progress, 7, "stale").phase)
        val verified = OperationTransitions.verified(progress, 8, "verified")
        assertEquals(OperationPhase.VERIFIED, verified.phase)
        assertFalse(verified.isBusy)
        assertFalse(verified.error)
        val failed = OperationTransitions.failed(progress, 8, "failed")
        assertEquals(OperationPhase.FAILED, failed.phase)
        assertTrue(failed.error)
        val recovery = OperationTransitions.failed(progress, 8, "recovery", recoveryRequired = true)
        assertEquals(OperationPhase.RECOVERY_REQUIRED, recovery.phase)
        assertTrue(recovery.isRecoveryRequired)
        assertFalse(recovery.isBusy)
    }
}
