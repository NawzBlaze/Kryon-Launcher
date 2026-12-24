package com.kryon.launcher.core.installer

import com.kryon.launcher.core.model.KryonVersion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class FabricInstaller(
    private val gameDataRoot: File,
    private val mojangInstaller: MojangInstaller,
    private val httpClient: OkHttpClient = defaultClient()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val librariesDir: File get() = File(gameDataRoot, "libraries")
    private val fabricCacheDir: File get() = File(gameDataRoot, "fabric-meta")

    /**
     * Installs Fabric loader for the given Minecraft version, caching Fabric Meta responses
     * so the install can complete offline after the first successful online fetch.
     *
     * Before this change, installFabric always hit meta.fabricmc.net twice (loader list +
     * profile JSON) with no caching. Combined with MojangInstaller.fetchVersionManifest
     * always re-downloading the Mojang manifest, every Fabric instance launch required
     * network access even when all artifacts were already on disk.
     *
     * Fabric libraries were also downloaded with an empty SHA-1, so downloadWithSha1
     * skipped integrity verification. This commit extracts the SHA-1 from the profile
     * JSON's checksums field when present, falling back to no verification only when
     * the field is absent (older Fabric Meta responses).
     */
    suspend fun installFabric(
        vanillaFiles: PreparedGameFiles,
        onProgress: (InstallProgress) -> Unit = {}
    ): Result<PreparedGameFiles> = withContext(Dispatchers.IO) {
        runCatching {
            val mcVersion = vanillaFiles.minecraftVersion
            onProgress(InstallProgress("Resolving Fabric loader for $mcVersion...", 0, 1))

            fabricCacheDir.mkdirs()
            val loadersCacheFile = File(fabricCacheDir, "loader-$mcVersion.json")
            val profileCacheFile = File(fabricCacheDir, "profile-$mcVersion.json")

            val loaders = fetchJsonWithCache(
                url = "$FABRIC_META_BASE/versions/loader/$mcVersion",
                cacheFile = loadersCacheFile,
                cacheDescription = "Fabric loader list for $mcVersion"
            ) { json.decodeFromString<List<FabricLoaderMeta>>(it) }
            val chosenLoader = loaders.firstOrNull { it.loader.stable }?.loader
                ?: loaders.firstOrNull()?.loader
                ?: error("No Fabric loader available for Minecraft $mcVersion.")

            val profile = fetchJsonWithCache(
                url = "$FABRIC_META_BASE/versions/loader/$mcVersion/${chosenLoader.version}/profile/json",
                cacheFile = profileCacheFile,
                cacheDescription = "Fabric ${chosenLoader.version} profile for $mcVersion"
            ) { json.decodeFromString<FabricProfileJson>(it) }

            val fabricDownloadItems = profile.libraries.map { lib ->
                val relPath = MojangInstaller.mavenCoordToPath(lib.name)
                val baseUrl = if (lib.url.endsWith("/")) lib.url else "${lib.url}/"
                val sha1 = lib.checksums?.sha1.orEmpty()
                Triple("$baseUrl$relPath", File(librariesDir, relPath), sha1)
            }

            mojangInstaller.downloadBatch(
                stageName = "Downloading Fabric ${chosenLoader.version} libraries",
                items = fabricDownloadItems,
                concurrency = 3,
                onProgress = onProgress
            )

            val fabricJars = fabricDownloadItems.map { it.second.absolutePath }
            val mergedClasspath = mergeClasspathPreferringLoader(
                loaderJars = fabricJars,
                vanillaJars = vanillaFiles.classpathJars,
                librariesRoot = librariesDir
            )
            vanillaFiles.copy(
                mainClass = profile.mainClass,
                classpathJars = mergedClasspath
            )
        }
    }

    /**
     * Fetches [url] and parses it with [parse], falling back to [cacheFile] on network
     * failure. The cache is only rewritten after the network body parsed successfully,
     * so a bad response can never clobber a good offline cache.
     */
    private fun <T> fetchJsonWithCache(
        url: String,
        cacheFile: File,
        cacheDescription: String,
        parse: (String) -> T
    ): T {
        val cachedBody = if (cacheFile.isFile && cacheFile.length() > 0L) {
            runCatching { cacheFile.readText() }.getOrNull()
        } else null
        val networkBody = try {
            fetchText(url)
        } catch (networkError: Exception) {
            cachedBody ?: throw IOException(
                "Network unavailable and no cached $cacheDescription found. " +
                    "Connect to the internet at least once to install Fabric.",
                networkError
            )
        }
        val parsed = runCatching { parse(networkBody) }.getOrNull()
        if (parsed != null) {
            if (networkBody != cachedBody) writeAtomicText(cacheFile, networkBody)
            return parsed
        }
        cachedBody?.let { body -> runCatching { parse(body) }.getOrNull() }?.let { return it }
        throw IOException("Network response and cached $cacheDescription are both unreadable.")
    }

    private fun fetchText(url: String): String = com.kryon.launcher.core.model.NetworkRetry.retrying {
        val request = Request.Builder().url(url).header("User-Agent", KryonVersion.USER_AGENT).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                // 429/5xx are transient and retried; 404 (unknown MC version) fails fast.
                throw if (response.code == 429 || response.code in 500..599) {
                    IOException("HTTP ${response.code} from Fabric Meta ($url)")
                } else {
                    IllegalStateException("HTTP ${response.code} from Fabric Meta ($url)")
                }
            }
            response.body?.string() ?: throw IOException("Empty response from Fabric Meta")
        }
    }

    private fun writeAtomicText(target: File, content: String) {
        com.kryon.launcher.core.model.AtomicFileWriter.writeText(target, content)
    }

    companion object {
        private const val FABRIC_META_BASE = "https://meta.fabricmc.net/v2"

        /**
         * Deduplicates Maven artifacts by `group/artifact` so Fabric's library versions
         * (e.g. ASM 9.x) override older versions from the Vanilla manifest.
         */
        fun mergeClasspathPreferringLoader(
            loaderJars: List<String>,
            vanillaJars: List<String>,
            librariesRoot: File
        ): List<String> {
            val rootPath = librariesRoot.absolutePath.replace('\\', '/').trimEnd('/') + "/"
            fun artifactKey(jarPath: String): String {
                val norm = jarPath.replace('\\', '/')
                if (!norm.startsWith(rootPath)) return norm
                val rel = norm.removePrefix(rootPath)
                val parts = rel.split('/')
                // Maven layout: group.../artifact/version/artifact-version.jar
                return if (parts.size >= 4) {
                    parts.dropLast(2).joinToString("/")
                } else norm
            }

            val seenKeys = linkedSetOf<String>()
            val result = mutableListOf<String>()
            for (jar in loaderJars) {
                val key = artifactKey(jar)
                if (seenKeys.add(key)) {
                    result.add(jar)
                }
            }
            for (jar in vanillaJars) {
                val key = artifactKey(jar)
                if (seenKeys.add(key)) {
                    result.add(jar)
                }
            }
            return result
        }

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
