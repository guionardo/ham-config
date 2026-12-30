package org.hamconfig.radio.rt85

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

class Rt85DriverTest {
    @Test
    fun `reads complete RT-85 image and identifies UV88 protocol`() {
        val fixture = loadFixture()
        val handshake = handshakeResponse()
        val radio = FakeRt85Transport(
            initialImage = fixture,
            handshake = handshake,
        )

        val image = driver().read(radio)

        assertTrue(radio.opened)
        assertTrue(radio.closed)
        assertEquals(1, radio.openCount)
        assertEquals(57600, driver().baudRate)
        assertArrayEquals(fixture, image.bytes)
        assertEquals(0x22A0, image.size)
        assertEquals(RadioModel.RETE_VIS_RT85, image.model)
        assertEquals(Hex.format(handshake), image.identity.identHex)
        assertEquals("UV88", image.identity.firmwareLabel)
        assertEquals("55 56 38 38", image.identity.firmwareHex)
        assertEquals("UV88", image.identity.baseType)
        assertEquals(null, image.identity.isOriginalFirmware)
        assertEquals(277, radio.reads.size)
        assertEquals(0x0000, radio.reads.first().address)
        assertEquals(0x2280, radio.reads.last().address)
        assertTrue(radio.reads.all { it.length == 0x20 })
        assertTrue(radio.writes.isEmpty())
    }

    @Test
    fun `ignores stale exit ack left in transport before handshake`() {
        val fixture = loadFixture()
        val handshake = handshakeResponse()
        val radio = FakeRt85Transport(
            initialImage = fixture,
            handshake = handshake,
            staleExitAckOnOpen = true,
        )

        val image = driver().read(radio)

        assertArrayEquals(fixture, image.bytes)
        assertEquals(1, radio.handshakeCount)
        assertTrue(radio.closed)
    }

    @Test
    fun `rejects other UV88 protocol family tags`() {
        val fixture = loadFixture()
        val radio = FakeRt85Transport(
            initialImage = fixture,
            handshake = handshakeResponse(tag = "UV99"),
        )

        val error = assertThrows(RadioException::class.java) {
            driver().read(radio)
        }

        assertTrue(error.message.orEmpty().contains("Retevis RA89"))
        assertTrue(error.message.orEmpty().contains("unsupported radio protocol"))
        assertTrue(error.message.orEmpty().contains("UV99"))
        assertTrue(radio.reads.isEmpty())
        assertTrue(radio.closed)
    }

    @Test
    fun `reports no response when radio does not answer handshake`() {
        val radio = FakeRt85Transport(
            initialImage = loadFixture(),
            respondToIdent = false,
        )

        val error = assertThrows(RadioException::class.java) {
            driver().read(radio)
        }

        assertTrue(error.message.orEmpty().contains("No response from Retevis RT-85"))
        assertTrue(radio.reads.isEmpty())
        assertTrue(radio.closed)
    }

    @Test
    fun `reports failing block address and closes transport`() {
        val radio = FakeRt85Transport(
            initialImage = loadFixture(),
            timeoutAtAddress = 0x0040,
        )

        val error = assertThrows(RadioException::class.java) {
            driver().read(radio)
        }

        assertTrue(error.message.orEmpty().contains("0x0040"))
        assertTrue(radio.closed)
    }

    @Test
    fun `rejects read block with corrupt checksum`() {
        val radio = FakeRt85Transport(
            initialImage = loadFixture(),
            corruptChecksumAtAddress = 0x0040,
        )

        val error = assertThrows(RadioException::class.java) {
            driver().read(radio)
        }

        assertTrue(error.message.orEmpty().contains("0x0040"))
        assertTrue(error.message.orEmpty().contains("checksum mismatch"))
        assertTrue(radio.closed)
    }

    @Test
    fun `writes complete image skipping protected range and verifies read-back`() {
        val fixture = loadFixture()
        val handshake = handshakeResponse()
        val radio = FakeRt85Transport(
            initialImage = fixture.copyOf(),
            handshake = handshake,
        )
        val progress = mutableListOf<RadioWriteProgress>()

        val verified = driver().write(radio, imageFor(fixture, handshake), progress::add)

        assertArrayEquals(fixture, verified.bytes)
        assertTrue(radio.opened)
        assertTrue(radio.closed)
        assertEquals(2, radio.openCount)
        assertEquals(2, radio.handshakeCount)
        assertEquals(255, radio.writes.size)
        assertEquals(277, radio.reads.size)
        assertArrayEquals(fixture, radio.memorySnapshot())

        val addresses = radio.writes.map { it.address }
        assertEquals(0x0000, addresses.first())
        assertEquals(0x2280, addresses.last())
        assertFalse(addresses.any { it in Rt85Protocol.WRITE_SKIP_START until Rt85Protocol.WRITE_SKIP_END })
        assertTrue(addresses.contains(0x1660))
        assertTrue(addresses.contains(0x1940))
        assertEquals(255, addresses.distinct().size)
        assertArrayEquals(fixture.copyOfRange(0x1940, 0x1960), radio.writes.first { it.address == 0x1940 }.data)

        assertEquals(RadioWritePhase.PREPARING, progress.first().phase)
        assertTrue(progress.any { it.phase == RadioWritePhase.WRITING })
        assertTrue(progress.any { it.phase == RadioWritePhase.VERIFYING })
        val done = progress.last()
        assertEquals(RadioWritePhase.DONE, done.phase)
        assertEquals(255, done.completedBlocks)
        assertEquals(255, done.totalBlocks)
        val writing = progress.filter { it.phase == RadioWritePhase.WRITING }
        assertEquals(0, writing.first().completedBlocks)
        assertEquals(255, writing.last().completedBlocks)
        assertEquals(255, writing.last().totalBlocks)
    }

    @Test
    fun `retries read-back verification when radio is briefly unresponsive`() {
        val fixture = loadFixture()
        val handshake = handshakeResponse()
        val radio = FakeRt85Transport(
            initialImage = fixture.copyOf(),
            handshake = handshake,
            ignoreVerificationIdentAttempts = 1,
        )

        val verified = driver().write(radio, imageFor(fixture, handshake))

        assertArrayEquals(fixture, verified.bytes)
        assertEquals(255, radio.writes.size)
        assertEquals(3, radio.openCount)
        assertEquals(3, radio.handshakeCount)
        assertTrue(radio.closed)
    }

    @Test
    fun `rejects non RT-85 image before opening transport`() {
        val radio = FakeRt85Transport(initialImage = loadFixture())
        val image = RadioImage(
            model = RadioModel.BAOFENG_UV5R,
            identity = RadioIdentity(
                model = RadioModel.BAOFENG_UV5R,
                identHex = "AA 42 46 42 32 39 31 DD",
                firmwareLabel = "Ver  BFB291",
                firmwareHex = "20 20 56 65 72 20 20 42 46 42 32 39 31 20",
                baseType = "BFB",
                isOriginalFirmware = false,
            ),
            bytes = loadFixture(),
        )

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, image)
        }

        assertTrue(error.message.orEmpty().contains("Only Retevis RT-85 images"))
        assertFalse(radio.opened)
        assertTrue(radio.writes.isEmpty())
    }

    @Test
    fun `rejects image with wrong size before opening transport`() {
        val fixture = loadFixture()
        val image = imageFor(fixture, handshakeResponse()).let {
            RadioImage(it.model, it.identity, fixture.copyOf(100))
        }
        val radio = FakeRt85Transport(initialImage = fixture)

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, image)
        }

        assertTrue(error.message.orEmpty().contains("must be 8864 bytes"))
        assertFalse(radio.opened)
    }

    @Test
    fun `rejects image whose metadata does not match identity`() {
        val fixture = loadFixture()
        val handshake = handshakeResponse()
        val original = imageFor(fixture, handshake)
        val image = RadioImage(
            model = original.model,
            identity = original.identity.copy(firmwareLabel = "UV99"),
            bytes = original.bytes,
        )
        val radio = FakeRt85Transport(initialImage = fixture, handshake = handshake)

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, image)
        }

        assertTrue(error.message.orEmpty().contains("metadata does not match"))
        assertFalse(radio.opened)
        assertTrue(radio.writes.isEmpty())
    }

    @Test
    fun `rejects image when connected radio identity differs`() {
        val fixture = loadFixture()
        val imageHandshake = handshakeResponse(seed = 0)
        val radio = FakeRt85Transport(
            initialImage = fixture,
            handshake = handshakeResponse(seed = 11),
        )

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, imageFor(fixture, imageHandshake))
        }

        assertTrue(error.message.orEmpty().contains("backup identity does not match"))
        assertTrue(radio.writes.isEmpty())
        assertTrue(radio.closed)
    }

    @Test
    fun `tolerates radio setting reserved work-mode bit during read-back`() {
        val fixture = loadFixture().copyOf()
        fixture[0x1140] = 0x90.toByte()
        val handshake = handshakeResponse()
        val radio = FakeRt85Transport(
            initialImage = fixture.copyOf(),
            handshake = handshake,
            setsWorkModeBitAfterWrite = true,
        )

        val verified = driver().write(radio, imageFor(fixture, handshake))

        assertEquals(0xB0.toByte(), verified.bytes[0x1140])
        assertEquals(0x90.toByte(), fixture[0x1140])
        assertEquals(255, radio.writes.size)
        assertTrue(radio.closed)
    }

    @Test
    fun `reports refused write block and closes transport`() {
        val fixture = loadFixture()
        val handshake = handshakeResponse()
        val radio = FakeRt85Transport(
            initialImage = fixture.copyOf(),
            handshake = handshake,
            rejectWriteAddress = 0x0020,
        )

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, imageFor(fixture, handshake))
        }

        assertTrue(error.message.orEmpty().contains("0x0020"))
        assertTrue(error.message.orEmpty().contains("stopped partway through"))
        assertTrue(radio.writes.any { it.address == 0x0020 })
        assertTrue(radio.closed)
    }

    @Test
    fun `fails when read-back verification differs`() {
        val fixture = loadFixture()
        val handshake = handshakeResponse()
        val radio = FakeRt85Transport(
            initialImage = fixture.copyOf(),
            handshake = handshake,
            corruptReadBackAtAddress = 0x0010,
        )

        val error = assertThrows(RadioException::class.java) {
            driver().write(radio, imageFor(fixture, handshake))
        }

        assertTrue(error.message.orEmpty().contains("Read-back verification failed at image offset 0x0010"))
        assertTrue(radio.closed)
    }

    private fun driver(): Rt85Driver = Rt85Driver(
        identTimeoutMs = 50,
        blockTimeoutMs = 50,
        postBlockDelayMs = 0,
        writeVerifyDelayMs = 0,
        verificationAttempts = 3,
        drainTimeoutMs = 5,
    )

    private fun imageFor(fixture: ByteArray, handshake: ByteArray): RadioImage = RadioImage(
        model = RadioModel.RETE_VIS_RT85,
        identity = RadioIdentity(
            model = RadioModel.RETE_VIS_RT85,
            identHex = Hex.format(handshake),
            firmwareLabel = "UV88",
            firmwareHex = "55 56 38 38",
            baseType = "UV88",
            isOriginalFirmware = null,
        ),
        bytes = fixture,
    )

    private fun loadFixture(): ByteArray {
        val stream = checkNotNull(javaClass.getResourceAsStream(FIXTURE_PATH)) {
            "Missing test fixture $FIXTURE_PATH"
        }
        return stream.use { it.readBytes() }
    }

    internal data class BlockRequest(val address: Int, val length: Int)

    internal data class WriteBlock(val address: Int, val data: ByteArray)

    internal class FakeRt85Transport(
        initialImage: ByteArray,
        private val handshake: ByteArray = handshakeResponse(),
        private val respondToIdent: Boolean = true,
        private val timeoutAtAddress: Int? = null,
        private val staleExitAckOnOpen: Boolean = false,
        private val rejectWriteAddress: Int? = null,
        private val corruptReadBackAtAddress: Int? = null,
        private val corruptChecksumAtAddress: Int? = null,
        private val ignoreVerificationIdentAttempts: Int = 0,
        private val setsWorkModeBitAfterWrite: Boolean = false,
    ) : SerialTransport {
        override val description: String = "fake RT-85"

        private val memory = initialImage.copyOf()
        val reads = mutableListOf<BlockRequest>()
        val writes = mutableListOf<WriteBlock>()
        var opened = false
            private set
        var closed = false
            private set
        var openCount = 0
            private set
        var handshakeCount = 0
            private set

        private val queued = ArrayDeque<Byte>()
        private val receiveBuffer = ArrayDeque<Byte>()
        private var state = State.IDLE
        private var ignoredVerificationIdents = 0

        override fun open() {
            opened = true
            closed = false
            openCount++
            queued.clear()
            receiveBuffer.clear()
            state = State.IDLE
            if (staleExitAckOnOpen) {
                queue(
                    byteArrayOf(
                        0xFE.toByte(), 0xFE.toByte(), 0xEF.toByte(), 0xEE.toByte(),
                        0xE6.toByte(), 0x00, 0xFD.toByte(),
                    ),
                )
            }
        }

        override fun write(bytes: ByteArray) {
            check(!closed) { "write after close" }
            bytes.forEach { receiveBuffer.addLast(it) }
            processFrames()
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

        fun memorySnapshot(): ByteArray = memory.copyOf()

        private fun processFrames() {
            while (receiveBuffer.size >= 5) {
                val prefix = ByteArray(5) { index -> receiveBuffer.elementAt(index) }
                check(
                    prefix[0] == 0xFE.toByte() &&
                        prefix[1] == 0xFE.toByte() &&
                        prefix[2] == 0xEE.toByte() &&
                        prefix[3] == 0xEF.toByte(),
                ) { "Unexpected frame prefix ${Hex.format(prefix)}" }
                val command = prefix[4].toInt() and 0xFF
                val frameLength = when (command) {
                    0xE0, 0xE2, 0xE3, 0xE5 -> 10
                    0xEB -> 12
                    0xE4 -> {
                        if (receiveBuffer.size < 11) return
                        val length = ((receiveBuffer.elementAt(9).toInt() and 0xFF) shl 8) or
                            (receiveBuffer.elementAt(10).toInt() and 0xFF)
                        length + 13
                    }
                    else -> error("Unexpected command 0x${command.toString(16)}")
                }
                if (receiveBuffer.size < frameLength) return
                val frame = ByteArray(frameLength) { receiveBuffer.removeFirst() }
                handleFrame(frame)
            }
        }

        private fun handleFrame(frame: ByteArray) {
            when (frame[4].toInt() and 0xFF) {
                0xE0 -> handleIdent()
                0xE2 -> {
                    check(state == State.IDLE || state == State.READ || state == State.WRITE)
                    state = State.READ
                    queue(Rt85Protocol.readyAck())
                }
                0xE3 -> {
                    check(state == State.IDLE || state == State.READ || state == State.WRITE)
                    state = State.WRITE
                    queue(Rt85Protocol.readyAck())
                }
                0xE5 -> {
                    state = State.IDLE
                    if (setsWorkModeBitAfterWrite && writes.isNotEmpty()) {
                        memory[0x1140] = (memory[0x1140].toInt() or 0x20).toByte()
                    }
                    queue(Rt85Protocol.readyAck())
                }
                0xEB -> handleReadBlock(frame)
                0xE4 -> handleWriteBlock(frame)
            }
        }

        private fun handleIdent() {
            handshakeCount++
            if (writes.isNotEmpty() && ignoredVerificationIdents < ignoreVerificationIdentAttempts) {
                ignoredVerificationIdents++
                return
            }
            if (respondToIdent) {
                queue(handshake)
            }
        }

        private fun handleReadBlock(frame: ByteArray) {
            check(state == State.READ) { "Read command while in $state" }
            val address = Rt85Protocol.readUnsignedInt(frame, 5)
            val length = Rt85Protocol.readUnsignedShort(frame, 9)
            reads += BlockRequest(address, length)
            if (address == timeoutAtAddress) return
            var data = memory.copyOfRange(address, address + length)
            val corruptOffset = corruptReadBackAtAddress
            if (corruptOffset != null && corruptOffset >= address && corruptOffset < address + length) {
                data = data.copyOf()
                data[corruptOffset - address] = 0x99.toByte()
            }
            val body = ByteArray(6 + data.size)
            frame.copyOfRange(5, 11).copyInto(body)
            data.copyInto(body, destinationOffset = 6)
            val checksum = Rt85Protocol.checksum(body).let { checksumByte ->
                if (address == corruptChecksumAtAddress) {
                    (checksumByte.toInt() xor 0x01).toByte()
                } else {
                    checksumByte
                }
            }
            queue(
                byteArrayOf(
                    0xFE.toByte(), 0xFE.toByte(), 0xEF.toByte(), 0xEE.toByte(), 0xE4.toByte(),
                ) + body + byteArrayOf(checksum, 0xFD.toByte()),
            )
        }

        private fun handleWriteBlock(frame: ByteArray) {
            check(state == State.WRITE) { "Write command while in $state" }
            val address = Rt85Protocol.readUnsignedInt(frame, 5)
            val length = Rt85Protocol.readUnsignedShort(frame, 9)
            check(frame.size == length + 13) { "Invalid write frame size" }
            val body = frame.copyOfRange(5, 11 + length)
            val data = frame.copyOfRange(11, 11 + length)
            val checksum = Rt85Protocol.checksum(body)
            check(frame[11 + length] == checksum) { "Write checksum mismatch" }
            check(frame.last() == 0xFD.toByte()) { "Write frame did not end with 0xFD" }
            writes += WriteBlock(address, data.copyOf())
            if (address == rejectWriteAddress) {
                queue(
                    byteArrayOf(
                        0xFE.toByte(), 0xFE.toByte(), 0xEF.toByte(), 0xEE.toByte(),
                        0xE6.toByte(), 0x01, 0xFD.toByte(),
                    ),
                )
                return
            }
            data.copyInto(memory, destinationOffset = address)
            queue(Rt85Protocol.readyAck())
        }

        private fun queue(bytes: ByteArray) {
            bytes.forEach { queued.addLast(it) }
        }

        private enum class State {
            IDLE,
            READ,
            WRITE,
        }
    }

    companion object {
        private const val FIXTURE_PATH = "/test-data/rt85/rt85-uv88.img"
    }
}

internal fun handshakeResponse(tag: String = "UV88", seed: Int = 0): ByteArray {
    val raw = ByteArray(Rt85Protocol.HANDSHAKE_SIZE) { index ->
        ((index * 7 + seed) and 0xFF).toByte()
    }
    byteArrayOf(
        0xFE.toByte(), 0xFE.toByte(), 0xEF.toByte(), 0xEE.toByte(), 0xE1.toByte(),
    ).copyInto(raw)
    tag.encodeToByteArray().copyInto(raw, destinationOffset = 5)
    raw[raw.lastIndex] = 0xFD.toByte()
    return raw
}
