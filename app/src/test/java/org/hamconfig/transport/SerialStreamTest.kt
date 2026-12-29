package org.hamconfig.transport

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SerialStreamTest {
    private class ChunkedTransport(private val chunks: ArrayDeque<ByteArray>) : SerialTransport {
        override val description: String = "chunked"
        val reads = mutableListOf<Int>()

        override fun open() = Unit

        override fun write(bytes: ByteArray) = Unit

        override fun read(timeoutMs: Int): ByteArray {
            reads += timeoutMs
            return chunks.removeFirstOrNull() ?: ByteArray(0)
        }

        override fun close() = Unit
    }

    @Test
    fun `excess bytes from one read are returned by later reads`() {
        val transport = ChunkedTransport(
            ArrayDeque(listOf(byteArrayOf(1, 2, 3, 4, 5))),
        )
        val stream = SerialStream(transport)

        val first = stream.readExact(2, 100, "first")
        val second = stream.readExact(3, 100, "second")

        assertArrayEquals(byteArrayOf(1, 2), first)
        assertArrayEquals(byteArrayOf(3, 4, 5), second)
        assertEquals(1, transport.reads.size)
    }

    @Test
    fun `empty read times out with label and received count`() {
        val transport = ChunkedTransport(
            ArrayDeque(listOf(byteArrayOf(1), ByteArray(0))),
        )
        val stream = SerialStream(transport)

        val error = assertThrows(SerialTimeoutException::class.java) {
            stream.readExact(3, 100, "block 0x0040")
        }

        assertEquals(
            "Timed out reading 3 bytes (block 0x0040): got 1 bytes",
            error.message,
        )
    }

    @Test
    fun `clearPending discards buffered excess bytes`() {
        val transport = ChunkedTransport(
            ArrayDeque(listOf(byteArrayOf(1, 2, 3), byteArrayOf(4, 5))),
        )
        val stream = SerialStream(transport)
        stream.readExact(1, 100, "prefix")

        stream.clearPending()
        val next = stream.readExact(2, 100, "next")

        assertArrayEquals(byteArrayOf(4, 5), next)
    }
}
