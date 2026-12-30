package org.hamconfig.diagnostics

import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.radio.BackupSourceBinding
import org.hamconfig.radio.RadioBackupStore
import org.hamconfig.radio.RadioDriver
import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioIdentity
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.RadioWriteProgress
import org.hamconfig.radio.toSourceBinding
import org.hamconfig.transport.SerialTransport
import org.hamconfig.usb.UsbDeviceSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RecoveryCoordinatorTest {
    private data class Env(
        val root: File,
        val backupStore: RadioBackupStore,
        val intentStore: WriteIntentStore,
        val orchestrator: WriteOrchestrator,
        val coordinator: RecoveryCoordinator,
        val binding: BackupSourceBinding,
        val image: RadioImage,
        val driver: FakeDriver,
        val cleanup: () -> Unit,
    )

    private fun environment(): Env {
        val root = Files.createTempDirectory("recovery-coordinator").toFile()
        val backupStore = RadioBackupStore(File(root, "backups"))
        val image = RadioImage(
            model = RadioModel.BAOFENG_UV5R,
            identity = RadioIdentity(
                model = RadioModel.BAOFENG_UV5R,
                identHex = "AA 42 46 42 32 39 31 DD",
                firmwareLabel = "Ver  BFB291",
                firmwareHex = "20 20 56 65 72 20 20 42 46 42 32 39 31 20",
                baseType = "BFB",
                isOriginalFirmware = false,
            ),
            bytes = ByteArray(0x1948) { index -> (index * 7 + 3).toByte() },
        )
        backupStore.save(image)
        val entry = checkNotNull(backupStore.listSavedBackups().firstOrNull())
        val intentStore = WriteIntentStore(File(root, "write-recovery"))
        val driver = FakeDriver(RadioModel.BAOFENG_UV5R)
        val orchestrator = WriteOrchestrator(
            backupStore = backupStore,
            writeIntentStore = intentStore,
            drivers = mapOf(RadioModel.BAOFENG_UV5R to driver),
        )
        val coordinator = RecoveryCoordinator(backupStore, intentStore, orchestrator)
        return Env(
            root = root,
            backupStore = backupStore,
            intentStore = intentStore,
            orchestrator = orchestrator,
            coordinator = coordinator,
            binding = entry.toSourceBinding(),
            image = image,
            driver = driver,
            cleanup = { root.deleteRecursively() },
        )
    }

    private fun device(permission: Boolean = true) = UsbDeviceSummary(
        deviceId = 5,
        vendorId = 0x1a86,
        productId = 0x7523,
        productName = "USB2.0-Serial",
        manufacturerName = null,
        driverName = "CH34x",
        portCount = 1,
        hasPermission = permission,
        interfaceSummary = null,
        endpointSummary = null,
    )

    private fun sampleConfiguration() = RadioConfiguration(
        model = RadioModel.BAOFENG_UV5R,
        capabilities = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R),
        channels = emptyList(),
        settings = emptyList(),
    )

    private fun stateWithRecovery(requirement: RecoveryRequirement): DiagnosticUiState {
        val summary = BackupSummary(
            model = requirement.source!!.model,
            modelName = requirement.source.model.displayName,
            firmwareLabel = requirement.source.firmwareLabel,
            baseType = requirement.source.baseType,
            size = requirement.source.size,
            sha256 = requirement.source.sha256,
            imageFileName = requirement.source.imageFileName,
            metadataFileName = requirement.source.metadataFileName,
            directoryPath = requirement.source.directoryPath,
        )
        return DiagnosticUiState(
            devices = listOf(device()),
            selectedDeviceId = 5,
            selectedRadioModel = requirement.source.model,
            cableReadiness = CableReadiness.READY,
            operation = OperationTransitions.begin(OperationPhase.WRITING, "Writing", token = 9, totalBlocks = 10),
            lastBackup = summary,
            configuration = sampleConfiguration(),
            configDirty = false,
            localImage = LocalImageState(
                hasSource = true,
                sourceRevision = 1,
                sourceModel = requirement.source.model,
                sourceSha256 = requirement.source.sha256,
                sourceFileName = requirement.source.imageFileName,
            ),
            recovery = requirement,
        )
    }

    @Test
    fun `interrupted write marker survives restart and ordinary writes stay blocked`() {
        val env = environment()
        try {
            env.intentStore.save(env.binding, deviceId = 5)
            val restarted = RecoveryCoordinator(
                env.backupStore,
                WriteIntentStore(env.intentStoreDirectory()),
                env.orchestrator,
            )
            val loaded = restarted.loadRequirement()
            assertNotNull(loaded)
            val requirement = checkNotNull(loaded)
            assertTrue(requirement.markerValid)
            assertTrue(requirement.sourceAvailable)
            assertEquals(env.binding, requirement.source)

            val state = stateWithRecovery(requirement)
            val input = WriteEligibilityInput(
                busy = false,
                hasSource = true,
                dirtyDraft = false,
                recoveryRequired = state.recoveryRequired,
                selectedModel = RadioModel.BAOFENG_UV5R,
                imageModel = RadioModel.BAOFENG_UV5R,
                imageSha256 = env.binding.sha256,
                sourceRevision = 1,
                device = device(),
                portAvailable = true,
            )
            assertEquals(WriteBlockReason.RECOVERY_REQUIRED, OperationalRules.canRequestWrite(input))
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `recovery remains after read open and discard transitions`() {
        val env = environment()
        try {
            env.intentStore.save(env.binding, deviceId = 5)
            val requirement = checkNotNull(env.coordinator.loadRequirement())
            val initial = stateWithRecovery(requirement)

            val readState = DiagnosticStateTransitions.sourceLoaded(
                state = initial,
                token = 9,
                image = env.image,
                summary = checkNotNull(initial.lastBackup),
                configuration = sampleConfiguration(),
                revision = 2,
                notice = "Read completed",
            )
            assertEquals(requirement, readState.recovery)
            assertTrue(readState.recoveryRequired)
            assertNull(readState.draftPersistenceError)

            val loadState = DiagnosticStateTransitions.sourceLoaded(
                state = readState,
                token = 0,
                image = env.image,
                summary = checkNotNull(initial.lastBackup),
                configuration = sampleConfiguration(),
                revision = 3,
                notice = "Backup loaded",
            )
            assertEquals(requirement, loadState.recovery)
            assertTrue(loadState.recoveryRequired)

            val discarded = DiagnosticStateTransitions.draftDiscarded(
                state = loadState,
                configuration = sampleConfiguration(),
                notice = "Changes discarded",
            )
            assertEquals(requirement, discarded.recovery)
            assertTrue(discarded.recoveryRequired)
            assertTrue(env.intentStore.exists())
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `stale cached source cannot clear recovery marker`() {
        val env = environment()
        try {
            env.intentStore.save(env.binding, deviceId = 5)
            val requirement = checkNotNull(env.coordinator.loadRequirement())
            val imageFile = File(env.binding.directoryPath, env.binding.imageFileName)
            val originalBytes = imageFile.readBytes()
            imageFile.delete()
            // A stale cached RadioImage/binding in memory must not be accepted when the persisted file is missing.
            val confirmation = RecoveryConfirmation(
                id = 1,
                action = RecoveryAction.ACKNOWLEDGE_EXTERNAL,
                source = env.binding,
                deviceId = null,
            )
            val error = assertThrows(RadioException::class.java) {
                env.coordinator.acknowledgeExternal(
                    requirement = requirement,
                    confirmation = confirmation,
                    currentSource = env.binding,
                    currentDraftDirty = false,
                )
            }
            assertTrue(error.message.orEmpty().contains("separately verified known-good backup"))
            assertTrue(env.intentStore.exists())

            // Corrupting the persisted bytes must also fail closed.
            imageFile.writeBytes(originalBytes.copyOf().also { it[0x20] = (it[0x20].toInt() xor 0xFF).toByte() })
            assertThrows(RadioException::class.java) {
                env.coordinator.acknowledgeExternal(
                    requirement = requirement,
                    confirmation = confirmation,
                    currentSource = env.binding,
                    currentDraftDirty = false,
                )
            }
            assertTrue(env.intentStore.exists())

            // Restoring the exact persisted source permits an explicit acknowledgment.
            imageFile.writeBytes(originalBytes)
            val validated = env.coordinator.acknowledgeExternal(
                requirement = requirement,
                confirmation = confirmation,
                currentSource = env.binding,
                currentDraftDirty = false,
            )
            assertEquals(env.binding, validated)
            assertFalse(env.intentStore.exists())
            assertNull(env.coordinator.loadRequirement())
            val restarted = RecoveryCoordinator(
                env.backupStore,
                WriteIntentStore(env.intentStoreDirectory()),
                env.orchestrator,
            )
            assertNull(restarted.loadRequirement())
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `explicit verified recovery write clears marker and survives restart`() {
        val env = environment()
        try {
            env.intentStore.save(env.binding, deviceId = 5)
            val requirement = checkNotNull(env.coordinator.loadRequirement())
            val confirmation = RecoveryConfirmation(
                id = 2,
                action = RecoveryAction.WRITE_KNOWN_GOOD,
                source = env.binding,
                deviceId = 5,
            )
            var preflightCalls = 0
            val verified = env.coordinator.executeRecoveryWrite(
                requirement = requirement,
                confirmation = confirmation,
                deviceId = 5,
                preflight = { preflightCalls++ },
                prepareTransport = { _, _ -> NoopTransport() },
            ) { }

            assertEquals(env.binding.sha256, verified.sha256)
            assertEquals(1, preflightCalls)
            assertEquals(1, env.driver.writeCount)
            assertFalse(env.intentStore.exists())
            assertNull(env.coordinator.loadRequirement())
            val restarted = RecoveryCoordinator(
                env.backupStore,
                WriteIntentStore(env.intentStoreDirectory()),
                env.orchestrator,
            )
            assertNull(restarted.loadRequirement())
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `failed recovery write keeps marker and restart still requires recovery`() {
        val env = environment()
        try {
            env.intentStore.save(env.binding, deviceId = 5)
            val requirement = checkNotNull(env.coordinator.loadRequirement())
            env.driver.failure = RadioException("Simulated verification failure")
            val confirmation = RecoveryConfirmation(
                id = 3,
                action = RecoveryAction.WRITE_KNOWN_GOOD,
                source = env.binding,
                deviceId = 5,
            )
            assertThrows(RadioException::class.java) {
                env.coordinator.executeRecoveryWrite(
                    requirement = requirement,
                    confirmation = confirmation,
                    deviceId = 5,
                    preflight = {},
                    prepareTransport = { _, _ -> NoopTransport() },
                ) { }
            }
            assertTrue(env.intentStore.exists())
            val restarted = RecoveryCoordinator(
                env.backupStore,
                WriteIntentStore(env.intentStoreDirectory()),
                env.orchestrator,
            )
            val reopened = checkNotNull(restarted.loadRequirement())
            assertEquals(env.binding, reopened.source)
            assertTrue(reopened.sourceAvailable)
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `recovery without marker source can be resolved with separately verified loaded backup`() {
        val env = environment()
        try {
            // Simulate a marker whose original source file is missing/corrupt.
            env.intentStore.save(env.binding.copy(imageFileName = "missing.img"), deviceId = 5)
            val newImage = RadioImage(
                model = env.image.model,
                identity = env.image.identity,
                bytes = env.image.bytes.copyOf().also { it[0x30] = 0x7F },
            )
            env.backupStore.save(newImage)
            val newEntry = env.backupStore.listSavedBackups().first { it.imageFile.name != env.binding.imageFileName }
            val newBinding = newEntry.toSourceBinding()
            val requirement = checkNotNull(env.coordinator.loadRequirement())
            assertFalse(requirement.sourceAvailable)

            val confirmation = RecoveryConfirmation(
                id = 4,
                action = RecoveryAction.ACKNOWLEDGE_EXTERNAL,
                source = newBinding,
                deviceId = null,
            )
            val selected = env.coordinator.acknowledgeExternal(
                requirement = requirement,
                confirmation = confirmation,
                currentSource = newBinding,
                currentDraftDirty = false,
            )
            assertEquals(newBinding, selected)
            assertFalse(env.intentStore.exists())
        } finally {
            env.cleanup()
        }
    }

    private fun Env.intentStoreDirectory(): File = File(root, "write-recovery")

    private class FakeDriver(
        override val model: RadioModel,
        var failure: RadioException? = null,
    ) : RadioDriver {
        override val baudRate: Int = 115200
        var writeCount = 0

        override fun read(transport: SerialTransport): RadioImage = error("not used")

        override fun write(
            transport: SerialTransport,
            image: RadioImage,
            onProgress: (RadioWriteProgress) -> Unit,
        ): RadioImage {
            writeCount++
            failure?.let { throw it }
            return image
        }
    }

    private class NoopTransport : SerialTransport {
        override val description: String = "noop"
        override fun open() = Unit
        override fun write(bytes: ByteArray) = Unit
        override fun read(timeoutMs: Int): ByteArray = ByteArray(0)
        override fun close() = Unit
    }
}
