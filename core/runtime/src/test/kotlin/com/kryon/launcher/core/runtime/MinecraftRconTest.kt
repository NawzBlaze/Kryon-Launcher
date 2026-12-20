package com.kryon.launcher.core.runtime

import java.io.BufferedInputStream
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MinecraftRconTest {

    @Test
    fun `packet framing is little-endian with trailing nul pair`() {
        val packet = MinecraftRcon.buildPacket(7, 3, "pw")
        // len = reqId(4) + type(4) + body(2) +2 nulls =12
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(12, buffer.int)
        assertEquals(7, buffer.int)
        assertEquals(3, buffer.int)
        val body = ByteArray(4)
        buffer.get(body)
        assertArrayEqualsBytes(byteArrayOf('p'.code.toByte(), 'w'.code.toByte(), 0, 0), body)
    }

    @Test
    fun `parse round-trips what build produces`() {
        val original = MinecraftRcon.buildPacket(42, 0, "Saved the game")
        val parsed = MinecraftRcon.parsePacket(original)
        assertNotNull(parsed)
        assertEquals(42, parsed!!.first)
        assertEquals(0, parsed.second)
        assertEquals("Saved the game", parsed.third)
    }

    @Test
    fun `short or truncated packets are rejected not guessed`() {
        assertNull(MinecraftRcon.parsePacket(ByteArray(0)))
        assertNull(MinecraftRcon.parsePacket(ByteArray(8)))
        // Declared length larger than the payload on the wire → reject.
        val lying = MinecraftRcon.buildPacket(1, 0, "abcdef").copyOf(10)
        assertNull(MinecraftRcon.parsePacket(lying))
    }

    @Test
    fun `password is32 lowercase hex chars`() {
        val password = MinecraftRcon.newRconPassword()
        assertEquals(32, password.length)
        assertTrue(password.all { it in "0123456789abcdef" })
        // Two draws must not collide (SecureRandom, not a timestamp).
        assertTrue(password != MinecraftRcon.newRconPassword())
    }

    @Test
    fun `exec authenticates and sends the command against a fake server`() {
        ServerSocket(0).use { server ->
            val port = server.localPort
            val serverThread = Thread {
                server.accept().use { client ->
                    val input = BufferedInputStream(client.getInputStream())
                    // Read the auth packet:4-byte len prefix, then payload.
                    val lenBuf = ByteArray(4)
                    readFully(input, lenBuf)
                    val len = ByteBuffer.wrap(lenBuf).order(ByteOrder.LITTLE_ENDIAN).int
                    val payload = ByteArray(len)
                    readFully(input, payload)
                    val auth = MinecraftRcon.parsePacket(lenBuf + payload)
                    // Auth OK → reply with the same request id, type AUTH_RESPONSE(2).
                    client.getOutputStream().apply {
                        write(MinecraftRcon.buildPacket(auth!!.first, 2, ""))
                        flush()
                    }
                    // Now the command packet.
                    readFully(input, lenBuf)
                    val len2 = ByteBuffer.wrap(lenBuf).order(ByteOrder.LITTLE_ENDIAN).int
                    val payload2 = ByteArray(len2)
                    readFully(input, payload2)
                    val cmd = MinecraftRcon.parsePacket(lenBuf + payload2)
                    assertEquals(2, cmd!!.first)
                    assertEquals(2, cmd.second)
                    assertEquals("save-all flush", cmd.third)
                    client.getOutputStream().apply {
                        write(MinecraftRcon.buildPacket(cmd.first, 0, "Saved the game"))
                        flush()
                    }
                }
            }.apply { start() }

            val ok = MinecraftRcon.exec("127.0.0.1", port, "secret", "save-all flush", timeoutMs = 3_000)
            assertTrue(ok)
            serverThread.join(3_000)
        }
    }

    @Test
    fun `exec returns false when nothing listens on the port`() {
        // Port0 bind then close → guaranteed dead port.
        val deadPort = ServerSocket(0).use { it.localPort }
        assertFalse(MinecraftRcon.exec("127.0.0.1", deadPort, "x", "stop", timeoutMs = 500))
    }

    private fun readFully(input: BufferedInputStream, target: ByteArray) {
        var read = 0
        while (read < target.size) {
            val n = input.read(target, read, target.size - read)
            if (n < 0) throw IllegalStateException("stream closed after $read bytes")
            read += n
        }
    }

    private fun assertArrayEqualsBytes(expected: ByteArray, actual: ByteArray) {
        assertTrue("expected ${expected.toList()} got ${actual.toList()}", expected.contentEquals(actual))
    }
}
