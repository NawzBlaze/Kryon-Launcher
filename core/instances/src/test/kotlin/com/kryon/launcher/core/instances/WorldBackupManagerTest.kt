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
        // The archive carries its own manifest (audit A26) plus world files relative to
        // saves/ — never absolute paths, and never the profile folder itself.
        assertEquals(
            setOf("kryon-backup.json", "MyWorld/level.dat", "MyWorld/playerdata/p.dat"),
            names.toSet()
        )
    }

    @Test
    fun `backup of missing world returns null and storage usage counts bytes`() {
        val manager = WorldBackupManager(temp.root)
        val id = instanceWithWorld()
        assertEquals(null, manager.createBackup(id, "NoSuchWorld"))
        assertTrue(InstanceManager(temp.root).storageUsage(id) > 0)
    }

    // --- atomicity, emptiness and single-world restore (audit A25/A26) ---

    @Test
    fun `a backup is written atomically, so no partial zip can wear a real name`() {
        val manager = WorldBackupManager(temp.root)
        val id = instanceWithWorld()
        val backup = manager.createBackup(id)!!
        // The archive is complete and readable right after createBackup returns...
        assertEquals(true, java.util.zip.ZipFile(backup).use { it.size() > 0 })
        // ...and no temporary file is left behind for the next launch to trip over.
        val leftovers = File(temp.root, "inst1/backups").listFiles()!!.filter { it.name.endsWith(".tmp") }
        assertEquals(emptyList<File>(), leftovers)
    }

    @Test
    fun `an empty saves folder produces no backup at all`() {
        File(temp.root, "inst2/saves").mkdirs()
        val manager = WorldBackupManager(temp.root)
        assertEquals(null, manager.createBackup("inst2"))
        assertEquals(0, manager.listBackups("inst2").size)
    }

    @Test
    fun `restoring an empty archive refuses and leaves the live world alone`() {
        val id = instanceWithWorld()
        val manager = WorldBackupManager(temp.root)
        val empty = File(temp.root, "inst1/backups/empty.zip").apply { parentFile.mkdirs() }
        ZipOutputStream(empty.outputStream()).use { /* no entries at all */ }
        assertFalse(manager.restoreBackup(id, "empty.zip"))
        assertEquals("v1", File(temp.root, "inst1/saves/MyWorld/level.dat").readText())
    }

    @Test
    fun `a truncated archive cannot wipe the worlds folder`() {
        val id = instanceWithWorld()
        val manager = WorldBackupManager(temp.root)
        val truncated = File(temp.root, "inst1/backups/truncated.zip").apply { parentFile.mkdirs() }
        truncated.writeBytes(byteArrayOf(0x50, 0x4b, 0x03, 0x04, 0x00))
        assertFalse(manager.restoreBackup(id, "truncated.zip"))
        assertEquals("v1", File(temp.root, "inst1/saves/MyWorld/level.dat").readText())
    }

    @Test
    fun `a single-world backup restores into its own folder and keeps other worlds`() {
        val id = instanceWithWorld()
        // A second world that must survive the restore.
        File(temp.root, "inst1/saves/Other/level.dat").apply { parentFile.mkdirs() }.writeText("other")
        val manager = WorldBackupManager(temp.root)

        val backup = manager.createBackup(id, "MyWorld")!!
        File(temp.root, "inst1/saves/MyWorld/level.dat").writeText("broken")

        val restored = manager.restoreBackup(id, backup.name)
        assertTrue("lastError=${manager.lastRestoreError}", restored)
        assertEquals("v1", File(temp.root, "inst1/saves/MyWorld/level.dat").readText())
        assertEquals("the other world is untouched", "other", File(temp.root, "inst1/saves/Other/level.dat").readText())
        assertEquals(
            "player data comes back too",
            "data",
            File(temp.root, "inst1/saves/MyWorld/playerdata/p.dat").readText()
        )
    }

    @Test
    fun `an all-worlds backup restores every world`() {
        val id = instanceWithWorld()
        File(temp.root, "inst1/saves/Other/level.dat").apply { parentFile.mkdirs() }.writeText("other")
        val manager = WorldBackupManager(temp.root)
        val backup = manager.createBackup(id)!!
        File(temp.root, "inst1/saves/MyWorld/level.dat").writeText("broken")
        File(temp.root, "inst1/saves/Other/level.dat").writeText("broken")

        assertTrue("lastError=${manager.lastRestoreError}", manager.restoreBackup(id, backup.name))
        assertEquals("v1", File(temp.root, "inst1/saves/MyWorld/level.dat").readText())
        assertEquals("other", File(temp.root, "inst1/saves/Other/level.dat").readText())
    }

    @Test
    fun `the manifest survives world names with spaces and quotes`() {
        val manager = WorldBackupManager(temp.root)
        val id = instanceWithWorld()
        val oddName = "My World \"hardcore\" 2"
        File(temp.root, "inst1/saves/$oddName").mkdirs()
        File(temp.root, "inst1/saves/$oddName/level.dat").writeText("odd")
        val backup = manager.createBackup(id, oddName)!!
        File(temp.root, "inst1/saves/$oddName/level.dat").writeText("broken")

        assertTrue("lastError=${manager.lastRestoreError}", manager.restoreBackup(id, backup.name))
        assertEquals("odd", File(temp.root, "inst1/saves/$oddName/level.dat").readText())
    }

    @Test
    fun `a backup zip from before the manifest is treated as all-worlds`() {
        val id = instanceWithWorld()
        val manager = WorldBackupManager(temp.root)
        val legacy = File(temp.root, "inst1/backups/all-worlds_1.zip").apply { parentFile.mkdirs() }
        ZipOutputStream(legacy.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("MyWorld/level.dat"))
            zip.write("legacy".toByteArray())
            zip.closeEntry()
        }
        File(temp.root, "inst1/saves/MyWorld/level.dat").writeText("broken")
        assertTrue("lastError=${manager.lastRestoreError}", manager.restoreBackup(id, legacy.name))
        assertEquals("legacy", File(temp.root, "inst1/saves/MyWorld/level.dat").readText())
    }

    private fun ZipOutputStream.writeText(text: String) = write(text.toByteArray())
}
