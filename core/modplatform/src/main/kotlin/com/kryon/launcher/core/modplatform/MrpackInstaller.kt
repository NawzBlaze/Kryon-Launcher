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
    private val downloader: (String) -> ByteArray = { url -> httpDownload(url) }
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
        val packEntries: List<Pair<String, ByteArray>> // (relativePath, bytes) from overrides
        ZipFile(mrpackFile).use { zip ->
            val indexEntry = zip.getEntry(INDEX_PATH)
                ?: error("Not a Modrinth pack: missing $INDEX_PATH")
            index = json.decodeFromString(MrpackIndex.serializer(), zip.getInputStream(indexEntry).readBytes().decodeToString())
            packEntries = readOverrides(zip)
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
        // on conflict — that is how packs ship tuned configs).
        var overridesInstalled = 0
        for ((relPath, bytes) in packEntries) {
            val target = resolveInside(canonicalTarget, relPath)
            if (target == null) {
                failed += relPath to "Blocked path outside the instance (zip-slip)"
                continue
            }
            runCatching {
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
            }.onFailure { failed += relPath to ("Could not write: ${it.message ?: "I/O error"}") }
                .onSuccess { overridesInstalled++ }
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

        var lastError = "Download failed"
        var bytes: ByteArray? = null
        for (url in file.downloads) {
            val result = runCatching { downloader(url) }
            if (result.isSuccess) {
                bytes = result.getOrNull()
                break
            }
            lastError = result.exceptionOrNull()?.message ?: lastError
        }
        val payload = bytes ?: return lastError

        val hashMismatch = verifyHashes(payload, file.hashes)
        if (hashMismatch != null) return hashMismatch

        return runCatching {
            target.parentFile?.mkdirs()
            target.writeBytes(payload)
        }.exceptionOrNull()?.let { "Could not write: ${it.message ?: "I/O error"}" }
    }

    /** null = ok (or no hashes supplied), otherwise a failure reason. */
    internal fun verifyHashes(payload: ByteArray, hashes: Map<String, String>): String? {
        for (algo in listOf("sha512", "sha1")) {
            val expected = hashes[algo]?.lowercase()?.takeIf { it.isNotBlank() } ?: continue
            val actual = digestHex(algo, payload)
            if (!actual.equals(expected, ignoreCase = true)) {
                return "$algo mismatch (pack index says $expected, got $actual)"
            }
            return null // verified with the strongest hash the pack provided
        }
        return null // spec requires hashes; a pack without them installs unverified
    }

    private fun readOverrides(zip: ZipFile): List<Pair<String, ByteArray>> {
        val out = mutableListOf<Pair<String, ByteArray>>()
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory) continue
            if (!entry.name.startsWith(OVERRIDES_PREFIX)) continue
            val relPath = entry.name.removePrefix(OVERRIDES_PREFIX)
            if (relPath.isBlank()) continue
            out += relPath to zip.getInputStream(entry).readBytes()
        }
        return out
    }

    companion object {
        internal const val INDEX_PATH = "modrinth.index.json"
        internal const val OVERRIDES_PREFIX = "overrides/"
        internal const val ENV_UNSUPPORTED = "unsupported"

        /** Canonicalizes `relativePath` under `root`; null when it escapes (zip-slip). */
        /**
         * Pack dependency key -> launcher loader. The launcher ships Fabric +
         * Vanilla only, so forge/neoforge/quilt keys return null while the caller
         * keeps the raw key for an honest error message.
         */
        internal fun loaderForPackKey(key: String?): ModLoader? = when (key) {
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

        private val httpClient: okhttp3.OkHttpClient by lazy {
            okhttp3.OkHttpClient.Builder().build()
        }

        private fun httpDownload(url: String): ByteArray {
            // Same retry policy as the rest of the network layer; transports
            // are restricted to https (pack indexes must not downgrade us).
            require(url.startsWith("https://")) { "Refusing non-https download: $url" }
            return NetworkRetry.retrying { _ ->
                httpClient.newCall(
                    okhttp3.Request.Builder().url(url).build()
                ).execute().use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}")
                    response.body?.bytes() ?: error("Empty response")
                }
            }
        }
    }
}
