package org.hamconfig.radio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class RadioBackupStoreTest {
    @Test
    fun `saves image bytes and metadata sidecar`() {
        val directory = Files.createTempDirectory("ham-config-backups").toFile()
        try {
            val bytes = ByteArray(0x1948) { index -> (index * 13 + 5).toByte() }
            val image = testImage(bytes)
            val clock = Clock.fixed(Instant.parse("2026-12-29T22:15:30Z"), ZoneOffset.UTC)
            val store = RadioBackupStore(directory, clock)

            val saved = store.save(image)

            assertTrue(saved.imageFile.exists())
            assertTrue(saved.metadataFile.exists())
            assertEquals("uv5r-20261229-221530-${image.sha256.take(8)}.img", saved.imageFile.name)
            assertEquals("uv5r-20261229-221530-${image.sha256.take(8)}.txt", saved.metadataFile.name)
            assertArrayEquals(bytes, saved.imageFile.readBytes())
            assertEquals(image.sha256, saved.sha256)

            val metadata = saved.metadataFile.readText()
            assertTrue(metadata.contains("model=Baofeng UV-5R"))
            assertTrue(metadata.contains("model_id=uv5r"))
            assertTrue(metadata.contains("firmware=Ver  BFB291"))
            assertTrue(metadata.contains("base_type=BFB"))
            assertTrue(metadata.contains("ident_hex=AA 42 46 42 32 39 31 DD"))
            assertTrue(metadata.contains("is_original_firmware=false"))
            assertTrue(metadata.contains("size=${bytes.size}"))
            assertTrue(metadata.contains("sha256=${image.sha256}"))
            assertTrue(metadata.contains("saved_at=2026-12-29T22:15:30Z"))
            assertFalse(File(directory, "${saved.imageFile.name}.tmp").exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `same timestamp and image do not overwrite existing backup`() {
        val directory = Files.createTempDirectory("ham-config-backups").toFile()
        try {
            val image = testImage(ByteArray(0x1948) { 0x42 })
            val clock = Clock.fixed(Instant.parse("2026-12-29T22:15:30Z"), ZoneOffset.UTC)
            val store = RadioBackupStore(directory, clock)

            val first = store.save(image)
            val second = store.save(image)

            assertNotEquals(first.imageFile, second.imageFile)
            assertTrue(first.imageFile.name.endsWith(".img"))
            assertTrue(second.imageFile.name.endsWith("-1.img"))
            assertTrue(first.metadataFile.exists())
            assertTrue(second.metadataFile.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `unusable backup directory reports clear error`() {
        val directory = Files.createTempDirectory("ham-config-backups").toFile()
        try {
            val notADirectory = File(directory, "blocked")
            notADirectory.writeText("file")
            val store = RadioBackupStore(notADirectory)
            val image = testImage(ByteArray(0x1948))

            val error = assertThrows(RadioException::class.java) {
                store.save(image)
            }

            assertTrue(error.message.orEmpty().contains("Could not save backup"))
        } finally {
            directory.deleteRecursively()
        }
    }


    @Test
    fun `lists saved backups and loads only matching checksum`() {
        val directory = Files.createTempDirectory("ham-config-backups").toFile()
        try {
            val bytes = ByteArray(0x1948) { index -> (index * 7 + 3).toByte() }
            val image = testImage(bytes)
            val store = RadioBackupStore(directory)
            val saved = store.save(image)

            val entries = store.listSavedBackups()

            assertEquals(1, entries.size)
            val entry = entries.single()
            assertEquals(image.model, entry.model)
            assertEquals(image.identity, entry.identity)
            assertEquals(image.sha256, entry.sha256)
            assertEquals(saved.imageFile, entry.imageFile)
            val loaded = store.loadSavedBackup(entry)
            assertArrayEquals(bytes, loaded.bytes)
            assertEquals(image.sha256, loaded.sha256)

            saved.imageFile.writeBytes(bytes.copyOf().also { it[0] = (it[0].toInt() xor 0xFF).toByte() })
            val error = assertThrows(RadioException::class.java) {
                store.loadSavedBackup(entry)
            }
            assertTrue(error.message.orEmpty().contains("does not match its metadata checksum"))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `deletes a saved backup image and metadata without touching others`() {
        val directory = Files.createTempDirectory("ham-config-backups").toFile()
        try {
            val store = RadioBackupStore(directory)
            val first = store.save(testImage(ByteArray(0x1948) { 0x11 }))
            val second = store.save(testImage(ByteArray(0x1948) { 0x22 }))
            val entries = store.listSavedBackups().sortedBy { it.imageFile.name }
            assertEquals(2, entries.size)
            val target = entries.firstOrNull { it.imageFile == second.imageFile }
                ?: error("Missing second backup entry")

            store.deleteSavedBackup(target)

            assertFalse(second.imageFile.exists())
            assertFalse(second.metadataFile.exists())
            assertTrue(first.imageFile.exists())
            assertTrue(first.metadataFile.exists())
            val remaining = store.listSavedBackups()
            assertEquals(1, remaining.size)
            assertEquals(first.imageFile, remaining.single().imageFile)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `refuses to delete backup files outside backup directory`() {
        val directory = Files.createTempDirectory("ham-config-backups").toFile()
        val outside = Files.createTempDirectory("ham-config-outside").toFile()
        try {
            val image = File(outside, "keep.img")
            val metadata = File(outside, "keep.txt")
            image.writeBytes(ByteArray(4))
            metadata.writeText("keep")
            val entry = StoredBackup(
                imageFile = image,
                metadataFile = metadata,
                model = RadioModel.BAOFENG_UV5R,
                identity = testImage(ByteArray(0x1948)).identity,
                sha256 = "00",
                size = 4,
            )
            val store = RadioBackupStore(directory)

            val error = assertThrows(RadioException::class.java) {
                store.deleteSavedBackup(entry)
            }

            assertTrue(error.message.orEmpty().contains("outside the backup directory"))
            assertTrue(image.exists())
            assertTrue(metadata.exists())
        } finally {
            directory.deleteRecursively()
            outside.deleteRecursively()
        }
    }


    @Test
    fun `verifies saved backup filename and checksum for recovery binding`() {
        val directory = Files.createTempDirectory("ham-config-backups").toFile()
        try {
            val store = RadioBackupStore(directory)
            val testImage = testImage(ByteArray(0x1948) { 0x33 })
            val saved = store.save(testImage)
            val entry = store.verifySavedBackup(saved.imageFile.name, saved.sha256)
            assertEquals(saved.imageFile, entry?.imageFile)
            assertEquals(
                saved.imageFile,
                store.verifySavedBackup(
                    saved.imageFile.name,
                    saved.sha256,
                    expectedModel = testImage.identity.model,
                    expectedSize = testImage.size,
                )?.imageFile,
            )
            assertEquals(
                null,
                store.verifySavedBackup(
                    saved.imageFile.name,
                    saved.sha256,
                    expectedModel = RadioModel.RETE_VIS_RT85,
                ),
            )
            assertEquals(null, store.verifySavedBackup(saved.imageFile.name, saved.sha256, expectedSize = 1))
            assertEquals(null, store.verifySavedBackup(saved.imageFile.name, "wrong"))
            assertEquals(null, store.verifySavedBackup("missing.img", saved.sha256))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `binding verification requires metadata file identity firmware model size checksum and path`() {
        val directory = Files.createTempDirectory("ham-config-binding").toFile()
        try {
            val store = RadioBackupStore(directory)
            val image = testImage(ByteArray(0x1948) { 0x22 })
            store.save(image)
            val entry = store.listSavedBackups().single()
            val binding = entry.toSourceBinding()
            assertEquals(entry.imageFile, store.verifySavedBackup(binding)?.imageFile)
            assertEquals(null, store.verifySavedBackup(binding.copy(firmwareLabel = "WRONG")))
            assertEquals(null, store.verifySavedBackup(binding.copy(baseType = "WRONG")))
            assertEquals(null, store.verifySavedBackup(binding.copy(model = RadioModel.RETE_VIS_RT85)))
            assertEquals(null, store.verifySavedBackup(binding.copy(size = 1)))
            assertEquals(null, store.verifySavedBackup(binding.copy(sha256 = "wrong")))
            assertEquals(null, store.verifySavedBackup(binding.copy(metadataFileName = "other.txt")))
            assertEquals(null, store.verifySavedBackup(binding.copy(directoryPath = "/wrong")))
            val metadata = entry.metadataFile.readText()
            entry.metadataFile.writeText(metadata.replace("firmware=", "firmware=BROKEN"))
            assertEquals(null, store.verifySavedBackup(binding))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `infers original firmware flag for older metadata without field`() {
        val directory = Files.createTempDirectory("ham-config-backups").toFile()
        try {
            val bytes = ByteArray(0x1948) { 0x42 }
            val image = testImage(bytes)
            val store = RadioBackupStore(directory)
            val saved = store.save(image)
            val metadata = saved.metadataFile.readText()
                .lines()
                .filterNot { it.startsWith("is_original_firmware=") }
                .joinToString("\n")
            saved.metadataFile.writeText(metadata)

            val loaded = store.loadSavedBackup(store.listSavedBackups().single())

            assertEquals(false, loaded.identity.isOriginalFirmware)
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun testImage(bytes: ByteArray): RadioImage = RadioImage(
        model = RadioModel.BAOFENG_UV5R,
        identity = RadioIdentity(
            model = RadioModel.BAOFENG_UV5R,
            identHex = "AA 42 46 42 32 39 31 DD",
            firmwareLabel = "Ver  BFB291",
            firmwareHex = "20 20 56 65 72 20 20 42 46 42 32 39 31 20",
            baseType = "BFB",
            isOriginalFirmware = false,
        ),
        bytes = bytes,
    )
}
