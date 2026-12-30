package org.hamconfig.radio.uv5r

import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioModel
import org.hamconfig.transport.SerialTransport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class Uv5rDriverTest {
    @Test
    fun `reads complete UV-5R image and identifies firmware`() {
        val fixture = loadFixture()
        val transport = FakeUv5rTransport(fixture)

        val image = driver().read(transport)

        assertTrue(transport.opened)
        assertTrue(transport.closed)
        assertArrayEquals(fixture, image.bytes)
        assertEquals(0x1948, image.size)
        assertEquals(RadioModel.BAOFENG_UV5R, image.model)
        assertEquals("AA 42 46 42 32 39 31 DD", image.identity.identHex)
        assertEquals("Ver  BFB291", image.identity.firmwareLabel)
        assertEquals("20 20 56 65 72 20 20 42 46 42 32 39 31 20", image.identity.firmwareHex)
        assertEquals("BFB", image.identity.baseType)
        assertEquals(false, image.identity.isOriginalFirmware)
        assertEquals(104, transport.commands.size)
        assertEquals(
            listOf(
                ReadCommand(0x1E80, 0x40),
                ReadCommand(0x1EC0, 0x40),
                ReadCommand(0x1FC0, 0x40),
                ReadCommand(0x0000, 0x40),
            ),
            transport.commands.take(4),
        )
        assertEquals(
            listOf(
                ReadCommand(0x1EC0, 0x40),
                ReadCommand(0x1F00, 0x40),
                ReadCommand(0x1F40, 0x40),
                ReadCommand(0x1F80, 0x40),
                ReadCommand(0x1FC0, 0x40),
            ),
            transport.commands.takeLast(5),
        )
    }

    @Test
    fun `uses smaller auxiliary blocks when radio has dropped byte issue`() {
        val fixture = loadFixture()
        val transport = FakeUv5rTransport(fixture, droppedByte = true)

        val image = driver().read(transport)

        assertArrayEquals(fixture, image.bytes)
        assertEquals(107, transport.commands.size)
        assertEquals(
            listOf(
                ReadCommand(0x1EC0, 0x40),
                ReadCommand(0x1F00, 0x40),
                ReadCommand(0x1F40, 0x40),
                ReadCommand(0x1F80, 0x40),
                ReadCommand(0x1FC0, 0x10),
                ReadCommand(0x1FD0, 0x10),
                ReadCommand(0x1FE0, 0x10),
                ReadCommand(0x1FF0, 0x10),
            ),
            transport.commands.takeLast(8),
        )
    }

    @Test
    fun `normalizes twelve byte ident and detects original firmware`() {
        val fixture = loadFixture().copyOf()
        val normalizedIdent = byteArrayOf(
            0xAA.toByte(), 0x42, 0x46, 0x42, 0x32, 0x33, 0x31, 0xDD.toByte(),
        )
        normalizedIdent.copyInto(fixture, destinationOffset = 0)
        val originalFirmware = "  Ver  BFB231 ".encodeToByteArray()
        originalFirmware.copyInto(fixture, destinationOffset = 0x1838)
        val rawIdent = byteArrayOf(
            0xAA.toByte(), 0x01, 0x02, 0x42, 0x03, 0x46, 0x04,
            0x42, 0x32, 0x33, 0x31, 0xDD.toByte(),
        )
        val transport = FakeUv5rTransport(fixture, identResponse = rawIdent)

        val image = driver().read(transport)

        assertArrayEquals(fixture, image.bytes)
        assertEquals("AA 42 46 42 32 33 31 DD", image.identity.identHex)
        assertEquals("Ver  BFB231", image.identity.firmwareLabel)
        assertEquals(true, image.identity.isOriginalFirmware)
    }

    @Test
    fun `accepts HN5RV011 firmware variant`() {
        val fixture = loadFixture().copyOf()
        val firmware = ByteArray(14) { 0xFF.toByte() }
        "HN5RV011".encodeToByteArray().copyInto(firmware)
        firmware.copyInto(fixture, destinationOffset = 0x1838)
        val transport = FakeUv5rTransport(fixture)

        val image = driver().read(transport)

        assertArrayEquals(fixture, image.bytes)
        assertEquals("HN5RV011", image.identity.firmwareLabel)
        assertEquals("N5RV", image.identity.baseType)
        assertNull(image.identity.isOriginalFirmware)
    }

    @Test
    fun `uses alternate ident magic when alternate model needs it`() {
        val fixture = loadFixture()
        val transport = FakeUv5rTransport(
            memory = fixture,
            acceptedMagic = Uv5rProtocol.IDENT_MAGICS[1],
        )

        val image = driver().read(transport)

        assertArrayEquals(fixture, image.bytes)
        assertTrue(transport.opened)
        assertTrue(transport.closed)
    }

    @Test
    fun `rejects UV-82X3 HN5RV01 firmware before downloading memory`() {
        val fixture = loadFixture().copyOf()
        val firmware = ByteArray(14) { 0xFF.toByte() }
        "HN5RV01".encodeToByteArray().copyInto(firmware)
        firmware.copyInto(fixture, destinationOffset = 0x1838)
        val transport = FakeUv5rTransport(fixture)

        val error = assertThrows(RadioException::class.java) {
            driver().read(transport)
        }

        assertTrue(error.message.orEmpty().contains("Baofeng UV-82X3"))
        assertTrue(error.message.orEmpty().contains("unsupported radio firmware"))
        assertTrue(error.message.orEmpty().contains("HN5RV01"))
        assertEquals(3, transport.commands.size)
        assertTrue(transport.closed)
    }

    @Test
    fun `rejects ambiguous HN5RV01-prefixed firmware`() {
        val fixture = loadFixture().copyOf()
        val firmware = ByteArray(14) { 0xFF.toByte() }
        "HN5RV012".encodeToByteArray().copyInto(firmware)
        firmware.copyInto(fixture, destinationOffset = 0x1838)
        val transport = FakeUv5rTransport(fixture)

        val error = assertThrows(RadioException::class.java) {
            driver().read(transport)
        }

        assertTrue(error.message.orEmpty().contains("ambiguous"))
        assertTrue(error.message.orEmpty().contains("HN5RV012"))
        assertEquals(3, transport.commands.size)
        assertTrue(transport.closed)
    }

    @Test
    fun `uses A58 ident magic for BF-F8HP style variant`() {
        val fixture = loadFixture()
        val transport = FakeUv5rTransport(
            memory = fixture,
            acceptedMagic = Uv5rProtocol.IDENT_MAGICS[2],
        )

        val image = driver().read(transport)

        assertArrayEquals(fixture, image.bytes)
        assertTrue(transport.opened)
        assertTrue(transport.closed)
    }

    @Test
    fun `rejects unsupported radio firmware before downloading main memory`() {
        val fixture = loadFixture().copyOf()
        "  Ver  US2S2  ".encodeToByteArray().copyInto(fixture, destinationOffset = 0x1838)
        val transport = FakeUv5rTransport(fixture)

        val error = assertThrows(RadioException::class.java) {
            driver().read(transport)
        }

        assertTrue(error.message.orEmpty().contains("Baofeng UV-82"))
        assertTrue(error.message.orEmpty().contains("unsupported radio firmware"))
        assertEquals(3, transport.commands.size)
        assertTrue(transport.closed)
    }

    @Test
    fun `reports no response when radio does not answer handshake`() {
        val fixture = loadFixture()
        val transport = FakeUv5rTransport(fixture, acceptedMagic = null)

        val error = assertThrows(RadioException::class.java) {
            driver().read(transport)
        }

        assertTrue(error.message.orEmpty().contains("No response from Baofeng UV-5R"))
        assertTrue(transport.commands.isEmpty())
        assertTrue(transport.closed)
    }

    @Test
    fun `block timeout reports failing block address and closes transport`() {
        val fixture = loadFixture()
        val transport = FakeUv5rTransport(fixture, timeoutAtAddress = 0x0040)

        val error = assertThrows(RadioException::class.java) {
            driver().read(transport)
        }

        assertTrue(error.message.orEmpty().contains("0x0040"))
        assertTrue(transport.closed)
    }

    @Test
    fun `copy of image bytes is independent`() {
        val fixture = loadFixture()
        val image = driver().read(FakeUv5rTransport(fixture))

        val copy = image.copyBytes()
        copy[0] = 0
        assertFalse(copy.contentEquals(image.bytes))
        assertEquals(0xAA.toByte(), image.bytes[0])
        assertNotNull(image.sha256)
        assertEquals(64, image.sha256.length)
    }

    private fun driver(): Uv5rDriver = Uv5rDriver(
        identTimeoutMs = 5,
        blockTimeoutMs = 5,
        magicByteDelayMs = 0,
        magicRetryDelayMs = 0,
        postBlockDelayMs = 0,
    )

    private fun loadFixture(): ByteArray {
        val stream = checkNotNull(javaClass.getResourceAsStream(FIXTURE_PATH)) {
            "Missing test fixture $FIXTURE_PATH"
        }
        return stream.use { it.readBytes() }
    }

    private class FakeUv5rTransport(
        private val memory: ByteArray,
        private val acceptedMagic: ByteArray? = Uv5rProtocol.IDENT_MAGICS[0],
        private val identResponse: ByteArray = memory.copyOfRange(0, 8),
        private val droppedByte: Boolean = false,
        private val timeoutAtAddress: Int? = null,
    ) : SerialTransport {
        override val description: String = "fake UV-5R"

        var opened = false
            private set
        var closed = false
            private set
        val commands = mutableListOf<ReadCommand>()

        private val queued = ArrayDeque<Byte>()
        private val magicBuffer = ByteArrayOutputStream()
        private val commandBuffer = ByteArrayOutputStream()
        private var phase = Phase.IDENT_MAGIC
        private var firstCommand = true

        override fun open() {
            opened = true
        }

        override fun write(bytes: ByteArray) {
            check(!closed) { "write after close" }
            when (phase) {
                Phase.IDENT_MAGIC -> handleMagic(bytes)
                Phase.WAIT_ENTER_CLONE -> handleEnterClone(bytes)
                Phase.WAIT_SECOND_ACK -> handleSecondAck(bytes)
                Phase.READY -> handleCommand(bytes)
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

        private fun handleMagic(bytes: ByteArray) {
            bytes.forEach { magicBuffer.write(it.toInt() and 0xFF) }
            if (magicBuffer.size() < IDENT_MAGIC_LENGTH) return
            val magic = magicBuffer.toByteArray()
            magicBuffer.reset()
            if (acceptedMagic != null && magic.contentEquals(acceptedMagic)) {
                phase = Phase.WAIT_ENTER_CLONE
                queued.addLast(ACK)
            }
        }

        private fun handleEnterClone(bytes: ByteArray) {
            check(bytes.contentEquals(byteArrayOf(ENTER_CLONE))) { "expected ENTER_CLONE" }
            phase = Phase.WAIT_SECOND_ACK
            identResponse.forEach { queued.addLast(it) }
        }

        private fun handleSecondAck(bytes: ByteArray) {
            check(bytes.contentEquals(byteArrayOf(ACK))) { "expected second ACK" }
            phase = Phase.READY
            queued.addLast(ACK)
        }

        private fun handleCommand(bytes: ByteArray) {
            bytes.forEach { commandBuffer.write(it.toInt() and 0xFF) }
            if (commandBuffer.size() < 4) return
            val command = commandBuffer.toByteArray()
            commandBuffer.reset()
            check(command[0] == 'S'.code.toByte()) { "expected S command" }
            val address = ((command[1].toInt() and 0xFF) shl 8) or (command[2].toInt() and 0xFF)
            val size = command[3].toInt() and 0xFF
            commands += ReadCommand(address, size)

            if (address == timeoutAtAddress) {
                phase = Phase.WAIT_BLOCK_ACK
                return
            }

            if (!firstCommand) {
                queued.addLast(ACK)
            }
            val data = memoryAt(address, size)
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

        private fun memoryAt(address: Int, size: Int): ByteArray {
            if (address == Uv5rProtocol.FIRMWARE_PROBE_DISCARD_ADDRESS) {
                return ByteArray(size) { 0x55 }
            }
            val offset = when (address) {
                in 0 until Uv5rProtocol.MAIN_SIZE -> IDENT_LENGTH + address
                in Uv5rProtocol.AUX_START until Uv5rProtocol.AUX_END ->
                    IDENT_LENGTH + Uv5rProtocol.MAIN_SIZE + (address - Uv5rProtocol.AUX_START)
                else -> error("Unexpected read address 0x${address.toString(16)}")
            }
            require(offset + size <= memory.size) { "Read outside fixture" }
            val data = memory.copyOfRange(offset, offset + size)
            if (droppedByte && address == 0x1FC0 && size == 0x40) {
                corruptDroppedBlock(data)
            }
            return data
        }

        private fun corruptDroppedBlock(data: ByteArray) {
            data[Uv5rProtocol.DROPPED_BYTE_PROBE_OFFSET] = 0xFF.toByte()
            for (index in 0x3F downTo 0x11) {
                data[index] = data[index - 1]
            }
            data[0x10] = 0x80.toByte()
        }

        private enum class Phase {
            IDENT_MAGIC,
            WAIT_ENTER_CLONE,
            WAIT_SECOND_ACK,
            READY,
            WAIT_BLOCK_ACK,
        }

        companion object {
            private const val IDENT_MAGIC_LENGTH = 7
            private const val IDENT_LENGTH = 8
            private const val ACK: Byte = 0x06
            private const val ENTER_CLONE: Byte = 0x02
        }
    }

    private data class ReadCommand(val address: Int, val size: Int)

    companion object {
        private const val FIXTURE_PATH = "/test-data/uv5r/uv5r-bfb291.img"
    }
}
