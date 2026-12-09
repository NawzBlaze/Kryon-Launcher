package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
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

    /** Creates the files the real JVM would create, based on the command it receives. */
    private class FakingRunner(var calls: Int = 0) : ProcessRunner {
        override fun run(command: List<String>, workingDir: File): ProcessResult {
            calls++
            command.firstOrNull { it.startsWith("-XX:DumpLoadedClassList=") }?.let {
                File(it.substringAfter('=')).writeText("java/lang/Object\n")
            }
            command.firstOrNull { it.startsWith("-XX:SharedArchiveFile=") }?.let {
                File(it.substringAfter('=')).writeText("archive")
            }
            return ProcessResult(0, "ok")
        }
    }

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
        assertEquals(0, runner.calls)
    }

    @Test
    fun `successful build caches the archive and later builds reuse it`() {
        val root = tempDir()
        val jre = fakeJre(root)
        val runner = FakingRunner()
        val manager = CdsArchiveManager(File(root, "cds"), runner)

        val first = manager.build(
            mcVersion = "1.21.1",
            loader = "FABRIC",
            loaderVersion = "0.16.0",
            jrePath = jre.absolutePath,
            classpath = listOf(File(root, "game.jar")),
            mainClass = "net.minecraft.client.main.Main",
            workDir = File(root, "work")
        )
        assertNotNull(first)
        assertTrue(first!!.isFile)
        assertEquals(2, runner.calls)

        val second = manager.build(
            mcVersion = "1.21.1",
            loader = "FABRIC",
            loaderVersion = "0.16.0",
            jrePath = jre.absolutePath,
            classpath = listOf(File(root, "game.jar")),
            mainClass = "net.minecraft.client.main.Main",
            workDir = File(root, "work")
        )
        assertEquals(first.absolutePath, second?.absolutePath)
        // Reused: no further process was started.
        assertEquals(2, runner.calls)
    }

    @Test
    fun `a failing dump returns null and leaves no archive behind`() {
        val root = tempDir()
        val jre = fakeJre(root)
        val manager = CdsArchiveManager(
            File(root, "cds"),
            ProcessRunner { _, _ -> ProcessResult(1, "boom") }
        )

        assertNull(
            manager.build(
                mcVersion = "1.21.1",
                loader = "FABRIC",
                loaderVersion = "0.16.0",
                jrePath = jre.absolutePath,
                classpath = listOf(File(root, "game.jar")),
                mainClass = "net.minecraft.client.main.Main",
                workDir = File(root, "work")
            )
        )
        val leftovers = File(root, "cds").listFiles()?.filter { it.name.endsWith(".jsa") }.orEmpty()
        assertTrue(leftovers.isEmpty())
    }

    @Test
    fun `missing java binary returns null without running anything`() {
        val root = tempDir()
        val runner = FakingRunner()
        val manager = CdsArchiveManager(File(root, "cds"), runner)

        assertNull(
            manager.build(
                mcVersion = "1.21.1",
                loader = "FABRIC",
                loaderVersion = "0.16.0",
                jrePath = File(root, "missing-jre").absolutePath,
                classpath = emptyList(),
                mainClass = "net.minecraft.client.main.Main",
                workDir = File(root, "work")
            )
        )
        assertEquals(0, runner.calls)
    }
}
