package com.kryon.launcher.core.instances

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageCleanerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun profile(): File = File(temp.root, "inst1").apply { mkdirs() }

    private fun file(path: String, sizeBytes: Int = 16, ageMs: Long = 0L): File {
        val f = File(temp.root, "inst1/$path")
        f.parentFile?.mkdirs()
        f.writeBytes(ByteArray(sizeBytes))
        if (ageMs > 0) f.setLastModified(System.currentTimeMillis() - ageMs)
        return f
    }

    @Test
    fun `keeps the newest backups and removes the rest`() {
        profile()
        val newest = file("backups/all-worlds_3.zip", sizeBytes = 100)
        val middle = file("backups/all-worlds_2.zip", sizeBytes = 100, ageMs = 60_000)
        val oldest = file("backups/all-worlds_1.zip", sizeBytes = 100, ageMs = 120_000)
        val report = StorageCleaner(temp.root).clean("inst1", keepBackups = 1)

        assertTrue("newest backup must survive", newest.exists())
        assertFalse(middle.exists())
        assertFalse(oldest.exists())
        assertEquals(2, report.deletedFiles)
        assertEquals(200L, report.freedBytes)
    }

    @Test
    fun `removes crash dumps, old crash reports and rotated logs`() {
        profile()
        val dump = file("hs_err_pid1234.log", sizeBytes = 4096)
        val oldCrash = file("crash-reports/crash-1.txt", sizeBytes = 512, ageMs = 200_000)
        val newCrash = file("crash-reports/crash-2.txt", sizeBytes = 512)
        val oldGz = file("logs/2026-12-01-1.log.gz", sizeBytes = 256, ageMs = 200_000)
        val newGz = file("logs/2026-12-20-1.log.gz", sizeBytes = 256)
        val liveLog = file("logs/latest.log", sizeBytes = 128)

        val report = StorageCleaner(temp.root).clean("inst1", keepCrashReports = 1, keepLogs = 1)

        assertFalse(dump.exists())
        assertFalse(oldCrash.exists())
        assertTrue(newCrash.exists())
        assertFalse(oldGz.exists())
        assertTrue("newest rotated log survives", newGz.exists())
        assertTrue("the live log is never touched", liveLog.exists())
        assertEquals(3, report.deletedFiles)
    }

    @Test
    fun `clears the staging of an interrupted restore, but not a parked world`() {
        profile()
        file(".restore-staging/MyWorld/level.dat", sizeBytes = 64)
        file(".worlds-old/MyWorld/level.dat", sizeBytes = 64)
        file("backups/all-worlds_1.zip.tmp", sizeBytes = 32)
        val report = StorageCleaner(temp.root).clean("inst1")

        assertFalse(File(temp.root, "inst1/.restore-staging").exists())
        assertTrue(
            "a parked world that never made it back to saves/ may be the only copy",
            File(temp.root, "inst1/.worlds-old/MyWorld/level.dat").exists()
        )
        assertFalse(File(temp.root, "inst1/backups/all-worlds_1.zip.tmp").exists())
        assertTrue(report.freedBytes >= 96L)
    }

    @Test
    fun `removes a parked world once it is back in saves`() {
        profile()
        file("saves/MyWorld/level.dat", sizeBytes = 64)
        file(".worlds-old/MyWorld/level.dat", sizeBytes = 64)

        val report = StorageCleaner(temp.root).clean("inst1")

        assertFalse(File(temp.root, "inst1/.worlds-old").exists())
        assertEquals(64L, report.freedBytes)
    }

    @Test
    fun `keeps a parked world whose saves copy lost its level_dat`() {
        profile()
        file("saves/MyWorld/session.lock", sizeBytes = 8)
        file(".worlds-old/MyWorld/level.dat", sizeBytes = 64)

        StorageCleaner(temp.root).clean("inst1")

        assertTrue(File(temp.root, "inst1/.worlds-old/MyWorld/level.dat").exists())
    }

    @Test
    fun `never touches the profile itself`() {
        profile()
        val saves = file("saves/MyWorld/level.dat", sizeBytes = 64)
        val mod = file("mods/sodium.jar", sizeBytes = 64)
        val config = file("config/options.txt", sizeBytes = 64)
        val meta = file("kryon.json", sizeBytes = 64)
        // Ten backups, the backup manager's own cap. The cleaner must leave the newest
        // DEFAULT_KEEP_BACKUPS (5) of them alone and touch nothing else.
        (1..10).forEach { file("backups/all-worlds_$it.zip", sizeBytes = 10, ageMs = it * 1000L) }

        StorageCleaner(temp.root).clean("inst1")

        assertTrue(saves.exists())
        assertTrue(mod.exists())
        assertTrue(config.exists())
        assertTrue("profile metadata survives", meta.exists())
        assertEquals(
            "the newest backups survive, up to the keep count",
            StorageCleaner.DEFAULT_KEEP_BACKUPS,
            File(temp.root, "inst1/backups").listFiles()!!.size
        )
    }

    @Test
    fun `a tidy profile reports nothing to do`() {
        profile()
        file("saves/MyWorld/level.dat")
        val report = StorageCleaner(temp.root).clean("inst1")
        assertEquals(0L, report.freedBytes)
        assertEquals(0, report.deletedFiles)
        assertEquals("Already tidy — nothing to remove.", report.summary())
    }

    @Test
    fun `a nonsense instance id cannot escape the instances root`() {
        profile()
        file("saves/MyWorld/level.dat")
        assertTrue(StorageCleaner(temp.root).clean("../..").freedBytes == 0L)
        assertTrue(StorageCleaner(temp.root).clean("..").deletedFiles == 0)
        assertTrue(StorageCleaner(temp.root).clean("").freedBytes == 0L)
        assertTrue(File(temp.root, "inst1/saves/MyWorld/level.dat").exists())
    }

    @Test
    fun `the summary names what was removed and how much`() {
        profile()
        file("backups/all-worlds_1.zip", sizeBytes = 2 * 1024 * 1024, ageMs = 100_000)
        file("backups/all-worlds_2.zip", sizeBytes = 2 * 1024 * 1024)
        val report = StorageCleaner(temp.root).clean("inst1", keepBackups = 1)
        val summary = report.summary()
        assertTrue(summary, summary.startsWith("Freed 2 MB"))
        assertTrue(summary, "old backups" in summary)
    }
}
