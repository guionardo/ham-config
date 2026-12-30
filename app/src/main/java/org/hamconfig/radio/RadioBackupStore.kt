package org.hamconfig.radio

import java.io.File
import org.hamconfig.transport.Hex
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class SavedBackup(
    val imageFile: File,
    val metadataFile: File,
    val sha256: String,
)

data class StoredBackup(
    val imageFile: File,
    val metadataFile: File,
    val model: RadioModel,
    val identity: RadioIdentity,
    val sha256: String,
    val size: Int,
)

/**
 * Complete binding for a known-good persisted backup. Used to revalidate the
 * authoritative source on disk before writing and while a recovery barrier is
 * active, rather than trusting an in-memory image or filename alone.
 */
data class BackupSourceBinding(
    val model: RadioModel,
    val firmwareLabel: String,
    val baseType: String,
    val size: Int,
    val sha256: String,
    val imageFileName: String,
    val metadataFileName: String,
    val directoryPath: String,
)

fun StoredBackup.toSourceBinding(): BackupSourceBinding = BackupSourceBinding(
    model = model,
    firmwareLabel = identity.firmwareLabel,
    baseType = identity.baseType,
    size = size,
    sha256 = sha256,
    imageFileName = imageFile.name,
    metadataFileName = metadataFile.name,
    directoryPath = imageFile.parentFile?.absolutePath.orEmpty(),
)

/**
 * Saves complete radio images and a small plain-text metadata sidecar in a
 * local directory. Files are written to a temporary name, size-checked, then
 * atomically moved into place so an interrupted write cannot look complete.
 */
class RadioBackupStore(
    private val directory: File,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun save(image: RadioImage): SavedBackup {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create backup directory ${directory.absolutePath}")
        }

        val timestamp = FILE_TIMESTAMP.format(clock.instant())
        val baseName = "${image.model.id}-$timestamp-${image.sha256.take(8)}"
        val imageFile = uniqueImageFile(baseName)
        val metadataFile = File(directory, "${imageFile.nameWithoutExtension}.txt")
        val temporaryFile = File(directory, "${imageFile.name}.tmp")

        try {
            temporaryFile.writeBytes(image.bytes)
            if (temporaryFile.length() != image.size.toLong()) {
                throw IOException("Backup write was incomplete for ${imageFile.name}")
            }
            Files.move(
                temporaryFile.toPath(),
                imageFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (error: Exception) {
            temporaryFile.delete()
            throw RadioException("Could not save backup: ${error.message ?: error.javaClass.simpleName}", error)
        }

        val metadata = buildString {
            appendLine("model=${image.identity.model.displayName}")
            appendLine("model_id=${image.model.id}")
            appendLine("firmware=${image.identity.firmwareLabel}")
            appendLine("base_type=${image.identity.baseType}")
            appendLine("ident_hex=${image.identity.identHex}")
            appendLine("firmware_hex=${image.identity.firmwareHex}")
            appendLine("is_original_firmware=${image.identity.isOriginalFirmware?.toString() ?: "null"}")
            appendLine("size=${image.size}")
            appendLine("sha256=${image.sha256}")
            appendLine("saved_at=${clock.instant()}")
            appendLine("image_file=${imageFile.name}")
        }
        try {
            metadataFile.writeText(metadata)
        } catch (error: Exception) {
            throw RadioException("Backup saved to ${imageFile.name} but metadata could not be written", error)
        }

        return SavedBackup(
            imageFile = imageFile,
            metadataFile = metadataFile,
            sha256 = image.sha256,
        )
    }


    fun listSavedBackups(): List<StoredBackup> {
        if (!directory.exists()) return emptyList()
        val files = directory.listFiles { file ->
            file.isFile && file.name.endsWith(".txt")
        }?.toList().orEmpty()
        return files.mapNotNull { metadataFile ->
            runCatching { parseStoredBackup(metadataFile) }.getOrNull()
        }.filter { it.imageFile.isFile }
            .sortedByDescending { it.imageFile.lastModified() }
    }

    fun verifySavedBackup(
        imageFileName: String,
        expectedSha256: String,
        expectedModel: RadioModel? = null,
        expectedSize: Int? = null,
    ): StoredBackup? {
        val entry = listSavedBackups().firstOrNull { it.imageFile.name == imageFileName } ?: return null
        val canonicalDirectory = directory.canonicalFile
        if (entry.imageFile.canonicalFile.parentFile != canonicalDirectory ||
            entry.metadataFile.canonicalFile.parentFile != canonicalDirectory
        ) {
            return null
        }
        if (entry.sha256 != expectedSha256) return null
        if (expectedModel != null && entry.identity.model != expectedModel) return null
        if (expectedSize != null && entry.size != expectedSize) return null
        return runCatching { loadSavedBackup(entry); entry }.getOrNull()
    }

    fun verifySavedBackup(expected: BackupSourceBinding): StoredBackup? {
        val canonicalDirectory = directory.canonicalFile
        val expectedDirectory = runCatching { File(expected.directoryPath).canonicalFile }.getOrNull()
            ?: return null
        if (expectedDirectory != canonicalDirectory) return null
        val entry = listSavedBackups().firstOrNull { candidate ->
            candidate.imageFile.name == expected.imageFileName &&
                candidate.metadataFile.name == expected.metadataFileName
        } ?: return null
        if (entry.imageFile.canonicalFile.parentFile != canonicalDirectory ||
            entry.metadataFile.canonicalFile.parentFile != canonicalDirectory
        ) {
            return null
        }
        if (entry.model != expected.model ||
            entry.identity.model != expected.model ||
            entry.identity.firmwareLabel != expected.firmwareLabel ||
            entry.identity.baseType != expected.baseType ||
            entry.size != expected.size ||
            entry.sha256 != expected.sha256
        ) {
            return null
        }
        return runCatching { loadSavedBackup(entry); entry }.getOrNull()
    }

    fun deleteSavedBackup(backup: StoredBackup) {
        val canonicalDirectory = directory.canonicalFile
        val imageFile = backup.imageFile.canonicalFile
        val metadataFile = backup.metadataFile.canonicalFile
        if (imageFile.parentFile != canonicalDirectory ||
            metadataFile.parentFile != canonicalDirectory
        ) {
            throw RadioException("Refusing to remove a backup outside the backup directory.")
        }
        if (imageFile.exists() && !imageFile.delete()) {
            throw RadioException("Could not remove backup image ${imageFile.name}.")
        }
        if (metadataFile.exists() && !metadataFile.delete()) {
            throw RadioException("Could not remove backup metadata ${metadataFile.name}.")
        }
    }

    fun loadSavedBackup(backup: StoredBackup): RadioImage {
        if (!backup.imageFile.isFile) {
            throw RadioException("Backup image ${backup.imageFile.name} is missing.")
        }
        val bytes = backup.imageFile.readBytes()
        if (bytes.size != backup.size) {
            throw RadioException(
                "Backup image ${backup.imageFile.name} is ${bytes.size} bytes; " +
                    "metadata expects ${backup.size}.",
            )
        }
        val image = RadioImage(
            model = backup.model,
            identity = backup.identity,
            bytes = bytes,
        )
        if (image.sha256 != backup.sha256) {
            throw RadioException(
                "Backup image ${backup.imageFile.name} does not match its metadata checksum.",
            )
        }
        return image
    }

    private fun parseStoredBackup(metadataFile: File): StoredBackup {
        val values = metadataFile.readLines()
            .mapNotNull { line ->
                val separator = line.indexOf('=')
                if (separator <= 0) null else line.substring(0, separator) to line.substring(separator + 1)
            }
            .toMap()
        val modelId = values["model_id"] ?: throw IOException("Missing model_id")
        val model = RadioModel.entries.firstOrNull { it.id == modelId }
            ?: throw IOException("Unsupported model_id $modelId")
        val imageName = values["image_file"] ?: throw IOException("Missing image_file")
        val imageFile = File(directory, imageName)
        val identBytes = parseHexBytes(values["ident_hex"] ?: throw IOException("Missing ident_hex"))
        val identHex = Hex.format(identBytes)
        val firmwareHex = values["firmware_hex"] ?: throw IOException("Missing firmware_hex")
        val firmwareBytes = parseHexBytes(firmwareHex)
        val firmwareLabel = values["firmware"] ?: throw IOException("Missing firmware")
        val baseType = values["base_type"] ?: throw IOException("Missing base_type")
        val sha256 = values["sha256"] ?: throw IOException("Missing sha256")
        val size = values["size"]?.toIntOrNull() ?: throw IOException("Missing or invalid size")
        val isOriginal = values["is_original_firmware"].let { raw ->
            when (raw) {
                "true" -> true
                "false" -> false
                "null" -> null
                else -> inferOriginalFlag(model, firmwareBytes)
            }
        }
        val identity = RadioIdentity(
            model = model,
            identHex = identHex,
            firmwareLabel = firmwareLabel,
            firmwareHex = firmwareHex,
            baseType = baseType,
            isOriginalFirmware = isOriginal,
        )
        return StoredBackup(
            imageFile = imageFile,
            metadataFile = metadataFile,
            model = model,
            identity = identity,
            sha256 = sha256,
            size = size,
        )
    }

    private fun parseHexBytes(text: String): ByteArray {
        return text.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .map { token ->
                require(token.length == 2) { "Invalid hex token $token" }
                token.toInt(16).toByte()
            }
            .toByteArray()
    }

    private fun inferOriginalFlag(model: RadioModel, firmware: ByteArray): Boolean? {
        if (model != RadioModel.BAOFENG_UV5R) return null
        val marker = "BFB".encodeToByteArray()
        val start = firmware.indexOfSubarray(marker)
        if (start < 0 || start + marker.size + 3 > firmware.size) return null
        val version = firmware.copyOfRange(start + marker.size, start + marker.size + 3)
            .toString(Charsets.US_ASCII)
            .toIntOrNull()
            ?: return null
        return version < 291
    }

    private fun ByteArray.indexOfSubarray(needle: ByteArray): Int {
        if (needle.isEmpty()) return 0
        if (needle.size > size) return -1
        for (start in 0..size - needle.size) {
            var matched = true
            for (index in needle.indices) {
                if (this[start + index] != needle[index]) {
                    matched = false
                    break
                }
            }
            if (matched) return start
        }
        return -1
    }

    private fun uniqueImageFile(baseName: String): File {
        var candidate = File(directory, "$baseName.img")
        var suffix = 1
        while (candidate.exists()) {
            candidate = File(directory, "$baseName-$suffix.img")
            suffix++
        }
        return candidate
    }

    companion object {
        private val FILE_TIMESTAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC)
    }
}
