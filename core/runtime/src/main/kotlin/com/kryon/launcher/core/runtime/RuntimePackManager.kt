package com.kryon.launcher.core.runtime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class InstalledJre(
    val majorVersion: Int,
    val fullVersion: String = majorVersion.toString(),
    val osArch: String = "",
    val rootDir: File,
    val libJliPath: String,
    val isJdk8Layout: Boolean = false
)

/**
 * A Java runtime to download.
 *
 * [archiveSha256] is a pinned digest for each entry of [archiveUrls], or null when no digest is
 * known for that archive. A runtime is executed by the launcher, so an archive that arrives over
 * plain HTTPS from a mutable branch ref cannot be trusted on transport alone: without a digest a
 * tampered or truncated download is unpacked and run. When a digest is present it is enforced and
 * a mismatch is a hard failure; see [RuntimePackManager.verifyArchiveDigest].
 */
data class RuntimePackPreset(
    val majorVersion: Int,
    val label: String,
    val abi: String,
    val archiveUrls: List<String>,
    val archiveSha256: List<String?> = emptyList()
)

/** Mirrors the launcher's runtime fallback rules so readiness indicators cannot overstate support. */
object JavaRuntimeCompatibility {
    fun isMajorCompatible(installedMajor: Int, requiredMajor: Int): Boolean = when (requiredMajor) {
        in Int.MIN_VALUE..8 -> installedMajor == 8
        in 9..17 -> installedMajor == requiredMajor || installedMajor == 17
        in 18..21 -> installedMajor == requiredMajor || installedMajor == 21
        else -> installedMajor >= requiredMajor
    }
}

class RuntimePackManager(
    private val runtimesRootDir: File,
    private val httpClient: OkHttpClient = defaultClient(),
    private val activeAbiProvider: () -> String = { AbiUtils.activeProcessAbi() }
) {

    fun listInstalledJres(): List<InstalledJre> {
        if (!runtimesRootDir.exists()) return emptyList()
        val activeAbi = activeAbiProvider()
        return runtimesRootDir.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("jre-") && !it.name.contains(".staging") && !it.name.contains(".backup") }
            ?.mapNotNull { dir -> inspectJreDirectory(dir, activeAbi).getOrNull() }
            ?.sortedBy { it.majorVersion }
            .orEmpty()
    }

    /**
     * Selects a verified, ABI-compatible JRE satisfying [requiredMajor].
     * Never falls back to an older incompatible Java major.
     */
    fun findBestJre(requiredMajor: Int): InstalledJre? {
        val compatible = listInstalledJres()
            .filter { JavaRuntimeCompatibility.isMajorCompatible(it.majorVersion, requiredMajor) }
        return when (requiredMajor) {
            in Int.MIN_VALUE..8 -> compatible.firstOrNull()
            in 9..17 -> compatible.firstOrNull { it.majorVersion == requiredMajor }
                ?: compatible.firstOrNull { it.majorVersion == 17 }
            in 18..21 -> compatible.firstOrNull { it.majorVersion == requiredMajor }
                ?: compatible.firstOrNull { it.majorVersion == 21 }
            else -> compatible.firstOrNull { it.majorVersion == requiredMajor }
                ?: compatible.minByOrNull { it.majorVersion }
        }
    }

    fun presetForDevice(requiredMajor: Int): RuntimePackPreset {
        val activeAbi = activeAbiProvider()
        val targetMajor = resolvePresetMajor(requiredMajor)
        val arch = AbiUtils.zalithArchName(activeAbi)

        if (targetMajor == 25 && arch == "x86") {
            throw IllegalStateException("Java 25 is not available for 32-bit x86 in the Zalith 2.9 runtime repository.")
        }

        val base = "$ZALITH_RUNTIMES_BASE/jre-$targetMajor"
        return RuntimePackPreset(
            majorVersion = targetMajor,
            label = "OpenJDK $targetMajor ($activeAbi)",
            abi = activeAbi,
            archiveUrls = listOf(
                "$base/universal.tar.xz",
                "$base/bin-$arch.tar.xz"
            )
        )
    }

    suspend fun downloadAndInstallJre(
        preset: RuntimePackPreset,
        engineDir: File? = null,
        onStatus: (String) -> Unit = {}
    ): Result<InstalledJre> = withContext(Dispatchers.IO) {
        runCatching {
            runtimesRootDir.mkdirs()
            ArchiveSecurity.ensureFreeSpace(runtimesRootDir, 180L * 1024L * 1024L)

            val stagingDir = File(runtimesRootDir, "jre-${preset.majorVersion}.staging")
            if (stagingDir.exists()) stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            val downloadedParts = mutableListOf<File>()
            try {
                preset.archiveUrls.forEachIndexed { index, url ->
                    val archiveFile = File(runtimesRootDir, "jre-${preset.majorVersion}-part$index.tar.xz.tmp")
                    downloadedParts.add(archiveFile)
                    onStatus("Downloading ${preset.label} (${index + 1}/${preset.archiveUrls.size})...")

                    val request = Request.Builder()
                        .url(url)
                        .header("User-Agent", USER_AGENT)
                        .build()

                    httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            error("Runtime download failed (HTTP ${response.code}) for ${url.substringAfterLast('/')}")
                        }
                        val body = response.body?.byteStream() ?: error("Empty JRE stream")
                        // A runtime archive is hundreds of MB; refuse an obviously wrong or
                        // unbounded response before it fills the device.
                        val declaredLength = response.body?.contentLength() ?: -1L
                        if (declaredLength > MAX_RUNTIME_ARCHIVE_BYTES) {
                            error(
                                "Runtime archive for ${preset.label} is ${declaredLength / (1024 * 1024)} MB, " +
                                    "above the ${MAX_RUNTIME_ARCHIVE_BYTES / (1024 * 1024)} MB limit."
                            )
                        }
                        var total = 0L
                        archiveFile.outputStream().use { out ->
                            val buffer = ByteArray(256 * 1024)
                            while (true) {
                                val read = body.read(buffer)
                                if (read < 0) break
                                total += read
                                if (total > MAX_RUNTIME_ARCHIVE_BYTES) {
                                    error("Runtime archive for ${preset.label} exceeded the download size limit.")
                                }
                                out.write(buffer, 0, read)
                            }
                        }
                    }

                    // Fail before unpacking if the bytes are not the pinned package.
                    val expectedSha = preset.archiveSha256.getOrNull(index)
                    verifyArchiveDigest(archiveFile, expectedSha)

                    onStatus("Extracting ${preset.label} (${index + 1}/${preset.archiveUrls.size})...")
                    archiveFile.inputStream().use { fis ->
                        ArchiveSecurity.extractTarXzSafe(fis, stagingDir)
                    }
                    archiveFile.delete()
                }

                postPrepareJre(stagingDir, engineDir, preset.abi)
                val verified = inspectJreDirectory(stagingDir, preset.abi).getOrThrow()
                val finalDir = File(runtimesRootDir, "jre-${verified.majorVersion}")
                ArchiveSecurity.swapDirectoryAtomically(stagingDir, finalDir)
                inspectJreDirectory(finalDir, preset.abi).getOrThrow()
            } finally {
                downloadedParts.forEach { if (it.exists()) it.delete() }
                if (stagingDir.exists()) stagingDir.deleteRecursively()
            }
        }
    }

    suspend fun importLocalArchive(
        fileName: String,
        stream: java.io.InputStream,
        engineDir: File? = null
    ): Result<InstalledJre> = withContext(Dispatchers.IO) {
        runCatching {
            runtimesRootDir.mkdirs()
            ArchiveSecurity.ensureFreeSpace(runtimesRootDir, 180L * 1024L * 1024L)

            val stagingDir = File(runtimesRootDir, "jre-import-${System.currentTimeMillis()}.staging")
            stagingDir.mkdirs()
            try {
                stream.use { input ->
                    when {
                        fileName.endsWith(".zip", ignoreCase = true) ->
                            ArchiveSecurity.extractZipSafe(input, stagingDir)
                        fileName.endsWith(".tar.xz", ignoreCase = true) ||
                            fileName.endsWith(".txz", ignoreCase = true) ->
                            ArchiveSecurity.extractTarXzSafe(input, stagingDir)
                        else -> {
                            // Try tar.xz by default for extensionless content URIs
                            ArchiveSecurity.extractTarXzSafe(input, stagingDir)
                        }
                    }
                }

                // Handle archives that wrap everything in a single top-level directory (e.g. jdk-21.0.5/)
                val effectiveRoot = unwrapSingleRootDir(stagingDir)
                val activeAbi = activeAbiProvider()
                postPrepareJre(effectiveRoot, engineDir, activeAbi)

                val verified = inspectJreDirectory(effectiveRoot, activeAbi).getOrThrow()
                val finalDir = File(runtimesRootDir, "jre-${verified.majorVersion}")
                if (effectiveRoot != stagingDir) {
                    val tempMoved = File(runtimesRootDir, "jre-${verified.majorVersion}.staging_unwrapped")
                    if (tempMoved.exists()) tempMoved.deleteRecursively()
                    if (!effectiveRoot.renameTo(tempMoved)) {
                        effectiveRoot.copyRecursively(tempMoved, overwrite = true)
                    }
                    stagingDir.deleteRecursively()
                    ArchiveSecurity.swapDirectoryAtomically(tempMoved, finalDir)
                } else {
                    ArchiveSecurity.swapDirectoryAtomically(stagingDir, finalDir)
                }
                inspectJreDirectory(finalDir, activeAbi).getOrThrow()
            } finally {
                if (stagingDir.exists()) stagingDir.deleteRecursively()
            }
        }
    }

    /**
     * Checks a downloaded runtime archive against its pinned SHA-256.
     *
     * Returns normally when [expectedSha256] is null (no digest is pinned for that archive yet),
     * so the launcher keeps working, but a digest that *is* known is always enforced.
     */
    internal fun inspectJreDirectory(root: File, activeAbi: String): Result<InstalledJre> = runCatching {
        if (!root.exists()) error("Runtime directory does not exist.")
        val releaseFile = File(root, "release")
        val releaseInfo = AbiUtils.parseReleaseFile(releaseFile)
            ?: error("Missing or invalid 'release' file in JRE (cannot verify Java version & architecture).")

        val jli = findLibFile(root, "libjli.so")
            ?: error("JRE archive does not contain libjli.so.")
        val jvm = findLibFile(root, "libjvm.so")
            ?: error("JRE archive does not contain libjvm.so.")
        val javaLauncher = findJavaLauncher(root)
            ?: error("JRE archive does not contain bin/java (or jre/bin/java).")

        val jliAbi = AbiUtils.readElfAbi(jli)
        val jvmAbi = AbiUtils.readElfAbi(jvm)
        val javaAbi = AbiUtils.readElfAbi(javaLauncher)
        if (!AbiUtils.isAbiCompatible(releaseInfo.osArch, jliAbi, activeAbi) ||
            (jvmAbi != null && jvmAbi != AbiUtils.normalizeAbi(activeAbi)) ||
            javaAbi != AbiUtils.normalizeAbi(activeAbi)
        ) {
            error(
                "Incompatible JRE architecture: archive is ${releaseInfo.osArch.ifBlank { jliAbi ?: "unknown" }} " +
                    "(libjli ELF: ${jliAbi ?: "unknown"}, bin/java ELF: ${javaAbi ?: "unknown"}), " +
                    "but device process requires $activeAbi."
            )
        }

        val isJdk8 = File(root, "jre").isDirectory && File(root, "bin/javac").isFile
        InstalledJre(
            majorVersion = releaseInfo.majorVersion,
            fullVersion = releaseInfo.javaVersion,
            osArch = releaseInfo.osArch.ifBlank { activeAbi },
            rootDir = root,
            libJliPath = jli.absolutePath,
            isJdk8Layout = isJdk8
        )
    }

    internal fun postPrepareJre(jreRoot: File, engineDir: File?, activeAbi: String) {
        val isJdk8 = File(jreRoot, "jre").isDirectory
        val libBase = if (isJdk8) File(jreRoot, "jre/lib") else File(jreRoot, "lib")
        val archSubdir = AbiUtils.jreArchSubdirs(activeAbi)
            .map { File(libBase, it) }
            .firstOrNull { it.isDirectory }
            ?: libBase

        val ft6 = File(archSubdir, "libfreetype.so.6")
        val ft = File(archSubdir, "libfreetype.so")
        if (ft6.isFile && (!ft.exists() || ft.length() != ft6.length())) {
            ft6.copyTo(ft, overwrite = true)
        }

        // ZIP imports commonly lose mode bits. Only restore execution on the Java launcher
        // JLI receives as argv[0], and on the JRE's process helper; do not chmod arbitrary files.
        listOf(jreRoot, File(jreRoot, "bin"), File(jreRoot, "jre"), File(jreRoot, "jre/bin"))
            .filter { it.exists() && it.isDirectory }
            .forEach { directory ->
                if (!directory.canExecute() && !directory.setExecutable(true, true)) {
                    error("Cannot make JRE directory traversable: ${directory.absolutePath}")
                }
            }
        val javaLaunchers = listOf(File(jreRoot, "bin/java"), File(jreRoot, "jre/bin/java"))
            .filter { it.isFile }
        javaLaunchers.forEach { launcher ->
            if (!launcher.canExecute() && !launcher.setExecutable(true, true)) {
                error("Cannot restore executable permission for ${launcher.absolutePath}")
            }
        }
        listOf(File(jreRoot, "lib/jspawnhelper"), File(jreRoot, "jre/lib/jspawnhelper")).forEach { helper ->
            if (helper.isFile && !helper.canExecute() && !helper.setExecutable(true, true)) {
                error("Cannot restore executable permission for ${helper.absolutePath}")
            }
        }

        if (engineDir != null && engineDir.isDirectory) {
            listOf("libawt_xawt.so", "libjsound.so").forEach { libName ->
                val src = File(engineDir, libName)
                if (src.isFile) {
                    val dst = File(archSubdir, libName)
                    src.copyTo(dst, overwrite = true)
                    dst.setExecutable(true, false)
                }
            }
        }

        val unpack200 = engineDir?.let { File(it, "libunpack200.so") }?.takeIf { it.isFile }
        val packFiles = jreRoot.walkTopDown().filter { it.isFile && it.name.endsWith(".pack") }.toList()
        if (packFiles.isNotEmpty()) {
            if (unpack200 == null) {
                error("Java 8 archive contains .pack files, but libunpack200.so is missing.")
            }
            packFiles.forEach { packFile ->
                val outJar = File(packFile.absolutePath.removeSuffix(".pack"))
                val proc = ProcessBuilder(unpack200.absolutePath, "-r", packFile.absolutePath, outJar.absolutePath)
                    .directory(engineDir)
                    .redirectErrorStream(true)
                    .start()
                val exit = proc.waitFor()
                if (exit != 0 || !outJar.isFile) {
                    error("libunpack200.so failed (exit=$exit) for ${packFile.name}")
                }
            }
        }
    }

    private fun unwrapSingleRootDir(stagingDir: File): File {
        if (File(stagingDir, "release").isFile) return stagingDir
        val children = stagingDir.listFiles().orEmpty()
        if (children.size == 1 && children[0].isDirectory && File(children[0], "release").isFile) {
            return children[0]
        }
        return stagingDir
    }

    internal fun findJavaLauncher(root: File): File? = listOf(
        File(root, "bin/java"),
        File(root, "jre/bin/java")
    ).firstOrNull { it.isFile }

    private fun findLibFile(root: File, name: String): File? {
        if (!root.exists()) return null
        return root.walkTopDown().firstOrNull { it.isFile && it.name == name }
    }

    companion object {
        private const val ZALITH_RUNTIMES_BASE =
            "https://raw.githubusercontent.com/ZalithLauncher/ZalithLauncher2/2.9/ZalithLauncher/src/main/assets/runtimes"
        private const val USER_AGENT = "KryonLauncher/0.6.0"

        /**
         * Enforces the pinned SHA-256 for one downloaded archive, if one is known.
         *
         * Returns normally when [expectedSha256] is null (no digest is pinned for that archive yet),
         * so the launcher keeps working, but a digest that *is* known is always enforced.
         */
        internal fun verifyArchiveDigest(archive: File, expectedSha256: String?) {
            if (expectedSha256.isNullOrBlank()) return
            val actual = sha256Hex(archive)
            if (!actual.equals(expectedSha256, ignoreCase = true)) {
                error(
                    "Runtime archive ${archive.name} failed integrity verification " +
                        "(expected SHA-256 $expectedSha256, got $actual). The download was corrupted or " +
                        "tampered with; it was not installed."
                )
            }
        }

        /** Upper bound for one runtime archive part; real parts are ~60-120 MB. */
        internal fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        internal const val MAX_RUNTIME_ARCHIVE_BYTES = 1024L * 1024L * 1024L

        fun resolvePresetMajor(requiredMajor: Int): Int {
            require(requiredMajor <= 25) {
                "No bundled Java runtime preset is available for required Java $requiredMajor (maximum bundled major is 25)."
            }
            return when {
                requiredMajor <= 8 -> 8
                requiredMajor <= 17 -> 17
                requiredMajor <= 21 -> 21
                else -> 25
            }
        }

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
