package com.kryon.launcher.core.runtime

import android.os.Build
import android.system.Os
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class InstalledJre(
    val majorVersion: Int,
    val rootDir: File,
    val libJliPath: String
)

data class RuntimePackPreset(
    val majorVersion: Int,
    val label: String,
    val archiveUrls: List<String>
)

class RuntimePackManager(
    private val runtimesRootDir: File,
    private val httpClient: OkHttpClient = defaultClient()
) {

    fun listInstalledJres(): List<InstalledJre> {
        if (!runtimesRootDir.exists()) return emptyList()
        return listOf(8, 17, 21).mapNotNull { major ->
            val dir = File(runtimesRootDir, "jre-$major")
            val jli = findLibJli(dir)
            if (dir.exists() && jli != null) {
                InstalledJre(majorVersion = major, rootDir = dir, libJliPath = jli.absolutePath)
            } else null
        }
    }

    fun findBestJre(requiredMajor: Int): InstalledJre? {
        val installed = listInstalledJres()
        return installed.find { it.majorVersion == requiredMajor }
            ?: installed.filter { it.majorVersion >= requiredMajor }.minByOrNull { it.majorVersion }
            ?: installed.maxByOrNull { it.majorVersion }
    }

    fun presetForDevice(requiredMajor: Int): RuntimePackPreset {
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        val pojArch = when {
            abi.startsWith("arm64") -> "arm64"
            abi.startsWith("armeabi") -> "arm"
            abi.startsWith("x86_64") -> "x86_64"
            else -> "arm64"
        }

        return when {
            requiredMajor <= 8 -> RuntimePackPreset(
                majorVersion = 8,
                label = "OpenJDK 8 ($pojArch)",
                archiveUrls = listOf(
                    "https://github.com/PojavLauncherTeam/android-openjdk-build-multiarch/releases/download/jre8-40df388/jre8-$pojArch-20220811-release.tar.xz"
                )
            )
            requiredMajor <= 17 -> RuntimePackPreset(
                majorVersion = 17,
                label = "OpenJDK 17 ($pojArch)",
                archiveUrls = listOf(
                    "https://github.com/PojavLauncherTeam/android-openjdk-build-multiarch/releases/download/jre17-ec28559/jre17-$pojArch-20210825-release.tar.xz"
                )
            )
            else -> RuntimePackPreset(
                majorVersion = 21,
                label = "OpenJDK 21 ($pojArch)",
                archiveUrls = listOf(
                    "https://raw.githubusercontent.com/ZalithLauncher/ZalithLauncher2/main/ZalithLauncher/src/main/assets/runtimes/jre-21/universal.tar.xz",
                    "https://raw.githubusercontent.com/ZalithLauncher/ZalithLauncher2/main/ZalithLauncher/src/main/assets/runtimes/jre-21/bin-$pojArch.tar.xz"
                )
            )
        }
    }

    suspend fun downloadAndInstallJre(
        preset: RuntimePackPreset,
        onStatus: (String) -> Unit = {}
    ): Result<InstalledJre> = withContext(Dispatchers.IO) {
        runCatching {
            runtimesRootDir.mkdirs()
            val targetDir = File(runtimesRootDir, "jre-${preset.majorVersion}")
            if (targetDir.exists()) targetDir.deleteRecursively()
            targetDir.mkdirs()

            preset.archiveUrls.forEachIndexed { index, url ->
                val archiveFile = File(runtimesRootDir, "jre-${preset.majorVersion}-part$index.tar.xz")
                onStatus("Downloading ${preset.label} (${index + 1}/${preset.archiveUrls.size})...")

                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "KryonLauncher/0.1.0")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Runtime download failed (HTTP ${response.code})")
                    }
                    val body = response.body?.byteStream() ?: error("Empty JRE stream")
                    archiveFile.outputStream().use { out -> body.copyTo(out) }
                }

                onStatus("Extracting ${preset.label} (${index + 1}/${preset.archiveUrls.size})...")
                archiveFile.inputStream().use { fis ->
                    extractTarXz(fis, targetDir)
                }
                archiveFile.delete()
            }

            val jli = findLibJli(targetDir)
                ?: error("Installed JRE archive did not contain libjli.so")
            InstalledJre(preset.majorVersion, targetDir, jli.absolutePath)
        }
    }

    suspend fun importLocalArchive(
        majorVersion: Int,
        fileName: String,
        stream: InputStream
    ): Result<InstalledJre> = withContext(Dispatchers.IO) {
        runCatching {
            val targetDir = File(runtimesRootDir, "jre-$majorVersion")
            if (targetDir.exists()) targetDir.deleteRecursively()
            targetDir.mkdirs()

            if (fileName.endsWith(".zip", ignoreCase = true)) {
                extractZip(stream, targetDir)
            } else {
                extractTarXz(stream, targetDir)
            }

            val jli = findLibJli(targetDir)
                ?: error("Archive does not contain libjli.so")
            InstalledJre(majorVersion, targetDir, jli.absolutePath)
        }
    }

    private fun extractTarXz(inputStream: InputStream, destDir: File) {
        val buffered = BufferedInputStream(inputStream)
        XZInputStream(buffered).use { xzIn ->
            TarArchiveInputStream(xzIn).use { tarIn ->
                val canonicalDest = destDir.canonicalPath
                var entry = tarIn.nextEntry
                while (entry != null) {
                    val outFile = File(destDir, entry.name)
                    if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                        throw SecurityException("Blocked unsafe tar entry: ${entry.name}")
                    }
                    when {
                        entry.isDirectory -> outFile.mkdirs()
                        entry.isSymbolicLink -> {
                            outFile.parentFile?.mkdirs()
                            runCatching { Os.symlink(entry.linkName, outFile.absolutePath) }
                        }
                        else -> {
                            outFile.parentFile?.mkdirs()
                            outFile.outputStream().use { out -> tarIn.copyTo(out) }
                            if ((entry.mode and 0b001_000_000) != 0) {
                                outFile.setExecutable(true, false)
                            }
                        }
                    }
                    entry = tarIn.nextEntry
                }
            }
        }
    }

    private fun extractZip(inputStream: InputStream, destDir: File) {
        val canonicalDest = destDir.canonicalPath
        ZipInputStream(BufferedInputStream(inputStream)).use { zipIn ->
            var entry = zipIn.nextEntry
            while (entry != null) {
                val outFile = File(destDir, entry.name)
                if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                    throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().use { out -> zipIn.copyTo(out) }
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }
    }

    private fun findLibJli(root: File): File? {
        if (!root.exists()) return null
        return root.walkTopDown().firstOrNull { it.isFile && it.name == "libjli.so" }
    }

    companion object {
        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
