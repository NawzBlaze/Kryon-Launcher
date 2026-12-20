package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteStartTest {

    @Test
    fun `command roundtrip preserves op and reqId`() {
        val encoded = RemoteStartProtocol.encodeCommand(RemoteCommand(RemoteStartProtocol.OP_START, "req-42"))
        val decoded = RemoteStartProtocol.decodeCommand(encoded)
        assertNotNull(decoded)
        assertEquals(RemoteStartProtocol.OP_START, decoded!!.op)
        assertEquals("req-42", decoded.reqId)
    }

    @Test
    fun `command roundtrip preserves friend identity for per-friend restriction`() {
        val encoded = RemoteStartProtocol.encodeCommand(
            RemoteCommand(
                RemoteStartProtocol.OP_START,
                "req-7",
                fid = "abcd1234abcd1234",
                name = "Xiaomi Redmi Note"
            )
        )
        val decoded = RemoteStartProtocol.decodeCommand(encoded)
        assertNotNull(decoded)
        assertEquals("abcd1234abcd1234", decoded!!.fid)
        assertEquals("Xiaomi Redmi Note", decoded.name)
    }

    @Test
    fun `legacy commands without friend fields decode with blank fid`() {
        // Pre-restriction friends stay token-authed: blank fid = allowed by default.
        val decoded = RemoteStartProtocol.decodeCommand("""{"op":"start","reqId":"old-friend"}""")
        assertNotNull(decoded)
        assertEquals("", decoded!!.fid)
        assertEquals("", decoded.name)
    }

    @Test
    fun `command decoding is strict about ops and req ids`() {
        // Unknown op is never dispatched.
        assertNull(RemoteStartProtocol.decodeCommand("""{"op":"explode","reqId":"r1"}"""))
        // Blank reqId can never be answered — rejected.
        assertNull(RemoteStartProtocol.decodeCommand("""{"op":"start","reqId":""}"""))
        // Garbage is dropped, never thrown.
        assertNull(RemoteStartProtocol.decodeCommand("not json at all"))
        // Unknown fields from newer launchers are tolerated.
        val forward = RemoteStartProtocol.decodeCommand("""{"op":"status","reqId":"r2","future":1}""")
        assertNotNull(forward)
        assertEquals(RemoteStartProtocol.OP_STATUS, forward!!.op)
    }

    @Test
    fun `status roundtrip keeps address and message`() {
        val encoded = RemoteStartProtocol.encodeStatus(
            RemoteStatus("r9", "running", "192.168.1.9:25565", "ok")
        )
        val decoded = RemoteStartProtocol.decodeStatus(encoded)
        assertNotNull(decoded)
        assertEquals("running", decoded!!.state)
        assertEquals("192.168.1.9:25565", decoded.addr)
        assertEquals("ok", decoded.msg)
        assertEquals("r9", decoded.reqId)
    }

    @Test
    fun `topics are derived from the invite token`() {
        assertEquals("abc123/cmd", RemoteStartProtocol.cmdTopic("abc123"))
        assertEquals("abc123/status", RemoteStartProtocol.statusTopic("abc123"))
    }

    @Test
    fun `session fails fast when nothing listens on the broker address`() {
        // Port 1 on loopback: connection refused immediately — no internet, no flake.
        val session = RemoteStartSession(
            token = "0123456789abcdef0123456789abcdef",
            brokers = listOf(BrokerAddress("127.0.0.1", 1, tls = false))
        )
        val started = System.currentTimeMillis()
        assertFalse(session.connect())
        assertTrue(
            "fail-fast took ${System.currentTimeMillis() - started} ms",
            System.currentTimeMillis() - started < 10_000
        )
        // send() on a never-connected session is a clean null, not a crash.
        assertNull(session.send(RemoteStartProtocol.OP_STATUS))
        session.close()
    }
}
