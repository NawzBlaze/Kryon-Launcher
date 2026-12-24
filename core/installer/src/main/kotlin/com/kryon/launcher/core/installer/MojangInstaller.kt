package com.kryon.launcher.core.installer

import com.kryon.launcher.core.model.ChecksumVerifier
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.NetworkRetry
import com.kryon.launcher.core.model.KryonVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

            ensureFreeSpace(gameDataRoot, 650L * 1024L * 1024L)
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
        val lastEmitMs = java.util.concurrent.atomic.AtomicLong(0L)

        onProgress(InstallProgress(stageName, 0, total))
        items.map { (url, file, sha1) ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    downloadWithSha1(url, file, sha1, verifyExistingSha1 = verifyExistingSha1)
                    val completed = doneCount.incrementAndGet()
                    val now = System.currentTimeMillis()
                    val prev = lastEmitMs.get()
                    if (completed == total || (now - prev >= 200L && lastEmitMs.compareAndSet(prev, now))) {
                        onProgress(InstallProgress(stageName, completed, total))
                    }
                }
            }
        }.awaitAll()
    }

    internal fun downloadWithSha1(
        url: String,
        target: File,
        expectedSha1: String,
        verifyExistingSha1: Boolean = true
    ) {
        if (target.exists() && target.length() > 0L) {
            if (!verifyExistingSha1 || expectedSha1.isBlank() ||
                ChecksumVerifier.verifyFile(target, expectedSha1, ChecksumVerifier.Algorithm.SHA1)
            ) {
                return
            }
        }
        target.parentFile?.mkdirs()
        // Mobile networks drop connections mid-transfer constantly (the historical
        // "failed to connect ... after 15000ms" / "timeout" banners). Retry the whole
        // single-file fetch with backoff before failing the install.
        NetworkRetry.retrying { attempt ->
            val temp = File(target.parentFile, "${target.name}.tmp")
            try {
                val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw httpException(response.code, "downloading $url")
                    val body = response.body?.byteStream() ?: throw IOException("Empty body for $url")
                    temp.outputStream().use { out -> body.copyTo(out) }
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
