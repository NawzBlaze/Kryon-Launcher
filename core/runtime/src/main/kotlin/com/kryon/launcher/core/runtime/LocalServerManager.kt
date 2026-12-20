package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.PerformanceTier
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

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
     * Resolve, download and SHA-256-verify the PaperMC server jar for
     * [mcVersion] through the Fill v3 downloads API (the old api.papermc.io/v2
     * was sunset on 2026-07-01). Paper is required for the plugin system —
     * crossplay (Geyser/Floodgate) and the version bridge
     * (ViaVersion/ViaBackwards) do not run on vanilla.
     *
     * Same on-disk contract as vanilla (`server/server.jar`) so the boot
     * command never changes. A `server/paper.sha256` marker records which
     * build is on disk: the vanilla path re-verifies against Mojang's SHA-1,
     * so switching engines re-downloads exactly once per switch.
     */
    fun ensurePaperJar(mcVersion: String, serverDir: File, onProgress: (String) -> Unit): File {
        serverDir.mkdirs()
        val jar = File(serverDir, "server.jar")
        val marker = File(serverDir, PAPER_MARKER_FILE)

        onProgress("Resolving Paper $mcVersion…")
        val root = runCatching {
            json.parseToJsonElement(httpGetWithUA(PAPER_BUILDS_URL + mcVersion, AUTOMATED_USER_AGENT))
        }.getOrElse {
            error("Paper isn't published for Minecraft $mcVersion — switch the server back to Vanilla.")
        }
        val builds = when {
            root is JsonArray -> root
            root is JsonObject -> root["builds"] as? JsonArray
                ?: error("Unexpected Paper builds response.")
            else -> error("Unexpected Paper builds response.")
        }
        val stable = builds.filterIsInstance<JsonObject>().firstOrNull {
            it["channel"]?.jsonPrimitive?.contentOrNull == "STABLE"
        } ?: error("Paper has no stable build for Minecraft $mcVersion yet — use Vanilla for now.")
        val artifact = (stable["downloads"] as? JsonObject)?.get("server:default") as? JsonObject
            ?: error("Paper build response has no default server download.")
        val url = artifact["url"]?.jsonPrimitive?.contentOrNull
            ?: error("Paper download URL missing from response.")
        val expectedSha256 = ((artifact["checksums"] as? JsonObject)?.get("sha256")
            ?.jsonPrimitive?.contentOrNull)?.trim()?.lowercase()
            ?: error("Paper SHA-256 missing from response.")

        if (jar.isFile && marker.isFile &&
            marker.readText().trim().equals(expectedSha256, ignoreCase = true)
        ) {
            onProgress("Paper jar already present.")
            return jar
        }

        onProgress("Downloading Paper server jar…")
        val tmp = File(serverDir, "server.jar.part")
        downloadToFile(url, tmp, onProgress, AUTOMATED_USER_AGENT, "Paper server jar")
        val actualSha256 = sha256Of(tmp)
        if (actualSha256 != expectedSha256) {
            tmp.delete()
            error("Paper jar SHA-256 mismatch (expected $expectedSha256, got $actualSha256).")
        }
        if (jar.exists()) jar.delete()
        if (!tmp.renameTo(jar)) {
            tmp.copyTo(jar, overwrite = true)
            tmp.delete()
        }
        marker.writeText(expectedSha256)
        onProgress("Paper jar ready.")
        return jar
    }

    /**
     * Install or remove the plugin set the owner enabled for this server
     * (`server/plugins/`). The toggles are authoritative: switching a feature
     * OFF deletes its jars so nothing keeps running behind the owner's back.
     * Returns the labels of the plugins that are installed when this returns.
     */
    fun ensureServerPlugins(
        serverDir: File,
        crossplay: Boolean,
        versionBridge: Boolean,
        onProgress: (String) -> Unit
    ): List<String> {
        val pluginsDir = File(serverDir, "plugins")
        pluginsDir.mkdirs()
        val installed = mutableListOf<String>()

        fun sync(name: String, want: Boolean, label: String, url: () -> String) {
            val file = File(pluginsDir, name)
            if (!want) {
                if (file.exists()) {
                    file.delete()
                    onProgress("$label is off — plugin removed.")
                }
                return
            }
            if (!(file.isFile && file.length() > MIN_PLUGIN_BYTES)) {
                onProgress("Installing $label…")
                val tmp = File(pluginsDir, "$name.part")
                downloadToFile(url(), tmp, onProgress, AUTOMATED_USER_AGENT, label)
                if (!tmp.isFile || tmp.length() <= MIN_PLUGIN_BYTES || !looksLikeJar(tmp)) {
                    tmp.delete()
                    error("$label download was not a valid plugin jar — check your connection and retry.")
                }
                if (file.exists()) file.delete()
                if (!tmp.renameTo(file)) {
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            }
            installed += label
        }

        sync("ViaVersion.jar", versionBridge, "ViaVersion") {
            githubLatestJarUrl("ViaVersion", "ViaVersion", "ViaVersion-")
        }
        sync("ViaBackwards.jar", versionBridge, "ViaBackwards") {
            githubLatestJarUrl("ViaVersion", "ViaBackwards", "ViaBackwards-")
        }
        sync("Geyser.jar", crossplay, "Geyser (crossplay)") { GEYSER_JAR_URL }
        sync("Floodgate.jar", crossplay, "Floodgate (crossplay)") { FLOODGATE_JAR_URL }
        return installed
    }

    /** Latest release asset matching `prefix*.jar` from a GitHub repo (ViaVersion publishes jars this way). */
    private fun githubLatestJarUrl(owner: String, repo: String, prefix: String): String {
        val root = json.parseToJsonElement(
            httpGetWithUA("https://api.github.com/repos/$owner/$repo/releases/latest", AUTOMATED_USER_AGENT)
        ) as? JsonObject ?: error("Unexpected GitHub release response for $repo.")
        val assets = root["assets"] as? JsonArray ?: error("Latest $repo release has no assets.")
        val url = assets.filterIsInstance<JsonObject>().firstOrNull { asset ->
            val name = asset["name"]?.jsonPrimitive?.contentOrNull ?: ""
            name.startsWith(prefix) && name.endsWith(".jar")
        }?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
            ?: error("No $prefix*.jar asset in the latest $repo release.")
        return url
    }

    /** Stream [url] to [tmp] with10% progress steps. [label] names the thing being fetched. */
    private fun downloadToFile(
        url: String,
        tmp: File,
        onProgress: (String) -> Unit,
        userAgentHeader: String,
        label: String
    ) {
        val request = Request.Builder().url(url).header("User-Agent", userAgentHeader).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("$label download failed (HTTP ${response.code}).")
            val body = response.body ?: error("Empty $label response.")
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
                                onProgress("Downloading $label… $percent%")
                            }
                        }
                    }
                }
            }
        }
    }

    fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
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

    /** ZIP local-file-header or end-of-central-directory magic — real jars start with PK. */
    private fun looksLikeJar(file: File): Boolean = runCatching {
        file.inputStream().use { input ->
            val head = ByteArray(2)
            val read = input.read(head)
            read == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
        }
    }.getOrDefault(false)

    /** Per-session RCON password (32 hex chars) for the device-private `server/` dir. */
    fun newRconPassword(): String = MinecraftRcon.newRconPassword()

    fun writeRconPassword(serverDir: File, password: String) {
        File(serverDir, RCON_PASSWORD_FILE).writeText(password)
    }

    fun readRconPassword(serverDir: File): String? =
        File(serverDir, RCON_PASSWORD_FILE).takeIf { it.isFile }
            ?.readText()?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * The main `server.log` inside `server/` — the `:server` Android process
     * writes it through LoggerBridge; the launcher tails it for UI lines and
     * the "Done (" readiness check. Wiped on every start so offsets never lie
     * across sessions. Not part of world sync (that copies `server/world`).
     */
    fun prepareServerLog(serverDir: File): File =
        File(serverDir, "server.log").apply { runCatching { writeText("") } }

    /**
     * Tier-tuned `server.properties`. The levers here are the ones that actually
     * move CPU on entry phones: view-distance (per-player chunk load) and
     * async region IO. Unknown keys on older MC versions are ignored by the
     * server and dropped when it rewrites the file.
     *
     * RCON is on because the server JVM runs in-process inside the `:server`
     * Android process (Android 10+ blocks exec of app-private binaries — there
     * is no stdin anymore): loopback RCON with a per-session random password
     * is how the launcher sends `stop` / `save-all flush`.
     */
    fun serverProperties(
        tier: PerformanceTier,
        maxPlayers: Int,
        motd: String,
        rconPassword: String
    ): String {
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
            appendLine("enable-rcon=true")
            appendLine("rcon.port=${MinecraftRcon.PORT}")
            appendLine("rcon.password=$rconPassword")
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

    /**
     * Make `server/world` match the world the owner picked in the start
     * dialog (profile → world). The live server world is copied ONCE: a
     * `.kryon_world` marker records which selection is inside, so restarting
     * the same world keeps every block the session changed — switching to a
     * different selection wipes and re-copies from the profile's saves.
     *
     * [worldName] null (with a chosen profile) = fresh world: wipe only.
     * Returns the copied world's name, or null for a fresh/vanished world.
     */
    fun syncChosenWorld(ownerInstanceDir: File, worldName: String?, serverDir: File): String? {
        serverDir.mkdirs()
        val marker = File(serverDir, WORLD_MARKER_FILE)
        val key = worldName ?: "fresh"
        if (marker.isFile && marker.readText().trim() == key) return worldName

        val target = File(serverDir, "world")
        if (target.exists()) target.deleteRecursively()
        if (worldName == null) {
            marker.writeText(key)
            return null
        }
        val source = File(File(ownerInstanceDir, "saves"), worldName)
        if (!source.isDirectory || !File(source, "level.dat").isFile) {
            // Chosen world vanished (deleted in the profile) — no marker, so the
            // next start retries; the caller starts fresh this time.
            return null
        }
        source.walkTopDown().forEach { s ->
            val relative = s.relativeTo(source)
            val destination = File(target, relative.path)
            if (s.isDirectory) {
                destination.mkdirs()
            } else {
                destination.parentFile?.mkdirs()
                s.copyTo(destination, overwrite = true)
            }
        }
        marker.writeText(key)
        return worldName
    }

    /** True when a TCP connect to host:port answers within [timeoutMs]. */
    fun isPortListening(host: String, port: Int, timeoutMs: Int = 1_500): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            true
        }
    }.getOrDefault(false)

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

    // ------------------------------------------------------------------
    // World backup snapshots + KRYONSYNC/1 (SERVER_ARCHITECTURE §3)
    // ------------------------------------------------------------------

    @Serializable
    data class SnapshotEntry(
        val name: String = "",
        val createdMs: Long = 0,
        val sizeBytes: Long = 0,
        val sha256: String = ""
    )

    @Serializable
    data class SnapshotManifest(
        val worldName: String = "",
        val mcVersion: String = "",
        val snapshots: List<SnapshotEntry> = emptyList()
    )

    private val snapshotLock = Any()

    /**
     * Zip `server/world` into `server/snapshots/` in one hashing pass, update
     * `manifest.json` atomically (temp + rename) and rotate to the newest
     * [keep] snapshots. Synchronous — background dispatcher only. Names are
     * timestamped with a collision suffix, and `session.lock` (a live lock
     * file) is excluded. Returns null when there is no world yet.
     */
    fun createSnapshot(serverDir: File, worldName: String, mcVersion: String, keep: Int = 5): SnapshotEntry? {
        synchronized(snapshotLock) {
            val worldDir = File(serverDir, "world")
            if (!worldDir.isDirectory) return null
            val snapshotsDir = File(serverDir, "snapshots")
            snapshotsDir.mkdirs()

            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
            var zipFile = File(snapshotsDir, "world-$stamp.zip")
            var suffix = 2
            while (zipFile.exists()) {
                zipFile = File(snapshotsDir, "world-$stamp-$suffix.zip")
                suffix++
            }

            // Hash the ZIP BYTES (what actually travels over KRYONSYNC/1) —
            // DigestOutputStream sits under the zip stream, so the manifest
            // hash and the receiver's download hash always describe the same
            // bytes (SERVER_ARCHITECTURE §3.1).
            val digest = MessageDigest.getInstance("SHA-256")
            zipFile.outputStream().use { fileOut ->
                val digestOut = DigestOutputStream(fileOut, digest)
                ZipOutputStream(BufferedOutputStream(digestOut)).use { zip ->
                    worldDir.walkTopDown().forEach { source ->
                        if (source == worldDir || !source.isFile) return@forEach
                        if (source.name == "session.lock") return@forEach
                        val entryName = source.relativeTo(worldDir).invariantSeparatorsPath
                        zip.putNextEntry(ZipEntry(entryName))
                        source.inputStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                zip.write(buffer, 0, read)
                            }
                        }
                        zip.closeEntry()
                    }
                }
            }
            val sha256 = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
            val current = readSnapshotManifest(serverDir)
            // Strictly increasing timestamps: same-millisecond snapshots must
            // never tie, or a stable sort could rotate away the newest zip.
            val newestMs = current.snapshots.maxOfOrNull { it.createdMs } ?: 0L
            val createdMs = maxOf(System.currentTimeMillis(), newestMs + 1)
            val entry = SnapshotEntry(zipFile.name, createdMs, zipFile.length(), sha256)
            val merged = current.copy(
                worldName = worldName.ifBlank { current.worldName },
                mcVersion = mcVersion.ifBlank { current.mcVersion },
                snapshots = (current.snapshots + entry).sortedByDescending { it.createdMs }
            )
            val pruned = merged.copy(snapshots = merged.snapshots.take(keep))
            // Delete rotated zips BEFORE rewriting the manifest, so the
            // manifest never advertises a file that is already gone.
            val keepNames = pruned.snapshots.map { it.name }.toSet()
            merged.snapshots.filter { it.name !in keepNames }.forEach { stale ->
                File(snapshotsDir, stale.name).delete()
            }
            writeSnapshotManifest(serverDir, pruned)
            return entry
        }
    }

    fun readSnapshotManifest(serverDir: File): SnapshotManifest {
        val file = File(File(serverDir, "snapshots"), "manifest.json")
        if (!file.isFile) return SnapshotManifest()
        return runCatching { json.decodeFromString<SnapshotManifest>(file.readText()) }
            .getOrDefault(SnapshotManifest())
    }

    private fun writeSnapshotManifest(serverDir: File, manifest: SnapshotManifest) {
        val dir = File(serverDir, "snapshots")
        val payload = json.encodeToString(manifest)
        val tmp = File(dir, "manifest.json.tmp")
        tmp.writeText(payload)
        val target = File(dir, "manifest.json")
        if (!tmp.renameTo(target)) {
            target.writeText(payload)
            tmp.delete()
        }
    }

    /** Wire payload for a MANIFEST response. */
    fun manifestBytes(serverDir: File): ByteArray =
        json.encodeToString(readSnapshotManifest(serverDir)).toByteArray(Charsets.UTF_8)

    /**
     * Resolve a GET request to a snapshot file: name shape, canonical-path
     * containment inside `snapshots/`, existence, and manifest membership —
     * all four must hold or the request is refused (SERVER_ARCHITECTURE §3.3).
     */
    fun knownSnapshotFile(serverDir: File, name: String): File? {
        if (!SNAPSHOT_NAME.matches(name)) return null
        val snapshotsDir = File(serverDir, "snapshots").canonicalFile
        val file = File(snapshotsDir, name).canonicalFile
        if (file.parentFile != snapshotsDir) return null
        if (!file.isFile) return null
        if (name !in readSnapshotManifest(serverDir).snapshots.map { it.name }) return null
        return file
    }

    // --------------------------- KRYONSYNC client ----------------------

    /** Parse the share format `host:port/token` (or `kryonsync://host:port/token`). */
    fun parseSyncTarget(raw: String): Triple<String, Int, String> {
        val trimmed = raw.trim().removePrefix("kryonsync://")
        val slash = trimmed.indexOf('/')
        require(slash > 0) { "Paste the whole address, e.g. 192.168.1.5:25566/abc123…" }
        val hostPort = trimmed.substring(0, slash)
        val token = trimmed.substring(slash + 1)
        require(token.length >= 16) { "Token looks too short — paste the whole address." }
        val colon = hostPort.lastIndexOf(':')
        require(colon > 0) { "Missing :port in '$hostPort'." }
        val host = hostPort.substring(0, colon)
        val port = hostPort.substring(colon + 1).toIntOrNull()
            ?: throw IllegalArgumentException("Bad port in '$hostPort'.")
        require(port in 1..65535) { "Port out of range." }
        return Triple(host, port, token)
    }

    fun fetchSyncManifest(host: String, port: Int, token: String): SnapshotManifest =
        withSyncSocket(host, port) { output, input ->
            output.write("$SYNC_PROTOCOL $token MANIFEST\n".toByteArray(Charsets.UTF_8))
            output.flush()
            val header = readSyncLine(input)
            val parts = header.split(' ')
            require(parts.size >= 2 && parts[0] == "OK") { syncErrorMessage(header) }
            val length = parts[1].toIntOrNull() ?: error("Server sent a malformed response.")
            val payload = readSyncFully(input, length)
            json.decodeFromString<SnapshotManifest>(String(payload, Charsets.UTF_8))
        }

    /**
     * Download one snapshot to [dest], verifying the manifest SHA-256 while
     * streaming. On any mismatch the file is deleted and an error is thrown —
     * a corrupt copy is never left behind.
     */
    fun downloadSyncSnapshot(
        host: String,
        port: Int,
        token: String,
        name: String,
        expectedSha256: String,
        dest: File
    ): File {
        require(SNAPSHOT_NAME.matches(name)) { "Illegal snapshot name." }
        return withSyncSocket(host, port) { output, input ->
            output.write("$SYNC_PROTOCOL $token GET $name\n".toByteArray(Charsets.UTF_8))
            output.flush()
            val header = readSyncLine(input)
            val parts = header.split(' ')
            require(parts.size >= 3 && parts[0] == "OK") { syncErrorMessage(header) }
            val length = parts[1].toIntOrNull() ?: error("Server sent a malformed response.")
            val serverSha = parts[2]
            val digest = MessageDigest.getInstance("SHA-256")
            dest.parentFile?.mkdirs()
            var remaining = length
            dest.outputStream().use { fileOut ->
                val buffer = ByteArray(64 * 1024)
                while (remaining > 0) {
                    val read = input.read(buffer, 0, minOf(buffer.size, remaining))
                    if (read < 0) break
                    fileOut.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    remaining -= read
                }
            }
            val actualSha = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
            if (remaining != 0 || !actualSha.equals(serverSha, ignoreCase = true) ||
                !actualSha.equals(expectedSha256, ignoreCase = true)
            ) {
                dest.delete()
                error("Backup failed integrity check (got $actualSha) — nothing was restored.")
            }
            dest
        }
    }

    /**
     * Unzip a verified snapshot into `saves/<world>-sync-<stamp>/` with
     * zip-slip protection. A partial restore is always cleaned up.
     */
    fun restoreSnapshotZip(zipFile: File, savesDir: File, worldName: String): File {
        val safeWorld = worldName.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "World" }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        var target = File(savesDir, "$safeWorld-sync-$stamp")
        var suffix = 2
        while (target.exists()) {
            target = File(savesDir, "$safeWorld-sync-$stamp-$suffix")
            suffix++
        }
        val targetCanonical = target.canonicalFile
        var restored = false
        try {
            target.mkdirs()
            ZipFile(zipFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val destination = File(target, entry.name).canonicalFile
                    val inside = destination.path.startsWith(targetCanonical.path + File.separator) ||
                        destination == targetCanonical
                    if (!inside) {
                        throw SecurityException("Backup entry escapes the restore directory: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        destination.mkdirs()
                        continue
                    }
                    destination.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { entryIn ->
                        destination.outputStream().use { out -> entryIn.copyTo(out) }
                    }
                }
            }
            restored = true
            return target
        } finally {
            if (!restored) target.deleteRecursively()
        }
    }

    private fun <T> withSyncSocket(host: String, port: Int, block: (OutputStream, InputStream) -> T): T =
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 5000)
            socket.soTimeout = 15_000
            block(socket.getOutputStream(), socket.getInputStream())
        }

    private fun readSyncLine(input: InputStream): String {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            bytes.write(b)
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    private fun readSyncFully(input: InputStream, length: Int): ByteArray {
        require(length in 0..MAX_SYNC_PAYLOAD) { "Response too large." }
        val payload = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(payload, offset, length - offset)
            if (read < 0) error("Connection closed mid-response.")
            offset += read
        }
        return payload
    }

    private fun syncErrorMessage(header: String): String = when {
        header.startsWith("ERR AUTH") -> "That token was rejected by the owner's server."
        header.startsWith("ERR NOTFOUND") -> "That backup no longer exists on the owner's server."
        header.startsWith("ERR") -> header.removePrefix("ERR ").ifBlank { "Server refused the request." }
        else -> "Unexpected response: ${header.take(120)}"
    }

    private fun httpGet(url: String): String = httpGetWithUA(url, userAgent)

    /** GET with an explicit User-Agent — some hosts (Fill v3) require a descriptive one. */
    private fun httpGetWithUA(url: String, userAgentHeader: String): String {
        val request = Request.Builder().url(url).header("User-Agent", userAgentHeader).build()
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

        /** PaperMC Fill v3 — versions/{mcVersion}/builds (v2 api.papermc.io sunset 2026-07-01). */
        const val PAPER_BUILDS_URL = "https://fill.papermc.io/v3/projects/paper/versions/"
        /** Records which Paper build `server.jar` is; the vanilla path ignores it (SHA-1 vs Mojang). */
        const val PAPER_MARKER_FILE = "paper.sha256"
        /** Which picked world currently lives in `server/world` (world-switch bookkeeping). */
        const val WORLD_MARKER_FILE = ".kryon_world"
        /**
         * Fill v3 rejects generic UAs (curl/default) — must identify the app
         * and carry a contact URL. Used for Fill + GitHub API + GeyserMC.
         */
        const val AUTOMATED_USER_AGENT =
            "Kryon-Launcher (https://github.com/NawzBlaze/Kryon-Launcher)"
        /** GeyserMC download API —302 to the jar (OkHttp follows redirects). */
        const val GEYSER_JAR_URL =
            "https://download.geysermc.org/v2/projects/geyser/versions/latest/builds/latest/downloads/geyser.jar"
        const val FLOODGATE_JAR_URL =
            "https://download.geysermc.org/v2/projects/floodgate/versions/latest/builds/latest/downloads/floodgate.jar"
        /** Anything at or below this is an error page, not a plugin jar. */
        const val MIN_PLUGIN_BYTES = 10_000L

        /** Device-private file holding the per-session RCON password. */
        const val RCON_PASSWORD_FILE = ".kryon_rcon"
        /** KRYONSYNC/1 world-backup endpoint (SERVER_ARCHITECTURE §3.3). */
        const val SYNC_PORT = 25566
        const val SYNC_PROTOCOL = "KRYONSYNC/1"
        val SNAPSHOT_NAME: Regex = Regex("[A-Za-z0-9._-]{1,80}\\.zip")
        private const val MAX_SYNC_PAYLOAD = 1 shl 20
        private val json = Json { ignoreUnknownKeys = true }

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
