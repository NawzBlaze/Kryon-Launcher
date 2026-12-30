package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class C2meMobileProfileTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `merge replaces the root parallelism value and leaves tables untouched`() {
        val existing = """
            # C2ME config
            version = 3
            globalExecutorParallelism = 5

            [chunkSystem]
            asyncSerialization = true
        """.trimIndent() + "\n"

        val merged = C2meMobileProfile.merge(existing, workerThreads = 2)
        assertNotNull(merged)
        assertTrue(merged!!.contains("globalExecutorParallelism = 2"))
        assertFalse(merged.contains("globalExecutorParallelism = 5"))
        // Version key and the whole table section survive byte-identical.
        assertTrue(merged.contains("version = 3"))
        assertTrue(merged.endsWith("[chunkSystem]\nasyncSerialization = true\n"))
    }

    @Test
    fun `merge inserts the key into the root section before any table`() {
        val existing = "version = 3\n\n[chunkSystem]\nasyncSerialization = true\n"
        val merged = C2meMobileProfile.merge(existing, workerThreads = 2)
        assertNotNull(merged)
        val keyAt = merged!!.indexOf("globalExecutorParallelism")
        val tableAt = merged.indexOf("[chunkSystem]")
        assertTrue(keyAt in 0 until tableAt)
        assertTrue(merged.contains("globalExecutorParallelism = 2"))
    }

    @Test
    fun `merge is idempotent when the cap already matches`() {
        assertNull(C2meMobileProfile.merge("version = 3\nglobalExecutorParallelism = 2\n", workerThreads = 2))
    }

    @Test
    fun `apply is a no-op without the jar or without an existing config`() {
        val dir = tempFolder.newFolder()
        val configDir = File(dir, "config").apply { mkdirs() }
        val toml = File(configDir, "c2me.toml")
        toml.writeText("version = 3\n")

        // No jar: never touch another mod's file.
        assertFalse(C2meMobileProfile.isEnabledIn(dir))
        assertFalse(C2meMobileProfile.apply(dir, workerThreads = 2))
        assertEquals("version = 3\n", toml.readText())

        // Jar present but no config yet: merge-only by design (a seeded
        // file would need the install's exact `version` value).
        val dir2 = tempFolder.newFolder()
        File(File(dir2, "mods").apply { mkdirs() }, "c2me-fabric-0.3.0.jar").writeText("x")
        assertTrue(C2meMobileProfile.isEnabledIn(dir2))
        assertFalse(C2meMobileProfile.apply(dir2, workerThreads = 2))
        assertFalse(File(dir2, "config/c2me.toml").exists())
    }

    @Test
    fun `apply merges into the existing config and then settles`() {
        val dir = tempFolder.newFolder()
        File(File(dir, "mods").apply { mkdirs() }, "c2me-fabric-0.3.0.jar").writeText("x")
        val toml = File(File(dir, "config").apply { mkdirs() }, "c2me.toml")
        toml.writeText("version = 3\nglobalExecutorParallelism = 4\n")

        assertTrue(C2meMobileProfile.apply(dir, workerThreads = 2))
        assertTrue(toml.readText().contains("globalExecutorParallelism = 2"))
        assertTrue(File(toml.parentFile, "c2me.toml.bak").isFile)
        // Second launch with the same cap changes nothing.
        assertFalse(C2meMobileProfile.apply(dir, workerThreads = 2))
    }
}
