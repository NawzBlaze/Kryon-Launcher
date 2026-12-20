package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.PerformanceTier
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.NetworkInterface
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * On-device vanilla Minecraft server support.
 *
 * Resolves the official Mojang server jar through the version manifest
 * (download + SHA-1 verify), writes a tier-tuned `server.properties`, and owns
 * the server JVM as a **second OS process** — the game client keeps running
 * in-process, so play-while-hosting is a memory-budget question, not an
 * architecture one.
 *
 * All network/IO here is synchronous and must be called from a background
 * dispatcher; progress is reported through callbacks.
 */
class LocalServerManager(
    private val httpClient: OkHttpClient = defaultClient(),
    private val userAgent: String = "KryonLauncher"
) {

    @Serializable
    data class VersionManifest(val versions: List<VersionRef> = emptyList())

    @Serializable
    data class VersionRef(val id: String = "", val url: String = "")

    @Serializable
    data class VersionDocument(val downloads: Downloads = Downloads())

    @Serializable
    data class Downloads(val server: ServerArtifact? = null)

    @Serializable
    data class ServerArtifact(val sha1: String = "", val size: Long = -1, val url: String = "")

    /**
     * Resolve, download and SHA-1-verify the vanilla server jar for [mcVersion].
     * A matching jar already on disk short-circuits the whole flow.
     */
    fun ensureServerJar(mcVersion: String, serverDir: File, onProgress: (String) -> Unit): File {
        serverDir.mkdirs()
        val jar = File(serverDir, "server.jar")

        onProgress("Resolving $mcVersion server jar…")
        val manifest = json.decodeFromString<VersionManifest>(httpGet(MANIFEST_URL))
        val ref = manifest.versions.firstOrNull { it.id == mcVersion }
            ?: error("Mojang's version manifest has no version '$mcVersion'.")
        val document = json.decodeFromString<VersionDocument>(httpGet(ref.url))
        val artifact = document.downloads.server
            ?: error("Mojang publishes no dedicated server jar for '$mcVersion'.")

        if (jar.isFile && sha1Of(jar) == artifact.sha1) {
            onProgress("Server jar already present.")
            return jar
        }

        onProgress("Downloading server jar…")
        val tmp = File(serverDir, "server.jar.part")
        val request = Request.Builder().url(artifact.url).header("User-Agent", userAgent).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Server jar download failed (HTTP ${response.code}).")
            val body = response.body ?: error("Empty server jar response.")
            val total = body.contentLength()
            body.byteStream().use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPercent = -10
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt()
                            if (percent >= lastPercent + 10) {
                                lastPercent = percent
                                onProgress("Downloading server jar… $percent%")
                            }
                        }
                    }
                }
            }
        }

        val actualSha1 = sha1Of(tmp)
        if (actualSha1 != artifact.sha1) {
            tmp.delete()
            error("Server jar SHA-1 mismatch (expected ${artifact.sha1}, got $actualSha1).")
        }
        if (jar.exists()) jar.delete()
        if (!tmp.renameTo(jar)) {
            tmp.copyTo(jar, overwrite = true)
            tmp.delete()
        }
        onProgress("Server jar ready.")
        return jar
    }

    /**
     * Tier-tuned `server.properties`. The levers here are the ones that actually
     * move CPU on entry phones: view-distance (per-player chunk load) and
     * async region IO. Unknown keys on older MC versions are ignored by the
     * server and dropped when it rewrites the file.
     */
    fun serverProperties(tier: PerformanceTier, maxPlayers: Int, motd: String): String {
        val weak = tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW
        val viewDistance = if (weak) 4 else 6
        val players = maxPlayers.coerceIn(1, 20)
        val safeMotd = motd.replace(Regex("[\\r\\n]+"), " ").trim().ifBlank { "Kryon Server" }
        return buildString {
            appendLine("motd=$safeMotd")
            appendLine("server-port=$SERVER_PORT")
            appendLine("max-players=$players")
            // Launcher accounts (offline/Ely usernames) must be able to join; the
            // security model is LAN + trusted friends, not public internet.
            appendLine("online-mode=false")
            appendLine("view-distance=$viewDistance")
            appendLine("simulation-distance=5")
            // Async region writes: removes the multi-hundred-ms save stalls that
            // read as "1 second freezes" while walking on weak storage.
            appendLine("sync-chunk-writes=false")
            appendLine("network-compression-threshold=256")
            appendLine("difficulty=normal")
            appendLine("gamemode=survival")
            appendLine("pvp=true")
            appendLine("allow-nether=true")
            appendLine("spawn-animals=true")
            appendLine("spawn-monsters=true")
            appendLine("spawn-npcs=true")
            appendLine("spawn-protection=16")
            appendLine("white-list=false")
            appendLine("enable-rcon=false")
            appendLine("enable-command-block=false")
            appendLine("max-tick-time=60000")
            appendLine("function-permission-level=2")
        }
    }

    /**
     * Server heap sized against the device and the MC version (1.18+ worldgen
     * is markedly hungrier than 1.16/1.17 terrain). Callers on ≤3 GB devices
     * should warn: client heap + server heap must both fit the55% RAM budget.
     */
    fun serverHeapMb(totalRamMb: Int, mcVersion: String): Int {
        val modern = MinecraftVersion.isAtLeast(mcVersion, "1.18")
        return when {
            totalRamMb <= 2600 -> if (modern) 384 else 256
            totalRamMb <= 4500 -> if (modern) 512 else 384
            else -> if (modern) 768 else 512
        }
    }

    /** Lean server JVM: SerialGC + C1-only on weak devices, G1 otherwise. */
    fun serverJvmArgs(heapMb: Int, weakDevice: Boolean, cpuCores: Int = 4): List<String> = buildList {
        // FIRST: ancient Java 8 builds (pre-8u191) don't know ActiveProcessorCount
        // and would refuse to boot without this (SERVER_ARCHITECTURE §2.2).
        add("-XX:+IgnoreUnrecognizedVMOptions")
        add("-Xms${minOf(128, heapMb)}M")
        add("-Xmx${heapMb}M")
        // Pool-sizing override, not a hard core cap (Oracle java(1)): vanilla
        // sizes chunk/netty/GC/JIT pools from availableProcessors — cap them so
        // the game client keeps cores while hosting on the same device.
        val activeProcessors = if (weakDevice) 2 else (cpuCores - 2).coerceIn(2, 6)
        add("-XX:ActiveProcessorCount=$activeProcessors")
        if (weakDevice) {
            add("-XX:+UseSerialGC")
            add("-XX:TieredStopAtLevel=1")
            add("-XX:CICompilerCount=1")
            add("-XX:MaxMetaspaceSize=128m")
            add("-XX:ReservedCodeCacheSize=32m")
        } else {
            add("-XX:+UseG1GC")
            add("-XX:MaxGCPauseMillis=50")
            add("-XX:MaxMetaspaceSize=192m")
            add("-XX:ReservedCodeCacheSize=48m")
        }
        add("-XX:+DisableExplicitGC")
        add("-Djava.awt.headless=true")
    }

    /**
     * Server heap step-down when the game client is already running on this
     * device (SERVER_ARCHITECTURE §2.1): keeps client heap + server heap + OS
     * inside the 55 % budget. Live re-plan after both are up is impossible
     * without kicking players — this runs once, at server start.
     */
    fun coRunHeapMb(heapMb: Int): Int = when {
        heapMb >= 700 -> 512
        heapMb >= 450 -> 384
        heapMb >= 300 -> 256
        else -> heapMb
    }

    /** Spawn the server JVM in [serverDir]; log lines stream to [onLine]. */
    fun launchServer(javaBin: File, serverDir: File, jvmArgs: List<String>, onLine: (String) -> Unit): Process {
        require(javaBin.isFile) { "Java executable not found: $javaBin" }
        require(File(serverDir, "server.jar").isFile) { "server.jar missing in $serverDir" }
        val command = listOf(javaBin.absolutePath) + jvmArgs + listOf("-jar", "server.jar", "nogui")
        val process = ProcessBuilder(command)
            .directory(serverDir)
            .redirectErrorStream(true)
            .start()
        Thread({
            runCatching {
                process.inputStream.bufferedReader().useLines { lines -> lines.forEach(onLine) }
            }
        }, "kryon-server-log").apply { isDaemon = true }.start()
        return process
    }

    /** Graceful `stop` (saves the world), then escalating destroy. */
    fun stopGracefully(process: Process) {
        runCatching {
            process.outputStream.bufferedWriter().use { writer ->
                writer.write("stop\n")
                writer.flush()
            }
        }
        val exitedGracefully = runCatching { process.waitFor(8, TimeUnit.SECONDS) }.getOrDefault(false)
        if (!exitedGracefully) process.destroy()
        val exitedAfterDestroy = runCatching { process.waitFor(4, TimeUnit.SECONDS) }.getOrDefault(false)
        if (!exitedAfterDestroy) process.destroyForcibly()
    }

    /**
     * Copy the most recently played singleplayer world into the server's
     * `world/` directory (same region format). Returns the source world name,
     * or null when there is no candidate or a server world already exists
     * (never clobbers).
     */
    fun copyLatestWorld(instanceDir: File, serverDir: File): String? {
        val saves = File(instanceDir, "saves")
        val latest = saves.listFiles()
            ?.filter { it.isDirectory && File(it, "level.dat").isFile }
            ?.maxByOrNull { it.lastModified() }
            ?: return null
        val target = File(serverDir, "world")
        if (target.exists()) return null
        latest.walkTopDown().forEach { source ->
            val relative = source.relativeTo(latest)
            val destination = File(target, relative.path)
            if (source.isDirectory) {
                destination.mkdirs()
            } else {
                destination.parentFile?.mkdirs()
                source.copyTo(destination, overwrite = false)
            }
        }
        return latest.name
    }

    fun writeEula(serverDir: File) {
        serverDir.mkdirs()
        File(serverDir, "eula.txt").writeText("eula=true\n")
    }

    /**
     * First site-local IPv4 of an up, non-loopback interface — the address
     * friends on the same WiFi use for Direct Connection. Dedicated servers
     * do not broadcast LAN discovery, so the UI shares this string instead.
     */
    fun lanAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()
            ?.toList()
            ?.filter { it.isUp && !it.isLoopback }
            ?.flatMap { nic -> nic.inetAddresses.toList() }
            ?.firstOrNull { address ->
                address is java.net.Inet4Address && !address.isLoopbackAddress && address.isSiteLocalAddress
            }
            ?.hostAddress
    }.getOrNull()

    private fun httpGet(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", userAgent).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} while fetching $url")
            return response.body?.string() ?: error("Empty response from $url")
        }
    }

    fun sha1Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }

    companion object {
        const val MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
        const val SERVER_PORT = 25565
        private val json = Json { ignoreUnknownKeys = true }

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
