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
 * The launch path is reuse-only ([archivePath]): generating a dump has to start the game
 * once, so it belongs to an explicit "Optimise instance" action ([build]), never a launch.
 */
class CdsArchiveManager(
    private val cacheDir: File,
    private val processRunner: ProcessRunner = DefaultProcessRunner
) {

    /** One lock per cache key so two concurrent optimise requests never both run a dump. */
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
     * (version, loader, JRE) identity - it must be rebuilt before it can be used.
     * FAILED is carried by the caller, which knows about a failed build.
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
            it.isFile && it.name.startsWith("kryon-") && it.name.endsWith(".jsa")
        } == true
        return CdsStatus(if (hasAnyArchive) CdsState.STALE else CdsState.ABSENT)
    }

    /**
     * Generates the archive: one sacrificial run of [mainClass] to record the loaded class
     * list, then a dump. Single-flight per cache key; returns null on failure (never throws).
     */
    fun build(
        mcVersion: String,
        loader: String,
        loaderVersion: String,
        jrePath: String,
        classpath: List<File>,
        mainClass: String,
        workDir: File
    ): File? {
        val key = cacheKey(mcVersion, loader, loaderVersion, jrePath)
        cachedArchive(key)?.let { return it }
        val lock = buildLocks.getOrPut(key) { Any() }
        synchronized(lock) {
            // A concurrent caller may have finished the build while we waited.
            cachedArchive(key)?.let { return it }
            return generate(key, jrePath, classpath, mainClass, workDir)
        }
    }

    private fun generate(
        key: String,
        jrePath: String,
        classpath: List<File>,
        mainClass: String,
        workDir: File
    ): File? {
        val java = File(jrePath, "bin/java")
        if (!java.isFile) return null
        cacheDir.mkdirs()
        workDir.mkdirs()

        val classList = File(workDir, "kryon.lst")
        val archive = File(cacheDir, "kryon-$key.jsa")
        val tmpArchive = File(cacheDir, "kryon-$key.jsa.tmp")
        val classPathValue = classpath.joinToString(File.pathSeparator) { it.absolutePath }

        return try {
            runCatching {
                val listRun = processRunner.run(
                    listOf(
                        java.absolutePath,
                        "-Xshare:off",
                        "-XX:DumpLoadedClassList=${classList.absolutePath}",
                        "-cp", classPathValue,
                        mainClass
                    ),
                    workDir
                )
                if (listRun.exitCode != 0 || !classList.isFile || classList.length() == 0L) {
                    return@runCatching null
                }

                val dumpRun = processRunner.run(
                    listOf(
                        java.absolutePath,
                        "-Xshare:dump",
                        "-XX:SharedClassListFile=${classList.absolutePath}",
                        "-XX:SharedArchiveFile=${tmpArchive.absolutePath}",
                        "-cp", classPathValue
                    ),
                    workDir
                )
                if (dumpRun.exitCode != 0 || !tmpArchive.isFile || tmpArchive.length() == 0L) {
                    return@runCatching null
                }
                if (!tmpArchive.renameTo(archive)) {
                    tmpArchive.copyTo(archive, overwrite = true)
                }
                archive.takeIf { it.isFile && it.length() > 0L }
            }.getOrNull()
        } finally {
            classList.delete()
            tmpArchive.delete()
        }
    }
}
