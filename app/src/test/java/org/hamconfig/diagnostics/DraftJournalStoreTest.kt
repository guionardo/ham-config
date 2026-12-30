package org.hamconfig.diagnostics

import org.hamconfig.config.ChannelMode
import org.hamconfig.config.Duplex
import org.hamconfig.config.PowerLevel
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioSettingField
import org.hamconfig.config.ToneMode
import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class DraftJournalStoreTest {
    private fun snapshot() = DraftSnapshot(
        source = DraftSource(
            model = RadioModel.BAOFENG_UV5R, firmwareLabel = "HN5RV011", baseType = "N5RV",
            size = 6472, sha256 = "source-sha", imageFileName = "uv5r-source.img",
            metadataFileName = "uv5r-source.txt", directoryPath = "/backups",
        ),
        configuration = RadioConfiguration(
            model = RadioModel.BAOFENG_UV5R,
            capabilities = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R),
            channels = listOf(
                RadioChannel(
                    location = 1, name = "TALK01", rxFrequencyHz = 462_125_000L,
                    duplex = Duplex.PLUS, offsetHz = 5_000_000L, toneMode = ToneMode.CROSS,
                    txToneHz = 100.0, rxToneHz = 88.5, dtcsCode = 25, rxDtcsCode = 23,
                    dtcsPolarity = "NR", crossMode = "Tone->DTCS", mode = ChannelMode.NFM,
                    tuningStepKhz = 12.5, skip = true, power = PowerLevel.LOW,
                    comment = "grid FN31pr · exact \"text\"",
                ),
            ),
            settings = listOf(
                RadioSettingField("squelch", "Squelch", 3, 0, 9),
                RadioSettingField("backlight_timeout", "Backlight timeout", 5, 0, 24, "s"),
            ),
        ),
    )

    @Test
    fun `saves and restores exact draft with source binding`() {
        val dir = Files.createTempDirectory("draft-journal").toFile()
        try {
            val store = DraftJournalStore(dir)
            assertFalse(store.exists())
            val original = snapshot()
            store.save(original)
            assertTrue(store.exists())
            val restored = store.load()
            assertEquals(original.source, restored.source)
            assertEquals(original.configuration.model, restored.configuration.model)
            assertEquals(original.configuration.channels, restored.configuration.channels)
            assertEquals(original.configuration.settings, restored.configuration.settings)
            assertEquals(original.configuration.capabilities, restored.configuration.capabilities)
            assertFalse(File(dir, "draft.bin.tmp").exists())
            store.clear()
            assertFalse(store.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `fails closed on corrupt or truncated draft journal`() {
        val dir = Files.createTempDirectory("draft-journal").toFile()
        try {
            val store = DraftJournalStore(dir)
            store.save(snapshot())
            val file = File(dir, "draft.bin")
            val bytes = file.readBytes()
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0xFF).toByte()
            file.writeBytes(bytes)
            assertThrows(IOException::class.java) { store.load() }
            file.writeBytes(bytes.copyOf(bytes.size / 2))
            assertThrows(IOException::class.java) { store.load() }
        } finally {
            dir.deleteRecursively()
        }
    }



    @Test
    fun `draft journal fails closed when draft model disagrees with source model`() {
        val dir = Files.createTempDirectory("draft-journal-model").toFile()
        try {
            val store = DraftJournalStore(dir)
            val valid = snapshot()
            val mismatched = valid.copy(
                source = valid.source.copy(model = RadioModel.BAOFENG_UV5R),
                configuration = valid.configuration.copy(
                    model = RadioModel.RETE_VIS_RT85,
                    capabilities = RadioCapabilitiesCatalog.forModel(RadioModel.RETE_VIS_RT85),
                ),
            )
            store.save(mismatched)
            assertThrows(IOException::class.java) { store.load() }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `restart before clear keeps recovery requirement for interrupted write`() {
        val dir = Files.createTempDirectory("interrupted-write-restart").toFile()
        try {
            val store = WriteIntentStore(dir)
            val writing = OperationTransitions.begin(OperationPhase.WRITING, "Writing", token = 41, totalBlocks = 10)
            store.save("abc", "backup.img", RadioModel.BAOFENG_UV5R, 5)
            val interrupted = OperationTransitions.failed(writing, 41, "Interrupted", recoveryRequired = true)
            assertEquals(OperationPhase.RECOVERY_REQUIRED, interrupted.phase)
            assertFalse(interrupted.isBusy)
            // Simulated process death: a new store instance still sees the marker and blocks restart writes.
            val restarted = WriteIntentStore(dir)
            assertTrue(restarted.exists())
            assertEquals("abc", restarted.load()["sha256"])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `failed verification keeps recovery marker and success clears it`() {
        val dir = Files.createTempDirectory("write-intent-flow").toFile()
        try {
            val store = WriteIntentStore(dir)
            val started = OperationTransitions.begin(OperationPhase.PREPARING_WRITE, "Preparing", token = 11)
            store.save("abc", "backup.img", RadioModel.BAOFENG_UV5R, 5)
            val verifying = OperationTransitions.progress(
                started, 11, OperationPhase.VERIFYING, "Verifying", totalBlocks = 402,
            )
            val failed = OperationTransitions.failed(
                verifying, 11, "Verification failed", recoveryRequired = true,
            )
            assertEquals(OperationPhase.RECOVERY_REQUIRED, failed.phase)
            assertTrue(store.exists())

            val retry = OperationTransitions.begin(OperationPhase.WRITING, "Writing", token = 12, totalBlocks = 402)
            val verified = OperationTransitions.verified(retry, 12, "Write verified")
            assertEquals(OperationPhase.VERIFIED, verified.phase)
            if (verified.phase == OperationPhase.VERIFIED) store.clear()
            assertFalse(store.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `write intent marker persists until explicitly cleared`() {
        val dir = Files.createTempDirectory("write-intent").toFile()
        try {
            val store = WriteIntentStore(dir)
            assertFalse(store.exists())
            store.save("abc", "backup.img", RadioModel.RETE_VIS_RT85, 9)
            assertTrue(store.exists())
            val intent = store.load()
            assertEquals("abc", intent["sha256"])
            assertEquals("backup.img", intent["image"])
            assertEquals("rt85", intent["model"])
            assertEquals("9", intent["device_id"])
            val reloaded = WriteIntentStore(dir)
            assertTrue(reloaded.exists())
            reloaded.clear()
            assertFalse(reloaded.exists())
            assertThrows(IOException::class.java) { reloaded.load() }
        } finally {
            dir.deleteRecursively()
        }
    }
}
