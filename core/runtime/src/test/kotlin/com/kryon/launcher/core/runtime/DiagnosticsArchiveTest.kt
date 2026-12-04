package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

/**
 * The exit code 6 could not be diagnosed from the old crash report because it kept only the last
 * 60 log lines and never recorded where the number came from. These tests pin the replacement
 * rules: complete logs, redacted tokens, and an exit code attributed to a recorded stage.
 */
class DiagnosticsArchiveTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun fileOf(name: String, content: String): File =
        temp.newFile(name).apply { writeText(content) }

    @Test
    fun `full log is exported without truncation`() {
        // 5000 lines stands in for a real game log; the old report kept 60.
        val log = fileOf("latest_kryon.log", (1..5000).joinToString("\n") { "line $it" })
        val zip = File(temp.root, "out.zip")

        val result = DiagnosticsArchive.build(zip, listOf(DiagnosticsArchive.Source("logs/latest_kryon.log", log)))

        val entry = result.entries.single()
        assertEquals("logs/latest_kryon.log", entry.entryName)
        assertFalse("the whole file must be kept, not a tail", entry.truncated)
        assertEquals(5000, entry.linesKept)
        assertTrue("nothing must be skipped silently", result.skipped.isEmpty())

        ZipFile(zip).use { zf ->
            val text = zf.getInputStream(zf.getEntry("logs/latest_kryon.log")).bufferedReader().use { it.readText() }
            assertTrue("first line must survive", text.contains("line 1"))
            assertTrue("last line must survive", text.contains("line 5000"))
        }
    }

    @Test
    fun `ticks, ignored by JLI, are still passed through untouched`() {
        // Character-level regression guard: no line-count trimming may silently drop odd input.
        val log = fileOf("odd.log", "a\n\nb\n\n\nc")
        val zip = File(temp.root, "odd.zip")
        DiagnosticsArchive.build(zip, listOf(DiagnosticsArchive.Source("logs/odd.log", log)))
        ZipFile(zip).use { zf ->
            val text = zf.getInputStream(zf.getEntry("logs/odd.log")).bufferedReader().use { it.readText() }
            assertTrue(text.contains("a"))
            assertTrue(text.contains("c"))
        }
    }

    @Test
    fun `session tokens in a log are redacted before export`() {
        val leaked = """
            [main/INFO] starting
            --accessToken eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U
            java_command: net.minecraft.client.main.Main --accessToken abcdef123456789 --uuid 0000
        """.trimIndent()
        val log = fileOf("leaky.log", leaked)
        val zip = File(temp.root, "redacted.zip")

        val result = DiagnosticsArchive.build(
            zip,
            listOf(DiagnosticsArchive.Source("logs/leaky.log", log, redact = true))
        )
        assertTrue(result.entries.single().redacted)

        val text = ZipFile(zip).use { zf ->
            zf.getInputStream(zf.getEntry("logs/leaky.log")).bufferedReader().use { it.readText() }
        }
        assertFalse("the JWT must not survive", text.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse("the short token must not survive", text.contains("abcdef123456789"))
        assertFalse("no credential must remain detectable", LaunchArgsBuilder.containsSensitiveToken(text))
        assertTrue("the surrounding context must remain useful", text.contains("java_command"))
    }

    @Test
    fun `missing files are reported instead of silently dropped`() {
        val zip = File(temp.root, "missing.zip")
        val result = DiagnosticsArchive.build(
            zip,
            listOf(
                DiagnosticsArchive.Source("logs/hs_err.log", File(temp.root, "does-not-exist.log")),
                DiagnosticsArchive.Source("logs/present.log", fileOf("present.log", "hi"))
            )
        )
        assertEquals(1, result.entries.size)
        assertEquals(1, result.skipped.size)
        assertEquals("logs/hs_err.log", result.skipped.single().entryName)
        assertTrue(result.skipped.single().reason.startsWith("not present"))

        val manifest = ZipFile(zip).use { zf ->
            zf.getInputStream(zf.getEntry("MANIFEST.txt")).bufferedReader().use { it.readText() }
        }
        assertTrue("the manifest must say what was missing", manifest.contains("hs_err.log"))
    }

    @Test
    fun `manifest records sizes, line counts and truncation honestly`() {
        val big = fileOf("big.log", (1..500).joinToString("\n") { "l$it" })
        val zip = File(temp.root, "manifest.zip")
        val result = DiagnosticsArchive.build(
            zip,
            listOf(DiagnosticsArchive.Source("logs/big.log", big, maxLines = 100))
        )
        val entry = result.entries.single()
        assertTrue("tailing must be declared", entry.truncated)
        assertEquals(100, entry.linesKept)

        val manifest = ZipFile(zip).use { zf ->
            zf.getInputStream(zf.getEntry("MANIFEST.txt")).bufferedReader().use { it.readText() }
        }
        assertTrue(manifest.contains("TAIL ONLY"))
    }

    @Test
    fun `archive name carries package, version and a sortable timestamp`() {
        val name = DiagnosticsArchive.archiveFileName("com.kryon.launcher.qa", "0.6.0-rc1-qa", 1_700_000_000_000L)
        assertTrue(name.startsWith("kryon-diagnostics-com.kryon.launcher.qa-0.6.0-rc1-qa-"))
        assertTrue(name.endsWith(".zip"))
        // 2023-11-14 22:13:20 UTC
        assertTrue("timestamp must be sortable", Regex("""\d{8}-\d{6}\.zip$""").containsMatchIn(name))
    }

    @Test
    fun `secretsPresentIn finds a leaked token and passes a clean archive`() {
        val clean = File(temp.root, "clean.zip")
        DiagnosticsArchive.build(
            clean,
            listOf(DiagnosticsArchive.Source("logs/ok.log", fileOf("ok.log", "just a normal line")))
        )
        assertTrue("a clean archive must report nothing", DiagnosticsArchive.secretsPresentIn(clean).isEmpty())

        val dirty = File(temp.root, "dirty.zip")
        DiagnosticsArchive.build(
            dirty,
            listOf(
                DiagnosticsArchive.Source(
                    "logs/bad.log",
                    fileOf("bad.log", "--accessToken abcdef123456789"),
                    redact = false // deliberately unredacted to prove the guard catches it
                )
            )
        )
        val problems = DiagnosticsArchive.secretsPresentIn(dirty)
        assertTrue("an unredacted credential must be detected", problems.isNotEmpty())
    }

    /**
     * A log bigger than the per-entry budget must not be read into memory whole: `readText()` on a
     * multi-hundred-megabyte file throws OutOfMemoryError, which `runCatching` does not catch, so
     * the export would take the launcher down. The file is read as a bounded tail instead, and the
     * manifest says so.
     *
     * The budget is injected (a few hundred bytes) rather than exercised at the real 16 MB, so the
     * test is fast and still covers the exact code path.
     */
    @Test
    fun `an over-budget log is kept as a tail and never presented as complete`() {
        val lines = (1..400).joinToString("\n") { "line-$it" }
        val big = fileOf("huge.log", lines)

        val zip = File.createTempFile("kryon-budget", ".zip")
        try {
            val result = DiagnosticsArchive.build(
                zipFile = zip,
                sources = listOf(DiagnosticsArchive.Source("logs/huge.log", big)),
                entryBudgetBytes = 256L
            )

            val entry = result.entries.single { it.entryName == "logs/huge.log" }
            assertTrue(
                "an over-budget entry must be marked truncated, never presented as a complete log",
                entry.truncated
            )
            assertTrue(
                "the entry must stay within the read budget (was ${entry.byteCount} bytes)",
                entry.byteCount <= 256L
            )
            assertEquals(
                "original size must be recorded so the reader can see how much was dropped",
                big.length(),
                entry.originalByteCount
            )
        } finally {
            zip.delete()
        }
    }

    @Test
    fun `an entry within budget is not marked truncated`() {
        val small = fileOf("small.log", "alpha\nbeta\ngamma")
        val zip = File.createTempFile("kryon-nobudget", ".zip")
        try {
            val result = DiagnosticsArchive.build(zip, listOf(DiagnosticsArchive.Source("logs/small.log", small)))
            val entry = result.entries.single { it.entryName == "logs/small.log" }
            assertFalse("a small file must not be reported as a tail", entry.truncated)
        } finally {
            zip.delete()
        }
    }

    @Test
    fun `the total budget stops the archive growing without bound`() {
        val a = fileOf("a.log", "x".repeat(400))
        val b = fileOf("b.log", "y".repeat(400))
        val zip = File.createTempFile("kryon-total", ".zip")
        try {
            val result = DiagnosticsArchive.build(
                zipFile = zip,
                sources = listOf(
                    DiagnosticsArchive.Source("logs/a.log", a),
                    DiagnosticsArchive.Source("logs/b.log", b)
                ),
                entryBudgetBytes = 100_000L,
                totalBudgetBytes = 600L
            )
            assertTrue("the first entry must be written", result.entries.any { it.entryName == "logs/a.log" })
            assertTrue(
                "the second entry must be skipped once the total budget is spent, skipped=${result.skipped}",
                result.skipped.any { it.entryName == "logs/b.log" && it.reason.contains("budget") }
            )
        } finally {
            zip.delete()
        }
    }

    @Test
    fun `readTail returns the end of the file and never half a first line`() {
        val many = (1..5000).joinToString("\n") { "line-$it-payload" }
        val f = fileOf("tail.log", many)

        val tail = DiagnosticsArchive.readTail(f, 4096L)
        assertTrue("tail must be returned", tail != null)
        assertTrue("tail must not start mid-line: first line was '${tail!!.lines().first()}'",
            tail.lines().first().startsWith("line-"))
        assertTrue("the last line must survive", tail.trimEnd().endsWith("line-5000-payload"))
        assertTrue("the tail must respect the byte budget", tail.toByteArray().size <= 4096)
    }

    @Test
    fun `readTail returns the whole file when it is under budget`() {
        val content = "alpha\nbeta\ngamma"
        val f = fileOf("small.log", content)
        assertEquals(content, DiagnosticsArchive.readTail(f, 1_000_000L))
    }

    @Test
    fun `readTail fails closed for a missing file`() {
        assertTrue("a missing file must not throw, it must return null",
            DiagnosticsArchive.readTail(File("/nonexistent/kryon/nope.log"), 1024L) == null)
    }

    @Test
    fun `the manifest states the budgets and the byte count actually written`() {
        val f = fileOf("a.log", "one\ntwo\n")
        val zip = File.createTempFile("kryon-manifest", ".zip")
        try {
            DiagnosticsArchive.build(zip, listOf(DiagnosticsArchive.Source("logs/a.log", f)))
            val manifest = java.util.zip.ZipFile(zip).use { zf ->
                zf.getInputStream(zf.getEntry("MANIFEST.txt")).bufferedReader().readText()
            }
            assertTrue(manifest.contains("EntryBudgetBytes:"))
            assertTrue(manifest.contains("TotalBudgetBytes:"))
            assertTrue(manifest.contains("TotalWrittenBytes:"))
        } finally {
            zip.delete()
        }
    }


    /**
     * A ZIP whose entry names escape the extraction directory is unsafe for whoever opens it.
     * The launcher only writes entries, but the archive is handed to other apps and to a person
     * opening it on a desktop, so entry names must be plain relative paths.
     */
    @Test
    fun `entry names cannot escape the extraction directory`() {
        assertEquals("logs/a.log", DiagnosticsArchive.safeEntryName("logs/a.log"))
        assertEquals("logs/a.log", DiagnosticsArchive.safeEntryName("/logs/a.log"))
        assertEquals("up/up/etc/passwd", DiagnosticsArchive.safeEntryName("../../etc/passwd"))
        assertEquals("up/up/x.txt", DiagnosticsArchive.safeEntryName("..\\..\\x.txt"))
        assertEquals("a/b.txt", DiagnosticsArchive.safeEntryName("./a/./b.txt"))
        assertEquals("unnamed.txt", DiagnosticsArchive.safeEntryName(""))
        assertEquals("unnamed.txt", DiagnosticsArchive.safeEntryName("///"))

        // Whatever the input, the result must never be absolute and must never contain "..".
        for (raw in listOf("../../x", "/etc/passwd", "a/../../b", "..", ".", "\\\\server\\share")) {
            val safe = DiagnosticsArchive.safeEntryName(raw)
            assertFalse("'$raw' produced an absolute path: '$safe'", safe.startsWith("/"))
            assertFalse("'$raw' kept a parent segment: '$safe'", safe.split('/').any { it == ".." })
        }
    }

    @Test
    fun `an unsafe entry name is normalised inside the built archive`() {
        val f = fileOf("payload.log", "hello")
        val zip = File.createTempFile("kryon-traversal", ".zip")
        try {
            DiagnosticsArchive.build(zip, listOf(DiagnosticsArchive.Source("../../escape.log", f)))
            java.util.zip.ZipFile(zip).use { zf ->
                val names = zf.entries().asSequence().map { it.name }.toList()
                assertTrue("archive must contain something", names.isNotEmpty())
                assertTrue(
                    "no entry may contain a parent segment, found: $names",
                    names.none { it.split('/').any { seg -> seg == ".." } }
                )
                assertTrue(
                    "no entry may be absolute, found: $names",
                    names.none { it.startsWith("/") }
                )
            }
        } finally {
            zip.delete()
        }
    }


    /**
     * The archive is shared off-device, so redaction is the privacy boundary. These are the shapes
     * a real Minecraft launch line takes: JLI args inline and separate, a session-bearing system
     * property, and a bare JWT that lost its flag on the way into a stack trace.
     */
    @Test
    fun `every credential shape in a real launch line is redacted`() {
        val line = "Phase 5/5: args --username Steve --accessToken eyJhbGciOiJF.eyJzdWIiOiIx.SflKxwRJSMeKKF2 " +
            "--clientToken=eyJraWQiOiJh.eyJ4NXQiOiJN.Zm9vYmFyYmF6 --uuid 069a79f4 -Dkryon.sessionToken=abcdef1234567890"
        val redacted = LaunchArgsBuilder.redactCrashReport(line)

        // Nothing that identifies the account survives.
        listOf("eyJhbGciOiJF", "SflKxwRJSMeKKF2", "eyJraWQiOiJh", "Zm9vYmFyYmF6",
               "abcdef1234567890", "Steve", "069a79f4").forEach { secret ->
            assertFalse("credential '$secret' leaked into the report: $redacted", redacted.contains(secret))
        }
        // The shape of the command is still readable, which is what makes the report useful.
        assertTrue("the flag itself must remain visible", redacted.contains("--accessToken"))
        assertTrue("the flag itself must remain visible", redacted.contains("--username"))
        assertTrue("redaction marker must be present", redacted.contains(LaunchArgsBuilder.REDACTED))
    }

    @Test
    fun `a bare JWT with no flag in front of it is still redacted`() {
        val leaked = "header eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0.SflKxwRJSMeKKF2QT4 loaded"
        val redacted = LaunchArgsBuilder.redactCrashReport(leaked)
        assertFalse("a JWT-shaped token must not survive without its flag", redacted.contains("SflKxwRJSMeKKF2QT4"))
    }

    // ── Skipped reasons must not disclose absolute paths ─────────────────────────────────────────

    @Test
    fun `a missing source is reported without its absolute path`() {
        val missing = File(temp.root, "does-not-exist.log")
        val archive = File(temp.root, "diagnostics.zip")
        DiagnosticsArchive.build(
            archive,
            listOf(DiagnosticsArchive.Source("latest.log", missing))
        )

        val manifest = ZipFile(archive).use { zip ->
            val entry = zip.getEntry("MANIFEST.txt")
            zip.getInputStream(entry).bufferedReader().readText()
        }

        assertTrue("the missing entry must still be named", manifest.contains("latest.log"))
        assertFalse(
            "the absolute path of an app-private file must not reach a shared archive",
            manifest.contains(temp.root.absolutePath)
        )
        assertFalse(
            "no path separator may survive in a skip reason",
            Regex("not present[^\\n]*/").containsMatchIn(manifest)
        )
    }

    @Test
    fun `redactReason removes path-shaped tokens and keeps the sentence readable`() {
        val reason = "not present: /data/user/0/com.kryon.launcher/files/instances/Survival/logs/latest.log"
        val redacted = DiagnosticsArchive.redactReason(reason)

        assertFalse("no absolute path may survive", redacted.contains("/data/user"))
        assertFalse("no instance directory name may survive", redacted.contains("Survival"))
        assertTrue("the reason must still be legible", redacted.startsWith("not present:"))
        assertTrue("the placeholder must be present", redacted.contains("<path>"))
    }

    @Test
    fun `redactReason leaves an ordinary sentence untouched`() {
        val reason = "archive byte budget reached (52428800 bytes)"
        assertEquals(reason, DiagnosticsArchive.redactReason(reason))
    }

    @Test
    fun `a reason carrying a relative path is also scrubbed`() {
        // Not every path is absolute. A reason that embeds "instances/Survival/..." leaks the same
        // name the user chose for their instance.
        val redacted = DiagnosticsArchive.redactReason("unreadable: instances/Survival/options.txt")
        assertFalse(redacted.contains("Survival"))
        assertTrue(redacted.contains("<path>"))
    }

}
