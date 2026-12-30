package org.hamconfig.radio.rt85

import org.hamconfig.diagnostics.WriteIntentStore
import org.hamconfig.diagnostics.WriteOrchestrator
import org.hamconfig.radio.BackupSourceBinding
import org.hamconfig.radio.RadioBackupStore
import org.hamconfig.radio.RadioDriver
import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioIdentity
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.toSourceBinding
import org.hamconfig.transport.SerialTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WriteOrchestratorRt85Test {
    @Test
    fun `orchestrator accepts RT-85 verified return with tolerated reserved-bit difference`() {
        val fixture = loadFixture().copyOf()
        fixture[0x1140] = 0x90.toByte()
        val handshake = handshakeResponse()
        val radio = Rt85DriverTest.FakeRt85Transport(
            initialImage = fixture.copyOf(),
            handshake = handshake,
            setsWorkModeBitAfterWrite = true,
        )
        val env = environment(fixture, handshake)
        try {
            val verified = env.orchestrator.executeWrite(
                expected = env.binding,
                deviceId = 5,
                prepareTransport = { _, _ -> radio },
            ) { }

            assertEquals(0xB0.toByte(), verified.bytes[0x1140])
            assertEquals(0x90.toByte(), fixture[0x1140])
            assertEquals(255, radio.writes.size)
            assertTrue(radio.closed)
            assertFalse(env.intentStore.exists())
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `orchestrator preserves driver verification failure and recovery marker`() {
        val fixture = loadFixture()
        val handshake = handshakeResponse()
        val radio = Rt85DriverTest.FakeRt85Transport(
            initialImage = fixture.copyOf(),
            handshake = handshake,
            corruptReadBackAtAddress = 0x0010,
        )
        val env = environment(fixture, handshake)
        try {
            val error = assertThrows(RadioException::class.java) {
                env.orchestrator.executeWrite(
                    expected = env.binding,
                    deviceId = 5,
                    prepareTransport = { _, _ -> radio },
                ) { }
            }

            assertTrue(error.message.orEmpty().contains("Read-back verification failed at image offset 0x0010"))
            assertTrue(env.intentStore.exists())
            assertEquals(env.binding.sha256, env.intentStore.load()["sha256"])
            assertTrue(radio.closed)
        } finally {
            env.cleanup()
        }
    }

    @Test
    fun `orchestrator rejects missing or corrupted persisted source before transport and marker`() {
        val fixture = loadFixture()
        val handshake = handshakeResponse()
        val env = environment(fixture, handshake)
        try {
            File(env.binding.directoryPath, env.binding.imageFileName).delete()
            var transportCalls = 0
            assertThrows(RadioException::class.java) {
                env.orchestrator.executeWrite(
                    expected = env.binding,
                    deviceId = 5,
                    prepareTransport = { _, _ ->
                        transportCalls++
                        Rt85DriverTest.FakeRt85Transport(fixture, handshake)
                    },
                ) { }
            }
            assertEquals(0, transportCalls)
            assertFalse(env.intentStore.exists())

            // Recreate a valid backup, then corrupt the persisted bytes/metadata binding path.
            val env2 = environment(fixture, handshake)
            try {
                val imageFile = File(env2.binding.directoryPath, env2.binding.imageFileName)
                val bytes = imageFile.readBytes()
                bytes[0x10] = (bytes[0x10].toInt() xor 0xFF).toByte()
                imageFile.writeBytes(bytes)
                var transportCalls2 = 0
                assertThrows(RadioException::class.java) {
                    env2.orchestrator.executeWrite(
                        expected = env2.binding,
                        deviceId = 5,
                        prepareTransport = { _, _ ->
                            transportCalls2++
                            Rt85DriverTest.FakeRt85Transport(fixture, handshake)
                        },
                    ) { }
                }
                assertEquals(0, transportCalls2)
                assertFalse(env2.intentStore.exists())
            } finally {
                env2.cleanup()
            }
        } finally {
            env.cleanup()
        }
    }

    private data class Env(
        val orchestrator: WriteOrchestrator,
        val intentStore: WriteIntentStore,
        val binding: BackupSourceBinding,
        val directory: File,
        val cleanup: () -> Unit,
    )

    private fun environment(fixture: ByteArray, handshake: ByteArray): Env {
        val root = Files.createTempDirectory("write-orchestrator-rt85").toFile()
        val backupStore = RadioBackupStore(File(root, "backups"))
        val image = RadioImage(
            model = RadioModel.RETE_VIS_RT85,
            identity = RadioIdentity(
                model = RadioModel.RETE_VIS_RT85,
                identHex = org.hamconfig.transport.Hex.format(handshake),
                firmwareLabel = "UV88",
                firmwareHex = "55 56 38 38",
                baseType = "UV88",
                isOriginalFirmware = null,
            ),
            bytes = fixture,
        )
        val saved = backupStore.save(image)
        val entry = checkNotNull(backupStore.listSavedBackups().firstOrNull()) { "backup not stored" }
        assertEquals(saved.sha256, entry.sha256)
        val intentStore = WriteIntentStore(File(root, "write-recovery"))
        val driver = Rt85Driver(
            identTimeoutMs = 50,
            blockTimeoutMs = 50,
            postBlockDelayMs = 0,
            writeVerifyDelayMs = 0,
            verificationAttempts = 1,
            drainTimeoutMs = 5,
        )
        val drivers = mapOf<RadioModel, RadioDriver>(RadioModel.RETE_VIS_RT85 to driver)
        val orchestrator = WriteOrchestrator(backupStore, intentStore, drivers)
        return Env(
            orchestrator = orchestrator,
            intentStore = intentStore,
            binding = entry.toSourceBinding(),
            directory = root,
            cleanup = { root.deleteRecursively() },
        )
    }

    private fun loadFixture(): ByteArray {
        val stream = checkNotNull(javaClass.getResourceAsStream("/test-data/rt85/rt85-uv88.img")) {
            "Missing RT-85 fixture"
        }
        return stream.use { it.readBytes() }
    }
}
