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
