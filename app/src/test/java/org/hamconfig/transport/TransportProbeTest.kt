package org.hamconfig.transport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransportProbeTest {
    private class FakeTransport(
        private val response: ByteArray = ByteArray(0),
        private val failOnOpen: Exception? = null,
        private val failOnRead: Exception? = null,
    ) : SerialTransport {
        override val description: String = "fake"
        var opened = false
        var closed = false
        val written = mutableListOf<Byte>()

        override fun open() {
            failOnOpen?.let { throw it }
            opened = true
        }

        override fun write(bytes: ByteArray) {
            written += bytes.toList()
        }

        override fun read(timeoutMs: Int): ByteArray {
            failOnRead?.let { throw it }
            return response
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun `matching loopback is verified and transport is closed`() {
        val payload = "PING".encodeToByteArray()
        val transport = FakeTransport(response = payload)

        val outcome = TransportProbe(payload = payload, readAttempts = 2, readTimeoutMs = 1)
            .runLoopback(transport)

        assertEquals(ProbeOutcome.LoopbackVerified("50 49 4E 47"), outcome)
        assertTrue(transport.opened)
        assertTrue(transport.closed)
        assertEquals(payload.toList(), transport.written)
    }

    @Test
    fun `empty response reports no response after retries`() {
        val payload = "PING".encodeToByteArray()
        val transport = FakeTransport()

        val outcome = TransportProbe(payload = payload, readAttempts = 3, readTimeoutMs = 1)
            .runLoopback(transport)

        assertEquals(ProbeOutcome.NoResponse("50 49 4E 47"), outcome)
        assertTrue(transport.closed)
    }

    @Test
    fun `different response reports mismatch`() {
        val payload = "PING".encodeToByteArray()
        val transport = FakeTransport(response = "PONG".encodeToByteArray())

        val outcome = TransportProbe(payload = payload, readAttempts = 2, readTimeoutMs = 1)
            .runLoopback(transport)

        assertEquals(
            ProbeOutcome.LoopbackMismatch(
                expectedHex = "50 49 4E 47",
                actualHex = "50 4F 4E 47",
            ),
            outcome,
        )
    }

    @Test
    fun `open failure is reported and transport is still closed`() {
        val transport = FakeTransport(failOnOpen = IllegalStateException("permission missing"))

        val outcome = TransportProbe(readAttempts = 1, readTimeoutMs = 1).runLoopback(transport)

        assertEquals(ProbeOutcome.Failed("permission missing"), outcome)
        assertFalse(transport.opened)
        assertTrue(transport.closed)
    }

    @Test
    fun `read failure is reported and transport is closed`() {
        val transport = FakeTransport(failOnRead = IllegalStateException("disconnected"))

        val outcome = TransportProbe(readAttempts = 1, readTimeoutMs = 1).runLoopback(transport)

        assertEquals(ProbeOutcome.Failed("disconnected"), outcome)
        assertTrue(transport.closed)
    }
}
