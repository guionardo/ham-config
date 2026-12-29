package org.hamconfig.radio.uv5r

import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioIdentity
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.RadioWritePhase
import org.hamconfig.radio.RadioWriteProgress
import org.hamconfig.transport.Hex
import org.hamconfig.transport.SerialTransport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class Uv5rWriteTest {
    @Test
    fun `writes full image and verifies read-back`() {
        val fixture = loadFixture()
        val radio = FakeWritableUv5rTransport(fixture.copyOf())
        val progress = mutableListOf<RadioWriteProgress>()

        val verified = driver().write(radio, imageFor(fixture), progress::add)

        assertArrayEquals(fixture, verified.bytes)
        assertEquals(fixture.sha256Hex(), verified.sha256)
        assertTrue(radio.opened)
        assertTrue(radio.closed)
        assertEquals(1, radio.openCount)
        assertEquals(402, radio.writes.size)

        val addresses = radio.writes.map { it.address }
        assertEquals(0x0000, radio.writes.first().address)
        assertArrayEquals(
            fixture.copyOfRange(0x0008, 0x0018),
            radio.writes.first().data,
        )
        assertFalse(addresses.any { it in 0x0CF0..0x0CFF })
        assertFalse(addresses.any { it in 0x0DF0..0x0DFF })
        assertTrue(addresses.containsAll((0x0D00..0x0DE0 step 0x10).toList()))
        assertTrue(addresses.containsAll((0x0E00..0x17F0 step 0x10).toList()))

        val auxWrites = radio.writes.filter { it.address >= 0x1EC0 }
        assertEquals(20, auxWrites.size)
        assertEquals(0x1EC0, auxWrites.first().address)
        assertArrayEquals(
            fixture.copyOfRange(0x1808, 0x1818),
            auxWrites.first().data,
        )
        assertEquals(0x1FF0, auxWrites.last().address)
        assertArrayEquals(
            fixture.copyOfRange(0x1938, 0x1948),
            auxWrites.last().data,
        )

        assertEquals(RadioWritePhase.PREPARING, progress.first().phase)
        assertTrue(progress.any { it.phase == RadioWritePhase.WRITING })
        assertTrue(progress.any { it.phase == RadioWritePhase.VERIFYING })
        val done = progress.last()
        assertEquals(RadioWritePhase.DONE, done.phase)
        assertEquals(402, done.completedBlocks)
        assertEquals(402, done.totalBlocks)
        val writing = progress.filter { it.phase == RadioWritePhase.WRITING }
        assertEquals(0, writing.first().completedBlocks)
        assertEquals(402, writing.last().completedBlocks)
        assertEquals(402, writing.last().totalBlocks)
    }

    @Test
    fun `writes HN5RV011 firmware variant and verifies read-back`() {
        val fixture = loadFixture().copyOf()
        val ident = byteArrayOf(
            0xAA.toByte(), 0x30, 0x76, 0x04, 0x00, 0x05, 0x20, 0xDD.toByte(),
        )
        ident.copyInto(fixture, destinationOffset = 0)
        val firmware = ByteArray(14) { 0xFF.toByte() }
        "HN5RV011".encodeToByteArray().copyInto(firmware)
        firmware.copyInto(fixture, destinationOffset = 0x1838)
        val radio = FakeWritableUv5rTransport(fixture.copyOf())
        val image = RadioImage(
            model = RadioModel.BAOFENG_UV5R,
            identity = RadioIdentity(
                model = RadioModel.BAOFENG_UV5R,
                identHex = Hex.format(ident),
                firmwareLabel = "HN5RV011",
                firmwareHex = Hex.format(firmware),
                baseType = "N5RV",
                isOriginalFirmware = null,
            ),
            bytes = fixture,
        )

        val verified = driver().write(radio, image)

        assertArrayEquals(fixture, verified.bytes)
        assertEquals("HN5RV011", verified.identity.firmwareLabel)
        assertEquals(402, radio.writes.size)
        assertTrue(radio.closed)
    }

    @Test
    fun `verifies when radio omits ack before read-back blocks`() {
        val fixture = loadFixture()
        val radio = FakeWritableUv5rTransport(
            initialImage = fixture.copyOf(),
            ackBeforeVerificationRead = false,
        )

        val verified = driver().write(radio, imageFor(fixture))

        assertArrayEquals(fixture, verified.bytes)
        assertTrue(radio.closed)
    }

    @Test
    fun `original firmware uses limited auxiliary write ranges`() {
        val fixture = loadFixtureWithFirmware("  Ver  BFB231 ")
        val radio = FakeWritableUv5rTransport(fixture.copyOf())
        val image = imageFor(
            fixture,
            firmwareLabel = "Ver  BFB231",
            isOriginalFirmware = true,
        )

        val verified = driver().write(radio, image)

        assertArrayEquals(fixture, verified.bytes)
        assertEquals(385, radio.writes.size)
        assertEquals(
            listOf(0x1EE0, 0x1FC0, 0x1FD0),
            radio.writes.map { it.address }.filter { it >= 0x1EC0 },
        )
    }

    @Test
    fun `rejects image whose metadata does not match contents`() {
        val fixture = loadFixture()
        val original = imageFor(fixture)
        val image = RadioImage(
            model = original.model,
            identity = original.identity.copy(firmwareHex = "00 00"),
            bytes = original.bytes,
        )
        val radio = FakeWritableUv5rTransport(fixture.copyOf())

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, image)
        }

        assertTrue(error.message.orEmpty().contains("metadata does not match"))
        assertTrue(radio.writes.isEmpty())
    }

    @Test
    fun `rejects image whose original-firmware flag mismatches contents`() {
        val fixture = loadFixture()
        val original = imageFor(fixture)
        val image = RadioImage(
            model = original.model,
            identity = original.identity.copy(isOriginalFirmware = true),
            bytes = original.bytes,
        )
        val radio = FakeWritableUv5rTransport(fixture.copyOf())

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, image)
        }

        assertTrue(error.message.orEmpty().contains("metadata does not match"))
        assertTrue(radio.writes.isEmpty())
    }

    @Test
    fun `rejects image when radio firmware differs`() {
        val fixture = loadFixture()
        val radioImage = fixture.copyOf()
        val differentFirmware = ByteArray(14) { 0xFF.toByte() }
        "HN5RV011".encodeToByteArray().copyInto(differentFirmware)
        differentFirmware.copyInto(radioImage, destinationOffset = 0x1838)
        val radio = FakeWritableUv5rTransport(radioImage)

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, imageFor(fixture))
        }

        assertTrue(error.message.orEmpty().contains("does not match backup firmware"))
        assertTrue(radio.writes.isEmpty())
        assertTrue(radio.closed)
    }

    @Test
    fun `rejects image when radio auxiliary memory differs`() {
        val fixture = loadFixture()
        val radioImage = fixture.copyOf()
        radioImage[0x1848] = (radioImage[0x1848].toInt() xor 0xFF).toByte()
        val radio = FakeWritableUv5rTransport(radioImage)

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, imageFor(fixture))
        }

        assertTrue(error.message.orEmpty().contains("auxiliary memory does not match"))
        assertTrue(radio.writes.isEmpty())
        assertTrue(radio.closed)
    }

    @Test
    fun `reports refused block and closes transport`() {
        val fixture = loadFixture()
        val radio = FakeWritableUv5rTransport(
            initialImage = fixture.copyOf(),
            rejectWriteAddress = 0x0010,
        )

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, imageFor(fixture))
        }

        assertTrue(error.message.orEmpty().contains("0x0010"))
        assertTrue(error.message.orEmpty().contains("stopped partway through"))
        assertTrue(radio.writes.any { it.address == 0x0010 })
        assertTrue(radio.closed)
    }

    @Test
    fun `fails when read-back verification differs`() {
        val fixture = loadFixture()
        val radio = FakeWritableUv5rTransport(
            initialImage = fixture.copyOf(),
            corruptReadBackAtImageOffset = 0x0010,
        )

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, imageFor(fixture))
        }

        assertTrue(error.message.orEmpty().contains("Read-back verification failed at image offset 0x0010"))
        assertTrue(radio.closed)
    }

    private fun driver(): Uv5rDriver = Uv5rDriver(
        identTimeoutMs = 50,
        blockTimeoutMs = 50,
        magicByteDelayMs = 0,
        magicRetryDelayMs = 0,
        postBlockDelayMs = 0,
        writeVerifyDelayMs = 0,
    )

    private fun imageFor(
        fixture: ByteArray,
        firmwareLabel: String = "Ver  BFB291",
        isOriginalFirmware: Boolean = false,
    ): RadioImage = RadioImage(
        model = RadioModel.BAOFENG_UV5R,
        identity = RadioIdentity(
            model = RadioModel.BAOFENG_UV5R,
            identHex = "AA 42 46 42 32 39 31 DD",
            firmwareLabel = firmwareLabel,
            firmwareHex = Hex.format(fixture.copyOfRange(0x1838, 0x1846)),
            baseType = "BFB",
            isOriginalFirmware = isOriginalFirmware,
        ),
        bytes = fixture,
    )

    private fun loadFixture(): ByteArray {
        val stream = checkNotNull(javaClass.getResourceAsStream(FIXTURE_PATH)) {
            "Missing test fixture $FIXTURE_PATH"
        }
        return stream.use { it.readBytes() }
    }

    private fun loadFixtureWithFirmware(firmwareLabel: String): ByteArray {
        val fixture = loadFixture().copyOf()
        firmwareLabel.encodeToByteArray().copyInto(fixture, destinationOffset = 0x1838)
        return fixture
    }

    private fun ByteArray.sha256Hex(): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(this)
            .joinToString("") { String.format("%02x", it.toInt() and 0xFF) }

    private data class WriteBlock(val address: Int, val data: ByteArray)

    private class FakeWritableUv5rTransport(
        initialImage: ByteArray,
        private val acceptedMagic: ByteArray = Uv5rProtocol.IDENT_MAGICS[0],
        private val droppedByte: Boolean = false,
        private val ackBeforeVerificationRead: Boolean = true,
        private val rejectWriteAddress: Int? = null,
        private val corruptReadBackAtImageOffset: Int? = null,
    ) : SerialTransport {
        override val description: String = "fake writable UV-5R"

        private val memory = initialImage.copyOf()
        val writes = mutableListOf<WriteBlock>()
        var opened = false
            private set
        var closed = false
            private set
        var openCount = 0
            private set

        private val queued = ArrayDeque<Byte>()
        private val magicBuffer = ByteArrayOutputStream()
        private var phase = Phase.IDENT_MAGIC
        private var firstCommand = true

        override fun open() {
            opened = true
            closed = false
            openCount++
            queued.clear()
            magicBuffer.reset()
            phase = Phase.IDENT_MAGIC
            firstCommand = true
        }

        override fun write(bytes: ByteArray) {
            check(!closed) { "write after close" }
            when (phase) {
                Phase.IDENT_MAGIC -> handleMagic(bytes)
                Phase.WAIT_ENTER_CLONE -> handleEnterClone(bytes)
                Phase.WAIT_SECOND_ACK -> handleSecondAck(bytes)
                Phase.READY -> handleReadyWrite(bytes)
                Phase.WAIT_BLOCK_ACK -> handleBlockAck(bytes)
            }
        }

        override fun read(timeoutMs: Int): ByteArray {
            if (queued.isEmpty()) return ByteArray(0)
            val result = ByteArray(queued.size)
            queued.forEachIndexed { index, byte -> result[index] = byte }
            queued.clear()
            return result
        }

        override fun close() {
            closed = true
        }

        private fun handleReadyWrite(bytes: ByteArray) {
            when {
                bytes.size == 4 && bytes[0] == 'S'.code.toByte() -> handleReadCommand(bytes)
                bytes.size >= 4 && bytes[0] == 'X'.code.toByte() -> handleWriteCommand(bytes)
                else -> error("Unexpected write to radio in READY phase: ${Hex.format(bytes)}")
            }
        }

        private fun handleMagic(bytes: ByteArray) {
            bytes.forEach { magicBuffer.write(it.toInt() and 0xFF) }
            if (magicBuffer.size() < 7) return
            val magic = magicBuffer.toByteArray()
            magicBuffer.reset()
            if (magic.contentEquals(acceptedMagic)) {
                phase = Phase.WAIT_ENTER_CLONE
                queued.addLast(ACK)
            }
        }

        private fun handleEnterClone(bytes: ByteArray) {
            check(bytes.contentEquals(byteArrayOf(ENTER_CLONE))) { "expected ENTER_CLONE" }
            phase = Phase.WAIT_SECOND_ACK
            memory.copyOfRange(0, 8).forEach { queued.addLast(it) }
        }

        private fun handleSecondAck(bytes: ByteArray) {
            check(bytes.contentEquals(byteArrayOf(ACK))) { "expected second ACK" }
            firstCommand = true
            phase = Phase.READY
            queued.addLast(ACK)
        }

        private fun handleReadCommand(bytes: ByteArray) {
            val address = ((bytes[1].toInt() and 0xFF) shl 8) or (bytes[2].toInt() and 0xFF)
            val size = bytes[3].toInt() and 0xFF
            val verificationRead = writes.isNotEmpty()
            if (!firstCommand && (ackBeforeVerificationRead || !verificationRead)) {
                queued.addLast(ACK)
            }
            var data = memoryAt(address, size)
            if (writes.isNotEmpty() && corruptReadBackAtImageOffset != null) {
                val imageOffset = imageOffsetFor(address)
                if (imageOffset != null &&
                    corruptReadBackAtImageOffset in (imageOffset until imageOffset + size)
                ) {
                    data = data.copyOf()
                    data[corruptReadBackAtImageOffset - imageOffset] = 0x99.toByte()
                }
            }
            queued.addLast('X'.code.toByte())
            queued.addLast(((address ushr 8) and 0xFF).toByte())
            queued.addLast((address and 0xFF).toByte())
            queued.addLast(size.toByte())
            data.forEach { queued.addLast(it) }
            firstCommand = false
            phase = Phase.WAIT_BLOCK_ACK
        }

        private fun handleBlockAck(bytes: ByteArray) {
            check(bytes.contentEquals(byteArrayOf(ACK))) { "expected block ACK" }
            phase = Phase.READY
        }

        private fun handleWriteCommand(bytes: ByteArray) {
            val address = ((bytes[1].toInt() and 0xFF) shl 8) or (bytes[2].toInt() and 0xFF)
            val size = bytes[3].toInt() and 0xFF
            check(bytes.size == 4 + size) { "invalid write packet size" }
            val data = bytes.copyOfRange(4, 4 + size)
            writes += WriteBlock(address, data)
            if (address == rejectWriteAddress) {
                queued.addLast(0x15)
                return
            }
            val imageOffset = checkNotNull(imageOffsetFor(address)) {
                "Unexpected write address 0x${address.toString(16)}"
            }
            check(imageOffset + size <= memory.size) { "Write outside image" }
            data.copyInto(memory, destinationOffset = imageOffset)
            queued.addLast(ACK)
        }

        private fun imageOffsetFor(address: Int): Int? = when (address) {
            in 0 until Uv5rProtocol.MAIN_SIZE -> 8 + address
            in Uv5rProtocol.AUX_START until Uv5rProtocol.AUX_END ->
                8 + Uv5rProtocol.MAIN_SIZE + (address - Uv5rProtocol.AUX_START)
            else -> null
        }

        private fun memoryAt(address: Int, size: Int): ByteArray {
            if (address == Uv5rProtocol.FIRMWARE_PROBE_DISCARD_ADDRESS) {
                return ByteArray(size) { 0x55 }
            }
            val offset = checkNotNull(imageOffsetFor(address)) {
                "Unexpected read address 0x${address.toString(16)}"
            }
            require(offset + size <= memory.size) { "Read outside image" }
            val data = memory.copyOfRange(offset, offset + size)
            if (droppedByte && address == 0x1FC0 && size == 0x40) {
                data[Uv5rProtocol.DROPPED_BYTE_PROBE_OFFSET] = 0xFF.toByte()
            }
            return data
        }

        private enum class Phase {
            IDENT_MAGIC,
            WAIT_ENTER_CLONE,
            WAIT_SECOND_ACK,
            READY,
            WAIT_BLOCK_ACK,
        }

        companion object {
            private const val ACK: Byte = 0x06
            private const val ENTER_CLONE: Byte = 0x02
        }
    }

    companion object {
        private const val FIXTURE_PATH = "/test-data/uv5r/uv5r-bfb291.img"
    }
}
