package org.hamconfig.diagnostics

import org.hamconfig.config.ChannelMode
import org.hamconfig.config.Duplex
import org.hamconfig.config.PowerLevel
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioSettingField
import org.hamconfig.config.ToneMode
import org.hamconfig.radio.RadioBackupStore
import org.hamconfig.radio.RadioIdentity
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class DraftJournalCoordinatorTest {
    private data class Env(
        val root: File,
        val journalStore: DraftJournalStore,
        val backupStore: RadioBackupStore,
        val coordinator: DraftJournalCoordinator,
        val snapshot: DraftSnapshot,
        val failMove: (Boolean) -> Unit,
        val failPending: (Boolean) -> Unit,
        val cleanup: () -> Unit,
    )

    private fun environment(): Env {
        val root = Files.createTempDirectory("draft-coordinator").toFile()
        val backupStore = RadioBackupStore(File(root, "backups"))
        val image = RadioImage(
            model = RadioModel.BAOFENG_UV5R,
            identity = RadioIdentity(
                model = RadioModel.BAOFENG_UV5R,
                identHex = "AA 42 46 42 32 39 31 DD",
                firmwareLabel = "HN5RV011",
                firmwareHex = "20 20 56 65 72 20 20 42 46 42 32 39 31 20",
                baseType = "N5RV",
                isOriginalFirmware = false,
            ),
            bytes = ByteArray(0x1948) { index -> (index * 11 + 5).toByte() },
        )
        backupStore.save(image)
        val entry = checkNotNull(backupStore.listSavedBackups().firstOrNull())
        val source = DraftSource(
            model = entry.model,
            firmwareLabel = entry.identity.firmwareLabel,
            baseType = entry.identity.baseType,
            size = entry.size,
            sha256 = entry.sha256,
            imageFileName = entry.imageFile.name,
            metadataFileName = entry.metadataFile.name,
            directoryPath = entry.imageFile.parentFile?.absolutePath.orEmpty(),
        )
        var shouldFail = false
        var shouldFailPending = false
        val journalStore = DraftJournalStore(
            File(root, "draft-journal"),
            replaceJournal = { temporary, target ->
                if (shouldFail) throw IOException("simulated journal replace failure")
                Files.move(
                    temporary.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            },
            writePendingMarker = { file ->
                if (shouldFailPending) throw IOException("simulated pending marker failure")
                file.writeText("pending\n")
            },
        )
        val snapshot = DraftSnapshot(source, configuration("SRC001", 3))
        return Env(
            root = root,
            journalStore = journalStore,
            backupStore = backupStore,
            coordinator = DraftJournalCoordinator(journalStore, backupStore),
            snapshot = snapshot,
            failMove = { shouldFail = it },
            failPending = { shouldFailPending = it },
            cleanup = { root.deleteRecursively() },
        )
    }

    private fun configuration(channelName: String, squelch: Int) = RadioConfiguration(
        model = RadioModel.BAOFENG_UV5R,
        capabilities = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R),
        channels = listOf(
            RadioChannel(
                location = 1,
                name = channelName,
                rxFrequencyHz = 462_125_000L,
                duplex = Duplex.PLUS,
                offsetHz = 5_000_000L,
                toneMode = ToneMode.CROSS,
                txToneHz = 100.0,
                rxToneHz = 88.5,
                dtcsCode = 25,
                rxDtcsCode = 23,
                dtcsPolarity = "NR",
                crossMode = "Tone->DTCS",
                mode = ChannelMode.NFM,
                tuningStepKhz = 12.5,
                skip = true,
                power = PowerLevel.LOW,
                comment = "draft",
            ),
        ),
        settings = listOf(RadioSettingField("squelch", "Squelch", squelch, 0, 9)),
    )

    @Test
    fun `failed persistence preserves previous journal and restart fails closed instead of restoring stale draft`() {
        val env = environment()
        try {
            val first = env.snapshot
            assertTrue(env.coordinator.persist(first).isSuccess)
            assertEquals(first.configuration, env.journalStore.load().configuration)
            assertFalse(env.journalStore.hasPending())

            val second = first.copy(configuration = configuration("STALE02", 7))
            env.failMove(true)
            var inMemory = first.configuration
            val outcome = env.coordinator.updateDraft(second) { inMemory = second.configuration }
            assertTrue(outcome is DraftEditOutcome.Unsaved)
            assertEquals(second.configuration, inMemory)
            // Previous journal remains intact and a durable pending marker records the incomplete update.
            assertEquals(first.configuration, env.journalStore.load().configuration)
            assertTrue(env.journalStore.hasPending())

            // A new process must fail closed instead of silently restoring the stale previous journal.
            val restarted = DraftJournalCoordinator(env.journalStore, env.backupStore)
            val restored = restarted.restore()
            assertTrue(restored is DraftRestoreOutcome.Unrecoverable)
            assertEquals(DraftJournalIssueKind.PENDING_STALE, (restored as DraftRestoreOutcome.Unrecoverable).kind)
            assertTrue(restarted.persist(second).isFailure)
            assertTrue(restarted.clearForReplacement().isFailure)
            assertEquals(first.configuration, env.journalStore.load().configuration)

            assertTrue(restarted.discardUnresolvedJournal().isSuccess)
            assertFalse(env.journalStore.exists())
            assertFalse(env.journalStore.hasPending())
            val afterDiscard = DraftJournalCoordinator(env.journalStore, env.backupStore)
            assertEquals(DraftRestoreOutcome.Empty, afterDiscard.restore())
            env.failMove(false)
            assertTrue(afterDiscard.persist(second).isSuccess)
            assertEquals(second.configuration, env.journalStore.load().configuration)
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `pending marker failure rejects edit before publishing and restart restores previous committed draft`() {
        val env = environment()
        try {
            val first = env.snapshot
            assertTrue(env.coordinator.persist(first).isSuccess)
            val rejected = first.copy(configuration = configuration("REJECT2", 7))
            var inMemory = first.configuration
            env.failPending(true)
            val outcome = env.coordinator.updateDraft(rejected) { inMemory = rejected.configuration }
            assertTrue(outcome is DraftEditOutcome.Rejected)
            assertEquals(first.configuration, inMemory)
            assertFalse(env.journalStore.hasPending())
            assertEquals(first.configuration, env.journalStore.load().configuration)

            // Restart sees the previous committed draft, matching the rejected in-memory state.
            val restarted = DraftJournalCoordinator(env.journalStore, env.backupStore)
            val restored = restarted.restore()
            assertTrue(restored is DraftRestoreOutcome.Restored)
            assertEquals(first.configuration, (restored as DraftRestoreOutcome.Restored).snapshot.configuration)

            // Once the barrier can be established, the same edit is accepted and persisted.
            env.failPending(false)
            val accepted = first.copy(configuration = configuration("ACCEPT3", 8))
            var acceptedInMemory: org.hamconfig.config.RadioConfiguration? = null
            val acceptedOutcome = env.coordinator.updateDraft(accepted) {
                acceptedInMemory = accepted.configuration
            }
            assertEquals(DraftEditOutcome.Persisted, acceptedOutcome)
            assertEquals(accepted.configuration, acceptedInMemory)
            assertEquals(accepted.configuration, env.journalStore.load().configuration)
            assertFalse(env.journalStore.hasPending())
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `unresolved journal blocks backup deletion until explicit discard while write recovery guard stays separate`() {
        val env = environment()
        try {
            val first = env.snapshot
            assertTrue(env.coordinator.persist(first).isSuccess)
            env.failMove(true)
            val outcome = env.coordinator.updateDraft(
                first.copy(configuration = configuration("STALE02", 7)),
            ) { }
            assertTrue(outcome is DraftEditOutcome.Unsaved)

            val restarted = DraftJournalCoordinator(env.journalStore, env.backupStore)
            val restored = restarted.restore()
            assertTrue(restored is DraftRestoreOutcome.Unrecoverable)
            val sourceFileName = first.source.imageFileName
            assertTrue(restarted.hasUnresolvedIssue())
            assertFalse(
                OperationalRules.canDeleteBackup(
                    imageFileName = sourceFileName,
                    activeSourceFileName = null,
                    hasDraft = false,
                    recoveryRequired = false,
                    recoverySourceFileName = null,
                    unresolvedDraftJournal = restarted.hasUnresolvedIssue(),
                ),
            )

            assertTrue(restarted.discardUnresolvedJournal().isSuccess)
            assertFalse(restarted.hasUnresolvedIssue())
            assertTrue(
                OperationalRules.canDeleteBackup(
                    imageFileName = sourceFileName,
                    activeSourceFileName = null,
                    hasDraft = false,
                    recoveryRequired = false,
                    recoverySourceFileName = null,
                    unresolvedDraftJournal = restarted.hasUnresolvedIssue(),
                ),
            )
            // Separate write-recovery source protection remains active and independent.
            assertFalse(
                OperationalRules.canDeleteBackup(
                    imageFileName = "recovery.img",
                    activeSourceFileName = null,
                    hasDraft = false,
                    recoveryRequired = true,
                    recoverySourceFileName = "recovery.img",
                    unresolvedDraftJournal = restarted.hasUnresolvedIssue(),
                ),
            )
            assertTrue(
                OperationalRules.canDeleteBackup(
                    imageFileName = "other.img",
                    activeSourceFileName = null,
                    hasDraft = false,
                    recoveryRequired = true,
                    recoverySourceFileName = "recovery.img",
                    unresolvedDraftJournal = restarted.hasUnresolvedIssue(),
                ),
            )
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `same session retry clears pending marker and persists latest draft`() {
        val env = environment()
        try {
            val first = env.snapshot
            assertTrue(env.coordinator.persist(first).isSuccess)
            val second = first.copy(configuration = configuration("RETRY02", 7))
            env.failMove(true)
            assertTrue(env.coordinator.persist(second).isFailure)
            assertTrue(env.journalStore.hasPending())
            assertEquals(first.configuration, env.journalStore.load().configuration)

            env.failMove(false)
            assertTrue(env.coordinator.persist(second).isSuccess)
            assertFalse(env.journalStore.hasPending())
            assertEquals(second.configuration, env.journalStore.load().configuration)
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `corrupt journal requires explicit discard before replacement`() {
        val env = environment()
        try {
            assertTrue(env.coordinator.persist(env.snapshot).isSuccess)
            val journalFile = File(env.root, "draft-journal/draft.bin")
            val bytes = journalFile.readBytes()
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0xFF).toByte()
            journalFile.writeBytes(bytes)

            val restarted = DraftJournalCoordinator(env.journalStore, env.backupStore)
            val restored = restarted.restore()
            assertTrue(restored is DraftRestoreOutcome.Unrecoverable)
            assertEquals(DraftJournalIssueKind.CORRUPT, (restored as DraftRestoreOutcome.Unrecoverable).kind)
            assertTrue(restarted.persist(env.snapshot).isFailure)
            assertTrue(restarted.clearForReplacement().isFailure)
            assertTrue(journalFile.exists())

            assertTrue(restarted.discardUnresolvedJournal().isSuccess)
            assertFalse(journalFile.exists())
            assertEquals(DraftRestoreOutcome.Empty, DraftJournalCoordinator(env.journalStore, env.backupStore).restore())
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `missing or corrupted source backup fails closed and preserves journal until explicit discard`() {
        val env = environment()
        try {
            assertTrue(env.coordinator.persist(env.snapshot).isSuccess)
            val imageFile = File(env.snapshot.source.directoryPath, env.snapshot.source.imageFileName)
            val bytes = imageFile.readBytes()
            imageFile.writeBytes(bytes.copyOf().also { it[0] = (it[0].toInt() xor 0xFF).toByte() })

            val restarted = DraftJournalCoordinator(env.journalStore, env.backupStore)
            val restored = restarted.restore()
            assertTrue(restored is DraftRestoreOutcome.Unrecoverable)
            assertEquals(DraftJournalIssueKind.SOURCE_INVALID, (restored as DraftRestoreOutcome.Unrecoverable).kind)
            assertTrue(restarted.persist(env.snapshot).isFailure)
            assertTrue(restarted.clearForReplacement().isFailure)
            assertTrue(env.journalStore.exists())

            assertTrue(restarted.discardUnresolvedJournal().isSuccess)
            assertFalse(env.journalStore.exists())
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `restores exact recovered draft with verified source`() {
        val env = environment()
        try {
            assertTrue(env.coordinator.persist(env.snapshot).isSuccess)
            val restarted = DraftJournalCoordinator(env.journalStore, env.backupStore)
            val restored = restarted.restore()
            assertTrue(restored is DraftRestoreOutcome.Restored)
            val ok = restored as DraftRestoreOutcome.Restored
            assertEquals(env.snapshot.source, ok.snapshot.source)
            assertEquals(env.snapshot.configuration.channels, ok.snapshot.configuration.channels)
            assertEquals(env.snapshot.configuration.settings, ok.snapshot.configuration.settings)
            assertEquals(env.journalStore.load().source, ok.snapshot.source)
        } finally {
            env.cleanup()
        }
    }
}
