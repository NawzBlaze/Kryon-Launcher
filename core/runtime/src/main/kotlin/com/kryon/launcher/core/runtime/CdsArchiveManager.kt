package com.kryon.launcher.core.runtime

import java.io.File
import java.security.MessageDigest

/** Result of one external process. */
data class ProcessResult(val exitCode: Int, val output: String)

/** Runs one external process; injectable so CDS logic is testable without a JVM. */
fun interface ProcessRunner {
    fun run(command: List<String>, workingDir: File): ProcessResult
}

/** Real OS process runner. */
object DefaultProcessRunner : ProcessRunner {
    override fun run(command: List<String>, workingDir: File): ProcessResult {
        val process = ProcessBuilder(command)
            .directory(workingDir)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        return ProcessResult(process.waitFor(), output)
    }
}

/** Lifecycle of the AppCDS archive for one instance/JRE identity. */
enum class CdsState { ABSENT, READY, STALE, FAILED }

/** Derived cache state plus size for the settings UI. */
data class CdsStatus(
    val state: CdsState,
    val sizeBytes: Long = 0L,
    val archivePath: String? = null,
    val error: String? = null
)

/**
 * Builds and caches AppCDS archives for Minecraft launches.
 *
 * The archive is keyed by (Minecraft version, loader, loader version, JRE path) because a
 * class-data archive is only valid for the exact class path and JVM it was dumped from.
 *
 * Nothing here ever runs the game. During a normal launch the game records the classes it
 * loads (`-XX:DumpLoadedClassList`, wired by LaunchArgsBuilder); after it exits, [dump] runs
 * the offline `-Xshare:dump` on that list. A headless run of the game's main class cannot
 * work: it needs the full LWJGL/EGL environment and would die at graphics init.
 */
class CdsArchiveManager(
    private val cacheDir: File,
    private val processRunner: ProcessRunner = DefaultProcessRunner
) {

    /** One lock per cache key so two concurrent dumps never race. */
    private val buildLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    fun cacheKey(
        mcVersion: String,
        loader: String,
        loaderVersion: String,
        jrePath: String
    ): String {
        val raw = "$mcVersion|$loader|$loaderVersion|$jrePath"
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun cachedArchive(key: String): File? =
        File(cacheDir, "kryon-$key.jsa").takeIf { it.isFile && it.length() > 0L }

    /** Reuse-only lookup for the launch path. Returns null when no archive is cached. */
    fun archivePath(
        mcVersion: String,
        loader: String,
        loaderVersion: String,
        jrePath: String
    ): String? = cachedArchive(cacheKey(mcVersion, loader, loaderVersion, jrePath))?.absolutePath

    /**
     * Honest cache state for the UI. STALE means an archive exists but for a different
     * identity (or was invalidated) - it must be rebuilt before it can be used.
     * FAILED is carried by the caller, which knows about a failed recording or dump.
     */
    fun status(
        mcVersion: String,
        loader: String,
        loaderVersion: String,
        jrePath: String
    ): CdsStatus {
        val key = cacheKey(mcVersion, loader, loaderVersion, jrePath)
        cachedArchive(key)?.let {
            return CdsStatus(CdsState.READY, sizeBytes = it.length(), archivePath = it.absolutePath)
        }
        val hasAnyArchive = cacheDir.listFiles()?.any {
            it.isFile && it.name.startsWith("kryon-") &&
                (it.name.endsWith(".jsa") || it.name.endsWith(".jsa.stale"))
        } == true
        return CdsStatus(if (hasAnyArchive) CdsState.STALE else CdsState.ABSENT)
    }

    /** A recorded class list is usable only when the game actually loaded enough classes. */
    fun isUsableClassList(classList: File, minLines: Int = MIN_CLASS_LIST_LINES): Boolean {
        if (!classList.isFile || classList.length() == 0L) return false
        return runCatching { classList.useLines { lines -> lines.count() >= minLines } }
            .getOrDefault(false)
    }

    /** Marks every cached archive stale so the next launch drops it (no retry loop). */
    fun invalidateAll() {
        cacheDir.listFiles { f -> f.isFile && f.name.startsWith("kryon-") && f.name.endsWith(".jsa") }
            ?.forEach { it.renameTo(File(it.parentFile, it.name + ".stale")) }
    }

    /**
     * Runs ONLY the offline dump for an already recorded class list - no game code.
     * Single-flight per cache key; returns null on failure (never throws).
     */
    fun dump(
        mcVersion: String,
        loader: String,
        loaderVersion: String,
        jrePath: String,
        classList: File,
        classpath: List<File>,
        mainClass: String,
        workDir: File
    ): File? {
        val key = cacheKey(mcVersion, loader, loaderVersion, jrePath)
        cachedArchive(key)?.let { return it }
        val java = File(jrePath, "bin/java")
        if (!java.isFile || !isUsableClassList(classList)) return null

        val lock = buildLocks.getOrPut(key) { Any() }
        synchronized(lock) {
            // A concurrent caller may have finished while we waited.
            cachedArchive(key)?.let { return it }

            cacheDir.mkdirs()
            workDir.mkdirs()
            val archive = File(cacheDir, "kryon-$key.jsa")
            val tmpArchive = File(cacheDir, "kryon-$key.jsa.tmp")
            val classPathValue = classpath.joinToString(File.pathSeparator) { it.absolutePath }

            return try {
                val run = processRunner.run(
                    listOf(
                        java.absolutePath,
                        "-Xshare:dump",
                        "-XX:SharedClassListFile=${classList.absolutePath}",
                        "-XX:SharedArchiveFile=${tmpArchive.absolutePath}",
                        "-cp", classPathValue,
                        mainClass
                    ),
                    workDir
                )
                if (run.exitCode != 0 || !tmpArchive.isFile || tmpArchive.length() == 0L) {
                    null
                } else {
                    if (!tmpArchive.renameTo(archive)) {
                        tmpArchive.copyTo(archive, overwrite = true)
                    }
                    // A successful rebuild supersedes any invalidated archive.
                    cacheDir.listFiles { f -> f.name.startsWith("kryon-") && f.name.endsWith(".jsa.stale") }
                        ?.forEach { it.delete() }
                    archive.takeIf { it.isFile && it.length() > 0L }
                }
            } finally {
                tmpArchive.delete()
            }
        }
    }

    companion object {
        /** A recorded list shorter than this is a failed recording, not a cache input. */
        const val MIN_CLASS_LIST_LINES = 1000
    }
}
