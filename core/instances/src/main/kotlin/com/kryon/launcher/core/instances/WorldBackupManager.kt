package com.kryon.launcher.core.instances

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Kryon 1.0 wave 2 — world backups.
 *
 * Before this, the only way to protect a world was the manual ZIP export in
 * Settings, and restoring meant re-importing by hand. Backups now live in a
 * dedicated, per-instance folder, are timestamped, and restore in place —
 * with the safety properties the rest of the launcher already promises:
 *
 *  - zip entries are written with forward-slash relative paths and restore
 *    only inside the target instance directory (path-traversal entries
 *    such as `../../evil` are rejected, never extracted);
 *  - a restore first stages the extraction into a temporary sibling
 *    directory and only then swaps it into place, so a corrupt or hostile
 *    archive cannot half-destroy a live world;
 *  - backups are capped ([MAX_BACKUPS_PER_INSTANCE]) with oldest-first
 *    eviction, so a long-lived instance cannot fill the device.
 *
 * Pure JVM (java.util.zip only), unit-tested with temp directories.
 */
data class WorldBackupInfo(
    val fileName: String,
    val createdAtEpochMs: Long,
    val sizeBytes: Long
) {
    /** Human label, e.g. "all-worlds · 2026-12-23 18:42". */
    val displayName: String
        get() {
            val label = fileName.removeSuffix(".zip").substringBeforeLast('_', "").ifBlank { "backup" }
            val formatted = runCatching {
                java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(java.util.Date(createdAtEpochMs))
            }.getOrNull().orEmpty()
            return if (formatted.isBlank()) fileName.removeSuffix(".zip") else "$label · $formatted"
        }
}

class WorldBackupManager(private val instancesRootDir: File) {

    companion object {
        const val MAX_BACKUPS_PER_INSTANCE = 10
        const val BACKUPS_FOLDER = "backups"
    }

    private fun backupsDir(instanceId: String): File =
        File(File(instancesRootDir, instanceId), BACKUPS_FOLDER)

    private fun savesDir(instanceId: String): File =
        File(File(instancesRootDir, instanceId), "saves")

    /** Backup file for [worldName] (single world) or all worlds (null). Returns null when nothing to back up. */
    fun createBackup(instanceId: String, worldName: String? = null): File? {
        val source = if (worldName.isNullOrBlank()) {
            savesDir(instanceId)
        } else {
            File(savesDir(instanceId), worldName)
        }
        if (!source.isDirectory) return null
        val stamp = System.currentTimeMillis()
        val label = worldName?.takeIf { it.isNotBlank() } ?: "all-worlds"
        val target = File(backupsDir(instanceId), "${label}_$stamp.zip").apply { parentFile?.mkdirs() }
        ZipOutputStream(target.outputStream()).use { zip ->
            source.walkTopDown().filter { it.isFile }.forEach { file ->
                val entryName = source.toRelativeString(file).replace(File.separatorChar, '/')
                zip.putNextEntry(ZipEntry(entryName))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        evictOldest(instanceId)
        return target
    }

    fun listBackups(instanceId: String): List<WorldBackupInfo> {
        val dir = backupsDir(instanceId)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.extension.equals("zip", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { WorldBackupInfo(it.name, it.lastModified(), it.length()) }
            .orEmpty()
    }

    /**
     * Restore [backupFileName] into the instance's `saves/` folder.
     * Extracts to a staging dir first and only replaces `worlds/` on full
     * success. Returns false (leaving the live world untouched) on any
     * traversal attempt, IO error or corrupt archive.
     */
    fun restoreBackup(instanceId: String, backupFileName: String): Boolean {
        val archive = File(backupsDir(instanceId), backupFileName)
        if (!archive.isFile) return false
        // Reject path escapes in the file name itself.
        if (archive.canonicalFile.parentFile?.canonicalPath != backupsDir(instanceId).canonicalPath) {
            return false
        }
        val staging = File(File(instancesRootDir, instanceId), ".restore-staging").apply { deleteRecursively() }
        return try {
            staging.mkdirs()
            ZipFile(archive).use { zip ->
                for (entry in zip.entries()) {
                    if (entry.isDirectory) continue
                    val dest = File(staging, entry.name).canonicalFile
                    if (!dest.path.startsWith(staging.canonicalPath + File.separator)) {
                        staging.deleteRecursively()
                        return false // path traversal attempt — abort everything
                    }
                    dest.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        dest.outputStream().use { input.copyTo(it) }
                    }
                }
            }
            val live = savesDir(instanceId)
            val old = File(File(instancesRootDir, instanceId), ".worlds-old")
            if (live.exists()) {
                old.deleteRecursively()
                live.renameTo(old)
            }
            staging.renameTo(live)
            old.deleteRecursively()
            true
        } catch (e: Exception) {
            runCatching { staging.deleteRecursively() }
            // Roll back if the live world was moved aside but the swap failed.
            val old = File(File(instancesRootDir, instanceId), ".worlds-old")
            val live = savesDir(instanceId)
            if (old.exists() && !live.exists()) runCatching { old.renameTo(live) }
            false
        }
    }

    fun deleteBackup(instanceId: String, backupFileName: String): Boolean {
        val archive = File(backupsDir(instanceId), backupFileName)
        if (archive.canonicalFile.parentFile?.canonicalPath != backupsDir(instanceId).canonicalPath) {
            return false
        }
        return archive.isFile && archive.delete()
    }

    private fun evictOldest(instanceId: String) {
        val excess = listBackups(instanceId).drop(MAX_BACKUPS_PER_INSTANCE)
        excess.forEach { runCatching { File(backupsDir(instanceId), it.fileName).delete() } }
    }
}
