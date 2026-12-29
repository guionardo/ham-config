package org.hamconfig.radio

import java.io.File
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
