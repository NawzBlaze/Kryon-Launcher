package com.kryon.launcher.core.model

import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Shared atomic file writer that writes to a sibling temporary file, optionally fsyncs,
 * and replaces [target] without a delete-before-rename data-loss window (KR-09).
 */
object AtomicFileWriter {
    fun writeText(target: File, content: String, fsync: Boolean = false) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp.${System.nanoTime()}")
        try {
            FileOutputStream(temp).use { fos ->
                fos.write(content.toByteArray(StandardCharsets.UTF_8))
                fos.flush()
                if (fsync) {
                    runCatching { fos.fd.sync() }
                }
            }
            moveReplacing(temp, target)
        } finally {
            if (temp.exists()) {
                temp.delete()
            }
        }
    }

    fun moveReplacing(temp: File, target: File) {
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: Throwable) {
            // Fallback for older Android/JVM environments where Files.move fails across mounts
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
            }
        }
    }
}
