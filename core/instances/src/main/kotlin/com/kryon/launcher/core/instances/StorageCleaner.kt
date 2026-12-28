package com.kryon.launcher.core.instances

import java.io.File

/** What one cleanup pass reclaimed, and from where. */
data class CleanupReport(
    val freedBytes: Long = 0L,
    val deletedFiles: Int = 0,
    /** Bytes reclaimed per bucket, in the order they are reported to the player. */
    val perBucket: List<Pair<String, Long>> = emptyList()
) {
    val freedKb: Long get() = freedBytes / 1024
    val freedMb: Long get() = freedBytes / (1024 * 1024)

    /** One readable line, e.g. "Freed 42 MB — old backups (40 MB), crash dumps (2 MB)". */
    fun summary(): String {
        if (freedBytes <= 0) return "Already tidy — nothing to remove."
        val size = if (freedMb >= 1) {
            "$freedMb MB"
        } else {
            "${(freedKb.coerceAtLeast(1))} KB"
        }
        val detail = perBucket
            .filter { it.second > 0 }
            .joinToString(", ") { (label, bytes) ->
                "$label (${if (bytes >= 1024 * 1024) "${bytes / (1024 * 1024)} MB" else "${(bytes / 1024).coerceAtLeast(1)} KB"})"
            }
        val files = if (deletedFiles == 1) "1 file" else "$deletedFiles files"
        return if (detail.isBlank()) "Freed $size ($files)." else "Freed $size ($files) — $detail."
    }
}

/**
 * Removes the things a profile accumulates and nobody needs: old world backups, killed-JVM
 * `hs_err` dumps, crash logs, rotated Minecraft logs and leftovers from an interrupted restore.
 *
 * Why this exists (2026-12): a modded phone profile quietly grows to a couple of gigabytes, and
 * the launcher showed no size anywhere. The list of victims is deliberately short and boring,
 * because the only thing worse than a full disk is a "cleanup" that removes something the
 * player cared about:
 *
 * | Removed | Kept |
 * |---|---|
 * | backups beyond the newest [DEFAULT_KEEP_BACKUPS] | the newest backups, always |
 * | `hs_err*.log` JVM crash dumps | — (the next crash writes a fresh one) |
 * | `crash-reports/` beyond the newest [DEFAULT_KEEP_CRASH_REPORTS] | newest crash reports |
 * | rotated `logs` archives (`.gz`) beyond the newest [DEFAULT_KEEP_LOGS] | newest archive + the live log |
 * | `.restore-staging/`, `*.tmp` | — (interrupted-restore leftovers) |
| `.worlds-old/` — only once every world parked in it is back with its `level.dat` | the parked copy, while its world is missing from `saves/` (it may be the only copy) |
 *
 * **Never touched**: `saves/`, `mods/`, `config/`, `resourcepacks/`, `shaderpacks/`,
 * `datapacks/`, `kryon.json`. Those are the profile.
 *
 * Pure JVM, unit-tested against temp directories.
 */
class StorageCleaner(private val instancesRootDir: File) {

    /** Bytes + file count for one kind of thing that was removed. */
    private data class Freed(val bytes: Long = 0L, val files: Int = 0) {
        operator fun plus(other: Freed) = Freed(bytes + other.bytes, files + other.files)
    }

    companion object {
        /**
         * Backups kept by a cleanup run. It used to be 2 while the backup manager itself keeps
         * 10, so one tap on "Free up space" could delete eight restorable worlds. Five keeps the
         * button useful without making it a data-loss trap.
         */
        const val DEFAULT_KEEP_BACKUPS = 5
        const val DEFAULT_KEEP_CRASH_REPORTS = 2
        const val DEFAULT_KEEP_LOGS = 1
        const val BACKUPS_FOLDER = WorldBackupManager.BACKUPS_FOLDER
        internal const val STAGING_FOLDER = ".restore-staging"
        internal const val OLD_WORLDS_FOLDER = ".worlds-old"
    }

    /**
     * Clean one profile. The instance id is validated the same way [InstanceManager] does it,
     * so a tampered id cannot turn this into a device-wide delete.
     */
    fun clean(
        instanceId: String,
        keepBackups: Int = DEFAULT_KEEP_BACKUPS,
        keepCrashReports: Int = DEFAULT_KEEP_CRASH_REPORTS,
        keepLogs: Int = DEFAULT_KEEP_LOGS
    ): CleanupReport {
        if (!isValidId(instanceId)) return CleanupReport()
        val instanceDir = File(instancesRootDir, instanceId)
        if (!instanceDir.isDirectory) return CleanupReport()

        val backups = File(instanceDir, BACKUPS_FOLDER)
        val buckets = listOf(
            "old backups" to trimNewest(backups, keepBackups, "zip"),
            "broken backups" to deleteMatching(backups) { it.endsWith(".tmp") },
            "crash dumps" to deleteMatching(instanceDir) { name ->
                name.startsWith("hs_err") && name.endsWith(".log")
            },
            "crash reports" to trimNewest(File(instanceDir, "crash-reports"), keepCrashReports, null),
            "old logs" to trimNewest(File(instanceDir, "logs"), keepLogs, "gz"),
            "restore leftovers" to (
                deleteTree(File(instanceDir, STAGING_FOLDER)) +
                    deleteParkedWorlds(instanceDir)
                )
        ).filter { it.second.bytes > 0 }

        return CleanupReport(
            freedBytes = buckets.sumOf { it.second.bytes },
            deletedFiles = buckets.sumOf { it.second.files },
            perBucket = buckets.map { it.first to it.second.bytes }
        )
    }

    private fun isValidId(id: String): Boolean =
        id.isNotBlank() && id == File(id).name && id != "." && id != ".."

    /** Deletes all but the [keep] newest `*.ext` files (every file when [extension] is null). */
    private fun trimNewest(dir: File, keep: Int, extension: String?): Freed {
        if (!dir.isDirectory) return Freed()
        val files = dir.listFiles()
            ?.filter { it.isFile && (extension == null || it.extension.equals(extension, ignoreCase = true)) }
            ?.sortedByDescending { it.lastModified() }
            ?: return Freed()
        return files.drop(keep.coerceAtLeast(0)).fold(Freed()) { acc, file -> acc + delete(file) }
    }

    private fun deleteMatching(dir: File, predicate: (String) -> Boolean): Freed {
        if (!dir.isDirectory) return Freed()
        return dir.listFiles()
            ?.filter { it.isFile && predicate(it.name) }
            ?.fold(Freed()) { acc, file -> acc + delete(file) }
            ?: Freed()
    }

    /**
     * `.worlds-old` is a restore's parking space: the live folder is moved there, the archive
     * is unpacked into its place, and the parking space is deleted on the way out. If it is
     * still there afterwards, the restore did not finish — so it can hold the player's only
     * copy of a world. It is removed only when every world parked in it is back under
     * `saves/` with its `level.dat` intact.
     */
    private fun deleteParkedWorlds(instanceDir: File): Freed {
        val old = File(instanceDir, OLD_WORLDS_FOLDER)
        if (!old.exists()) return Freed()
        val saves = File(instanceDir, "saves")
        val parked = old.listFiles()?.filter { it.isDirectory }.orEmpty()
        val allBack = parked.all { File(File(saves, it.name), "level.dat").isFile }
        return if (allBack) deleteTree(old) else Freed()
    }

    private fun deleteTree(dir: File): Freed {
        if (!dir.exists()) return Freed()
        val bytes = sizeOf(dir)
        val files = countFiles(dir)
        return if (runCatching { dir.deleteRecursively() }.getOrDefault(false)) Freed(bytes, files) else Freed()
    }

    private fun delete(file: File): Freed {
        val bytes = file.length()
        return if (runCatching { file.delete() }.getOrDefault(false)) Freed(bytes, 1) else Freed()
    }

    private fun sizeOf(dir: File): Long =
        if (dir.isFile) dir.length() else dir.listFiles()?.sumOf { sizeOf(it) } ?: 0L

    private fun countFiles(dir: File): Int =
        if (dir.isFile) 1 else dir.listFiles()?.sumOf { countFiles(it) } ?: 0
}
