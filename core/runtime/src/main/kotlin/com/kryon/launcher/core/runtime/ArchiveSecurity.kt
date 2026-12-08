package com.kryon.launcher.core.runtime

import android.system.Os
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Hardened archive extraction, path/symlink validation, ELF machine verification, and atomic swap utilities.
 */
object ArchiveSecurity {

    const val DEFAULT_MAX_ENTRIES = 25_000
    const val DEFAULT_MAX_TOTAL_BYTES = 1_024L * 1024L * 1024L // 1 GiB
    const val DEFAULT_MAX_ENTRY_BYTES = 256L * 1024L * 1024L  // 256 MiB

    fun ensureFreeSpace(dir: File, requiredBytes: Long) {
        val probe = generateSequence(dir) { it.parentFile }.firstOrNull { it.exists() } ?: return
        val usable = probe.usableSpace
        if (usable > 0L && usable < requiredBytes) {
            val needMb = requiredBytes / (1024L * 1024L)
            val availMb = usable / (1024L * 1024L)
            throw IOException("Insufficient storage space: need at least ${needMb} MB, only ${availMb} MB available.")
        }
    }

    fun resolveSafeEntry(destDir: File, entryName: String): File {
        val normalized = entryName.replace('\\', '/')
        if (normalized.isBlank() || normalized.indexOf('\u0000') >= 0) {
            throw SecurityException("Blocked invalid archive entry name: '$entryName'")
        }
        val canonicalDest = destDir.canonicalFile
        val outFile = File(canonicalDest, normalized)
        val canonicalOut = outFile.canonicalFile
        val destPrefix = canonicalDest.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        if (canonicalOut != canonicalDest && !canonicalOut.path.startsWith(destPrefix)) {
            throw SecurityException("Blocked unsafe archive path traversal: '$entryName'")
        }
        verifyNoEscapingAncestorSymlink(canonicalDest, outFile.parentFile)
        return outFile
    }

    fun resolveSafeSymlinkTarget(destDir: File, linkFile: File, linkTarget: String): File {
        if (linkTarget.isBlank() || linkTarget.indexOf('\u0000') >= 0 || linkTarget.startsWith("/")) {
            throw SecurityException("Blocked unsafe symlink target '$linkTarget' for '${linkFile.name}'")
        }
        val canonicalDest = destDir.canonicalFile
        val parent = linkFile.parentFile ?: canonicalDest
        val resolvedTarget = File(parent, linkTarget).canonicalFile
        val destPrefix = canonicalDest.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        if (resolvedTarget != canonicalDest && !resolvedTarget.path.startsWith(destPrefix)) {
            throw SecurityException("Blocked symlink escaping destination: '${linkFile.name}' -> '$linkTarget'")
        }
        return resolvedTarget
    }

    private fun verifyNoEscapingAncestorSymlink(canonicalDest: File, startDir: File?) {
        val destPrefix = canonicalDest.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
        var cursor: File? = startDir
        while (cursor != null && cursor != canonicalDest) {
            if (cursor.exists() && Files.isSymbolicLink(cursor.toPath())) {
                val target = cursor.canonicalFile
                if (target != canonicalDest && !target.path.startsWith(destPrefix)) {
                    throw SecurityException("Blocked archive write through escaping symlink directory: ${cursor.name}")
                }
            }
            cursor = cursor.parentFile
        }
    }

    fun copyBounded(
        input: InputStream,
        outFile: File,
        maxEntryBytes: Long,
        remainingBudget: Long
    ): Long {
        val buf = ByteArray(16 * 1024)
        var written = 0L
        outFile.outputStream().use { out ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                written += read
                if (written > maxEntryBytes) {
                    throw SecurityException("Archive entry '${outFile.name}' exceeds max entry size ($maxEntryBytes bytes)")
                }
                if (written > remainingBudget) {
                    throw SecurityException("Archive exceeds total uncompressed size limit")
                }
                out.write(buf, 0, read)
            }
        }
        return written
    }

    fun extractTarXzSafe(
        inputStream: InputStream,
        destDir: File,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
        maxEntryBytes: Long = DEFAULT_MAX_ENTRY_BYTES,
        createSymlink: (target: String, linkPath: String) -> Unit = { target, linkPath ->
            Os.symlink(target, linkPath)
        }
    ) {
        destDir.mkdirs()
        var entryCount = 0
        var totalBytes = 0L

        XZInputStream(BufferedInputStream(inputStream)).use { xzIn ->
            TarArchiveInputStream(xzIn).use { tarIn ->
                var entry = tarIn.nextEntry
                while (entry != null) {
                    entryCount++
                    if (entryCount > maxEntries) {
                        throw SecurityException("Archive exceeds maximum entry count ($maxEntries)")
                    }
                    val entryName = entry.name
                    val outFile = resolveSafeEntry(destDir, entryName)
                    when {
                        entry.isDirectory -> outFile.mkdirs()
                        entry.isSymbolicLink -> {
                            resolveSafeSymlinkTarget(destDir, outFile, entry.linkName)
                            outFile.parentFile?.mkdirs()
                            if (outFile.exists() || Files.isSymbolicLink(outFile.toPath())) {
                                outFile.delete()
                            }
                            createSymlink(entry.linkName, outFile.absolutePath)
                        }
                        entry.isLink -> {
                            // Hard links inside tar must also resolve inside destDir, and the
                            // copied bytes MUST be charged against the archive budget: otherwise
                            // one 256 MB file plus thousands of hard links writes unbounded data.
                            val targetFile = resolveSafeEntry(destDir, entry.linkName)
                            outFile.parentFile?.mkdirs()
                            if (targetFile.exists()) {
                                val written = targetFile.inputStream().use { input ->
                                    copyBounded(
                                        input = input,
                                        outFile = outFile,
                                        maxEntryBytes = maxEntryBytes,
                                        remainingBudget = maxTotalBytes - totalBytes
                                    )
                                }
                                totalBytes += written
                            }
                        }
                        else -> {
                            outFile.parentFile?.mkdirs()
                            if (outFile.exists() || Files.isSymbolicLink(outFile.toPath())) {
                                outFile.delete()
                            }
                            val written = copyBounded(
                                input = tarIn,
                                outFile = outFile,
                                maxEntryBytes = maxEntryBytes,
                                remainingBudget = maxTotalBytes - totalBytes
                            )
                            totalBytes += written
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

    fun extractZipSafe(
        inputStream: InputStream,
        destDir: File,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
        maxEntryBytes: Long = DEFAULT_MAX_ENTRY_BYTES,
        entryFilter: (String) -> Boolean = { true }
    ) {
        destDir.mkdirs()
        var entryCount = 0
        var totalBytes = 0L

        ZipInputStream(BufferedInputStream(inputStream)).use { zipIn ->
            var entry = zipIn.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > maxEntries) {
                    throw SecurityException("Zip exceeds maximum entry count ($maxEntries)")
                }
                if (!entry.isDirectory && entryFilter(entry.name)) {
                    val outFile = resolveSafeEntry(destDir, entry.name)
                    outFile.parentFile?.mkdirs()
                    if (outFile.exists()) outFile.delete()
                    val written = copyBounded(
                        input = zipIn,
                        outFile = outFile,
                        maxEntryBytes = maxEntryBytes,
                        remainingBudget = maxTotalBytes - totalBytes
                    )
                    totalBytes += written
                } else if (entry.isDirectory && entryFilter(entry.name)) {
                    val outDir = resolveSafeEntry(destDir, entry.name)
                    outDir.mkdirs()
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }
    }

    fun swapDirectoryAtomically(stagingDir: File, targetDir: File) {
        val backupDir = File(targetDir.parentFile, "${targetDir.name}.backup_${System.currentTimeMillis()}")
        if (targetDir.exists()) {
            if (!targetDir.renameTo(backupDir)) {
                throw IOException("Failed to move previous directory ${targetDir.name} aside for update")
            }
        }
        if (!stagingDir.renameTo(targetDir)) {
            if (backupDir.exists()) backupDir.renameTo(targetDir)
            throw IOException("Failed to move staged directory into ${targetDir.name}")
        }
        if (backupDir.exists()) {
            backupDir.deleteRecursively()
        }
    }

    fun sha1Hex(file: File): String = digestHex(file, "SHA-1")

    fun sha256Hex(file: File): String = digestHex(file, "SHA-256")

    private fun digestHex(file: File, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm)
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
