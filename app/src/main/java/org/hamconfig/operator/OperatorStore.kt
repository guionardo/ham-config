package org.hamconfig.operator

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import java.util.UUID
import java.util.zip.CRC32

internal interface OperatorStore {
    fun load(): Result<OperatorProfile?>
    fun save(profile: OperatorProfile): Result<Unit>
    fun clear(): Result<Unit>
}

/** Single active declaration. Call on IO with the application's noBackupFilesDir. */
internal class FileOperatorStore(directory: File) : OperatorStore {
    private val file = File(directory, "operator.bin")
    private val pending = File(directory, "operator.tmp")

    override fun load() = access {
        // An interrupted write was never committed. Never restore its contents.
        Files.deleteIfExists(pending.toPath())
        if (Files.notExists(file.toPath())) return@access null
        require(file.length() in 9..1024)
        val bytes = file.readBytes()
        val length = bytes.size - Long.SIZE_BYTES
        val checksum = CRC32().apply { update(bytes, 0, length) }.value
        DataInputStream(bytes.inputStream()).use { input ->
            require(input.readInt() == VERSION)
            val id = UUID.fromString(input.readUTF())
            val revision = UUID.fromString(input.readUTF())
            val date = LocalDate.parse(input.readUTF())
            val draft = OperatorDraft(
                callsign = input.readUTF(),
                issuer = Territory.valueOf(input.readUTF()),
                coer = input.readUTF().takeIf { it.isNotEmpty() }?.let(Coer::valueOf),
                credential = Standing.valueOf(input.readUTF()),
                operation = Territory.valueOf(input.readUTF()),
                presence = Presence.valueOf(input.readUTF()),
                station = Standing.valueOf(input.readUTF()),
            )
            require(input.readLong() == checksum && input.read() == -1)
            OperatorProfile(id, revision, date, draft)
        }
    }

    override fun save(profile: OperatorProfile): Result<Unit> = access {
        // Never downgrade or silently replace an unreadable record.
        load().getOrThrow()
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            out.writeInt(VERSION)
            out.writeUTF(profile.id.toString())
            out.writeUTF(profile.revision.toString())
            out.writeUTF(profile.confirmedOn.toString())
            with(profile.declaration) {
                out.writeUTF(callsign)
                out.writeUTF(issuer.name)
                out.writeUTF(coer?.name.orEmpty())
                out.writeUTF(credential.name)
                out.writeUTF(operation.name)
                out.writeUTF(presence.name)
                out.writeUTF(station.name)
            }
            out.writeLong(CRC32().apply { update(buffer.toByteArray()) }.value)
        }
        try {
            FileOutputStream(pending).use {
                buffer.writeTo(it)
                it.fd.sync()
            }
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            pending.delete()
        }
        Unit
    }

    override fun clear() = access {
        Files.deleteIfExists(pending.toPath())
        Files.deleteIfExists(file.toPath())
        Unit
    }

    private fun <T> access(block: () -> T): Result<T> = synchronized(lock) {
        try {
            Result.success(block())
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    private companion object {
        const val VERSION = 1
        val lock = Any()
    }
}
