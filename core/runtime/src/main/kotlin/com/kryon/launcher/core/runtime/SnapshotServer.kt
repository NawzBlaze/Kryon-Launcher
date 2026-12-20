package com.kryon.launcher.core.runtime

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.Semaphore

/**
 * `KRYONSYNC/1` world-backup endpoint — SERVER_ARCHITECTURE §3.3.
 *
 * Raw sockets on purpose: `targetSdk = 35` blocks cleartext HTTP to LAN IPs
 * and network-security config cannot whitelist arbitrary private ranges.
 * Both peers are Kryon launchers, so we own the wire format:
 *
 * ```
 * → KRYONSYNC/1 <token> MANIFEST\n
 * ← OK <byteLen>\n <manifest JSON bytes>
 * → KRYONSYNC/1 <token> GET <name>.zip\n
 * ← OK <byteLen> <sha256hex>\n <zip bytes>
 * ← ERR <CODE> <message>\n
 * ```
 *
 * One request per connection, then close. Max [MAX_CONNECTIONS] concurrent
 * clients (excess connections are refused immediately), 15 s socket timeout.
 * The token is compared in constant time.
 */
class SnapshotServer(
    private val manager: LocalServerManager,
    private val serverDir: File,
    private val token: String,
    private val port: Int = LocalServerManager.SYNC_PORT
) {
    @Volatile
    private var running = false

    @Volatile
    private var serverSocket: ServerSocket? = null

    private var acceptThread: Thread? = null
    private val connectionSlots = Semaphore(MAX_CONNECTIONS)

    /** Bound port after [start], or -1 when not running. */
    val boundPort: Int
        get() = serverSocket?.localPort ?: -1

    /**
     * Bind and begin accepting. Returns the actually bound port (0 = ephemeral,
     * used by tests) or null when the port is taken / bind failed — the caller
     * degrades to "sync disabled", the game server is unaffected.
     */
    fun start(): Int? {
        if (running) return boundPort.takeIf { it > 0 }
        return try {
            val socket = ServerSocket(port)
            serverSocket = socket
            running = true
            acceptThread = Thread({
                while (running) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    if (!connectionSlots.tryAcquire()) {
                        runCatching { client.close() }
                        continue
                    }
                    Thread({
                        try {
                            handle(client)
                        } catch (t: Throwable) {
                            // One bad client must never take the endpoint down.
                        } finally {
                            runCatching { client.close() }
                            connectionSlots.release()
                        }
                    }, "kryon-sync-conn").apply { isDaemon = true }.start()
                }
            }, "kryon-sync-accept").apply { isDaemon = true }
            acceptThread?.start()
            socket.localPort
        } catch (t: Throwable) {
            running = false
            runCatching { serverSocket?.close() }
            serverSocket = null
            null
        }
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread = null
    }

    private fun handle(socket: Socket) {
        socket.soTimeout = 15_000
        val input = socket.getInputStream()
        val output = socket.getOutputStream()
        val request = runCatching { readLine(input) }.getOrNull()
        if (request.isNullOrBlank()) return

        val parts = request.split(' ')
        // KRYONSYNC/1 <token> MANIFEST | KRYONSYNC/1 <token> GET <name>
        if (parts.size < 3 || parts[0] != LocalServerManager.SYNC_PROTOCOL) {
            writeLine(output, "ERR BADREQUEST unknown protocol")
            return
        }
        if (!tokenMatches(parts[1])) {
            writeLine(output, "ERR AUTH rejected")
            return
        }
        when (parts[2]) {
            "MANIFEST" -> {
                val payload = manager.manifestBytes(serverDir)
                writeLine(output, "OK ${payload.size}")
                output.write(payload)
                output.flush()
            }
            "GET" -> {
                val name = parts.getOrNull(3)
                if (name == null) {
                    writeLine(output, "ERR BADREQUEST missing snapshot name")
                    return
                }
                val file = manager.knownSnapshotFile(serverDir, name)
                if (file == null) {
                    writeLine(output, "ERR NOTFOUND $name")
                    return
                }
                val sha256 = manager.readSnapshotManifest(serverDir).snapshots
                    .firstOrNull { it.name == name }?.sha256.orEmpty()
                writeLine(output, "OK ${file.length()} $sha256")
                file.inputStream().use { input2 -> input2.copyTo(output) }
                output.flush()
            }
            else -> writeLine(output, "ERR BADREQUEST unknown op")
        }
    }

    /** Constant-time token compare (MessageDigest.isEqual handles length edges). */
    private fun tokenMatches(presented: String): Boolean =
        MessageDigest.isEqual(
            presented.toByteArray(Charsets.UTF_8),
            token.toByteArray(Charsets.UTF_8)
        )

    private fun writeLine(output: OutputStream, line: String) {
        output.write((line + "\n").toByteArray(Charsets.UTF_8))
        output.flush()
    }

    private fun readLine(input: InputStream): String {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            bytes.write(b)
            if (bytes.size() > 4096) return ""
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val MAX_CONNECTIONS = 4
    }
}
