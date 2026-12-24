package com.kryon.launcher.core.instances

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WorldBackupManagerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun instanceWithWorld(): String {
        val world = File(temp.root, "inst1/saves/MyWorld").apply { mkdirs() }
        File(world, "level.dat").writeText("v1")
        File(world, "playerdata").apply { mkdirs() }
        File(File(world, "playerdata"), "p.dat").writeText("data")
        return "inst1"
    }

    @Test
    fun `backup and restore round-trips world files`() {
        val manager = WorldBackupManager(temp.root)
        val id = instanceWithWorld()
        val backup = manager.createBackup(id)
        assertNotNull(backup)
        assertTrue(backup!!.isFile)
        assertEquals(1, manager.listBackups(id).size)
        // Mutate the live world, then restore.
        File(File(temp.root, "inst1/saves/MyWorld/level.dat"), "x").delete()
        File(temp.root, "inst1/saves/MyWorld/level.dat").writeText("corrupted")
        val restored = manager.restoreBackup(id, backup.name)
        assertTrue("lastError=${manager.lastRestoreError}", restored)
        assertEquals("v1", File(temp.root, "inst1/saves/MyWorld/level.dat").readText())
    }

    @Test
    fun `restore rejects path traversal entries`() {
        val id = instanceWithWorld()
        val manager = WorldBackupManager(temp.root)
        val evil = File(temp.root, "inst1/backups/evil.zip").apply { parentFile.mkdirs() }
        ZipOutputStream(evil.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("../escape.txt"))
            zip.writeText("pwned")
            zip.closeEntry()
        }
        assertFalse(manager.restoreBackup(id, "evil.zip"))
        assertFalse(File(temp.root, "inst1/escape.txt").exists())
        assertEquals("v1", File(temp.root, "inst1/saves/MyWorld/level.dat").readText())
    }

    @Test
    fun `backup zip entry names are relative to the saves folder`() {
        val manager = WorldBackupManager(temp.root)
        val id = instanceWithWorld()
        val backup = manager.createBackup(id)!!
        val names = java.util.zip.ZipFile(backup).use { zip ->
            val result = mutableListOf<String>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) result += entries.nextElement().name
            result
        }
        assertEquals(setOf("MyWorld/level.dat", "MyWorld/playerdata/p.dat"), names.toSet())
    }

    @Test
    fun `backup of missing world returns null and storage usage counts bytes`() {
        val manager = WorldBackupManager(temp.root)
        val id = instanceWithWorld()
        assertEquals(null, manager.createBackup(id, "NoSuchWorld"))
        assertTrue(InstanceManager(temp.root).storageUsage(id) > 0)
    }

    private fun ZipOutputStream.writeText(text: String) = write(text.toByteArray())
}
