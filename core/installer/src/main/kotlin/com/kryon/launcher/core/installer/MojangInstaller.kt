package com.kryon.launcher.core.installer

import com.kryon.launcher.core.model.ChecksumVerifier
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.NetworkRetry
import com.kryon.launcher.core.model.KryonVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class MojangInstaller(
    private val gameDataRoot: File,
    private val httpClient: OkHttpClient = defaultClient()
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val versionsDir: File get() = File(gameDataRoot, "versions")
    private val librariesDir: File get() = File(gameDataRoot, "libraries")
    private val assetsDir: File get() = File(gameDataRoot, "assets")

    /**
     * Fetches the Mojang version manifest, falling back to the on-disk cache when the
     * network is unreachable.
     *
     * Behaviour:
     * 1. Try to download the live manifest from [MANIFEST_V2_URL].
     * 2. On success, atomically rewrite the cache file at `<root>/version_manifest_v2.json`
     *    and return the parsed manifest.
     * 3. On any network failure (IOException, HTTP error, timeout), fall back to the
     *    previously written cache file. This lets a device that has already downloaded
     *    Minecraft files launch the game offline — the cache is at most one session
     *    stale because it is rewritten on every successful fetch.
     * 4. If neither network nor cache is available, fail with a clear, actionable
     *    message so the caller can surface "connect to the internet at least once".
     *
     * Before this change, every launch path that called [installVanilla] required
     * network access even when the version JSON, client JAR, libraries and assets
     * were all already present and SHA-1 verified on disk. That broke the user's
     * "play offline after first setup" requirement.
     */
    suspend fun fetchVersionManifest(): Result<VersionManifestV2> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheFile = File(gameDataRoot, "version_manifest_v2.json")
            val cachedBody = readCachedManifestBody(cacheFile)
            val networkBody = try {
                downloadText(MANIFEST_V2_URL)
            } catch (networkError: Exception) {
                cachedBody ?: throw IOException(
                    "Network unavailable and no cached version manifest found. " +
                        "Connect to the internet at least once to download Minecraft files.",
                    networkError
                )
            }
            // Parse BEFORE overwriting the cache: a 200 response carrying an HTML error
            // page or truncated JSON must never destroy the last known-good manifest
            // that the offline fallback depends on.
            val parsed = runCatching { json.decodeFromString<VersionManifestV2>(networkBody) }.getOrNull()
            if (parsed != null) {
                if (networkBody != cachedBody) writeAtomicText(cacheFile, networkBody)
                parsed
            } else {
                cachedBody?.let { body ->
                    runCatching { json.decodeFromString<VersionManifestV2>(body) }.getOrNull()
                } ?: error("Version manifest from the network is unreadable and no valid cache exists.")
            }
        }
    }

    /**
     * Reads the cached manifest body from [cacheFile], returning null when the file is
     * missing, empty, or unreadable. Internal so the offline-fallback path is unit-testable
     * without a live network round-trip.
     */
    internal fun readCachedManifestBody(cacheFile: File): String? {
        if (!cacheFile.isFile || cacheFile.length() == 0L) return null
        return runCatching { cacheFile.readText() }.getOrNull()
    }

    suspend fun installVanilla(
        minecraftVersion: String,
        onProgress: (InstallProgress) -> Unit = {}
    ): Result<PreparedGameFiles> = withContext(Dispatchers.IO) {
        runCatching {
            val parsedVersion = MinecraftVersion.parseOrNull(minecraftVersion)
            if (parsedVersion != null && !parsedVersion.isSupported) {
                error(parsedVersion.unsupportedReason() ?: "Unsupported Minecraft version $minecraftVersion")
            }

            onProgress(InstallProgress("Fetching Mojang manifest...", 0, 1))
            val manifest = fetchVersionManifest().getOrThrow()
            val summary = manifest.versions.find { it.id == minecraftVersion }
                ?: error("Minecraft version '$minecraftVersion' not found in Mojang manifest.")

            val versionFolder = File(versionsDir, minecraftVersion).apply { mkdirs() }
            val versionJsonFile = File(versionFolder, "$minecraftVersion.json")
            val verifiedMarkerFile = File(versionFolder, "$minecraftVersion.verified")
            val versionJsonText = if (
                versionJsonFile.isFile &&
                summary.sha1.isNotBlank() &&
                sha1Hex(versionJsonFile).equals(summary.sha1, ignoreCase = true)
            ) {
                versionJsonFile.readText()
            } else {
                downloadText(summary.url).also { writeAtomicText(versionJsonFile, it) }
            }
            val expectedVerifyStamp = summary.sha1.ifBlank { "verified" }
            val fastVerifyExisting = verifiedMarkerFile.isFile &&
                runCatching { verifiedMarkerFile.readText().trim() == expectedVerifyStamp }.getOrDefault(false)

            // Space preflight, sized to reality. 650 MB is the worst case: a fresh
            // install has to pull the client jar, every library and thousands of
            // assets. A profile that is already downloaded and verified needs only a
            // working set for logs, saves and a crash report — and demanding 650 MB
            // from it made a complete install refuse to start on a nearly-full
            // phone ("it worked for weeks, now it says not enough storage").
            ensureFreeSpace(gameDataRoot, requiredFreeBytes(fastVerifyExisting))

            val details = json.decodeFromString<MojangVersionDetails>(versionJsonText)

            // 1. Client JAR
            val clientArtifact = details.downloads.client
                ?: error("Missing client download in $minecraftVersion.json")
            val clientJar = File(versionFolder, "$minecraftVersion.jar")
            onProgress(InstallProgress("Verifying client $minecraftVersion.jar...", 0, 1))
            downloadWithSha1(clientArtifact.url, clientJar, clientArtifact.sha1, verifyExistingSha1 = !fastVerifyExisting)

            // 2. Libraries (filtered for Android/Java non-desktop-native jars)
            val usableLibs = details.libraries.filter { isLibraryAllowedOnAndroid(it) }
            val jnaVersion = usableLibs.firstOrNull { it.name.startsWith("net.java.dev.jna:jna:") }
                ?.name?.split(":")?.getOrNull(2)

            val libArtifacts = usableLibs.mapNotNull { lib ->
                val artifact = lib.downloads?.artifact ?: return@mapNotNull null
                val relPath = artifact.path.ifBlank { mavenCoordToPath(lib.name) }
                artifact.url to Triple(File(librariesDir, relPath), artifact.sha1, relPath)
            }

            downloadBatch(
                stageName = if (fastVerifyExisting) "Checking libraries" else "Downloading libraries",
                items = libArtifacts.map { (url, triple) -> Triple(url, triple.first, triple.second) },
                concurrency = 6,
                verifyExistingSha1 = !fastVerifyExisting,
                onProgress = onProgress
            )

            val classpath = libArtifacts.map { (_, triple) -> triple.first.absolutePath } + clientJar.absolutePath

            // 3. Asset Index & Objects
            val assetInfo = details.assetIndex
            val assetIndexId = assetInfo?.id ?: details.assets.ifBlank { minecraftVersion }
            if (assetInfo != null) {
                val indexesDir = File(assetsDir, "indexes").apply { mkdirs() }
                val indexFile = File(indexesDir, "${assetInfo.id}.json")
                downloadWithSha1(assetInfo.url, indexFile, assetInfo.sha1, verifyExistingSha1 = !fastVerifyExisting)

                val assetIndex = json.decodeFromString<MojangAssetIndex>(indexFile.readText())
                val objectsDir = File(assetsDir, "objects").apply { mkdirs() }
                val assetDownloads = assetIndex.objects.values.distinctBy { it.hash }.map { obj ->
                    val prefix = obj.hash.substring(0, 2)
                    val target = File(objectsDir, "$prefix/${obj.hash}")
                    Triple("$RESOURCES_BASE_URL/$prefix/${obj.hash}", target, obj.hash)
                }

                downloadBatch(
                    stageName = if (fastVerifyExisting) "Checking game assets" else "Downloading game assets",
                    items = assetDownloads,
                    concurrency = 16,
                    verifyExistingSha1 = !fastVerifyExisting,
                    onProgress = onProgress
                )
            }

            if (!fastVerifyExisting) {
                writeAtomicText(verifiedMarkerFile, expectedVerifyStamp)
            }

            val requiredJava = details.javaVersion?.majorVersion
                ?: parsedVersion?.requiredJavaMajor
                ?: 21

            PreparedGameFiles(
                minecraftVersion = minecraftVersion,
                mainClass = details.mainClass,
                requiredJavaMajor = requiredJava,
                assetIndexId = assetIndexId,
                assetsDirPath = assetsDir.absolutePath,
                clientJarPath = clientJar.absolutePath,
                classpathJars = classpath,
                jnaVersion = jnaVersion
            )
        }
    }

    internal suspend fun downloadBatch(
        stageName: String,
        items: List<Triple<String, File, String>>,
        concurrency: Int,
        verifyExistingSha1: Boolean = true,
        onProgress: (InstallProgress) -> Unit
    ) = coroutineScope {
        if (items.isEmpty()) return@coroutineScope
        val semaphore = Semaphore(concurrency.coerceIn(1, 16))
        val doneCount = AtomicInteger(0)
        val total = items.size
        val bytesSoFar = AtomicLong(0L)
        val lastEmitMs = AtomicLong(0L)
        // Proof of life. A file COUNT is the wrong heartbeat: a 4 000-file asset
        // batch can sit on one stalled socket for minutes while the counter looks
        // frozen ("sticking while downloading assets"). Bytes are the real signal.
        val lastByteAtMs = AtomicLong(System.currentTimeMillis())

        fun emitProgress(force: Boolean = false) {
            val now = System.currentTimeMillis()
            val prev = lastEmitMs.get()
            if (!force && (now - prev < 250L || !lastEmitMs.compareAndSet(prev, now))) return
            if (force) lastEmitMs.set(now)
            val mb = bytesSoFar.get() / (1024.0 * 1024.0)
            val label = if (mb >= 0.05) "$stageName · %.1f MB".format(mb) else stageName
            onProgress(InstallProgress(label, doneCount.get(), total))
        }

        onProgress(InstallProgress(stageName, 0, total))

        val watchdog = launch {
            while (isActive) {
                delay(STALL_CHECK_INTERVAL_MS)
                val idleMs = System.currentTimeMillis() - lastByteAtMs.get()
                if (idleMs >= STALL_TIMEOUT_MS) {
                    throw IOException(
                        "Download stalled: no data for ${idleMs / 1000}s while fetching " +
                            "$stageName (${doneCount.get()}/$total done). Check the connection " +
                            "and press Install again — finished files are kept."
                    )
                }
            }
        }

        fun fetch(item: Triple<String, File, String>): Result<Unit> = runCatching {
            downloadWithSha1(item.first, item.second, item.third, verifyExistingSha1) { chunkBytes ->
                bytesSoFar.addAndGet(chunkBytes)
                lastByteAtMs.set(System.currentTimeMillis())
                emitProgress()
            }
        }

        try {
            val results = items.map { item ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val result = fetch(item)
                        if (result.isSuccess) {
                            doneCount.incrementAndGet()
                            lastByteAtMs.set(System.currentTimeMillis())
                            emitProgress()
                        }
                        result
                    }
                }
            }.awaitAll()

            // One file failing must not throw away a 4 000-file batch that is
            // 99% done: retry only the stragglers, once, before giving up.
            val failed = items.filterIndexed { index, _ -> results[index].isFailure }
            if (failed.isNotEmpty()) {
                var lastError: Throwable? = null
                for (item in failed) {
                    val retry = withContext(Dispatchers.IO) {
                        runCatching {
                            downloadWithSha1(item.first, item.second, item.third, verifyExistingSha1) { chunkBytes ->
                                bytesSoFar.addAndGet(chunkBytes)
                                lastByteAtMs.set(System.currentTimeMillis())
                                emitProgress()
                            }
                        }
                    }
                    if (retry.isSuccess) {
                        doneCount.incrementAndGet()
                        emitProgress(force = true)
                    } else {
                        lastError = retry.exceptionOrNull()
                    }
                }
                val error = lastError
                if (error != null) {
                    throw IOException(
                        "Could not download ${failed.size} file(s) of $stageName: " +
                            "${error.message}. Press Install again to resume — finished files are kept.",
                        error
                    )
                }
            }
            emitProgress(force = true)
        } finally {
            watchdog.cancel()
        }
    }

    internal fun downloadWithSha1(
        url: String,
        target: File,
        expectedSha1: String,
        verifyExistingSha1: Boolean = true,
        onBytes: ((Long) -> Unit)? = null
    ) {
        if (target.exists() && target.length() > 0L) {
            if (!verifyExistingSha1 || expectedSha1.isBlank() ||
                ChecksumVerifier.verifyFile(target, expectedSha1, ChecksumVerifier.Algorithm.SHA1)
            ) {
                // Still a heartbeat: re-checking thousands of already-downloaded
                // files moves no bytes, and the stall watchdog must not mistake
                // that for a dead socket.
                onBytes?.invoke(0L)
                return
            }
        }
        target.parentFile?.mkdirs()
        // Mobile networks drop connections mid-transfer constantly (the historical
        // "failed to connect ... after 15000ms" / "timeout" banners). Retry the whole
        // single-file fetch with backoff before failing the install.
        NetworkRetry.retrying { attempt ->
            onBytes?.invoke(0L)
            val temp = File(target.parentFile, "${target.name}.tmp")
            try {
                val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw httpException(response.code, "downloading $url")
                    val body = response.body?.byteStream() ?: throw IOException("Empty body for $url")
                    val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                    temp.outputStream().buffered().use { out ->
                        while (true) {
                            val read = body.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            // Report as data lands, not when the file finishes: a slow
                            // socket then still shows movement instead of a frozen bar.
                            onBytes?.invoke(read.toLong())
                        }
                    }
                }
                if (expectedSha1.isNotBlank() &&
                    !ChecksumVerifier.verifyFile(temp, expectedSha1, ChecksumVerifier.Algorithm.SHA1)
                ) {
                    // Truncated/corrupted body from a flaky CDN: retryable.
                    throw IOException("SHA-1 mismatch for ${target.name} (attempt $attempt)")
                }
                com.kryon.launcher.core.model.AtomicFileWriter.moveReplacing(temp, target)
            } finally {
                if (temp.exists()) temp.delete()
            }
        }
    }

    private fun downloadText(url: String): String = NetworkRetry.retrying {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw httpException(response.code, "fetching $url")
            response.body?.string() ?: throw IOException("Empty response from $url")
        }
    }

    /**
     * 429/5xx are transient server-side conditions and must be retried; every other
     * status (404, 403, captive-portal 30x that OkHttp did not follow) is permanent.
     */
    private fun httpException(code: Int, what: String): Exception =
        if (code == 429 || code in 500..599) {
            IOException("HTTP $code $what")
        } else {
            IllegalStateException("HTTP $code $what")
        }

    private fun writeAtomicText(target: File, content: String) {
        com.kryon.launcher.core.model.AtomicFileWriter.writeText(target, content)
    }

    private fun ensureFreeSpace(dir: File, requiredBytes: Long) {
        val probe = generateSequence(dir) { it.parentFile }.firstOrNull { it.exists() } ?: return
        val usable = probe.usableSpace
        if (usable > 0L && usable < requiredBytes) {
            throw IOException("Insufficient free storage (${usable / (1024 * 1024)} MB available, need at least ${requiredBytes / (1024 * 1024)} MB).")
        }
    }

    companion object {
        /** No byte received for this long during a batch means the socket is dead. */
        const val STALL_TIMEOUT_MS = 45_000L
        const val STALL_CHECK_INTERVAL_MS = 5_000L

        /** Worst-case download budget for a fresh vanilla install (client + libraries + assets). */
        const val FRESH_INSTALL_BYTES = 650L * 1024L * 1024L

        /**
         * Working set a fully downloaded, already-verified install needs: logs,
         * saves, the crash report and the JVM's own scratch files.
         */
        const val VERIFIED_INSTALL_BYTES = 64L * 1024L * 1024L

        /** Free space [installVanilla] insists on before touching the disk. */
        fun requiredFreeBytes(alreadyInstalled: Boolean): Long =
            if (alreadyInstalled) VERIFIED_INSTALL_BYTES else FRESH_INSTALL_BYTES
        private const val DOWNLOAD_BUFFER_BYTES = 64 * 1024

        const val MANIFEST_V2_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
        const val RESOURCES_BASE_URL = "https://resources.download.minecraft.net"
        private const val USER_AGENT = KryonVersion.USER_AGENT

        fun isLibraryAllowedOnAndroid(library: MojangLibrary): Boolean {
            if (library.natives.isNotEmpty()) return false
            val artifactPath = library.downloads?.artifact?.path.orEmpty()
            if ("-natives-" in artifactPath) return false

            if (library.rules.isEmpty()) return true
            var allowed = false
            for (rule in library.rules) {
                val osName = rule.os?.name
                val matchesCurrentOs = osName == null || osName == "linux"
                if (matchesCurrentOs) {
                    allowed = rule.action == "allow"
                }
            }
            return allowed
        }

        fun mavenCoordToPath(coordinate: String): String {
            val parts = coordinate.split(":")
            require(parts.size >= 3) { "Invalid Maven coordinate: $coordinate" }
            val groupPath = parts[0].replace('.', '/')
            val artifact = parts[1]
            val version = parts[2]
            val classifier = parts.getOrNull(3)?.let { "-$it" }.orEmpty()
            return "$groupPath/$artifact/$version/$artifact-$version$classifier.jar"
        }

        fun sha1Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-1")
            file.inputStream().use { input ->
                val buf = ByteArray(8192)
                var read = input.read(buf)
                while (read > 0) {
                    digest.update(buf, 0, read)
                    read = input.read(buf)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun defaultClient(): OkHttpClient {
            val dispatcher = Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 16
            }
            return OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
                // Mojang's CDN intermittently black-holes connections; 15 s connect was
                // below real handshake time on some carriers ("failed to connect ...
                // after 15000ms"). 30 s connect / 60 s read matches the per-file
                // timeout documented in the launcher UI, and every download also goes
                // through NetworkRetry.retrying above.
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
    }
}
