package com.kryon.launcher.core.runtime

import android.os.Build
import android.os.Process
import java.io.File

data class JreReleaseInfo(
    val javaVersion: String,
    val majorVersion: Int,
    val osArch: String,
    val osName: String
)

object AbiUtils {

    private val JAVA_VERSION_REGEX = Regex("""JAVA_VERSION="([^"]+)"""")
    private val OS_ARCH_REGEX = Regex("""OS_ARCH="([^"]+)"""")
    private val OS_NAME_REGEX = Regex("""OS_NAME="([^"]+)"""")

    /**
     * Returns the exact ABI of the current Android process (matching native code & dlopen).
     */
    fun activeProcessAbi(): String {
        val is64 = Process.is64Bit()
        val candidates = if (is64) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS
        val primary = candidates.firstOrNull()
            ?: Build.SUPPORTED_ABIS.firstOrNull()
            ?: if (is64) "arm64-v8a" else "armeabi-v7a"
        return normalizeAbi(primary)
    }

    fun normalizeAbi(raw: String): String {
        val lower = raw.trim().lowercase()
        return when {
            lower == "arm64-v8a" || lower == "arm64" || lower == "aarch64" -> "arm64-v8a"
            lower == "armeabi-v7a" || lower == "armeabi" || lower == "arm" || lower == "arm32" || lower == "armv7l" -> "armeabi-v7a"
            lower == "x86_64" || lower == "amd64" -> "x86_64"
            lower == "x86" || lower == "i386" || lower == "i486" || lower == "i586" || lower == "i686" -> "x86"
            else -> lower
        }
    }

    fun zalithArchName(abi: String): String = when (normalizeAbi(abi)) {
        "arm64-v8a" -> "arm64"
        "armeabi-v7a" -> "arm"
        "x86_64" -> "x86_64"
        "x86" -> "x86"
        else -> throw IllegalArgumentException("Unsupported ABI: $abi")
    }

    fun jreArchSubdirs(abi: String): List<String> = when (normalizeAbi(abi)) {
        "arm64-v8a" -> listOf("aarch64", "arm64")
        "armeabi-v7a" -> listOf("arm", "aarch32")
        "x86_64" -> listOf("amd64", "x86_64")
        "x86" -> listOf("i386", "i486", "i586", "i686")
        else -> emptyList()
    }

    fun parseReleaseFile(releaseFile: File): JreReleaseInfo? {
        if (!releaseFile.isFile) return null
        val text = runCatching { releaseFile.readText() }.getOrNull() ?: return null
        val version = JAVA_VERSION_REGEX.find(text)?.groupValues?.get(1)?.trim() ?: return null
        val osArch = OS_ARCH_REGEX.find(text)?.groupValues?.get(1)?.trim().orEmpty()
        val osName = OS_NAME_REGEX.find(text)?.groupValues?.get(1)?.trim().orEmpty()
        val major = parseJavaMajor(version) ?: return null
        return JreReleaseInfo(
            javaVersion = version,
            majorVersion = major,
            osArch = osArch,
            osName = osName
        )
    }

    fun parseJavaMajor(javaVersion: String): Int? {
        val clean = javaVersion.trim().substringBefore('-').substringBefore('_').substringBefore('+')
        val parts = clean.split('.')
        val first = parts.firstOrNull()?.toIntOrNull() ?: return null
        return if (first == 1) {
            parts.getOrNull(1)?.toIntOrNull()
        } else {
            first
        }
    }

    fun readElfAbi(file: File): String? {
        if (!file.isFile || file.length() < 20L) return null
        val header = ByteArray(20)
        file.inputStream().use { input ->
            var offset = 0
            while (offset < header.size) {
                val read = input.read(header, offset, header.size - offset)
                if (read <= 0) return null
                offset += read
            }
        }
        if (header[0] != 0x7f.toByte() ||
            header[1] != 'E'.code.toByte() ||
            header[2] != 'L'.code.toByte() ||
            header[3] != 'F'.code.toByte()
        ) {
            return null
        }
        val isLittleEndian = header[5].toInt() == 1
        val machine = if (isLittleEndian) {
            (header[18].toInt() and 0xFF) or ((header[19].toInt() and 0xFF) shl 8)
        } else {
            ((header[18].toInt() and 0xFF) shl 8) or (header[19].toInt() and 0xFF)
        }
        return when (machine) {
            183 -> "arm64-v8a"   // EM_AARCH64
            40 -> "armeabi-v7a"  // EM_ARM
            62 -> "x86_64"       // EM_X86_64
            3 -> "x86"           // EM_386
            else -> "unknown-$machine"
        }
    }

    fun isAbiCompatible(
        osArch: String,
        elfAbi: String?,
        activeAbi: String
    ): Boolean {
        val normActive = normalizeAbi(activeAbi)
        if (osArch.isNotBlank() && normalizeAbi(osArch) != normActive) {
            return false
        }
        if (elfAbi != null && elfAbi != normActive) {
            return false
        }
        return elfAbi != null || osArch.isNotBlank()
    }
}
