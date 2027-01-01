package org.hamconfig.radio

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.hamconfig.transport.Hex

enum class BackupOrigin {
    RADIO_READ,
    CONFIGURATION_EDIT,
    LEGACY_UNKNOWN,
}

/**
 * Opaque unit identity that must be established independently of the protocol
 * compatibility fingerprint. No current production driver establishes one, so
 * production automatic reads pass null and fail closed to a new backup. The
 * internal factory exists only for synthetic contract tests.
 */
@JvmInline
value class EstablishedUnitIdentity private constructor(internal val token: String) {
    companion object {
        internal fun forTestOnly(token: String): EstablishedUnitIdentity {
            require(token.isNotBlank() && token.none { it.isISOControl() }) {
                "Test unit identity must be a nonblank single-line token."
            }
            return EstablishedUnitIdentity(token)
        }
    }
}

data class SavedBackup(
    val imageFile: File,
    val metadataFile: File,
    val sha256: String,
    val reused: Boolean = false,
)

data class StoredBackup(
    val imageFile: File,
    val metadataFile: File,
    val model: RadioModel,
    val identity: RadioIdentity,
    val sha256: String,
    val size: Int,
    val name: String? = null,
    val protected: Boolean = true,
    val origin: BackupOrigin = BackupOrigin.LEGACY_UNKNOWN,
    val savedAt: Instant? = null,
    val lastReadAt: Instant? = null,
    val readCount: Int = 0,
    val sequence: Long = 0L,
    val metadataVersion: Int = 1,
    val unitIdentity: EstablishedUnitIdentity? = null,
) {
    fun compatibilityFingerprint(): BackupCompatibilityFingerprint? = deriveCompatibilityFingerprint(
        model = model,
        identity = identity,
        size = size,
    )
}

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
 * Compatibility fingerprint derived from the existing radio-reported identity
 * fields. Neither supported protocol exposes a unique hardware serial, so this
 * proves compatibility of model/firmware/ident report and image format only;
 * it is NOT physical unit identity and is never sufficient for deduplication.
 */
data class BackupCompatibilityFingerprint(
    val model: RadioModel,
    val identHex: String,
    val firmwareLabel: String,
    val firmwareHex: String,
    val baseType: String,
    val isOriginalFirmware: Boolean?,
    val size: Int,
)

fun expectedRadioImageSize(model: RadioModel): Int = when (model) {
    RadioModel.BAOFENG_UV5R -> 0x1948
    RadioModel.RETE_VIS_RT85 -> 0x22A0
}

private fun parseHexBytesOrNull(text: String): ByteArray? =
    runCatching {
        text.trim().split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .map { token ->
                require(token.length == 2) { "Invalid hex token $token" }
                token.toInt(16).toByte()
            }
            .toByteArray()
    }.getOrNull()

private fun deriveCompatibilityFingerprint(
    model: RadioModel,
    identity: RadioIdentity,
    size: Int,
): BackupCompatibilityFingerprint? {
    if (identity.model != model) return null
    if (size != expectedRadioImageSize(model)) return null
    if (identity.firmwareLabel.isBlank() || identity.baseType.isBlank()) return null
    val identBytes = parseHexBytesOrNull(identity.identHex) ?: return null
    val firmwareBytes = parseHexBytesOrNull(identity.firmwareHex) ?: return null
    when (model) {
        RadioModel.BAOFENG_UV5R -> {
            if (identBytes.size != 8 || firmwareBytes.size != 14) return null
            if ((identBytes[0].toInt() and 0xFF) != 0xAA) return null
            if ((identBytes[7].toInt() and 0xFF) != 0xDD) return null
        }
        RadioModel.RETE_VIS_RT85 -> {
            if (identBytes.size != 36 || firmwareBytes.size != 4) return null
            val prefix = byteArrayOf(0xFE.toByte(), 0xFE.toByte(), 0xEF.toByte(), 0xEE.toByte(), 0xE1.toByte())
            if (!identBytes.copyOfRange(0, 5).contentEquals(prefix)) return null
            if ((identBytes.last().toInt() and 0xFF) != 0xFD) return null
            if (identity.baseType != "UV88" || firmwareBytes.decodeToString() != "UV88") return null
        }
    }
    return BackupCompatibilityFingerprint(
        model = model,
        identHex = Hex.format(identBytes),
        firmwareLabel = identity.firmwareLabel,
        firmwareHex = Hex.format(firmwareBytes),
        baseType = identity.baseType,
        isOriginalFirmware = identity.isOriginalFirmware,
        size = size,
    )
}

/**
 * Saves complete radio images and a small plain-text metadata sidecar in a
 * local directory. Metadata is backward compatible with legacy sidecars; the
 * image bytes and checksum remain authoritative for integrity.
 */
class RadioBackupStore(
    private val directory: File,
    private val clock: Clock = Clock.systemUTC(),
    private val replaceFile: (File, File) -> Unit = { temporary, target ->
        Files.move(
            temporary.toPath(),
            target.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING,
        )
    },
) {
    /**
     * Legacy-compatible save entry point. Creates a new automatic-read backup
     * without deduplication; production radio reads use [saveAutomaticRead]
     * and locally edited configurations use [saveLocalEdit].
     */
    fun save(image: RadioImage): SavedBackup =
        saveInternal(image, BackupOrigin.RADIO_READ, protected = true)

    fun saveLocalEdit(image: RadioImage): SavedBackup =
        saveInternal(image, BackupOrigin.CONFIGURATION_EDIT, protected = false)

    /**
     * Records a successful complete radio read. A separately established unit
     * identity may enable conservative reuse; current production drivers do not
     * establish one, so production reads always persist a new backup. Reuse also
     * requires matching compatibility fingerprint, sequence ordering and intact
     * image contents. Only read-event metadata is updated on reuse.
     */
    fun saveAutomaticRead(
        image: RadioImage,
        establishedUnitIdentity: EstablishedUnitIdentity? = null,
    ): SavedBackup {
        validateImageFormat(image)
        if (establishedUnitIdentity != null) {
            val fingerprint = deriveCompatibilityFingerprint(image.model, image.identity, image.size)
            if (fingerprint != null) {
                val records = allMetadataRecordsOrNull()
                if (records != null) {
                    val automatic = records.filter { it.origin == BackupOrigin.RADIO_READ }
                    val sequencesUnambiguous = automatic.all {
                        it.metadataVersion >= 2 && it.sequence > 0L
                    } && automatic.map { it.sequence }.distinct().size == automatic.size
                    if (sequencesUnambiguous) {
                        val latest = automatic
                            .filter {
                                it.unitIdentity == establishedUnitIdentity &&
                                    it.compatibilityFingerprint() == fingerprint
                            }
                            .maxWithOrNull(compareBy<StoredBackup> { it.sequence })
                        val canonicalDirectory = runCatching { directory.canonicalFile }.getOrNull()
                        val latestInsideDirectory = latest != null &&
                            canonicalDirectory != null &&
                            runCatching {
                                latest.imageFile.canonicalFile.parentFile == canonicalDirectory &&
                                    latest.metadataFile.canonicalFile.parentFile == canonicalDirectory
                            }.getOrDefault(false)
                        if (latest != null && latestInsideDirectory) {
                            val existing = runCatching { loadSavedBackup(latest) }.getOrNull()
                            if (existing != null &&
                                existing.model == image.model &&
                                existing.size == image.size &&
                                existing.sha256 == image.sha256 &&
                                deriveCompatibilityFingerprint(existing.model, existing.identity, existing.size) == fingerprint
                            ) {
                                val now = clock.instant()
                                val updated = rewriteMetadata(latest) { values ->
                                    values["last_read_at"] = now.toString()
                                    values["read_count"] = ((values["read_count"]?.toIntOrNull() ?: 0) + 1).toString()
                                }
                                return SavedBackup(
                                    imageFile = updated.imageFile,
                                    metadataFile = updated.metadataFile,
                                    sha256 = updated.sha256,
                                    reused = true,
                                )
                            }
                        }
                    }
                }
            }
        }
        return saveInternal(
            image,
            BackupOrigin.RADIO_READ,
            protected = true,
            establishedUnitIdentity = establishedUnitIdentity,
        )
    }

    private fun saveInternal(
        image: RadioImage,
        origin: BackupOrigin,
        protected: Boolean,
        establishedUnitIdentity: EstablishedUnitIdentity? = null,
    ): SavedBackup {
        validateImageFormat(image)
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create backup directory ${directory.absolutePath}")
        }

        val now = clock.instant()
        val timestamp = FILE_TIMESTAMP.format(now)
        val baseName = "${image.model.id}-$timestamp-${image.sha256.take(8)}"
        val imageFile = uniqueImageFile(baseName)
        val metadataFile = File(directory, "${imageFile.nameWithoutExtension}.txt")
        val temporaryImage = File(directory, "${imageFile.name}.tmp")
        val temporaryMetadata = File(directory, "${metadataFile.name}.tmp")
        val sequence = nextSequence()
        val metadataValues = linkedMapOf(
            "model" to image.identity.model.displayName,
            "model_id" to image.model.id,
            "firmware" to image.identity.firmwareLabel,
            "base_type" to image.identity.baseType,
            "ident_hex" to image.identity.identHex,
            "firmware_hex" to image.identity.firmwareHex,
            "is_original_firmware" to (image.identity.isOriginalFirmware?.toString() ?: "null"),
            "size" to image.size.toString(),
            "sha256" to image.sha256,
            "saved_at" to now.toString(),
            "image_file" to imageFile.name,
            "metadata_version" to "2",
            "name" to "",
            "protected" to protected.toString(),
            "origin" to origin.name,
            "last_read_at" to if (origin == BackupOrigin.RADIO_READ) now.toString() else "",
            "read_count" to if (origin == BackupOrigin.RADIO_READ) "1" else "0",
            "sequence" to sequence.toString(),
            "established_identity" to (establishedUnitIdentity?.token ?: ""),
        )
        try {
            temporaryImage.writeBytes(image.bytes)
            if (temporaryImage.length() != image.size.toLong()) {
                throw IOException("Backup write was incomplete for ${imageFile.name}")
            }
            temporaryMetadata.writeText(renderMetadata(metadataValues))
            Files.move(
                temporaryImage.toPath(),
                imageFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
            )
            try {
                replaceFile(temporaryMetadata, metadataFile)
            } catch (metadataError: Exception) {
                temporaryMetadata.delete()
                imageFile.delete()
                throw metadataError
            }
        } catch (error: Exception) {
            temporaryImage.delete()
            temporaryMetadata.delete()
            throw RadioException("Could not save backup: ${error.message ?: error.javaClass.simpleName}", error)
        }

        return SavedBackup(
            imageFile = imageFile,
            metadataFile = metadataFile,
            sha256 = image.sha256,
        )
    }

    fun renameSavedBackup(backup: StoredBackup, name: String): StoredBackup {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_BACKUP_NAME_LENGTH ||
            trimmed.any { it.isISOControl() }
        ) {
            throw RadioException("Backup name must be 1 to $MAX_BACKUP_NAME_LENGTH printable characters.")
        }
        return rewriteMetadata(backup) { values -> values["name"] = trimmed }
    }

    fun setBackupProtected(backup: StoredBackup, protected: Boolean): StoredBackup =
        rewriteMetadata(backup) { values -> values["protected"] = protected.toString() }

    fun listSavedBackups(): List<StoredBackup> {
        if (!directory.exists()) return emptyList()
        val files = directory.listFiles { file ->
            file.isFile && file.name.endsWith(".txt")
        }?.toList().orEmpty()
        return files.mapNotNull { metadataFile ->
            runCatching { parseStoredBackup(metadataFile) }.getOrNull()
        }.filter { it.imageFile.isFile }
            .sortedWith(backupHistoryAscending().reversed())
    }

    private fun allMetadataRecordsOrNull(): List<StoredBackup>? {
        if (!directory.exists()) return emptyList()
        val files = directory.listFiles { file ->
            file.isFile && file.name.endsWith(".txt")
        }?.toList().orEmpty()
        val records = mutableListOf<StoredBackup>()
        files.forEach { metadataFile ->
            val parsed = runCatching { parseStoredBackup(metadataFile) }.getOrNull() ?: return null
            records += parsed
        }
        return records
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

    /**
     * Writes the exact saved image bytes and a path-free metadata sidecar as a
     * ZIP archive to the SAF output stream selected by the user. A failure is
     * surfaced explicitly; the local backup and image bytes are never modified.
     */
    fun exportBackupArchive(backup: StoredBackup, output: OutputStream) {
        val verified = verifyBackupInDirectory(backup)
        val image = loadSavedBackup(verified)
        val exportedMetadata = exportedMetadataText(verified.metadataFile)
        try {
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry(verified.imageFile.name))
                zip.write(image.bytes)
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(verified.metadataFile.name))
                zip.write(exportedMetadata.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.finish()
                output.flush()
            }
        } catch (error: Exception) {
            throw RadioException(
                "Could not export backup: ${error.message ?: error.javaClass.simpleName}",
                error,
            )
        }
    }

    private fun verifyBackupInDirectory(backup: StoredBackup): StoredBackup {
        val canonicalDirectory = directory.canonicalFile
        val imageFile = backup.imageFile.canonicalFile
        val metadataFile = backup.metadataFile.canonicalFile
        if (imageFile.parentFile != canonicalDirectory ||
            metadataFile.parentFile != canonicalDirectory ||
            !metadataFile.isFile
        ) {
            throw RadioException("Refusing to export a backup outside the backup directory.")
        }
        val fresh = runCatching { parseStoredBackup(metadataFile) }.getOrNull()
            ?: throw RadioException("Backup metadata ${metadataFile.name} could not be verified.")
        if (fresh.imageFile.canonicalFile != imageFile) {
            throw RadioException("Backup metadata does not match the selected image.")
        }
        return fresh
    }

    private fun exportedMetadataText(metadataFile: File): String {
        val values = parseMetadataValues(metadataFile)
        val sensitive = setOf("directory", "directory_path", "path", "local_path")
        return renderMetadata(values.filterKeys { it !in sensitive }.mapValues { (_, value) ->
            value.replace(directory.absolutePath, "").replace(directory.canonicalPath, "")
        })
    }

    private fun rewriteMetadata(
        backup: StoredBackup,
        transform: (MutableMap<String, String>) -> Unit,
    ): StoredBackup {
        val verified = verifyBackupInDirectory(backup)
        loadSavedBackup(verified)
        val values = parseMetadataValues(verified.metadataFile)
        transform(values)
        val temporary = File(directory, "${verified.metadataFile.name}.tmp")
        try {
            temporary.writeText(renderMetadata(values))
            replaceFile(temporary, verified.metadataFile)
        } catch (error: Exception) {
            temporary.delete()
            throw RadioException(
                "Could not update backup metadata: ${error.message ?: error.javaClass.simpleName}",
                error,
            )
        }
        return runCatching { parseStoredBackup(verified.metadataFile) }.getOrElse { error ->
            throw RadioException(
                "Backup metadata was updated but could not be reloaded: ${error.message}",
                error,
            )
        }
    }

    private fun parseStoredBackup(metadataFile: File): StoredBackup {
        val values = parseMetadataValues(metadataFile)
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
        val savedAt = parseInstantOrNull(values["saved_at"])
            ?: runCatching { Instant.ofEpochMilli(imageFile.lastModified()) }.getOrNull()
        val origin = values["origin"]?.let { raw ->
            BackupOrigin.entries.firstOrNull { it.name == raw }
        } ?: BackupOrigin.LEGACY_UNKNOWN
        val lastReadAt = parseInstantOrNull(values["last_read_at"])
            ?: if (origin == BackupOrigin.RADIO_READ || origin == BackupOrigin.LEGACY_UNKNOWN) savedAt else null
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
            name = values["name"]?.trim()?.takeIf { it.isNotEmpty() },
            protected = when (values["protected"]) {
                "false" -> false
                else -> true
            },
            origin = origin,
            savedAt = savedAt,
            lastReadAt = lastReadAt,
            readCount = values["read_count"]?.toIntOrNull() ?: if (origin == BackupOrigin.RADIO_READ) 1 else 0,
            sequence = values["sequence"]?.toLongOrNull() ?: 0L,
            metadataVersion = values["metadata_version"]?.toIntOrNull() ?: 1,
            unitIdentity = values["established_identity"]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw -> runCatching { EstablishedUnitIdentity.forTestOnly(raw) }.getOrNull() },
        )
    }

    private fun parseMetadataValues(metadataFile: File): MutableMap<String, String> {
        val values = linkedMapOf<String, String>()
        metadataFile.readLines().forEach { line ->
            val separator = line.indexOf('=')
            if (separator > 0) {
                values[line.substring(0, separator)] = line.substring(separator + 1)
            }
        }
        return values
    }

    private fun renderMetadata(values: Map<String, String>): String = buildString {
        values.forEach { (key, value) -> appendLine("$key=$value") }
    }

    private fun nextSequence(): Long {
        if (!directory.exists()) return 1L
        val metadataFiles = directory.listFiles { file -> file.isFile && file.name.endsWith(".txt") }
            ?.toList().orEmpty()
        val max = metadataFiles.mapNotNull { file ->
            runCatching { parseMetadataValues(file)["sequence"]?.toLongOrNull() }.getOrNull()
        }.maxOrNull() ?: 0L
        return max + 1L
    }

    private fun validateImageFormat(image: RadioImage) {
        val expectedSize = expectedRadioImageSize(image.model)
        if (image.size != expectedSize) {
            throw RadioException(
                "Incomplete or incompatible ${image.model.displayName} image: " +
                    "${image.size} bytes; expected $expectedSize.",
            )
        }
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
        var base = baseName
        var suffix = 1
        fun occupied(candidateBase: String): Boolean = listOf(
            "$candidateBase.img",
            "$candidateBase.txt",
            "$candidateBase.img.tmp",
            "$candidateBase.txt.tmp",
        ).any { File(directory, it).exists() }
        while (occupied(base)) {
            base = "$baseName-$suffix"
            suffix++
        }
        return File(directory, "$base.img")
    }

    private fun backupHistoryAscending(): Comparator<StoredBackup> =
        compareBy<StoredBackup> { it.sequence > 0L }
            .thenBy { it.sequence }
            .thenBy { it.savedAt ?: Instant.EPOCH }
            .thenBy { it.imageFile.name }

    private fun parseInstantOrNull(text: String?): Instant? =
        text?.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it) }.getOrNull() }

    companion object {
        const val MAX_BACKUP_NAME_LENGTH = 64
        private val FILE_TIMESTAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC)
    }
}
