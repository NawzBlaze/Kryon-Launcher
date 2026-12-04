package com.kryon.launcher.core.runtime

import java.io.File
import java.security.MessageDigest

/**
 * Facts about the native libraries a launch depends on: does the file exist, what ABI is it built
 * for, what are its bytes, and did it load.
 *
 * Two kinds are deliberately kept apart:
 *  - **JRE libraries** (`libjvm.so`, `libjli.so`, ...) live in the runtime the user installed. This
 *    object can inspect them on disk, so those facts are verifiable here.
 *  - **External engine libraries** (`libpojavexec.so`, `libexithook.so`, `libmobileglues.so`) are
 *    Zalith/Pojav/MobileGlues artifacts that are extracted at runtime from an archive this
 *    repository does not build or vendor. Their *behaviour* cannot be verified from this repo; only
 *    their presence, hash and the caller's reported load result can be recorded, and both are
 *    labelled as external.
 *
 * Pure JVM (paths + ELF header + hash), so the report format is unit-tested.
 */
object LibraryDiagnostics {

    enum class Origin(val label: String) {
        JRE("JRE runtime (installed by the user)"),
        EXTERNAL_ENGINE("external engine library (NOT built by this repository)")
    }

    data class Entry(
        val name: String,
        val origin: Origin,
        val path: String,
        val exists: Boolean,
        val sizeBytes: Long,
        val elfAbi: String?,
        val sha256Prefix: String?,
        /** Null when nothing tried to load it yet. */
        val loadResult: LoadResult?
    ) {
        fun render(): String = buildString {
            append(name)
            append(" [").append(origin.label).append(']')
            appendLine()
            append("    path: ").appendLine(path)
            append("    exists: ").append(exists)
            if (exists) {
                append(", size: ").append(sizeBytes).append(" bytes")
                append(", ELF ABI: ").append(elfAbi ?: "not an ELF / unknown")
                append(", sha256: ").append(sha256Prefix ?: "unavailable")
            }
            appendLine()
            append("    load: ").appendLine(
                when (val r = loadResult) {
                    null -> "not attempted"
                    is LoadResult.Loaded -> "loaded"
                    is LoadResult.Failed -> "FAILED (${r.reason})"
                }
            )
        }
    }

    sealed interface LoadResult {
        data object Loaded : LoadResult
        data class Failed(val reason: String) : LoadResult
    }

    /** Records what a load attempt did, keyed by file name, so entries can be filled in later. */
    class LoadLog {
        private val results = java.util.concurrent.ConcurrentHashMap<String, LoadResult>()

        fun record(fileName: String, result: LoadResult) {
            results[normaliseKey(fileName)] = result
        }

        fun recordFromPath(path: String, result: LoadResult) {
            results[normaliseKey(File(path).name)] = result
        }

        fun get(fileName: String): LoadResult? = results[normaliseKey(fileName)]

        private fun normaliseKey(name: String) =
            File(name).name.substringBefore(".so") // tolerate libfoo.so vs libfoo.so.1
    }

    /**
     * Inspects the JRE runtime and the external engine directory.
     *
     * [activeAbi] is the ABI of the running process; mismatches are reported because a 32-bit
     * libjvm.so in a 64-bit process is a load failure that looks like a mysterious exit code.
     */
    fun collect(
        jreRoot: String,
        libJliPath: String,
        jreArchSubdirs: List<String>,
        engineDir: String,
        extraEngineLibs: List<String>,
        rendererLibPath: String,
        activeAbi: String,
        loadLog: LoadLog?
    ): List<Entry> {
        val entries = mutableListOf<Entry>()

        // --- JRE libraries ---
        if (jreRoot.isNotBlank()) {
            val root = File(jreRoot)
            val isJdk8 = File(root, "jre").isDirectory
            val libBase = if (isJdk8) File(root, "jre/lib") else File(root, "lib")
            val archDir = jreArchSubdirs
                .map { File(libBase, it) }
                .firstOrNull { it.isDirectory }
                ?: libBase

            val jvmCandidates = listOf(File(archDir, "server/libjvm.so"), File(archDir, "client/libjvm.so"))
            val jvm = jvmCandidates.firstOrNull { it.isFile } ?: jvmCandidates.first()
            entries += entry(jvm, Origin.JRE, loadLog)

            if (libJliPath.isNotBlank()) {
                entries += entry(File(libJliPath), Origin.JRE, loadLog)
            }
        }

        // --- External engine libraries ---
        val engineNames = (REQUIRED_ENGINE_LIBS + extraEngineLibs).distinct()
        if (engineDir.isNotBlank()) {
            val dir = File(engineDir)
            engineNames.forEach { name -> entries += entry(File(dir, name), Origin.EXTERNAL_ENGINE, loadLog) }
        }
        if (rendererLibPath.isNotBlank()) {
            entries += entry(File(rendererLibPath), Origin.EXTERNAL_ENGINE, loadLog)
        }

        return entries
    }

    private fun entry(file: File, origin: Origin, loadLog: LoadLog?): Entry = Entry(
        name = file.name,
        origin = origin,
        path = file.absolutePath,
        exists = file.isFile,
        sizeBytes = if (file.isFile) file.length() else 0L,
        elfAbi = if (file.isFile) AbiUtils.readElfAbi(file) else null,
        sha256Prefix = if (file.isFile) sha256Prefix(file) else null,
        loadResult = loadLog?.get(file.name)
    )

    /** First 16 hex chars of the SHA-256: enough to spot a changed library, short enough to log. */
    fun sha256Prefix(file: File, hexChars: Int = 16): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }.take(hexChars)
    }.getOrNull()

    /** Renders the whole set, including which mismatches matter. */
    fun render(entries: List<Entry>, activeAbi: String): String = buildString {
        appendLine("Native libraries (process ABI: $activeAbi)")
        if (entries.isEmpty()) {
            appendLine("  (none collected)")
            return@buildString
        }
        entries.forEach { append(it.render()) }
        val mismatched = entries.filter { it.exists && it.elfAbi != null && it.elfAbi != activeAbi }
        if (mismatched.isNotEmpty()) {
            appendLine("ABI MISMATCH against the running process ($activeAbi):")
            mismatched.forEach { appendLine("  - ${it.name}: built for ${it.elfAbi}") }
        }
        val failed = entries.filter { it.loadResult is LoadResult.Failed }
        if (failed.isNotEmpty()) {
            appendLine("LOAD FAILURES:")
            failed.forEach {
                appendLine("  - ${it.name}: ${(it.loadResult as LoadResult.Failed).reason}")
            }
        }
        val external = entries.filter { it.origin == Origin.EXTERNAL_ENGINE }
        if (external.isNotEmpty()) {
            appendLine()
            appendLine(
                "Note: ${external.size} external engine library/binaries are listed above. They are " +
                    "extracted at runtime from an archive this repository neither builds nor vendors, " +
                    "so their internal behaviour (including input-tag and exit handling) cannot be " +
                    "verified from this source tree. Only their presence, hash and load result are recorded."
            )
        }
    }

    /**
     * The library set libpojavexec.so pulls in. Mirrors NativeLibraryLoader.REQUIRED_IN_ORDER;
     * duplicated here because core:runtime is a lower layer than the app module.
     */
    val REQUIRED_ENGINE_LIBS = listOf(
        "libbytehook.so",
        "libdriver_helper.so",
        "libpojavexec.so",
        "libexithook.so",
        "libpojavexec_awt.so"
    )

    /** Useful for MobileGlues troubleshooting: the renderer is loaded by name via -D. */
    val OPTIONAL_ENGINE_LIBS = listOf(
        "libmobileglues.so",
        "libgl4es_114.so",
        "libopenal.so",
        "libfreetype.so"
    )
}
