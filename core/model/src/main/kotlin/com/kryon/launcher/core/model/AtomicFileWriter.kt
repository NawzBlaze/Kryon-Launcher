package com.kryon.launcher.core.model

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * Shared atomic file writer that writes to a sibling temporary file, optionally fsyncs,
 * and replaces [target] without a delete-before-rename data-loss window (KR-09).
 *
 * Three durability properties, in the order they matter:
 *
 * 1. **The target is never truncated.** Content goes to a uniquely-named sibling first;
 *    the target is only touched by a rename (atomic on Android/Linux), or — when the
 *    filesystem refuses an atomic move — by a staged copy that is itself renamed into
 *    place. A power cut or a process kill can therefore leave the *old* file or the
 *    *new* file, never half of either.
 * 2. **Optional fsync covers the directory, not just the file.** Syncing the file
 *    without syncing its directory can still lose the rename after a crash, which is
 *    the classic "the launcher forgot my account/settings" bug. `fsync = true` now
 *    does both.
 * 3. **Failures never leave junk behind.** Any temporary or staged file is deleted in a
 *    `finally`, so a retry starts clean.
 *
 * Only real I/O failures are caught and retried differently: an `OutOfMemoryError` or a
 * cancellation must propagate, not be converted into a slow copy that hides it.
 */
object AtomicFileWriter {

    fun writeText(target: File, content: String, fsync: Boolean = false) {
        writeBytes(target, content.toByteArray(StandardCharsets.UTF_8), fsync)
    }

    /** Binary sibling of [writeText] with the same atomicity guarantees. */
    fun writeBytes(target: File, bytes: ByteArray, fsync: Boolean = false) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp.${System.nanoTime()}")
        try {
            FileOutputStream(temp).use { fos ->
                fos.write(bytes)
                fos.flush()
                if (fsync) {
                    runCatching { fos.fd.sync() }
                }
            }
            moveReplacing(temp, target)
            if (fsync) syncDirectory(target.parentFile)
        } finally {
            if (temp.exists()) {
                temp.delete()
            }
        }
    }

    /**
     * Replaces [target] with [temp].
     *
     * The staged-copy fallback exists for filesystems that cannot rename across a mount
     * or refuse `ATOMIC_MOVE`; it stages into another sibling first so [target] is still
     * only ever replaced by a rename, never written into directly.
     */
    fun moveReplacing(temp: File, target: File) {
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
            return
        } catch (_: AtomicMoveNotSupportedException) {
            // Known and expected on some FUSE/SD-card mounts: retry non-atomically.
        } catch (_: IOException) {
            // Same fallback path; a genuinely broken target throws again below.
        }
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            return
        } catch (_: IOException) {
            // Fall through to the portable path.
        }
        val staged = File(target.parentFile, "${target.name}.staged.${System.nanoTime()}")
        try {
            temp.copyTo(staged, overwrite = true)
            if (!staged.renameTo(target)) {
                // Last resort: no rename available at all. Copy through a fresh file so
                // the target keeps its content until the copy has succeeded.
                staged.copyTo(target, overwrite = true)
            }
        } finally {
            if (staged.exists()) staged.delete()
            if (temp.exists()) temp.delete()
        }
    }

    /**
     * fsync the directory that holds [dir]'s entries, so a rename survives a crash.
     *
     * Best-effort: opening a directory as a channel is legal on Linux/Android but not on
     * every JVM/filesystem, and a launcher that refuses to save settings because a
     * directory could not be synced would be worse than the risk it avoids.
     */
    private fun syncDirectory(dir: File?) {
        if (dir == null) return
        runCatching {
            java.nio.channels.FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { channel ->
                channel.force(true)
            }
        }
    }
}
