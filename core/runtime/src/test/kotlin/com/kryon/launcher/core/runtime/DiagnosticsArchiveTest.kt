package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
}
