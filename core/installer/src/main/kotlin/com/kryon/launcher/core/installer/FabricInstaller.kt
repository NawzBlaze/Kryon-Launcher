package com.kryon.launcher.core.installer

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

            val loadersRaw = fetchTextWithCache(
                url = "$FABRIC_META_BASE/versions/loader/$mcVersion",
                cacheFile = loadersCacheFile,
                cacheDescription = "Fabric loader list for $mcVersion"
            )
            val loaders = json.decodeFromString<List<FabricLoaderMeta>>(loadersRaw)
            val chosenLoader = loaders.firstOrNull { it.loader.stable }?.loader
                ?: loaders.firstOrNull()?.loader
                ?: error("No Fabric loader available for Minecraft $mcVersion.")

            val profileRaw = fetchTextWithCache(
                url = "$FABRIC_META_BASE/versions/loader/$mcVersion/${chosenLoader.version}/profile/json",
                cacheFile = profileCacheFile,
                cacheDescription = "Fabric ${chosenLoader.version} profile for $mcVersion"
            )
            val profile = json.decodeFromString<FabricProfileJson>(profileRaw)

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
     * Fetches [url], falling back to [cacheFile] on network failure. The cache is rewritten
     * on every successful fetch so it is at most one session stale. If neither network nor
     * cache is available, throws an IOException with a clear, actionable message.
     */
    private fun fetchTextWithCache(url: String, cacheFile: File, cacheDescription: String): String {
        return try {
            val networkBody = fetchText(url)
            writeAtomicText(cacheFile, networkBody)
            networkBody
        } catch (networkError: Exception) {
            if (cacheFile.isFile && cacheFile.length() > 0L) {
                runCatching { cacheFile.readText() }.getOrNull()
                    ?: throw IOException(
                        "Network unavailable and cached $cacheDescription is unreadable.",
                        networkError
                    )
            } else {
                throw IOException(
                    "Network unavailable and no cached $cacheDescription found. " +
                        "Connect to the internet at least once to install Fabric.",
                    networkError
                )
            }
        }
    }

    private fun fetchText(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", "KryonLauncher/0.6.0").build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} from Fabric Meta ($url)")
            return response.body?.string() ?: error("Empty response from Fabric Meta")
        }
    }

    private fun writeAtomicText(target: File, content: String) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        try {
            temp.writeText(content)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
            }
        } finally {
            if (temp.exists()) temp.delete()
        }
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
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
