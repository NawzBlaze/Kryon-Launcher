package com.kryon.launcher.core.runtime

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom

/**
 * Minecraft console RCON (Source-style protocol, little-endian framing):
 * `[len i32][reqId i32][type i32][body utf8][\0][\0]` where len counts every
 * byte after the length field.
 *
 * The dedicated server runs in-process inside the `:server` Android process
 * (Android 10+ blocks exec of app-private binaries), so there is no stdin to
 * write `stop` / `save-all flush` to — RCON over loopback is the control
 * channel instead. The per-session password lives only in the device-private
 * `server/` directory (never in snapshots or the sync plane).
 */
object MinecraftRcon {
    const val PORT = 25575
    private const val TYPE_AUTH = 3
    private const val TYPE_AUTH_RESPONSE = 2
    private const val TYPE_EXECCOMMAND = 2
    private const val TYPE_AUTH_FAILURE = -1

    /** 16 random bytes as 32 hex chars — strong enough for a LAN-exposed port. */
    fun newRconPassword(): String = ByteArray(16)
        .also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it) }

    internal fun buildPacket(requestId: Int, type: Int, body: String): ByteArray {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val payloadLen = 4 + 4 + bodyBytes.size + 2
        val buffer = ByteBuffer.allocate(4 + payloadLen).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(payloadLen)
        buffer.putInt(requestId)
        buffer.putInt(type)
        buffer.put(bodyBytes)
        buffer.put(0)
        buffer.put(0)
        return buffer.array()
    }

    internal fun parsePacket(data: ByteArray): Triple<Int, Int, String>? {
        if (data.size < 12) return null
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val declared = buffer.int
        if (declared < 10 || data.size < 4 + declared) return null
        val requestId = buffer.int
        val type = buffer.int
        val bodyBytes = ByteArray(declared - 10)
        if (bodyBytes.isNotEmpty()) buffer.get(bodyBytes)
        val body = String(bodyBytes, Charsets.UTF_8).trimEnd('\u0000')
        return Triple(requestId, type, body)
    }

    /**
     * Auth + one command over a fresh loopback connection. Returns false on
     * connect/auth/IO failure — callers treat that as "server not reachable",
     * never as a crash.
     */
    fun exec(
        host: String,
        port: Int,
        password: String,
        command: String,
        timeoutMs: Int = 4_000
    ): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs
            val output = socket.getOutputStream()
            val input = BufferedInputStream(socket.getInputStream())

            output.write(buildPacket(1, TYPE_AUTH, password))
            output.flush()
            val auth = readPacket(input) ?: return@use false
            if (auth.first != 1 || auth.second == TYPE_AUTH_FAILURE) return@use false
            if (auth.second != TYPE_AUTH_RESPONSE) return@use false

            output.write(buildPacket(2, TYPE_EXECCOMMAND, command))
            output.flush()
            readPacket(input) != null
        }
    }.getOrDefault(false)

    private fun readPacket(input: BufferedInputStream): Triple<Int, Int, String>? {
        val lengthBytes = readFully(input, 4) ?: return null
        val declared = ByteBuffer.wrap(lengthBytes).order(ByteOrder.LITTLE_ENDIAN).int
        if (declared < 10 || declared > 1_048_576) return null
        val rest = readFully(input, declared) ?: return null
        return parsePacket(lengthBytes + rest)
    }

    private fun readFully(input: BufferedInputStream, count: Int): ByteArray? {
        val out = ByteArrayOutputStream(count)
        val chunk = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = input.read(chunk, read, count - read)
            if (n < 0) return null
            read += n
            out.write(chunk, 0, n)
        }
        return out.toByteArray()
    }
}
