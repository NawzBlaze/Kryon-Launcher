package com.kryon.launcher.core.installer

import com.kryon.launcher.core.model.AtomicFileWriter
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** One verified file: enough metadata to trust it without re-reading its contents. */
@Serializable
data class VerifyEntry(
    val path: String,
    val size: Long,
    val mtimeMs: Long,
    val sha1: String
)

@Serializable
private data class VerifyManifestFile(
    val version: Int = 1,
    val entries: List<VerifyEntry> = emptyList()
)

/**
 * SHA-1 verification cache for installed game files.
 *
 * Re-hashing every library and asset on every launch is wasted I/O on slow phone storage.
 * An entry is trusted when its size and mtime are unchanged; anything else (new file,
 * changed mtime, [fullVerify]) is hashed again. The manifest is rewritten atomically.
 * Thread-safe: hashing happens outside the lock so parallel downloads stay parallel.
 */
class VerifyManifest(
    private val manifestFile: File,
    private val hasher: (File) -> String = { sha1Hex(it) }
) {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private var entries: MutableMap<String, VerifyEntry>? = null
    private var dirty = false

    private fun entries(): MutableMap<String, VerifyEntry> = synchronized(lock) {
        entries ?: run {
            val loaded = runCatching {
                json.decodeFromString<VerifyManifestFile>(manifestFile.readText()).entries
            }.getOrDefault(emptyList())
            loaded.associateBy { it.path }.toMutableMap().also { entries = it }
        }
    }

    /** Returns the SHA-1 of [file], reusing the cache when size + mtime are unchanged. */
    fun sha1For(file: File, fullVerify: Boolean = false): String {
        val path = file.absolutePath
        val size = file.length()
        val mtime = file.lastModified()
        val cached = entries()[path]
        if (!fullVerify && cached != null && cached.size == size && cached.mtimeMs == mtime) {
            return cached.sha1
        }
        val hash = hasher(file)
        synchronized(lock) {
            entries()[path] = VerifyEntry(path, size, mtime, hash)
            dirty = true
        }
        return hash
    }

    /** Verifies [files] and returns path -> SHA-1, rewriting the manifest atomically. */
    fun verify(files: List<File>, fullVerify: Boolean = false): Map<String, String> {
        val result = files.associate { it.absolutePath to sha1For(it, fullVerify) }
        flush()
        return result
    }

    /** Writes the manifest atomically when something changed. */
    fun flush() {
        val snapshot = synchronized(lock) {
            if (!dirty) return
            dirty = false
            entries()!!.values.toList()
        }
        runCatching {
            manifestFile.parentFile?.mkdirs()
            AtomicFileWriter.writeText(
                manifestFile,
                json.encodeToString(VerifyManifestFile(entries = snapshot)),
                fsync = true
            )
        }
    }

    companion object {
        fun sha1Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-1")
            file.inputStream().use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
