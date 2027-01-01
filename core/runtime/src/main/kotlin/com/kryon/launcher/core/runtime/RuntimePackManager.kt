package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.KryonVersion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

data class InstalledJre(
    val majorVersion: Int,
    val fullVersion: String = majorVersion.toString(),
    val osArch: String = "",
    val rootDir: File,
    val libJliPath: String,
    val isJdk8Layout: Boolean = false
)

data class RuntimePackPreset(
    val majorVersion: Int,
    val label: String,
    val abi: String,
    val archiveUrls: List<String>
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

    @Volatile
    private var activeCall: Call? = null

    /** Aborts the in-flight HTTP request so Cancel takes effect without waiting for a read timeout. */
    fun cancelActiveDownload() {
        activeCall?.cancel()
    }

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
        onStatus: (String) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ): Result<InstalledJre> = withContext(Dispatchers.IO) {
        runCatching {
            DownloadCancellation.check(isCancelled)
            runtimesRootDir.mkdirs()
            ArchiveSecurity.ensureFreeSpace(runtimesRootDir, 180L * 1024L * 1024L)

            val stagingDir = File(runtimesRootDir, "jre-${preset.majorVersion}.staging")
            if (stagingDir.exists()) stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            val downloadedParts = mutableListOf<File>()
            try {
                preset.archiveUrls.forEachIndexed { index, url ->
                    DownloadCancellation.check(isCancelled)
                    val archiveFile = File(runtimesRootDir, "jre-${preset.majorVersion}-part$index.tar.xz.tmp")
                    downloadedParts.add(archiveFile)
                    onStatus("Downloading ${preset.label} (${index + 1}/${preset.archiveUrls.size})...")

                    // Mobile networks drop the connection mid-stream constantly; retry the
                    // whole part download (with backoff) before failing the JRE install.
                    // The pinned SHA-256 below is re-checked on every attempt, so a
                    // truncated retry can never be extracted.
                    com.kryon.launcher.core.model.NetworkRetry.retrying { attempt ->
                        DownloadCancellation.check(isCancelled)
                        val request = Request.Builder()
                            .url(url)
                            .header("User-Agent", USER_AGENT)
                            .build()

                        val call = httpClient.newCall(request)
                        activeCall = call
                        try {
                            DownloadCancellation.check(isCancelled)
                            call.execute().use { response ->
                                if (!response.isSuccessful) {
                                    // 429/5xx are transient and retried; 404 fails fast.
                                    throw if (response.code == 429 || response.code in 500..599) {
                                        java.io.IOException(
                                            "Runtime download failed (HTTP ${response.code}) for ${url.substringAfterLast('/')} (attempt $attempt)"
                                        )
                                    } else {
                                        IllegalStateException(
                                            "Runtime download failed (HTTP ${response.code}) for ${url.substringAfterLast('/')}"
                                        )
                                    }
                                }
                                val body = response.body ?: throw java.io.IOException("Empty JRE stream")
                                val totalBytes = body.contentLength()
                                val buf = ByteArray(65536)
                                var downloaded = 0L
                                var lastReportMs = 0L
                                body.byteStream().use { input ->
                                    archiveFile.outputStream().buffered(65536).use { out ->
                                        while (true) {
                                            DownloadCancellation.check(isCancelled)
                                            val read = input.read(buf)
                                            if (read < 0) break
                                            out.write(buf, 0, read)
                                            downloaded += read
                                            val now = System.currentTimeMillis()
                                            if (now - lastReportMs >= 400L) {
                                                lastReportMs = now
                                                val mb = "%.1f".format(downloaded / (1024.0 * 1024.0))
                                                val pct = if (totalBytes > 0L) " (${((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)}%)" else ""
                                                onStatus("Downloading ${preset.label} (${index + 1}/${preset.archiveUrls.size}): $mb MB$pct")
                                            }
                                        }
                                    }
                                }
                            }
                        } finally {
                            activeCall = null
                        }

                    // KRY-S2: the JRE is extracted and executed in-process, so every archive
                    // must match its pinned SHA-256 before extraction. The pin set covers all
                    // archives published at the pinned commit; an unknown or mismatched
                    // archive fails closed instead of running unverified native code.
                    val pinKey = url.substringAfter("/runtimes/", missingDelimiterValue = "")
                    val expectedSha256 = ARCHIVE_SHA256[pinKey]
                        ?: error(
                            "No pinned SHA-256 for runtime archive '$pinKey'. " +
                                "Refusing to download and execute unverified code."
                        )
                    val actualSha256 = ArchiveSecurity.sha256Hex(archiveFile)
                    if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                        // Truncated body from a flaky CDN: retry the download.
                        throw java.io.IOException(
                            "Runtime archive integrity check failed for $pinKey: " +
                                "expected $expectedSha256, got $actualSha256 (attempt $attempt). " +
                                "The archive was not extracted."
                        )
                    }
                    } // NetworkRetry.retrying (per-part download + SHA-256 gate)

                    DownloadCancellation.check(isCancelled)
                    onStatus("Extracting ${preset.label} (${index + 1}/${preset.archiveUrls.size})...")
                    archiveFile.inputStream().buffered(65536).use { fis ->
                        ArchiveSecurity.extractTarXzSafe(fis, stagingDir)
                    }
                    archiveFile.delete()
                }

                DownloadCancellation.check(isCancelled)
                postPrepareJre(stagingDir, engineDir, preset.abi)
                DownloadCancellation.check(isCancelled)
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
        /**
         * KRY-S2: the upstream tag (e.g. 2.9.2) is mutable; a moved or overwritten tag would
         * silently change the code we download and execute. Every runtime download therefore
         * goes through this immutable commit of ZalithLauncher2 (tag 2.9.2 resolved on
         * 2026-12-15). Upgrading runtimes means re-resolving the tag, re-computing the pins
         * in [ARCHIVE_SHA256], and updating this constant in one reviewed commit.
         */
        internal const val ZALITH_RUNTIMES_COMMIT = "ea0a8a64cc2127be605c49117eeb33fbaaf9a49b"

        internal const val ZALITH_RUNTIMES_BASE =
            "https://raw.githubusercontent.com/ZalithLauncher/ZalithLauncher2/$ZALITH_RUNTIMES_COMMIT/ZalithLauncher/src/main/assets/runtimes"

        private const val USER_AGENT = KryonVersion.USER_AGENT

        /**
         * KRY-S2: SHA-256 of every Zalith 2.9.2 runtime archive, computed from the immutable
         * commit [ZALITH_RUNTIMES_COMMIT] on 2026-12-15 (each file verified as a real xz
         * stream). Downloads are hashed before extraction; a mismatch or an unpinned archive
         * aborts the install instead of executing unverified code. `jre-25/bin-x86.tar.xz`
         * does not exist upstream (Java 25 is not published for 32-bit x86).
         */
        internal val ARCHIVE_SHA256 = mapOf(
            "jre-8/universal.tar.xz" to "514d75a012914d25d153579216d9210f32f91089a30d1fd1af23d33c62e1fe01",
            "jre-8/bin-arm64.tar.xz" to "49af1a4193d03d0b190e5e1992768046df1d02d5df258224ef02564d901010df",
            "jre-8/bin-arm.tar.xz" to "606c1deddbd13401e1a2da782ee2c0abd579beef74543054067eb1d34b755cdd",
            "jre-8/bin-x86.tar.xz" to "c97c82178ea86d487c9398a900742c2249dd81556208c83c2e4663ff4d79329b",
            "jre-8/bin-x86_64.tar.xz" to "0c63f9523db9b7e03b0fd3e13f9a3c62737b60e2fabf17ec005c199a734bf870",
            "jre-17/universal.tar.xz" to "8c82167918ee78e84ea9903245fc7bf3dbd340404b9e0c0fad9a2644666912a5",
            "jre-17/bin-arm64.tar.xz" to "4e987ad08352e170ec047a19cb32dba959c3de681687ec44d08d5a8f074326dd",
            "jre-17/bin-arm.tar.xz" to "77b1c8058b6b7a2b08a8e1d199cc41a864cfcce57be061df5a542d0831e9473d",
            "jre-17/bin-x86.tar.xz" to "36808cb750d244b12f572ffb49508e853e23ad143393f9b35c448c771f0c4743",
            "jre-17/bin-x86_64.tar.xz" to "fa55999abf2aacae10d067c8d0fdcbdb6cdc9c0750b77d3ac58a98a78fe629ba",
            "jre-21/universal.tar.xz" to "7ceefa93f4db3bd3b7019e60cd8bffa8e0a91eef1dedd317d8032682bdbbc1dd",
            "jre-21/bin-arm64.tar.xz" to "e303d71affaa3d6fa215588f75928534c5358a2cf3f201143991d06b95cd4d5b",
            "jre-21/bin-arm.tar.xz" to "0ecd1baea0e74aed67df7b7baa6435c5a9688075fa63e9d86873c80027080c41",
            "jre-21/bin-x86.tar.xz" to "02cab015d8fc7d97db63831e538c00859c9a2f9400d6237e381e5332f812f929",
            "jre-21/bin-x86_64.tar.xz" to "7c20f22f60dc5df59a36b1b16b7947b57f5862ddb614662113399623b967745e",
            "jre-25/universal.tar.xz" to "8e6471a849f73b4ece16191fab24b00a83d5ad34bcd65a34139811a8f0d541cb",
            "jre-25/bin-arm64.tar.xz" to "c64de04c6fc45ec381962c92ac4f72579e0818d2812cabe6f9920c5cb51dcfaf",
            "jre-25/bin-arm.tar.xz" to "4ae746946b8fba9640d28b8220995a1bf3bf3b1b9d87a234df0a17ab16455b12",
            "jre-25/bin-x86_64.tar.xz" to "0e3fe8d4970b2047e33ab8d355aba02d21d2c9508e0842f87a55beb8d15d17a2"
        )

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
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
