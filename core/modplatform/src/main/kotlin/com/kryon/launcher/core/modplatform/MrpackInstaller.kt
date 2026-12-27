package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.NetworkRetry
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * `.mrpack` reader — Phase 1 of the modpack engine (docs/ROADMAP.md).
 *
 * The Modrinth pack format is a zip around `modrinth.index.json`: a pinned
 * file list (path + hashes + download URLs + client/server env) plus an
 * `overrides/` tree that lands on the instance root. Open spec:
 * support.modrinth.com (article 8802351). CurseForge zip needs an API key
 * and is deliberately NOT handled here (roadmap: Modrinth first).
 *
 * Honesty rules inherited from the boost installer:
 *  - every failure is reported per-file with a readable reason — never a
 *    silent no-op;
 *  - hash mismatch deletes the partial file and fails that entry (a corrupt
 *    jar must not reach `mods/`);
 *  - paths are canonicalized against the instance dir (zip-slip guard) —
 *    a hostile pack cannot write outside its instance.
 *
 * The loader is NOT installed here: `dependencies` is reported back so the
 * caller can verify the instance's loader matches (the launch flow already
 * provisions Fabric for Fabric profiles).
 */
@Serializable
data class MrpackIndex(
    val formatVersion: Int = 1,
    val game: String = "",
    val versionId: String = "",
    val name: String = "",
    val dependencies: Map<String, String> = emptyMap(),
    val files: List<MrpackFile> = emptyList()
)

@Serializable
data class MrpackFile(
    val path: String,
    val hashes: Map<String, String> = emptyMap(),
    val downloads: List<String> = emptyList(),
    val fileSize: Long = 0L,
    val env: MrpackEnv? = null
)

@Serializable
data class MrpackEnv(
    val client: String? = null,
    val server: String? = null
)

data class MrpackInstallSummary(
    val packName: String,
    val installedFiles: Int,
    val skippedClientUnsupported: Int,
    val failed: List<Pair<String, String>>,
    /** Loader key from `dependencies` (e.g. "fabric-loader") when the pack pins one. */
    val requiredLoader: String? = null,
    val requiredLoaderVersion: String? = null
) {
    val isSuccess: Boolean get() = failed.isEmpty()
}

class MrpackInstaller(
    // File-based seam: production streams straight to disk, tests write
    // canned bytes. (The old ByteArray seam loaded every pack file into RAM.)
    private val downloader: (String, File) -> Unit = { url, file -> httpDownloadToFile(url, file) }
) {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    suspend fun install(
        mrpackFile: File,
        instanceDir: File,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): MrpackInstallSummary {
        require(mrpackFile.isFile) { "Pack file not found: ${mrpackFile.name}" }
        val canonicalTarget = instanceDir.canonicalFile
        canonicalTarget.mkdirs()

        val index: MrpackIndex
        ZipFile(mrpackFile).use { zip ->
            val indexEntry = zip.getEntry(INDEX_PATH)
                ?: error("Not a Modrinth pack: missing $INDEX_PATH")
            index = json.decodeFromString(MrpackIndex.serializer(), zip.getInputStream(indexEntry).readBytes().decodeToString())
        }

        if (!index.game.equals("minecraft", ignoreCase = true)) {
            error("Pack targets '${index.game}', not Minecraft.")
        }

        val loaderDep = index.dependencies.entries.firstOrNull { it.key != "minecraft" }
        val clientFiles = index.files.count { it.env?.client != ENV_UNSUPPORTED }
        var done = 0
        var installed = 0
        var skipped = 0
        val failed = mutableListOf<Pair<String, String>>()

        for (file in index.files) {
            onProgress(done, clientFiles)
            if (file.env?.client == ENV_UNSUPPORTED) {
                skipped++
                continue
            }
            done++
            val reason = installOne(file, canonicalTarget)
            if (reason == null) installed++ else failed += file.path to reason
        }
        onProgress(done, clientFiles)

        // Overrides land AFTER the downloaded files (pack wins over CDN files
        // on conflict — that is how packs ship tuned configs). Streamed
        // straight out of the pack zip, never held in memory.
        var overridesInstalled = 0
        ZipFile(mrpackFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || !entry.name.startsWith(OVERRIDES_PREFIX)) continue
                val relPath = entry.name.removePrefix(OVERRIDES_PREFIX)
                if (relPath.isBlank()) continue
                val target = resolveInside(canonicalTarget, relPath)
                if (target == null) {
                    failed += relPath to "Blocked path outside the instance (zip-slip)"
                    continue
                }
                runCatching {
                    target.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input -> target.outputStream().use { input.copyTo(it) } }
                }.onFailure { failed += relPath to ("Could not write: ${it.message ?: "I/O error"}") }
                    .onSuccess { overridesInstalled++ }
            }
        }

        return MrpackInstallSummary(
            packName = index.name.ifBlank { mrpackFile.nameWithoutExtension },
            installedFiles = installed + overridesInstalled,
            skippedClientUnsupported = skipped,
            failed = failed,
            requiredLoader = loaderDep?.key,
            requiredLoaderVersion = loaderDep?.value
        )
    }

    /** Returns null on success or a readable failure reason. */
    private fun installOne(file: MrpackFile, canonicalTarget: File): String? {
        val target = resolveInside(canonicalTarget, file.path)
            ?: return "Blocked path outside the instance (zip-slip)"
        if (file.downloads.isEmpty()) return "No download URL in the pack index"
        target.parentFile?.mkdirs()
        val tempFile = File(target.parentFile, "${target.name}.tmp")

        // Stream to a temp file, never through a ByteArray: large modpack
        // files (shaderpacks, data packs, big jars) used to allocate the
        // whole payload in the heap and crawl or OOM on low-RAM phones.
        var lastError = "Download failed"
        var downloaded = false
        for (url in file.downloads) {
            val result = runCatching { downloader(url, tempFile) }
            if (result.isSuccess) {
                downloaded = true
                break
            }
            lastError = result.exceptionOrNull()?.message ?: lastError
            runCatching { tempFile.delete() }
        }
        if (!downloaded) {
            runCatching { tempFile.delete() }
            return lastError
        }

        val hashMismatch = verifyHashesFile(tempFile, file.hashes)
        if (hashMismatch != null) {
            runCatching { tempFile.delete() }
            return hashMismatch
        }
        return runCatching {
            com.kryon.launcher.core.model.AtomicFileWriter.moveReplacing(tempFile, target)
        }.exceptionOrNull()?.let {
            runCatching { tempFile.delete() }
            "Could not write: ${it.message ?: "I/O error"}"
        }
    }


    /** null = ok (or no hashes supplied), otherwise a failure reason. */
    internal fun verifyHashesFile(file: File, hashes: Map<String, String>): String? {
        for (algo in listOf("sha512", "sha1")) {
            val expected = hashes[algo]?.lowercase()?.takeIf { it.isNotBlank() } ?: continue
            val actual = digestHexFile(algo, file)
            if (!actual.equals(expected, ignoreCase = true)) {
                return "$algo mismatch (pack index says $expected, got $actual)"
            }
            return null // verified with the strongest hash the pack provided
        }
        return null // spec requires hashes; a pack without them installs unverified
    }

    /** Backwards-compatible in-memory check used by unit tests. */
    internal fun verifyHashes(payload: ByteArray, hashes: Map<String, String>): String? {
        for (algo in listOf("sha512", "sha1")) {
            val expected = hashes[algo]?.lowercase()?.takeIf { it.isNotBlank() } ?: continue
            val actual = digestHex(algo, payload)
            if (!actual.equals(expected, ignoreCase = true)) {
                return "$algo mismatch (pack index says $expected, got $actual)"
            }
            return null
        }
        return null
    }

    companion object {
        /** The open pack spec's index file name; public so callers can pre-read a pack. */
        const val INDEX_PATH = "modrinth.index.json"
        internal const val OVERRIDES_PREFIX = "overrides/"
        internal const val ENV_UNSUPPORTED = "unsupported"

        /** Canonicalizes `relativePath` under `root`; null when it escapes (zip-slip). */
        /**
         * Pack dependency key -> launcher loader. The launcher ships Fabric +
         * Vanilla only, so forge/neoforge/quilt keys return null while the caller
         * keeps the raw key for an honest error message.
         */
        fun loaderForPackKey(key: String?): ModLoader? = when (key) {
            null -> ModLoader.VANILLA
            "fabric-loader" -> ModLoader.FABRIC
            else -> null
        }

        internal fun resolveInside(root: File, relativePath: String): File? {
            if (relativePath.isBlank()) return null
            // Normalize separators; the spec always uses forward slashes.
            val normalized = relativePath.replace('\\', '/')
            if (normalized.startsWith("/") || normalized.contains("..")) return null
            val target = File(root, normalized).canonicalFile
            val rootPath = root.canonicalFile.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
            return if (target.path.startsWith(rootPath)) target else null
        }

        internal fun digestHex(algorithm: String, payload: ByteArray): String =
            MessageDigest.getInstance(algorithm)
                .digest(payload)
                .joinToString("") { "%02x".format(it) }

        internal fun digestHexFile(algorithm: String, file: File): String {
            val digest = MessageDigest.getInstance(algorithm)
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private val httpClient: okhttp3.OkHttpClient by lazy {
            okhttp3.OkHttpClient.Builder().build()
        }

        /** Streams [url] into [tempFile] (replacing any partial content). */
        private fun httpDownloadToFile(url: String, tempFile: File) {
            // Same retry policy as the rest of the network layer; transports
            // are restricted to https (pack indexes must not downgrade us).
            require(url.startsWith("https://")) { "Refusing non-https download: $url" }
            NetworkRetry.retrying { _ ->
                httpClient.newCall(
                    okhttp3.Request.Builder().url(url).build()
                ).execute().use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}")
                    val body = response.body ?: error("Empty response")
                    body.byteStream().use { input ->
                        tempFile.outputStream().use { input.copyTo(it) }
                    }
                }
            }
        }
    }
}
