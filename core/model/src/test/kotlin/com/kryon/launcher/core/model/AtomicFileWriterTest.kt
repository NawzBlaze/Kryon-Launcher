package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Every settings file, account file, options.txt and instance record goes through
 * [AtomicFileWriter], so its failure modes are the launcher's worst failure modes:
 * a truncated JSON file loses the player's accounts, a truncated options.txt makes the
 * game regenerate defaults. These tests pin the three promises its KDoc makes.
 */
class AtomicFileWriterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun leftoversIn(dir: File): List<String> =
        dir.listFiles()?.map { it.name }?.sorted().orEmpty()

    @Test
    fun `writes a new file and creates missing parent directories`() {
        val target = File(tempFolder.root, "a/b/c/settings.json")
        AtomicFileWriter.writeText(target, "{\"x\":1}")

        assertEquals("{\"x\":1}", target.readText())
        assertEquals(listOf("settings.json"), leftoversIn(target.parentFile))
    }

    @Test
    fun `replacing keeps no temporary or staged files behind`() {
        val dir = tempFolder.newFolder("instance")
        val target = File(dir, "options.txt")
        target.writeText("old")

        AtomicFileWriter.writeText(target, "new", fsync = true)

        assertEquals("new", target.readText())
        assertEquals("only the target may survive", listOf("options.txt"), leftoversIn(dir))
    }

    @Test
    fun `binary content survives byte for byte`() {
        val target = File(tempFolder.newFolder("nbt"), "level.dat")
        val bytes = ByteArray(4096) { (it * 31 and 0xFF).toByte() }

        AtomicFileWriter.writeBytes(target, bytes, fsync = true)

        assertTrue(target.readBytes().contentEquals(bytes))
    }

    @Test
    fun `a failing write leaves the previous content intact`() {
        // A directory at the target path makes every replace strategy fail.
        val dir = tempFolder.newFolder("guard")
        val target = File(dir, "accounts.json")
        target.writeText("original")
        val blockingDirectory = File(dir, "blocked")
        blockingDirectory.mkdirs()
        File(blockingDirectory, "keep").writeText("x")

        runCatching { AtomicFileWriter.writeText(blockingDirectory, "should not land") }

        assertEquals("original", target.readText())
        // The target itself still holds its content even if the caller ignored the error.
        assertEquals("x", File(blockingDirectory, "keep").readText())
        // leftoversIn() sorts, so the expectation is alphabetical — the point of this
        // assertion is "nothing new appeared and nothing was lost", not listing order.
        assertEquals(listOf("accounts.json", "blocked"), leftoversIn(dir))
    }

    @Test
    fun `concurrent writers never interleave - the file is always one full payload`() {
        val dir = tempFolder.newFolder("concurrent")
        val target = File(dir, "layout.json")
        val payloads = (1..8).map { n -> "payload-$n-".repeat(200) }
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)

        payloads.forEach { payload ->
            pool.submit {
                start.await()
                repeat(25) { AtomicFileWriter.writeText(target, payload, fsync = true) }
            }
        }
        start.countDown()
        pool.shutdown()
        assertTrue("writers must finish", pool.awaitTermination(60, TimeUnit.SECONDS))

        val written = target.readText()
        assertTrue("result must be exactly one payload", written in payloads)
        assertFalse("no temp files may leak", leftoversIn(dir).any { it != "layout.json" })
    }

    @Test
    fun `utf8 text round-trips - mod names and world names are not ASCII`() {
        val target = File(tempFolder.newFolder("utf"), "instance.json")
        val text = "{\"name\":\"Cobblemon — Pokémon 世界 🌍\",\"note\":\"ümlaut\"}"

        AtomicFileWriter.writeText(target, text, fsync = true)

        assertEquals(text, target.readText())
    }
}
