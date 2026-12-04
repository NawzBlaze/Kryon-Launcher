package com.kryon.launcher.core.runtime

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Turns a set of diagnostic files into one ZIP the user can share, without ever letting session
 * material leave the device.
 *
 * Everything here is plain JVM (no android.* imports) so the redaction and truncation rules are
 * covered by unit tests instead of being trusted. The Android side only decides *which* files to
 * hand over.
 */
object DiagnosticsArchive {

    /** A single file to place in the archive. */
    data class Source(
        /** Path inside the archive, e.g. "logs/latest_kryon.log". */
        val entryName: String,
        val file: File,
        /** True when the file is game/JVM output that may contain credentials. */
        val redact: Boolean = false,
        /**
         * Keep at most this many trailing lines. -1 means "whole file".
         *
         * The previous crash report kept only the last 60 lines, which is exactly why the reported
         * exit 6 could not be diagnosed. The default here is the whole file; tailing is opt-in and
         * only used for files that can grow without bound.
         */
        val maxLines: Int = -1
    )

    /** One entry actually written, so the caller can report what happened. */
    data class WrittenEntry(
        val entryName: String,
        val byteCount: Long,
        val originalByteCount: Long,
        val linesKept: Int,
        val truncated: Boolean,
        val redacted: Boolean
    )

    /** Files that were asked for but could not be included, with the reason. */
    data class Skipped(val entryName: String, val reason: String)

    data class Result(
        val zipFile: File,
        val entries: List<WrittenEntry>,
        val skipped: List<Skipped>
    )

    /**
     * Builds [zipFile] from [sources].
     *
     * Missing files are reported in [Result.skipped] rather than silently dropped, so a bug report
     * that says "hs_err.log not present" is distinguishable from "the tool never looked".
     */
    fun build(
        zipFile: File,
        sources: List<Source>,
        extraEntries: Map<String, String> = emptyMap()
    ): Result {
        val written = mutableListOf<WrittenEntry>()
        val skipped = mutableListOf<Skipped>()
        zipFile.parentFile?.mkdirs()

        ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
            for (source in sources) {
                if (!source.file.isFile) {
                    skipped += Skipped(source.entryName, "not present: ${source.file.absolutePath}")
                    continue
                }
                val originalBytes = source.file.length()
                val text = runCatching { source.file.readText() }.getOrNull()
                if (text == null) {
                    skipped += Skipped(source.entryName, "unreadable (permissions or encoding)")
                    continue
                }
                // Explicit Triple: `a to b to c` parses as ((a,b),c), which does not destructure
                // into three names and does not type-check against the redaction flag.
                val (body, linesKept, truncated) = when {
                    source.maxLines > 0 -> {
                        val all = text.lines()
                        if (all.size > source.maxLines) {
                            Triple(all.takeLast(source.maxLines).joinToString("\n"), source.maxLines, true)
                        } else {
                            Triple(text, all.size, false)
                        }
                    }
                    else -> Triple(text, text.lines().size, false)
                }
                val content = if (source.redact) LaunchArgsBuilder.redactCrashReport(body) else body
                val bytes = content.toByteArray()
                zip.putNextEntry(ZipEntry(source.entryName))
                zip.write(bytes)
                zip.closeEntry()
                written += WrittenEntry(
                    entryName = source.entryName,
                    byteCount = bytes.size.toLong(),
                    originalByteCount = originalBytes,
                    linesKept = linesKept,
                    truncated = truncated,
                    redacted = source.redact
                )
            }

            for ((name, body) in extraEntries) {
                val bytes = body.toByteArray()
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
                written += WrittenEntry(
                    entryName = name,
                    byteCount = bytes.size.toLong(),
                    originalByteCount = bytes.size.toLong(),
                    linesKept = body.lines().size,
                    truncated = false,
                    redacted = false
                )
            }

            // Manifest last: it is generated from what actually made it in.
            val manifest = buildString {
                appendLine("Kryon Launcher diagnostics archive")
                appendLine("GeneratedAtMs: ${System.currentTimeMillis()}")
                appendLine()
                appendLine("## Included")
                if (written.isEmpty()) appendLine("(nothing)")
                written.forEach {
                    appendLine(
                        "- ${it.entryName}: ${it.byteCount} bytes, ${it.linesKept} lines" +
                            (if (it.truncated) " (TAIL ONLY)" else "") +
                            (if (it.redacted) " (tokens redacted)" else "")
                    )
                }
                appendLine()
                appendLine("## Not included")
                if (skipped.isEmpty()) appendLine("(none)")
                skipped.forEach { appendLine("- ${it.entryName}: ${it.reason}") }
            }
            zip.putNextEntry(ZipEntry("MANIFEST.txt"))
            zip.write(manifest.toByteArray())
            zip.closeEntry()
        }

        return Result(zipFile, written, skipped)
    }

    /** Convenience for tests and for callers that want bytes rather than a File. */
    fun buildBytes(sources: List<Source>, extraEntries: Map<String, String> = emptyMap()): ByteArray {
        val tmp = File.createTempFile("kryon-diag", ".zip")
        return try {
            build(tmp, sources, extraEntries)
            tmp.readBytes()
        } finally {
            tmp.delete()
        }
    }

    /**
     * Descriptive name for the archive: package, version, timestamp. No usernames, no paths.
     */
    fun archiveFileName(packageName: String, versionName: String, epochMs: Long): String {
        val safePackage = packageName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val safeVersion = versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
            .format(java.util.Date(epochMs))
        return "kryon-diagnostics-${safePackage}-${safeVersion}-$stamp.zip"
    }

    /**
     * Cheap self-check used before sharing: a file that still contains a token, a password or an
     * email address must not be exported. Returns the reasons found (empty means clean).
     */
    fun secretsPresentIn(zipFile: File): List<String> {
        val problems = mutableListOf<String>()
        runCatching {
            java.util.zip.ZipFile(zipFile).use { zf ->
                zf.entries().asSequence().forEach { entry ->
                    if (entry.isDirectory) return@forEach
                    val text = zf.getInputStream(entry).bufferedReader().use { it.readText() }
                    if (LaunchArgsBuilder.containsSensitiveToken(text)) {
                        problems += "${entry.name}: credential-looking token"
                    }
                    EMAIL.find(text)?.let {
                        problems += "${entry.name}: email address '${it.value}'"
                    }
                }
            }
        }
        return problems
    }

    private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

    /** Unused helper kept for future stream-based callers. */
    @Suppress("unused")
    internal fun zipBytes(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
