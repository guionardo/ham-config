package org.hamconfig.radio

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import java.util.zip.ZipInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioBackupManagementTest {
    private class MutableClock(var current: Instant) : Clock() {
        override fun instant(): Instant = current
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
    }

    private fun uv5rIdentity(
        version: String = "291",
        identHex: String = "AA 42 46 42 32 39 31 DD",
        firmwareLabel: String = "Ver  BFB291",
        firmwareHex: String = "20 20 56 65 72 20 20 42 46 42 32 39 31 20",
        baseType: String = "BFB",
        isOriginal: Boolean? = false,
    ) = RadioIdentity(
        model = RadioModel.BAOFENG_UV5R,
        identHex = identHex,
        firmwareLabel = firmwareLabel,
        firmwareHex = firmwareHex,
        baseType = baseType,
        isOriginalFirmware = isOriginal,
    )

    private fun uv5rImage(
        fill: Int = 0x31,
        identity: RadioIdentity = uv5rIdentity(),
        bytes: ByteArray = ByteArray(0x1948) { index -> (index * 13 + fill).toByte() },
    ) = RadioImage(RadioModel.BAOFENG_UV5R, identity, bytes)

    private fun rt85Handshake(seed: Int = 0): ByteArray {
        val raw = ByteArray(36) { index -> ((index * 7 + seed) and 0xFF).toByte() }
        byteArrayOf(0xFE.toByte(), 0xFE.toByte(), 0xEF.toByte(), 0xEE.toByte(), 0xE1.toByte())
            .copyInto(raw)
        "UV88".encodeToByteArray().copyInto(raw, destinationOffset = 5)
        raw[raw.lastIndex] = 0xFD.toByte()
        return raw
    }

    private fun rt85Image(bytes: ByteArray = ByteArray(0x22A0) { index -> (index * 5 + 7).toByte() }): RadioImage =
        RadioImage(
            RadioModel.RETE_VIS_RT85,
            RadioIdentity(
                model = RadioModel.RETE_VIS_RT85,
                identHex = rt85Handshake().joinToString(" ") {
                    String.format(Locale.ROOT, "%02X", it.toInt() and 0xFF)
                },
                firmwareLabel = "UV88",
                firmwareHex = "55 56 38 38",
                baseType = "UV88",
                isOriginalFirmware = null,
            ),
            bytes,
        )

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            String.format(Locale.ROOT, "%02x", it.toInt() and 0xFF)
        }

    @Test
    fun `legacy metadata migrates with conservative defaults and remains usable`() {
        val directory = Files.createTempDirectory("ham-legacy-backup").toFile()
        try {
            val bytes = ByteArray(0x1948) { index -> (index * 3 + 1).toByte() }
            val identity = uv5rIdentity()
            val imageFile = File(directory, "uv5r-legacy.img")
            imageFile.writeBytes(bytes)
            val metadataFile = File(directory, "uv5r-legacy.txt")
            metadataFile.writeText(
                listOf(
                    "model=Baofeng UV-5R",
                    "model_id=uv5r",
                    "firmware=${identity.firmwareLabel}",
                    "base_type=${identity.baseType}",
                    "ident_hex=${identity.identHex}",
                    "firmware_hex=${identity.firmwareHex}",
                    "is_original_firmware=false",
                    "size=${bytes.size}",
                    "sha256=${sha256(bytes)}",
                    "saved_at=2026-12-29T22:15:30Z",
                    "image_file=uv5r-legacy.img",
                    "custom_legacy_field=preserve-me",
                ).joinToString("\n") + "\n",
            )
            val store = RadioBackupStore(directory)

            val entry = store.listSavedBackups().single()
            assertEquals(identity, entry.identity)
            assertEquals(sha256(bytes), entry.sha256)
            assertNull(entry.name)
            assertTrue(entry.protected)
            assertEquals(BackupOrigin.LEGACY_UNKNOWN, entry.origin)
            assertEquals(Instant.parse("2026-12-29T22:15:30Z"), entry.savedAt)
            assertEquals(entry.savedAt, entry.lastReadAt)
            assertEquals(0, entry.readCount)
            assertEquals(0L, entry.sequence)
            assertArrayEquals(bytes, store.loadSavedBackup(entry).bytes)

            val renamed = store.renameSavedBackup(entry, "Bench radio")
            assertEquals("Bench radio", renamed.name)
            assertTrue(renamed.metadataFile.readText().contains("custom_legacy_field=preserve-me"))
            assertArrayEquals(bytes, store.loadSavedBackup(renamed).bytes)
            assertArrayEquals(bytes, imageFile.readBytes())
            assertFalse(store.setBackupProtected(renamed, false).protected)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `rename and protection change only metadata while checksum remains valid`() {
        val directory = Files.createTempDirectory("ham-backup-meta").toFile()
        try {
            val store = RadioBackupStore(directory, MutableClock(Instant.parse("2027-01-01T10:00:00Z")))
            val image = uv5rImage()
            val saved = store.saveAutomaticRead(image)
            val originalBytes = saved.imageFile.readBytes()
            val entry = store.listSavedBackups().single()
            assertTrue(entry.protected)

            val renamed = store.renameSavedBackup(entry, "Home radio")
            assertEquals("Home radio", renamed.name)
            assertArrayEquals(originalBytes, saved.imageFile.readBytes())
            assertEquals(image.sha256, store.loadSavedBackup(renamed).sha256)

            val unprotected = store.setBackupProtected(renamed, false)
            assertFalse(unprotected.protected)
            assertTrue(unprotected.metadataFile.readText().contains("protected=false"))
            assertArrayEquals(originalBytes, saved.imageFile.readBytes())
            assertArrayEquals(image.bytes, store.loadSavedBackup(unprotected).bytes)

            val protectedAgain = store.setBackupProtected(unprotected, true)
            assertTrue(protectedAgain.protected)
            assertArrayEquals(originalBytes, saved.imageFile.readBytes())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `consecutive identical automatic reads reuse backup and update only read event metadata`() {
        val directory = Files.createTempDirectory("ham-dedup").toFile()
        try {
            val clock = MutableClock(Instant.parse("2027-01-01T10:00:00Z"))
            val store = RadioBackupStore(directory, clock)
            val image = uv5rImage()

            val first = store.saveAutomaticRead(image)
            assertFalse(first.reused)
            val firstEntry = store.listSavedBackups().single()
            val originalBytes = first.imageFile.readBytes()
            val renamed = store.renameSavedBackup(firstEntry, "HT-1")
            assertEquals("HT-1", renamed.name)
            assertEquals(1, directory.listFiles()!!.size / 2)

            clock.current = Instant.parse("2027-01-01T11:30:00Z")
            val second = store.saveAutomaticRead(image)
            assertTrue(second.reused)
            assertEquals(first.imageFile, second.imageFile)
            assertEquals(first.metadataFile, second.metadataFile)
            assertEquals(first.sha256, second.sha256)
            assertEquals(2, directory.listFiles()!!.size)
            assertArrayEquals(originalBytes, first.imageFile.readBytes())

            val reused = store.listSavedBackups().single()
            assertEquals("HT-1", reused.name)
            assertTrue(reused.protected)
            assertEquals(BackupOrigin.RADIO_READ, reused.origin)
            assertEquals(Instant.parse("2027-01-01T10:00:00Z"), reused.savedAt)
            assertEquals(Instant.parse("2027-01-01T11:30:00Z"), reused.lastReadAt)
            assertEquals(2, reused.readCount)
            assertEquals(1L, reused.sequence)
            assertArrayEquals(image.bytes, store.loadSavedBackup(reused).bytes)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `changed unparsed byte and reverting image create chronological backups`() {
        val directory = Files.createTempDirectory("ham-dedup-history").toFile()
        try {
            val clock = MutableClock(Instant.parse("2027-01-01T10:00:00Z"))
            val store = RadioBackupStore(directory, clock)
            val imageA = uv5rImage()
            val changedBytes = imageA.bytes.copyOf().also { it[it.lastIndex] = (it.last() + 1).toByte() }
            val imageB = uv5rImage(bytes = changedBytes)

            val first = store.saveAutomaticRead(imageA)
            clock.current = Instant.parse("2027-01-01T10:05:00Z")
            val second = store.saveAutomaticRead(imageB)
            clock.current = Instant.parse("2027-01-01T10:10:00Z")
            val third = store.saveAutomaticRead(imageA)

            assertFalse(first.reused)
            assertFalse(second.reused)
            assertFalse(third.reused)
            assertNotEquals(first.imageFile, third.imageFile)
            assertEquals(imageA.sha256, third.sha256)
            val entries = store.listSavedBackups()
            assertEquals(3, entries.size)
            assertEquals(listOf(3L, 2L, 1L), entries.map { it.sequence })
            assertEquals(
                listOf(imageA.sha256, imageB.sha256, imageA.sha256),
                entries.map { it.sha256 },
            )
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `identity separation unknown identity local edits and rt85 format are conservative`() {
        val directory = Files.createTempDirectory("ham-dedup-identity").toFile()
        try {
            val clock = MutableClock(Instant.parse("2027-01-01T10:00:00Z"))
            val store = RadioBackupStore(directory, clock)
            val identityA = uv5rIdentity()
            val identityB = uv5rIdentity(
                identHex = "AA 42 46 42 32 33 31 DD",
                firmwareLabel = "Ver  BFB231",
                firmwareHex = "20 20 56 65 72 20 20 42 46 42 32 33 31 20",
            )
            val bytes = uv5rImage(fill = 0x22).bytes
            val first = store.saveAutomaticRead(uv5rImage(identity = identityA, bytes = bytes))
            clock.current = Instant.parse("2027-01-01T10:01:00Z")
            val second = store.saveAutomaticRead(uv5rImage(identity = identityB, bytes = bytes))
            assertFalse(second.reused)
            assertNotEquals(first.imageFile, second.imageFile)

            clock.current = Instant.parse("2027-01-01T10:02:00Z")
            val unknown = store.saveAutomaticRead(
                uv5rImage(
                    identity = uv5rIdentity(identHex = "", firmwareHex = ""),
                    bytes = bytes,
                ),
            )
            assertFalse(unknown.reused)

            clock.current = Instant.parse("2027-01-01T10:03:00Z")
            val localEdit = store.saveLocalEdit(uv5rImage(identity = identityA, bytes = bytes))
            assertFalse(localEdit.reused)
            val localEntry = store.listSavedBackups().single { it.imageFile == localEdit.imageFile }
            assertEquals(BackupOrigin.CONFIGURATION_EDIT, localEntry.origin)
            assertFalse(localEntry.protected)

            clock.current = Instant.parse("2027-01-01T10:04:00Z")
            val reusedIdentityA = store.saveAutomaticRead(uv5rImage(identity = identityA, bytes = bytes))
            assertTrue(reusedIdentityA.reused)
            assertEquals(first.imageFile, reusedIdentityA.imageFile)

            val rtImage = rt85Image()
            val rtFirst = store.saveAutomaticRead(rtImage)
            clock.current = Instant.parse("2027-01-01T10:05:00Z")
            val rtSecond = store.saveAutomaticRead(rtImage)
            assertFalse(rtFirst.reused)
            assertTrue(rtSecond.reused)
            assertEquals(rtFirst.imageFile, rtSecond.imageFile)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `corrupted or missing latest backup prevents stale reuse and creates new backup`() {
        val directory = Files.createTempDirectory("ham-dedup-corrupt").toFile()
        try {
            val clock = MutableClock(Instant.parse("2027-01-01T10:00:00Z"))
            val store = RadioBackupStore(directory, clock)
            val imageA = uv5rImage()
            val changedBytes = imageA.bytes.copyOf().also { it[10] = (it[10] + 1).toByte() }
            val imageB = uv5rImage(bytes = changedBytes)
            store.saveAutomaticRead(imageA)
            clock.current = Instant.parse("2027-01-01T10:01:00Z")
            val backupB = store.saveAutomaticRead(imageB)
            backupB.imageFile.writeBytes(changedBytes.copyOf().also { it[0] = (it[0].toInt() xor 0xFF).toByte() })
            clock.current = Instant.parse("2027-01-01T10:02:00Z")
            val afterCorrupt = store.saveAutomaticRead(imageA)
            assertFalse(afterCorrupt.reused)
            assertNotEquals(backupB.imageFile, afterCorrupt.imageFile)
            assertEquals(3, store.listSavedBackups().size)

            val directory2 = Files.createTempDirectory("ham-dedup-missing").toFile()
            try {
                val clock2 = MutableClock(Instant.parse("2027-01-01T11:00:00Z"))
                val store2 = RadioBackupStore(directory2, clock2)
                store2.saveAutomaticRead(imageA)
                clock2.current = Instant.parse("2027-01-01T11:01:00Z")
                val latest = store2.saveAutomaticRead(imageB)
                latest.imageFile.delete()
                clock2.current = Instant.parse("2027-01-01T11:02:00Z")
                val afterMissing = store2.saveAutomaticRead(imageA)
                assertFalse(afterMissing.reused)
                assertEquals(3, store2.listSavedBackups().size + 1)
            } finally {
                directory2.deleteRecursively()
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `corrupted metadata and local edits cannot trigger stale reuse`() {
        val directory = Files.createTempDirectory("ham-dedup-badmeta").toFile()
        try {
            val clock = MutableClock(Instant.parse("2027-01-01T10:00:00Z"))
            val store = RadioBackupStore(directory, clock)
            val image = uv5rImage()
            store.saveAutomaticRead(image)
            val metadata = File(directory, "uv5r-20270101-100000-${image.sha256.take(8)}.txt")
            assertTrue(metadata.isFile)
            metadata.writeText("broken-without-model-id\n")
            clock.current = Instant.parse("2027-01-01T10:01:00Z")
            val next = store.saveAutomaticRead(image)
            assertFalse(next.reused)
            assertNotEquals(metadata, next.metadataFile)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `persistence failure leaves existing backups and read timestamp intact`() {
        val directory = Files.createTempDirectory("ham-dedup-failure").toFile()
        try {
            var failNextMetadata = false
            val clock = MutableClock(Instant.parse("2027-01-01T10:00:00Z"))
            val store = RadioBackupStore(
                directory = directory,
                clock = clock,
                replaceFile = { temporary, target ->
                    if (failNextMetadata && target.name.endsWith(".txt")) {
                        throw IOException("simulated metadata failure")
                    }
                    java.nio.file.Files.move(
                        temporary.toPath(),
                        target.toPath(),
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    )
                },
            )
            val imageA = uv5rImage()
            val first = store.saveAutomaticRead(imageA)
            val metadataBefore = first.metadataFile.readText()

            failNextMetadata = true
            clock.current = Instant.parse("2027-01-01T10:05:00Z")
            val reuseError = assertThrows(RadioException::class.java) {
                store.saveAutomaticRead(imageA)
            }
            assertTrue(reuseError.message.orEmpty().contains("Could not update backup metadata"))
            assertEquals(metadataBefore, first.metadataFile.readText())
            assertTrue(store.loadSavedBackup(store.listSavedBackups().single()).bytes.contentEquals(imageA.bytes))
            assertTrue(directory.listFiles()!!.none { it.name.endsWith(".tmp") })

            val changed = uv5rImage(bytes = imageA.bytes.copyOf().also { it[20] = (it[20] + 1).toByte() })
            clock.current = Instant.parse("2027-01-01T10:06:00Z")
            val newError = assertThrows(RadioException::class.java) {
                store.saveAutomaticRead(changed)
            }
            assertTrue(newError.message.orEmpty().contains("Could not save backup"))
            assertEquals(2, directory.listFiles()!!.size)
            assertEquals(1, store.listSavedBackups().size)
            assertTrue(first.imageFile.isFile)
            assertTrue(first.metadataFile.isFile)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `incomplete image or failed persistence never updates successful read state`() {
        val directory = Files.createTempDirectory("ham-incomplete").toFile()
        try {
            val clock = MutableClock(Instant.parse("2027-01-01T10:00:00Z"))
            val store = RadioBackupStore(directory, clock)
            val image = uv5rImage()
            val saved = store.saveAutomaticRead(image)
            val metadataBefore = saved.metadataFile.readText()

            val incomplete = RadioImage(RadioModel.BAOFENG_UV5R, image.identity, ByteArray(100))
            val error = assertThrows(RadioException::class.java) {
                store.saveAutomaticRead(incomplete)
            }
            assertTrue(error.message.orEmpty().contains("Incomplete or incompatible"))
            assertEquals(1, store.listSavedBackups().size)
            assertEquals(metadataBefore, saved.metadataFile.readText())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `partial delete failure is explicit and leaves remaining files inspectable`() {
        val directory = Files.createTempDirectory("ham-delete-partial").toFile()
        try {
            val store = RadioBackupStore(directory)
            val saved = store.saveAutomaticRead(uv5rImage())
            val metadata = saved.metadataFile
            metadata.delete()
            assertTrue(metadata.mkdir())
            File(metadata, "child").writeText("block-delete")
            val entry = store.listSavedBackups().firstOrNull()
            assertNull(entry)
            assertThrows(RadioException::class.java) {
                store.deleteSavedBackup(
                    StoredBackup(
                        imageFile = saved.imageFile,
                        metadataFile = metadata,
                        model = RadioModel.BAOFENG_UV5R,
                        identity = uv5rIdentity(),
                        sha256 = saved.sha256,
                        size = 0x1948,
                    ),
                )
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `export archive keeps exact image bytes and sanitized metadata and reports partial failure`() {
        val directory = Files.createTempDirectory("ham-export").toFile()
        try {
            val store = RadioBackupStore(directory, MutableClock(Instant.parse("2027-01-01T10:00:00Z")))
            val image = uv5rImage()
            val saved = store.saveAutomaticRead(image)
            val entry = store.setBackupProtected(
                store.renameSavedBackup(store.listSavedBackups().single(), "Field backup"),
                true,
            )
            val metadataBefore = saved.metadataFile.readText()
            val imageBefore = saved.imageFile.readBytes()

            val output = ByteArrayOutputStream()
            store.exportBackupArchive(entry, output)
            val entries = mutableMapOf<String, ByteArray>()
            ZipInputStream(output.toByteArray().inputStream()).use { zip ->
                while (true) {
                    val next = zip.nextEntry ?: break
                    entries[next.name] = zip.readBytes()
                }
            }
            assertEquals(setOf(saved.imageFile.name, saved.metadataFile.name), entries.keys)
            assertArrayEquals(image.bytes, entries.getValue(saved.imageFile.name))
            val exportedMetadata = entries.getValue(saved.metadataFile.name).decodeToString()
            assertTrue(exportedMetadata.contains("name=Field backup"))
            assertTrue(exportedMetadata.contains("protected=true"))
            assertTrue(exportedMetadata.contains("origin=RADIO_READ"))
            assertFalse(exportedMetadata.contains(directory.absolutePath))
            assertArrayEquals(imageBefore, saved.imageFile.readBytes())
            assertEquals(metadataBefore, saved.metadataFile.readText())

            val failing = object : OutputStream() {
                private var written = 0
                override fun write(b: Int) {
                    if (written++ > 64) throw IOException("simulated full storage")
                }
            }
            val error = assertThrows(RadioException::class.java) {
                store.exportBackupArchive(entry, failing)
            }
            assertTrue(error.message.orEmpty().contains("Could not export backup"))
            assertArrayEquals(imageBefore, saved.imageFile.readBytes())
            assertEquals(metadataBefore, saved.metadataFile.readText())
            assertTrue(store.loadSavedBackup(store.listSavedBackups().single()).bytes.contentEquals(image.bytes))
        } finally {
            directory.deleteRecursively()
        }
    }
}
