package org.hamconfig.diagnostics

import org.hamconfig.config.ChannelMode
import org.hamconfig.config.ConfigValidationIssue
import org.hamconfig.config.Duplex
import org.hamconfig.config.PowerLevel
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioConfigurationException
import org.hamconfig.config.RadioConfigurationValidator
import org.hamconfig.config.RadioSettingField
import org.hamconfig.config.ToneMode
import org.hamconfig.radio.BackupSourceBinding
import org.hamconfig.radio.RadioModel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

data class DraftSource(
    val model: RadioModel,
    val firmwareLabel: String,
    val baseType: String,
    val size: Int,
    val sha256: String,
    val imageFileName: String,
    val metadataFileName: String,
    val directoryPath: String,
)

data class DraftSnapshot(
    val source: DraftSource,
    val configuration: RadioConfiguration,
)

fun DraftSource.toSourceBinding(): BackupSourceBinding = BackupSourceBinding(
    model = model,
    firmwareLabel = firmwareLabel,
    baseType = baseType,
    size = size,
    sha256 = sha256,
    imageFileName = imageFileName,
    metadataFileName = metadataFileName,
    directoryPath = directoryPath,
)

class DraftJournalStore(
    private val directory: File,
    private val replaceJournal: (File, File) -> Unit = { temporary, target ->
        Files.move(
            temporary.toPath(),
            target.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING,
        )
    },
    private val writePendingMarker: ((File) -> Unit)? = null,
) {
    private val journalFile = File(directory, JOURNAL_FILE)
    private val pendingFile = File(directory, PENDING_FILE)

    fun exists(): Boolean = journalFile.isFile

    fun hasPending(): Boolean = pendingFile.isFile

    fun save(snapshot: DraftSnapshot) {
        markPending()
        writeSnapshot(snapshot)
    }

    /**
     * Writes the journal snapshot after a durable pending barrier has already
     * been established. On failure the previous journal and pending marker are
     * left untouched so restart fails closed.
     */
    fun writeSnapshot(snapshot: DraftSnapshot) {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create draft journal directory.")
        }
        val body = encodePayload(snapshot)
        val digest = sha256(body)
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { stream ->
            stream.write(MAGIC)
            stream.writeInt(VERSION)
            stream.writeInt(body.size)
            stream.write(body)
            stream.write(digest)
        }
        val temporary = File(directory, "$JOURNAL_FILE.tmp")
        try {
            temporary.writeBytes(output.toByteArray())
            replaceJournal(temporary, journalFile)
            clearPending()
        } catch (error: Exception) {
            temporary.delete()
            throw IOException("Could not save draft journal: ${error.message}", error)
        }
    }

    fun markPending() {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create draft journal directory.")
        }
        val customWriter = writePendingMarker
        if (customWriter != null) {
            try {
                customWriter(pendingFile)
            } catch (error: Exception) {
                throw IOException("Could not mark draft persistence pending: ${error.message}", error)
            }
            return
        }
        val temporary = File(directory, "$PENDING_FILE.tmp")
        try {
            temporary.writeText("pending\n")
            Files.move(
                temporary.toPath(),
                pendingFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (error: Exception) {
            temporary.delete()
            throw IOException("Could not mark draft persistence pending: ${error.message}", error)
        }
    }

    private fun clearPending() {
        if (pendingFile.exists() && !pendingFile.delete()) {
            throw IOException("Could not clear draft persistence marker.")
        }
    }

    fun load(): DraftSnapshot {
        val bytes = journalFile.readBytes()
        if (bytes.size < MAGIC.size + 4 + 4 + 32) {
            throw IOException("Draft journal is truncated.")
        }
        val input = DataInputStream(ByteArrayInputStream(bytes))
        val magic = ByteArray(MAGIC.size)
        input.readFully(magic)
        if (!magic.contentEquals(MAGIC)) throw IOException("Unknown draft journal magic.")
        val version = input.readInt()
        if (version != VERSION) throw IOException("Unsupported draft journal version $version.")
        val length = input.readInt()
        if (length < 0 || bytes.size != MAGIC.size + 4 + 4 + length + 32) {
            throw IOException("Invalid draft journal length.")
        }
        val body = ByteArray(length)
        input.readFully(body)
        val digest = ByteArray(32)
        input.readFully(digest)
        if (!digest.contentEquals(sha256(body))) {
            throw IOException("Draft journal integrity check failed.")
        }
        val snapshot = decodePayload(body)
        if (snapshot.configuration.model != snapshot.source.model) {
            throw IOException("Draft model does not match its source backup model.")
        }
        val issues = RadioConfigurationValidator.validate(snapshot.configuration)
        if (issues.isNotEmpty()) {
            throw IOException("Draft journal contains invalid configuration: $issues")
        }
        return snapshot
    }

    fun clear() {
        if (journalFile.exists() && !journalFile.delete()) {
            throw IOException("Could not remove the draft journal.")
        }
        if (pendingFile.exists() && !pendingFile.delete()) {
            throw IOException("Could not clear draft persistence marker.")
        }
    }

    private fun encodePayload(snapshot: DraftSnapshot): ByteArray {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { stream ->
            with(snapshot.source) {
                stream.writeUtf(model.id)
                stream.writeUtf(firmwareLabel)
                stream.writeUtf(baseType)
                stream.writeInt(size)
                stream.writeUtf(sha256)
                stream.writeUtf(imageFileName)
                stream.writeUtf(metadataFileName)
                stream.writeUtf(directoryPath)
            }
            stream.writeUtf(snapshot.configuration.model.id)
            stream.writeInt(snapshot.configuration.channels.size)
            for (channel in snapshot.configuration.channels) {
                stream.writeInt(channel.location)
                stream.writeUtf(channel.name)
                stream.writeLong(channel.rxFrequencyHz)
                stream.writeUtf(channel.duplex.name)
                stream.writeLong(channel.offsetHz)
                stream.writeUtf(channel.toneMode.name)
                stream.writeLong(channel.txToneHz.toRawBits())
                stream.writeLong(channel.rxToneHz.toRawBits())
                stream.writeInt(channel.dtcsCode)
                stream.writeInt(channel.rxDtcsCode)
                stream.writeUtf(channel.dtcsPolarity)
                stream.writeUtf(channel.crossMode)
                stream.writeUtf(channel.mode.name)
                stream.writeLong(channel.tuningStepKhz.toRawBits())
                stream.writeBoolean(channel.skip)
                stream.writeUtf(channel.power.name)
                stream.writeUtf(channel.comment)
            }
            stream.writeInt(snapshot.configuration.settings.size)
            for (setting in snapshot.configuration.settings) {
                stream.writeUtf(setting.id)
                stream.writeUtf(setting.label)
                stream.writeInt(setting.value)
                stream.writeInt(setting.minValue)
                stream.writeInt(setting.maxValue)
                stream.writeBoolean(setting.unit != null)
                if (setting.unit != null) stream.writeUtf(setting.unit)
            }
        }
        return output.toByteArray()
    }

    private fun decodePayload(body: ByteArray): DraftSnapshot {
        val input = DataInputStream(ByteArrayInputStream(body))
        val sourceModelId = input.readUtf()
        val sourceModel = RadioModel.entries.firstOrNull { it.id == sourceModelId }
            ?: throw IOException("Unknown draft source model $sourceModelId.")
        val source = DraftSource(
            model = sourceModel,
            firmwareLabel = input.readUtf(),
            baseType = input.readUtf(),
            size = input.readInt(),
            sha256 = input.readUtf(),
            imageFileName = input.readUtf(),
            metadataFileName = input.readUtf(),
            directoryPath = input.readUtf(),
        )
        val configModelId = input.readUtf()
        val configModel = RadioModel.entries.firstOrNull { it.id == configModelId }
            ?: throw IOException("Unknown draft configuration model $configModelId.")
        val channelCount = input.readInt()
        if (channelCount !in 0..1000) throw IOException("Invalid duplicate channel count $channelCount.")
        val channels = buildList {
            repeat(channelCount) {
                val location = input.readInt()
                val name = input.readUtf()
                val rxFrequencyHz = input.readLong()
                val duplex = enumOrThrow<Duplex>(input.readUtf())
                val offsetHz = input.readLong()
                val toneMode = enumOrThrow<ToneMode>(input.readUtf())
                val txToneHz = Double.fromBits(input.readLong())
                val rxToneHz = Double.fromBits(input.readLong())
                val dtcsCode = input.readInt()
                val rxDtcsCode = input.readInt()
                val polarity = input.readUtf()
                val crossMode = input.readUtf()
                val mode = enumOrThrow<ChannelMode>(input.readUtf())
                val tuningStepKhz = Double.fromBits(input.readLong())
                val skip = input.readBoolean()
                val power = enumOrThrow<PowerLevel>(input.readUtf())
                val comment = input.readUtf()
                add(
                    RadioChannel(
                        location = location,
                        name = name,
                        rxFrequencyHz = rxFrequencyHz,
                        duplex = duplex,
                        offsetHz = offsetHz,
                        toneMode = toneMode,
                        txToneHz = txToneHz,
                        rxToneHz = rxToneHz,
                        dtcsCode = dtcsCode,
                        rxDtcsCode = rxDtcsCode,
                        dtcsPolarity = polarity,
                        crossMode = crossMode,
                        mode = mode,
                        tuningStepKhz = tuningStepKhz,
                        skip = skip,
                        power = power,
                        comment = comment,
                    ),
                )
            }
        }
        val settingCount = input.readInt()
        if (settingCount !in 0..100) throw IOException("Invalid draft setting count $settingCount.")
        val settings = buildList {
            repeat(settingCount) {
                val id = input.readUtf()
                val label = input.readUtf()
                val value = input.readInt()
                val minValue = input.readInt()
                val maxValue = input.readInt()
                val hasUnit = input.readBoolean()
                val unit = if (hasUnit) input.readUtf() else null
                add(
                    RadioSettingField(
                        id = id,
                        label = label,
                        value = value,
                        minValue = minValue,
                        maxValue = maxValue,
                        unit = unit,
                    ),
                )
            }
        }
        if (input.available() != 0) throw IOException("Draft journal has trailing bytes.")
        val capabilities = RadioCapabilitiesCatalog.forModel(configModel)
        val configuration = RadioConfiguration(
            model = configModel,
            capabilities = capabilities,
            channels = channels.sortedBy { it.location },
            settings = settings,
        )
        return DraftSnapshot(source = source, configuration = configuration)
    }

    private fun DataOutputStream.writeUtf(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_STRING_BYTES) throw IOException("Draft field is too large.")
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataInputStream.readUtf(): String {
        val length = readInt()
        if (length < 0 || length > MAX_STRING_BYTES) throw IOException("Invalid draft string length.")
        val bytes = ByteArray(length)
        readFully(bytes)
        return bytes.toString(Charsets.UTF_8)
    }

    private inline fun <reified T : Enum<T>> enumOrThrow(name: String): T =
        enumValues<T>().firstOrNull { it.name == name }
            ?: throw IOException("Unknown draft enum value $name")

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    companion object {
        private val MAGIC = "HCDRAFT1".toByteArray(Charsets.US_ASCII)
        private const val VERSION = 1
        private const val JOURNAL_FILE = "draft.bin"
        private const val PENDING_FILE = "draft.pending"
        private const val MAX_STRING_BYTES = 4096
    }
}

class WriteIntentStore(private val directory: File) {
    private val intentFile = File(directory, "intent.txt")

    fun exists(): Boolean = intentFile.isFile

    fun save(
        sourceSha256: String,
        imageFileName: String,
        model: RadioModel,
        deviceId: Int,
        metadataFileName: String? = null,
        directoryPath: String? = null,
        size: Int? = null,
        firmwareLabel: String? = null,
        baseType: String? = null,
    ) {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create write recovery directory.")
        }
        val lines = mutableListOf(
            "version=1",
            "sha256=$sourceSha256",
            "image=$imageFileName",
            "model=${model.id}",
            "device_id=$deviceId",
        )
        metadataFileName?.let { lines += "metadata=$it" }
        directoryPath?.let { lines += "directory=$it" }
        size?.let { lines += "size=$it" }
        firmwareLabel?.let { lines += "firmware=$it" }
        baseType?.let { lines += "base_type=$it" }
        val content = lines.joinToString("\n", postfix = "\n")
        val temp = File(directory, "intent.txt.tmp")
        try {
            temp.writeText(content)
            Files.move(
                temp.toPath(),
                intentFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (error: Exception) {
            temp.delete()
            throw IOException("Could not save write recovery marker: ${error.message}", error)
        }
    }

    fun save(source: BackupSourceBinding, deviceId: Int) {
        save(
            sourceSha256 = source.sha256,
            imageFileName = source.imageFileName,
            model = source.model,
            deviceId = deviceId,
            metadataFileName = source.metadataFileName,
            directoryPath = source.directoryPath,
            size = source.size,
            firmwareLabel = source.firmwareLabel,
            baseType = source.baseType,
        )
    }

    fun load(): Map<String, String> {
        if (!intentFile.isFile) throw IOException("No write intent marker.")
        val values = intentFile.readLines().mapNotNull { line ->
            val split = line.indexOf('=')
            if (split <= 0) null else line.substring(0, split) to line.substring(split + 1)
        }.toMap()
        if (values["version"] != "1") throw IOException("Unsupported write intent version.")
        return values
    }

    fun clear() {
        if (intentFile.exists() && !intentFile.delete()) {
            throw IOException("Could not remove the write recovery marker.")
        }
    }
}
