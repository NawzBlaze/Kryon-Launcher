package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CdsArchiveManagerTest {

    private fun tempDir(): File = Files.createTempDirectory("kryon-cds-test").toFile()

    private fun fakeJre(root: File): File =
        File(root, "jre").apply {
            File(this, "bin").mkdirs()
            File(this, "bin/java").writeText("#!/bin/sh\n")
        }

    private fun classList(dir: File, lines: Int = 1001): File =
        File(dir, "classes.lst").apply {
            writeText((1..lines).joinToString("\n") { "java/lang/Object$it" } + "\n")
        }

    /** Creates the archive the real `-Xshare:dump` would create. */
    private class FakingRunner : ProcessRunner {
        val calls = java.util.concurrent.atomic.AtomicInteger(0)
        override fun run(command: List<String>, workingDir: File): ProcessResult {
            calls.incrementAndGet()
            command.firstOrNull { it.startsWith("-XX:SharedArchiveFile=") }?.let {
                File(it.substringAfter('=')).writeText("archive")
            }
            return ProcessResult(0, "ok")
        }
    }

    private fun dump(manager: CdsArchiveManager, root: File, list: File): File? = manager.dump(
        mcVersion = "1.21.1",
        loader = "FABRIC",
        loaderVersion = "0.16.0",
        jrePath = File(root, "jre").absolutePath,
        classList = list,
        classpath = listOf(File(root, "game.jar")),
        mainClass = "net.minecraft.client.main.Main",
        workDir = File(root, "work")
    )

    @Test
    fun `cache key is stable and changes with every input`() {
        val manager = CdsArchiveManager(tempDir())
        val base = manager.cacheKey("1.21.1", "FABRIC", "0.16.0", "/data/jre-21")
        assertEquals(base, manager.cacheKey("1.21.1", "FABRIC", "0.16.0", "/data/jre-21"))
        assertTrue(base != manager.cacheKey("1.21.2", "FABRIC", "0.16.0", "/data/jre-21"))
        assertTrue(base != manager.cacheKey("1.21.1", "VANILLA", "0.16.0", "/data/jre-21"))
        assertTrue(base != manager.cacheKey("1.21.1", "FABRIC", "0.17.0", "/data/jre-21"))
        assertTrue(base != manager.cacheKey("1.21.1", "FABRIC", "0.16.0", "/data/jre-17"))
    }

    @Test
    fun `existing archive is reused without running any process`() {
        val cache = tempDir()
        val runner = FakingRunner()
        val manager = CdsArchiveManager(cache, runner)
        val key = manager.cacheKey("1.21.1", "FABRIC", "0.16.0", "/jre")
        val existing = File(cache, "kryon-$key.jsa").apply { writeText("archive") }

        assertEquals(existing.absolutePath, manager.archivePath("1.21.1", "FABRIC", "0.16.0", "/jre"))
        assertEquals(0, runner.calls.get())
    }

    @Test
    fun `successful dump caches the archive and later dumps reuse it`() {
        val root = tempDir()
        fakeJre(root)
        val list = classList(root)
        val runner = FakingRunner()
        val manager = CdsArchiveManager(File(root, "cds"), runner)

        val first = dump(manager, root, list)
        assertNotNull(first)
        assertTrue(first!!.isFile)
        assertEquals(1, runner.calls.get())

        val second = dump(manager, root, list)
        assertEquals(first.absolutePath, second?.absolutePath)
        // Reused: no further process was started.
        assertEquals(1, runner.calls.get())
    }

    @Test
    fun `a failing dump returns null and leaves no archive behind`() {
        val root = tempDir()
        fakeJre(root)
        val manager = CdsArchiveManager(
            File(root, "cds"),
            ProcessRunner { _, _ -> ProcessResult(1, "boom") }
        )

        assertNull(dump(manager, root, classList(root)))
        val leftovers = File(root, "cds").listFiles()?.filter { it.name.endsWith(".jsa") }.orEmpty()
        assertTrue(leftovers.isEmpty())
    }

    @Test
    fun `missing java binary returns null without running anything`() {
        val root = tempDir()
        val runner = FakingRunner()
        val manager = CdsArchiveManager(File(root, "cds"), runner)

        assertNull(dump(manager, root, classList(root)))
        assertEquals(0, runner.calls.get())
    }

    @Test
    fun `a short class list is rejected without running anything`() {
        val root = tempDir()
        fakeJre(root)
        val runner = FakingRunner()
        val manager = CdsArchiveManager(File(root, "cds"), runner)

        // 999 lines is a failed recording: the headless dump must not even start.
        assertNull(dump(manager, root, classList(root, lines = 999)))
        assertEquals(0, runner.calls.get())
        assertFalse(manager.isUsableClassList(classList(root, lines = 999)))
        assertTrue(manager.isUsableClassList(classList(root, lines = 1000)))
    }

    @Test
    fun `two concurrent dumps produce exactly one process`() {
        val root = tempDir()
        fakeJre(root)
        val list = classList(root)
        val runner = FakingRunner()
        val manager = CdsArchiveManager(File(root, "cds"), runner)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        val start = java.util.concurrent.CountDownLatch(1)
        val futures = (1..2).map {
            pool.submit<File?> {
                start.await()
                dump(manager, root, list)
            }
        }
        start.countDown()
        val results = futures.map { it.get(60, java.util.concurrent.TimeUnit.SECONDS) }
        pool.shutdown()

        assertTrue(results.all { it != null })
        assertEquals(1, runner.calls.get())
    }

    @Test
    fun `status is absent, then ready with a size, then stale for another identity or after invalidation`() {
        val root = tempDir()
        fakeJre(root)
        val list = classList(root)
        val jrePath = File(root, "jre").absolutePath
        val manager = CdsArchiveManager(File(root, "cds"), FakingRunner())

        assertEquals(CdsState.ABSENT, manager.status("1.21.1", "FABRIC", "0.16.0", jrePath).state)

        assertNotNull(dump(manager, root, list))
        val ready = manager.status("1.21.1", "FABRIC", "0.16.0", jrePath)
        assertEquals(CdsState.READY, ready.state)
        assertTrue(ready.sizeBytes > 0L)

        // A different identity sees the archive as stale.
        assertEquals(CdsState.STALE, manager.status("1.21.2", "FABRIC", "0.16.0", jrePath).state)

        // Invalidation (e.g. a CDS error at exit) keeps it visible but unusable.
        manager.invalidateAll()
        assertEquals(CdsState.STALE, manager.status("1.21.1", "FABRIC", "0.16.0", jrePath).state)
        assertNull(manager.archivePath("1.21.1", "FABRIC", "0.16.0", jrePath))
    }
}
