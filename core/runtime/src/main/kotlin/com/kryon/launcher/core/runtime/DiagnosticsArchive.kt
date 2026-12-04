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

    /**
     * Removes anything path-shaped from a human-readable reason string.
     *
     * Skipped reasons end up in `MANIFEST.txt`, which the user is asked to share. An absolute path
     * discloses the device's app-private directory layout and, in an instance path, the name the
     * user gave their instance. Every reason is passed through this before it is declared, so a
     * new reason cannot reintroduce a leak by accident.
     *
     * Deliberately conservative: it does not try to be clever about what "counts" as a path. A
     * token containing a path separator is replaced, which keeps the surrounding sentence readable.
     */
    /**
     * Builds a [Skipped] with its reason already scrubbed, so no call site has to remember to.
     */
    private fun skippedEntry(entryName: String, reason: String): Skipped =
        Skipped(entryName, redactReason(reason))

    fun redactReason(reason: String): String {
        if (reason.isBlank()) return reason
        return reason.split(' ').joinToString(" ") { token ->
            if (token.contains('/') || token.contains('\\')) "<path>" else token
        }
    }


    /**
     * Byte budget for one archive.
     *
     * A game log is the whole point of this feature, so the default is generous - but "no
     * truncation" cannot mean "no limit": a runaway mod can write hundreds of megabytes, and
     * `readText()` on that either throws OutOfMemoryError (which `runCatching` does *not* catch,
     * because it is an Error, not an Exception - so the export would take the launcher down with
     * it) or produces a ZIP that cannot be shared. These caps are applied to the file *length*
     * before reading, so the allocation never happens in the first place.
     */
    object Budget {
        /** Largest single file that will be read into memory, compressed into the archive. */
        const val MAX_ENTRY_BYTES = 16L * 1024L * 1024L
        /** Largest combined set of entries. */
        const val MAX_TOTAL_BYTES = 48L * 1024L * 1024L
        /** When an entry is over budget, keep this many trailing lines instead of all of it. */
        const val FALLBACK_TAIL_LINES = 20_000
    }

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
        extraEntries: Map<String, String> = emptyMap(),
        /** Overridable so tests can exercise the limits with small files. */
        entryBudgetBytes: Long = Budget.MAX_ENTRY_BYTES,
        totalBudgetBytes: Long = Budget.MAX_TOTAL_BYTES
    ): Result {
        val written = mutableListOf<WrittenEntry>()
        val skipped = mutableListOf<Skipped>()
        var totalBytes = 0L
        zipFile.parentFile?.mkdirs()

        ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
            for (source in sources) {
                if (!source.file.isFile) {
                    // The source's declared name, never the absolute path. The path embeds the
                    // app-private layout and the instance directory name, and it is meaningless to
                    // whoever receives the archive - it will never exist on their machine.
                    skipped += skippedEntry(source.entryName, "not present (looked for ${source.entryName})")
                    continue
                }
                val originalBytes = source.file.length()
                if (totalBytes >= totalBudgetBytes) {
                    skipped += skippedEntry(source.entryName, "archive byte budget reached ($totalBudgetBytes bytes)")
                    continue
                }
                // A file larger than the entry budget is never read whole. `readText()` would
                // allocate the entire file and could throw OutOfMemoryError, which `runCatching`
                // does not catch (it is an Error, not an Exception) - so the export would kill the
                // launcher it was meant to diagnose. Over-budget files are read as a bounded tail.
                val overBudget = originalBytes > entryBudgetBytes
                val effectiveMaxLines = when {
                    overBudget && source.maxLines <= 0 -> Budget.FALLBACK_TAIL_LINES
                    overBudget -> minOf(source.maxLines, Budget.FALLBACK_TAIL_LINES)
                    else -> source.maxLines
                }
                val text = if (overBudget) {
                    readTail(source.file, entryBudgetBytes)
                } else {
                    runCatching { source.file.readText() }.getOrNull()
                }
                if (text == null) {
                    skipped += skippedEntry(source.entryName, "unreadable (permissions or encoding)")
                    continue
                }
                // Explicit Triple: `a to b to c` parses as ((a,b),c), which does not destructure
                // into three names and does not type-check against the redaction flag.
                // `overBudget` means the content is ALREADY only a tail (readTail), whether or not
                // it was fewer than the line cap - a log with no newlines in the oversized region is
                // still a tail and must be labelled as one, not presented as the complete file.
                val (body, linesKept, truncated) = when {
                    effectiveMaxLines > 0 -> {
                        val all = text.lines()
                        if (all.size > effectiveMaxLines) {
                            Triple(all.takeLast(effectiveMaxLines).joinToString("\n"), effectiveMaxLines, true)
                        } else {
                            Triple(text, all.size, overBudget)
                        }
                    }
                    else -> Triple(text, text.lines().size, overBudget)
                }
                val content = if (source.redact) LaunchArgsBuilder.redactCrashReport(body) else body
                val bytes = content.toByteArray()
                // The pre-read guard alone is not enough: it runs before the read, so an entry
                // that fits at that moment can still push the archive past the cap once its real
                // size is known. The cap has to be enforced where the bytes are actually counted.
                if (totalBytes + bytes.size > totalBudgetBytes) {
                    skipped += skippedEntry(
                        source.entryName,
                        "would exceed the archive budget (${totalBytes + bytes.size} > $totalBudgetBytes bytes)"
                    )
                    continue
                }
                val safeName = safeEntryName(source.entryName)
                zip.putNextEntry(ZipEntry(safeName))
                zip.write(bytes)
                zip.closeEntry()
                totalBytes += bytes.size.toLong()
                written += WrittenEntry(
                    entryName = safeName,
                    byteCount = bytes.size.toLong(),
                    originalByteCount = originalBytes,
                    linesKept = linesKept,
                    truncated = truncated,
                    redacted = source.redact
                )
            }

            for ((name, body) in extraEntries) {
                val bytes = body.toByteArray()
                if (totalBytes + bytes.size > totalBudgetBytes) {
                    skipped += skippedEntry(name, "archive byte budget reached ($totalBudgetBytes bytes)")
                    continue
                }
                totalBytes += bytes.size.toLong()
                val safeName = safeEntryName(name)
                zip.putNextEntry(ZipEntry(safeName))
                zip.write(bytes)
                zip.closeEntry()
                written += WrittenEntry(
                    entryName = safeName,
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
                appendLine("EntryBudgetBytes: $entryBudgetBytes")
                appendLine("TotalBudgetBytes: $totalBudgetBytes")
                appendLine("TotalWrittenBytes: $totalBytes")
                appendLine()
                appendLine("## Included")
                if (written.isEmpty()) appendLine("(nothing)")
                written.forEach {
                    appendLine(
                        "- ${it.entryName}: ${it.byteCount} bytes of ${it.originalByteCount} on disk, " +
                            "${it.linesKept} lines" +
                            (if (it.truncated) " (TAIL ONLY - the file was over the size budget)" else "") +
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
    fun buildBytes(
        sources: List<Source>,
        extraEntries: Map<String, String> = emptyMap(),
        entryBudgetBytes: Long = Budget.MAX_ENTRY_BYTES
    ): ByteArray {
        val tmp = File.createTempFile("kryon-diag", ".zip")
        return try {
            build(tmp, sources, extraEntries, entryBudgetBytes)
            tmp.readBytes()
        } finally {
            tmp.delete()
        }
    }

    /**
     * Normalises a caller-supplied entry name into a safe relative path.
     *
     * Entries here are written, never extracted, so this cannot be used to overwrite a file. It
     * still matters: a `..` segment or a leading `/` produces an archive that unzip tools either
     * reject or write outside the extraction directory, and the whole point of the archive is that
     * somebody else can open it safely. Absolute segments are dropped and `..` segments are
     * replaced rather than resolved, so the result can only ever be a plain relative path.
     */
    internal fun safeEntryName(raw: String): String {
        val cleaned = raw.replace('\\', '/')
            .split('/')
            .filter { it.isNotEmpty() && it != "." }
            .map { if (it == "..") "up" else it }
            .joinToString("/")
        return cleaned.ifEmpty { "unnamed.txt" }
    }

    /**
     * Reads at most the last [maxBytes] of [file].
     *
     * The first line of the result is dropped unless the read happened to start exactly at a line
     * boundary, so the excerpt never begins with half a line (or half a UTF-8 sequence). Returns
     * null when the file cannot be opened or read, which the caller reports as "unreadable".
     */
    internal fun readTail(file: File, maxBytes: Long): String? {
        if (maxBytes <= 0L) return null
        return runCatching {
            java.io.RandomAccessFile(file, "r").use { raf ->
                val length = raf.length()
                if (length <= maxBytes) {
                    val whole = ByteArray(length.toInt())
                    raf.readFully(whole)
                    whole.toString(Charsets.UTF_8)
                } else {
                    raf.seek(length - maxBytes)
                    val tailBytes = ByteArray(maxBytes.toInt())
                    raf.readFully(tailBytes)
                    val text = tailBytes.toString(Charsets.UTF_8)
                    val firstNewline = text.indexOf('\n')
                    if (firstNewline >= 0) text.substring(firstNewline + 1) else text
                }
            }
        }.getOrNull()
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
