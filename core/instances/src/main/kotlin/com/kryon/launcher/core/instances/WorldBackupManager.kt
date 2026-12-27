package com.kryon.launcher.core.instances

import com.kryon.launcher.core.model.AtomicFileWriter
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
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

/**
 * What is inside a backup: every world, or one world by name.
 *
 * Stored as the first entry of the archive. Without it, a single-world backup could not be
 * told apart from an all-worlds one on restore — and the old code assumed all-worlds, which
 * for a single-world archive would have dropped one world's `level.dat` into `saves/` and
 * deleted every other world on the way.
 *
 * Written as two `key=value` lines with percent-encoded values rather than JSON: this file
 * must stay readable by any future version of the launcher and it must not need a parser
 * dependency to prove correctness, and a world name may contain anything the filesystem
 * allows.
 */
data class BackupManifest(
    val kind: String,
    val worldName: String? = null
) {
    fun encode(): String = buildString {
        append("kind=").append(URLEncoder.encode(kind, "UTF-8")).append('\n')
        worldName?.let { append("worldName=").append(URLEncoder.encode(it, "UTF-8")).append('\n') }
    }

    companion object {
        /** null when the text is not a manifest this version understands. */
        fun decode(text: String): BackupManifest? {
            val fields = text.lineSequence()
                .mapNotNull { line ->
                    val index = line.indexOf('=')
                    if (index <= 0) null
                    else line.substring(0, index) to line.substring(index + 1)
                }
                .toMap()
            val kind = fields["kind"]?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                ?: return null
            val worldName = fields["worldName"]
                ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                ?.takeIf { it.isNotBlank() }
            return BackupManifest(kind = kind, worldName = worldName)
        }
    }
}

class WorldBackupManager(private val instancesRootDir: File) {

    companion object {
        const val MAX_BACKUPS_PER_INSTANCE = 10
        const val BACKUPS_FOLDER = "backups"
        internal const val MANIFEST_ENTRY = "kryon-backup.json"
        internal const val BACKUP_KIND_ALL = "all-worlds"
        internal const val BACKUP_KIND_WORLD = "world"
        internal const val ALL_WORLDS_LABEL = "all-worlds"
    }

    private fun backupsDir(instanceId: String): File =
        File(File(instancesRootDir, instanceId), BACKUPS_FOLDER)

    private fun savesDir(instanceId: String): File =
        File(File(instancesRootDir, instanceId), "saves")

    /**
     * Backup file for [worldName] (single world) or all worlds (null). Returns null when
     * there is nothing to back up.
     *
     * Written to a temporary file first and only moved into `backups/` once the archive has
     * been read back and found non-empty. Before this, the zip was streamed straight to its
     * final name: a crash, a killed process or a full disk mid-write left a truncated `.zip`
     * that looked exactly like a real backup in the list — and restoring it replaced the live
     * world with half a world. A backup that cannot be verified is not a backup.
     */
    fun createBackup(instanceId: String, worldName: String? = null): File? {
        val single = worldName?.takeIf { it.isNotBlank() }
        val source = if (single == null) savesDir(instanceId) else File(savesDir(instanceId), single)
        if (!source.isDirectory) return null
        // An empty folder is not a backup: it would restore as "your worlds are gone".
        val files = source.walkTopDown().filter { it.isFile }.toList()
        if (files.isEmpty()) return null

        val stamp = System.currentTimeMillis()
        val label = single ?: ALL_WORLDS_LABEL
        val backups = backupsDir(instanceId).apply { mkdirs() }
        val target = File(backups, "${label}_$stamp.zip")
        val temp = File(backups, "${target.name}.tmp")
        try {
            ZipOutputStream(temp.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
                val manifest = BackupManifest(
                    kind = if (single == null) BACKUP_KIND_ALL else BACKUP_KIND_WORLD,
                    worldName = single
                )
                zip.write(manifest.encode().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                files.forEach { file ->
                    val entryName = file.toRelativeString(source).replace(File.separatorChar, '/')
                    zip.putNextEntry(ZipEntry(entryName))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            // Read the archive back before it is allowed to be called a backup.
            val entryCount = ZipFile(temp).use { zip ->
                var count = 0
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    if (!entries.nextElement().isDirectory) count++
                }
                count
            }
            if (entryCount < 2) { // manifest + at least one file
                temp.delete()
                return null
            }
            AtomicFileWriter.moveReplacing(temp, target)
        } catch (_: Exception) {
            runCatching { temp.delete() }
            return null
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
     *
     * - an all-worlds backup replaces `saves/`;
     * - a single-world backup replaces **only that world's folder**, so the player's other
     *   worlds survive (the old code replaced all of `saves/` with the one world's files).
     *
     * Extraction happens into a staging directory first, and the live folder is only touched
     * once extraction succeeded *and* produced at least one file. Without that guard an empty
     * or truncated archive would "restore" by deleting every world. Returns false with the
     * live saves untouched on any traversal attempt, IO error, empty archive or corrupt zip.
     */
    /** Last restore failure reason, for diagnostics (null after a success). */
    var lastRestoreError: String? = null

    fun restoreBackup(instanceId: String, backupFileName: String): Boolean {
        val baseDir = File(instancesRootDir, instanceId)
        val archive = File(backupsDir(instanceId), backupFileName)
        if (!archive.isFile) {
            lastRestoreError = "Backup file not found: $backupFileName"
            return false
        }
        // Reject path escapes in the file name itself: the archive must sit
        // directly inside the instance's backups folder.
        if (archive.canonicalFile.parentFile?.canonicalPath != backupsDir(instanceId).canonicalPath) {
            lastRestoreError = "Backup file is outside the backups folder"
            return false
        }

        val staging = File(baseDir, ".restore-staging")
        val saves = savesDir(instanceId)
        val old = File(baseDir, ".worlds-old")
        // The folder a failed restore has to put back. All-worlds restores park `saves/`;
        // a single-world restore parks `saves/<world>/` and leaves `saves/` in place, so
        // "did the live folder survive?" cannot decide the rollback on its own.
        var parked = saves
        var extracted = 0
        return try {
            staging.deleteRecursively()
            staging.mkdirs()
            val manifest = ZipFile(archive).use { zip ->
                val manifest = zip.getEntry(MANIFEST_ENTRY)?.let { entry ->
                    runCatching {
                        BackupManifest.decode(zip.getInputStream(entry).readBytes().decodeToString())
                    }.getOrNull()
                }
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    if (entry.name == MANIFEST_ENTRY) continue
                    // Canonical paths resolve ".." — an entry like
                    // "../escape.txt" lands outside staging and is rejected.
                    val dest = File(staging, entry.name).canonicalFile
                    if (!dest.path.startsWith(staging.canonicalPath + File.separator)) {
                        throw SecurityException("Zip entry escapes target: ${entry.name}")
                    }
                    dest.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        dest.outputStream().use { input.copyTo(it) }
                    }
                    extracted++
                }
                manifest
            }
            if (extracted == 0) {
                lastRestoreError = "Backup is empty — nothing was restored"
                staging.deleteRecursively()
                return false
            }

            // A single-world backup goes back into its own folder; everything else replaces
            // the whole saves folder. Zips written before the manifest existed are assumed
            // to be all-worlds, which is all this launcher ever created.
            val worldName = manifest
                ?.takeIf { it.kind == BACKUP_KIND_WORLD }
                ?.worldName
                ?.takeIf { it.isNotBlank() && !it.contains('/') && !it.contains('\\') && it != ".." }
            if (worldName != null) {
                val live = File(saves, worldName)
                parked = live
                old.deleteRecursively()
                if (live.exists() && !live.renameTo(old)) {
                    copyDirectory(live, old)
                    live.deleteRecursively()
                }
                live.parentFile?.mkdirs()
                if (!staging.renameTo(live)) {
                    copyDirectory(staging, live)
                    staging.deleteRecursively()
                }
            } else {
                if (saves.exists()) {
                    old.deleteRecursively()
                    if (!saves.renameTo(old)) {
                        copyDirectory(saves, old)
                        saves.deleteRecursively()
                    }
                }
                if (!staging.renameTo(saves)) {
                    copyDirectory(staging, saves)
                    staging.deleteRecursively()
                }
            }
            old.deleteRecursively()
            lastRestoreError = null
            true
        } catch (e: Exception) {
            lastRestoreError = "${e.javaClass.simpleName}: ${e.message}"
            runCatching { staging.deleteRecursively() }
            // Roll back if a live folder was moved aside but the swap failed. Without this a
            // single-world restore that failed mid-swap stranded the player's only copy in
            // `.worlds-old` (the old condition asked whether `saves/` still existed, which it
            // always does for a single world) — and the storage cleanup would later delete it.
            // "Restored" means the parked folder holds a real world again (level.dat); a
            // partially written one does not count, so the good copy stays put.
            if (old.exists() && !File(parked, "level.dat").isFile) runCatching { old.renameTo(parked) }
            false
        }
    }

    private fun copyDirectory(source: File, target: File) {
        target.mkdirs()
        source.walkTopDown().forEach { file ->
            val rel = file.toRelativeString(source)
            val dest = File(target, rel)
            if (file.isDirectory) {
                dest.mkdirs()
            } else {
                dest.parentFile?.mkdirs()
                file.inputStream().use { input -> dest.outputStream().use { input.copyTo(it) } }
            }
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
