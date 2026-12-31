package com.kryon.launcher.core.instances

import com.kryon.launcher.core.model.ModLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class InstanceBackupManagerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun profile(): Pair<InstanceManager, com.kryon.launcher.core.model.MinecraftInstance> {
        val manager = InstanceManager(temp.root)
        val instance = manager.createInstance("Survival", "1.20.1", ModLoader.FABRIC)
        val dir = manager.instanceDir(instance.id)
        File(dir, "saves/My World/level.dat").apply { parentFile.mkdirs() }.writeText("world-v1")
        File(dir, "saves/My World/playerdata/player.dat").apply { parentFile.mkdirs() }.writeText("player-v1")
        File(dir, "mods/example.jar").apply { parentFile.mkdirs() }.writeText("mod")
        File(dir, "config/example.cfg").apply { parentFile.mkdirs() }.writeText("config")
        File(dir, "options.txt").writeText("guiScale:1\n")
        // These are runtime/log data, not portable profile content.
        File(dir, "runtimes/jre/bin/java").apply { parentFile.mkdirs() }.writeText("java")
        File(dir, "logs/latest.log").apply { parentFile.mkdirs() }.writeText("log")
        return manager to instance
    }

    @Test
    fun `profile backup round-trips into a new id without changing the original`() {
        val (manager, original) = profile()
        val backups = InstanceBackupManager(temp.root)
        val archive = File(temp.root, "survival.zip")
        backups.exportInstance(original, archive)

        val originalWorld = File(manager.instanceDir(original.id), "saves/My World/level.dat")
        originalWorld.writeText("changed-after-export")
        val restored = backups.restoreInstance(archive)

        assertNotEquals(original.id, restored.id)
        assertEquals(original.name, restored.name)
        assertEquals(original.minecraftVersion, restored.minecraftVersion)
        assertEquals(original.modLoader, restored.modLoader)
        assertEquals("world-v1", File(manager.instanceDir(restored.id), "saves/My World/level.dat").readText())
        assertEquals("player-v1", File(manager.instanceDir(restored.id), "saves/My World/playerdata/player.dat").readText())
        assertEquals("mod", File(manager.instanceDir(restored.id), "mods/example.jar").readText())
        assertEquals("config", File(manager.instanceDir(restored.id), "config/example.cfg").readText())
        assertEquals("changed-after-export", originalWorld.readText())
        assertEquals(2, manager.listInstances().size)
    }

    @Test
    fun `export excludes runtime logs and refuses to overwrite a destination`() {
        val (manager, original) = profile()
        val backups = InstanceBackupManager(temp.root)
        val archive = File(temp.root, "survival.zip")
        backups.exportInstance(original, archive)
        val names = java.util.zip.ZipFile(archive).use { zip ->
            val result = mutableListOf<String>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) result += entries.nextElement().name
            result
        }
        assertTrue("kryon.json" in names)
        assertTrue("saves/My World/level.dat" in names)
        assertFalse(names.any { it.startsWith("runtimes/") || it.startsWith("logs/") })

        archive.writeText("do-not-replace")
        try {
            backups.exportInstance(original, archive)
            throw AssertionError("Existing destination was overwritten")
        } catch (expected: IllegalArgumentException) {
            assertEquals("do-not-replace", archive.readText())
        }
    }

    @Test
    fun `restore rejects traversal and removes only the new partial profile`() {
        val (manager, original) = profile()
        val metadata = File(manager.instanceDir(original.id), "kryon.json").readText()
        val evil = File(temp.root, "evil.zip")
        ZipOutputStream(evil.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("kryon.json"))
            zip.write(metadata.toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("saves/../../escape.txt"))
            zip.write("bad".toByteArray())
            zip.closeEntry()
        }
        try {
            InstanceBackupManager(temp.root).restoreInstance(evil)
            throw AssertionError("Traversal archive was accepted")
        } catch (expected: IllegalArgumentException) {
            assertFalse(File(temp.root, "escape.txt").exists())
        }
        assertEquals(1, manager.listInstances().size)
        assertEquals("world-v1", File(manager.instanceDir(original.id), "saves/My World/level.dat").readText())
    }
}
