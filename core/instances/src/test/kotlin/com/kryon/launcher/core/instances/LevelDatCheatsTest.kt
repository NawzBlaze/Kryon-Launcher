package com.kryon.launcher.core.instances

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.DataOutputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

class LevelDatCheatsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun writeLevelDat(file: File, allowCommands: Byte, levelName: String = "World") {
        val data = NbtTag.NbtCompound(
            linkedMapOf(
                "LevelName" to NbtTag.NbtString(levelName),
                "allowCommands" to NbtTag.NbtByte(allowCommands),
                "GameTime" to NbtTag.NbtLong(1234567L),
                "DataVersion" to NbtTag.NbtInt(3465),
                "SpawnX" to NbtTag.NbtIntArray(intArrayOf(1, 2, 3))
            )
        )
        val root = NbtTag.NbtCompound(linkedMapOf("Data" to data))
        file.parentFile?.mkdirs()
        file.outputStream().use { raw ->
            GZIPOutputStream(raw).use { gzip ->
                Nbt.writeCompound(DataOutputStream(gzip), root)
            }
        }
    }

    private fun readRoot(file: File): NbtTag.NbtCompound =
        file.inputStream().use { raw ->
            GZIPInputStream(raw).use { gzip ->
                Nbt.readCompound(java.io.DataInputStream(gzip))
            }
        }

    @Test
    fun `enabling cheats flips allowCommands and preserves every other tag`() {
        val levelDat = File(tempFolder.newFolder("world"), "level.dat")
        writeLevelDat(levelDat, allowCommands = 0, levelName = "MyWorld")

        assertTrue(LevelDatCheats.enableCheats(levelDat))

        val root = readRoot(levelDat)
        val data = root["Data"] as NbtTag.NbtCompound
        assertEquals(1.toByte(), (data["allowCommands"] as NbtTag.NbtByte).value)
        // Round-trip fidelity: every other value survives the rewrite.
        assertEquals("MyWorld", (data["LevelName"] as NbtTag.NbtString).value)
        assertEquals(1234567L, (data["GameTime"] as NbtTag.NbtLong).value)
        assertEquals(3465, (data["DataVersion"] as NbtTag.NbtInt).value)
        org.junit.Assert.assertArrayEquals(intArrayOf(1, 2, 3), (data["SpawnX"] as NbtTag.NbtIntArray).value)
        // First original is kept next to the world.
        val backup = File(levelDat.parentFile, "level.dat.bak")
        assertTrue(backup.isFile)
        val backupData = readRoot(backup)["Data"] as NbtTag.NbtCompound
        assertEquals(0.toByte(), (backupData["allowCommands"] as NbtTag.NbtByte).value)
    }

    @Test
    fun `already-enabled world is left untouched and reports false`() {
        val levelDat = File(tempFolder.newFolder("world"), "level.dat")
        writeLevelDat(levelDat, allowCommands = 1)
        val before = levelDat.length()

        assertFalse(LevelDatCheats.enableCheats(levelDat))
        assertEquals(before, levelDat.length())
    }

    @Test
    fun `missing Data compound reports false without touching the file`() {
        val levelDat = File(tempFolder.newFolder("world"), "level.dat")
        val root = NbtTag.NbtCompound(linkedMapOf("Other" to NbtTag.NbtInt(1)))
        levelDat.outputStream().use { raw ->
            GZIPOutputStream(raw).use { gzip ->
                Nbt.writeCompound(DataOutputStream(gzip), root)
            }
        }
        val before = levelDat.length()

        assertFalse(LevelDatCheats.enableCheats(levelDat))
        assertEquals(before, levelDat.length())
    }

    @Test
    fun `garbage file reports false instead of throwing`() {
        val levelDat = File(tempFolder.newFolder("world"), "level.dat")
        levelDat.writeBytes("this is not gzip or nbt".toByteArray())

        assertFalse(LevelDatCheats.enableCheats(levelDat))
    }

    @Test
    fun `enableCheatsForWorlds patches every world under saves and counts them`() {
        val instanceDir = tempFolder.newFolder("instance")
        writeLevelDat(File(instanceDir, "saves/Alpha/level.dat"), allowCommands = 0)
        writeLevelDat(File(instanceDir, "saves/Beta/level.dat"), allowCommands = 1)
        writeLevelDat(File(instanceDir, "saves/Gamma/level.dat"), allowCommands = 0)
        // A folder without level.dat is ignored, not a crash.
        File(instanceDir, "saves/not-a-world").mkdirs()

        val changed = LevelDatCheats.enableCheatsForWorlds(instanceDir)

        assertEquals(2, changed)
        val alpha = readRoot(File(instanceDir, "saves/Alpha/level.dat"))["Data"] as NbtTag.NbtCompound
        assertEquals(1.toByte(), (alpha["allowCommands"] as NbtTag.NbtByte).value)
        // Idempotent second run.
        assertEquals(0, LevelDatCheats.enableCheatsForWorlds(instanceDir))
    }

    @Test
    fun `a patched world is left with no temporary files behind`() {
        val world = tempFolder.newFolder("world")
        val levelDat = File(world, "level.dat")
        writeLevelDat(levelDat, allowCommands = 0)

        assertTrue(LevelDatCheats.enableCheats(levelDat))

        val names = world.listFiles()?.map { it.name }?.sorted().orEmpty()
        assertEquals("only the world file and its one backup", listOf("level.dat", "level.dat.bak"), names)
    }

    @Test
    fun `the patched file is valid gzip NBT - never a half-written world`() {
        val levelDat = File(tempFolder.newFolder("world"), "level.dat")
        writeLevelDat(levelDat, allowCommands = 0)

        assertTrue(LevelDatCheats.enableCheats(levelDat))

        // Reading it back is the same check the launcher performs before it swaps the
        // file in: if this throws, a world would not open.
        val data = readRoot(levelDat)["Data"] as NbtTag.NbtCompound
        assertEquals(1.toByte(), (data["allowCommands"] as NbtTag.NbtByte).value)
    }

    @Test
    fun `a world name outside ASCII survives the rewrite`() {
        val levelDat = File(tempFolder.newFolder("world"), "level.dat")
        writeLevelDat(levelDat, allowCommands = 0, levelName = "Pokémon 世界 — ümlaut")

        assertTrue(LevelDatCheats.enableCheats(levelDat))

        val data = readRoot(levelDat)["Data"] as NbtTag.NbtCompound
        assertEquals("Pokémon 世界 — ümlaut", (data["LevelName"] as NbtTag.NbtString).value)
    }

    @Test
    fun `an unreadable level dat is never replaced`() {
        val world = tempFolder.newFolder("world")
        val levelDat = File(world, "level.dat")
        val original = "not gzip".toByteArray()
        levelDat.writeBytes(original)

        assertFalse(LevelDatCheats.enableCheats(levelDat))

        assertTrue("bytes must be untouched", levelDat.readBytes().contentEquals(original))
        assertEquals(listOf("level.dat"), world.listFiles()?.map { it.name }?.sorted().orEmpty())
    }

    @Test
    fun `instance without saves reports zero`() {
        val instanceDir = tempFolder.newFolder("empty-instance")
        assertEquals(0, LevelDatCheats.enableCheatsForWorlds(instanceDir))
    }

    @Test
    fun `restore puts the original level dat back and lists only Kryon-changed worlds`() {
        val instanceDir = tempFolder.newFolder("instance")
        val changed = File(instanceDir, "saves/Changed/level.dat")
        val untouched = File(instanceDir, "saves/Untouched/level.dat")
        writeLevelDat(changed, allowCommands = 0, levelName = "Changed")
        writeLevelDat(untouched, allowCommands = 0, levelName = "Untouched")
        assertTrue(LevelDatCheats.enableCheats(changed))

        assertEquals(listOf("Changed"), LevelDatCheats.worldsKryonChanged(instanceDir).map { it.name })

        assertEquals(1, LevelDatCheats.restoreWorlds(instanceDir))

        val restored = readRoot(changed)["Data"] as NbtTag.NbtCompound
        assertEquals(0.toByte(), (restored["allowCommands"] as NbtTag.NbtByte).value)
        assertEquals("Changed", (restored["LevelName"] as NbtTag.NbtString).value)
        assertFalse(File(changed.parentFile, "level.dat.bak").exists())
        assertTrue(LevelDatCheats.worldsKryonChanged(instanceDir).isEmpty())
        assertEquals(0, LevelDatCheats.restoreWorlds(instanceDir))
    }
}
