package org.hamconfig.diagnostics

import org.hamconfig.radio.BackupSourceBinding
import org.hamconfig.radio.RadioBackupStore
import org.hamconfig.radio.RadioDriver
import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.RadioWriteProgress
import org.hamconfig.transport.SerialTransport

data class ValidatedBackupSource(
    val binding: BackupSourceBinding,
    val image: RadioImage,
)

/**
 * Production write orchestration shared by ordinary writes and verified
 * recovery writes. Driver read-back verification is authoritative; this class
 * never applies a second generic byte comparison after the driver returns.
 */
class WriteOrchestrator(
    private val backupStore: RadioBackupStore,
    private val writeIntentStore: WriteIntentStore,
    private val drivers: Map<RadioModel, RadioDriver>,
) {
    fun validatePersistedSource(expected: BackupSourceBinding): ValidatedBackupSource {
        val entry = backupStore.verifySavedBackup(expected)
            ?: throw RadioException(
                "The known-good backup is missing, corrupted, or no longer matches its verified metadata. " +
                    "No radio write was attempted.",
            )
        val image = try {
            backupStore.loadSavedBackup(entry)
        } catch (error: RadioException) {
            throw RadioException(
                "The known-good backup could not be loaded: ${error.message} No radio write was attempted.",
                error,
            )
        }
        if (image.model != expected.model ||
            image.size != expected.size ||
            image.sha256 != expected.sha256
        ) {
            throw RadioException(
                "The known-good backup no longer matches the expected source. No radio write was attempted.",
            )
        }
        return ValidatedBackupSource(expected, image)
    }

    fun executeWrite(
        expected: BackupSourceBinding,
        deviceId: Int,
        preflight: () -> Unit = {},
        prepareTransport: (RadioModel, Int) -> SerialTransport,
        onProgress: (RadioWriteProgress) -> Unit = {},
    ): RadioImage {
        val source = validatePersistedSource(expected)
        preflight()
        val driver = drivers[source.binding.model]
            ?: throw RadioException("Unsupported radio model: ${source.binding.model.displayName}")
        val transport = prepareTransport(source.binding.model, driver.baudRate)
        writeIntentStore.save(source.binding, deviceId)
        val verified = driver.write(transport, source.image, onProgress)
        writeIntentStore.clear()
        return verified
    }
}
