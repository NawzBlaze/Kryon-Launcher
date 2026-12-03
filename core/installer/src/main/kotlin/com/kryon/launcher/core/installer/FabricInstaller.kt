package com.kryon.launcher.core.installer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

class FabricInstaller(
    private val gameDataRoot: File,
    private val mojangInstaller: MojangInstaller,
    private val httpClient: OkHttpClient = defaultClient()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val librariesDir: File get() = File(gameDataRoot, "libraries")

    suspend fun installFabric(
        vanillaFiles: PreparedGameFiles,
        onProgress: (InstallProgress) -> Unit = {}
    ): Result<PreparedGameFiles> = withContext(Dispatchers.IO) {
        runCatching {
            val mcVersion = vanillaFiles.minecraftVersion
            onProgress(InstallProgress("Resolving Fabric loader for $mcVersion...", 0, 1))

            val loadersRaw = fetchText("$FABRIC_META_BASE/versions/loader/$mcVersion")
            val loaders = json.decodeFromString<List<FabricLoaderMeta>>(loadersRaw)
            val chosenLoader = loaders.firstOrNull { it.loader.stable }?.loader
                ?: loaders.firstOrNull()?.loader
                ?: error("No Fabric loader available for Minecraft $mcVersion.")

            val profileRaw = fetchText(
                "$FABRIC_META_BASE/versions/loader/$mcVersion/${chosenLoader.version}/profile/json"
            )
            val profile = json.decodeFromString<FabricProfileJson>(profileRaw)

            val fabricDownloadItems = profile.libraries.map { lib ->
                val relPath = MojangInstaller.mavenCoordToPath(lib.name)
                val baseUrl = if (lib.url.endsWith("/")) lib.url else "${lib.url}/"
                Triple("$baseUrl$relPath", File(librariesDir, relPath), "")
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

    private fun fetchText(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", "KryonLauncher/0.6.0").build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} from Fabric Meta ($url)")
            return response.body?.string() ?: error("Empty response from Fabric Meta")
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
