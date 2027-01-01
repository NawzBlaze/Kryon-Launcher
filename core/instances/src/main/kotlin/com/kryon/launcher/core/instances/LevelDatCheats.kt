package com.kryon.launcher.core.instances

import java.io.DataInputStream
import java.io.DataOutputStream
import com.kryon.launcher.core.model.AtomicFileWriter
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Enables `allowCommands` (cheats) in an instance's singleplayer worlds.
 *
 * Why: the in-game quick menu's game-mode switcher runs `/gamemode …` through
 * chat, which Minecraft rejects in worlds created without cheats. level.dat is
 * only read when a world loads, so the launcher patches it before the JVM
 * starts — best-effort, one backup, atomic replace.
 *
 * Java Edition has no achievements lockout for cheats (that rule is
 * Bedrock-only), so enabling this costs the player nothing.
 *
 * Failure policy: every entry point swallows errors and reports `false`/`0` —
 * a corrupt or unusual level.dat must never block launching the game.
 */
object LevelDatCheats {

    /**
     * Patches `saves/<world>/level.dat` under [instanceDir] for every world
     * that exists. Returns how many worlds were changed (0 when everything
     * already had cheats on, or on any failure).
     */
    fun enableCheatsForWorlds(instanceDir: File): Int {
        val saves = File(instanceDir, "saves")
        val worlds = saves.listFiles()?.filter { it.isDirectory && File(it, "level.dat").isFile }
            ?: return 0
        var changed = 0
        for (world in worlds) {
            if (enableCheats(File(world, "level.dat"))) changed++
        }
        return changed
    }

    /**
     * Worlds Kryon has changed: the ones that still hold the `level.dat.bak` copy
     * made before its first patch. Used for the Settings disclosure and restore.
     */
    fun worldsKryonChanged(instanceDir: File): List<File> {
        val saves = File(instanceDir, "saves")
        return saves.listFiles()
            ?.filter { it.isDirectory && File(it, "level.dat.bak").isFile }
            ?.sortedBy { it.name }
            ?: emptyList()
    }

    /**
     * Puts each changed world's original `level.dat` back and removes the backup.
     * The restore is a verified atomic replace, the same as the patch. Returns how many
     * worlds were restored. A world whose backup cannot be read is left untouched.
     */
    fun restoreWorlds(instanceDir: File): Int {
        var restored = 0
        for (world in worldsKryonChanged(instanceDir)) {
            val backup = File(world, "level.dat.bak")
            val levelDat = File(world, "level.dat")
            val tmp = File(world, "level.dat.kryonrestore")
            try {
                // Only restore a backup that is a readable level.dat, never a truncated copy.
                backup.copyTo(tmp, overwrite = true)
                val readable = try {
                    tmp.inputStream().use { raw -> GZIPInputStream(raw).use { Nbt.readCompound(DataInputStream(it)) } }
                    true
                } catch (t: Throwable) {
                    false
                }
                if (!readable) continue
                AtomicFileWriter.moveReplacing(tmp, levelDat)
                backup.delete()
                restored++
            } catch (t: Throwable) {
                // Leave the world as it is; the backup stays for a later retry.
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
        return restored
    }

    /** Returns true only when the file was actually rewritten. */
    fun enableCheats(levelDat: File): Boolean {
        if (!levelDat.isFile) return false
        return try {
            val root = levelDat.inputStream().use { raw ->
                GZIPInputStream(raw).use { gzip ->
                    Nbt.readCompound(DataInputStream(gzip))
                }
            }
            val data = root["Data"] as? NbtTag.NbtCompound ?: return false
            val current = data["allowCommands"]
            if (current is NbtTag.NbtByte && current.value != 0.toByte()) return false

            // Keep the first original next to the world; never overwrite it.
            val backup = File(levelDat.parentFile, "level.dat.bak")
            if (!backup.exists()) {
                runCatching { levelDat.copyTo(backup, overwrite = false) }
            }

            val updated = root.withChild("Data", data.withChild("allowCommands", NbtTag.NbtByte(1)))
            val tmp = File(levelDat.parentFile, "level.dat.kryontmp")
            try {
                tmp.outputStream().use { raw ->
                    GZIPOutputStream(raw).use { gzip ->
                        Nbt.writeCompound(DataOutputStream(gzip), updated)
                    }
                }
                // Verify the *written* file before it can replace a world's level.dat:
                // a half-flushed gzip would otherwise be swapped in and the world would
                // refuse to open. Reading it back costs one small file.
                if (!isPatchedLevelDat(tmp)) return false
                // AtomicFileWriter renames atomically on Android/Linux and stages a copy
                // first when the filesystem refuses — the target is never truncated.
                AtomicFileWriter.moveReplacing(tmp, levelDat)
                true
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        } catch (t: Throwable) {
            false
        }
    }

    /**
     * True only when [file] is a readable gzip'd NBT root whose `Data.allowCommands` is on.
     *
     * This is the guard between "wrote a temporary file" and "replaced a world", and it
     * doubles as a codec self-test: if the NBT writer ever emits something it cannot
     * read back (a tag type it forgets to serialise, a truncated string), the world is
     * left exactly as it was instead of being silently corrupted.
     */
    private fun isPatchedLevelDat(file: File): Boolean = try {
        val root = file.inputStream().use { raw ->
            GZIPInputStream(raw).use { gzip ->
                Nbt.readCompound(DataInputStream(gzip))
            }
        }
        val data = root["Data"] as? NbtTag.NbtCompound
        val flag = data?.get("allowCommands") as? NbtTag.NbtByte
        flag != null && flag.value.toInt() != 0
    } catch (t: Throwable) {
        false
    }
}

// ---------------------------------------------------------------------------
// Minimal NBT codec: exactly the tag types a level.dat can contain, preserving
// order and payload bytes so a read→write round-trip is lossless.
// ---------------------------------------------------------------------------

internal sealed class NbtTag {
    class NbtByte(val value: Byte) : NbtTag()
    class NbtShort(val value: Short) : NbtTag()
    class NbtInt(val value: Int) : NbtTag()
    class NbtLong(val value: Long) : NbtTag()
    class NbtFloat(val value: Float) : NbtTag()
    class NbtDouble(val value: Double) : NbtTag()
    class NbtByteArray(val value: ByteArray) : NbtTag()
    class NbtString(val value: String) : NbtTag()
    class NbtList(val elementType: Int, val value: List<NbtTag>) : NbtTag()
    class NbtCompound(val value: LinkedHashMap<String, NbtTag>) : NbtTag() {
        operator fun get(name: String): NbtTag? = value[name]
        fun withChild(name: String, tag: NbtTag): NbtCompound {
            val copy = LinkedHashMap(value)
            copy[name] = tag
            return NbtCompound(copy)
        }
    }
    class NbtIntArray(val value: IntArray) : NbtTag()
    class NbtLongArray(val value: LongArray) : NbtTag()
}

internal object Nbt {
    private const val TAG_END = 0
    private const val TAG_COMPOUND = 10

    fun readCompound(input: DataInputStream): NbtTag.NbtCompound {
        val type = input.readByte().toInt()
        require(type == TAG_COMPOUND) { "level.dat root must be a compound (got tag $type)" }
        input.readUTF() // root name (usually empty)
        return readPayload(TAG_COMPOUND, input) as NbtTag.NbtCompound
    }

    fun writeCompound(output: DataOutputStream, compound: NbtTag.NbtCompound) {
        output.writeByte(TAG_COMPOUND)
        output.writeUTF("") // root name
        writePayload(output, compound)
    }

    private fun readPayload(type: Int, input: DataInputStream): NbtTag = when (type) {
        1 -> NbtTag.NbtByte(input.readByte())
        2 -> NbtTag.NbtShort(input.readShort())
        3 -> NbtTag.NbtInt(input.readInt())
        4 -> NbtTag.NbtLong(input.readLong())
        5 -> NbtTag.NbtFloat(input.readFloat())
        6 -> NbtTag.NbtDouble(input.readDouble())
        7 -> NbtTag.NbtByteArray(ByteArray(input.readInt()).also { input.readFully(it) })
        8 -> NbtTag.NbtString(input.readUTF())
        9 -> {
            val elementType = input.readByte().toInt()
            val size = input.readInt()
            NbtTag.NbtList(elementType, List(size) { readPayload(elementType, input) })
        }
        TAG_COMPOUND -> {
            val children = LinkedHashMap<String, NbtTag>()
            while (true) {
                val childType = input.readByte().toInt()
                if (childType == TAG_END) break
                val name = input.readUTF()
                children[name] = readPayload(childType, input)
            }
            NbtTag.NbtCompound(children)
        }
        11 -> NbtTag.NbtIntArray(IntArray(input.readInt()).also { arr ->
            for (i in arr.indices) arr[i] = input.readInt()
        })
        12 -> NbtTag.NbtLongArray(LongArray(input.readInt()).also { arr ->
            for (i in arr.indices) arr[i] = input.readLong()
        })
        else -> error("Unknown NBT tag type $type")
    }

    private fun writePayload(output: DataOutputStream, tag: NbtTag) {
        when (tag) {
            is NbtTag.NbtByte -> output.writeByte(tag.value.toInt())
            is NbtTag.NbtShort -> output.writeShort(tag.value.toInt())
            is NbtTag.NbtInt -> output.writeInt(tag.value)
            is NbtTag.NbtLong -> output.writeLong(tag.value)
            is NbtTag.NbtFloat -> output.writeFloat(tag.value)
            is NbtTag.NbtDouble -> output.writeDouble(tag.value)
            is NbtTag.NbtByteArray -> {
                output.writeInt(tag.value.size)
                output.write(tag.value)
            }
            is NbtTag.NbtString -> output.writeUTF(tag.value)
            is NbtTag.NbtList -> {
                output.writeByte(tag.elementType)
                output.writeInt(tag.value.size)
                for (child in tag.value) writePayload(output, child)
            }
            is NbtTag.NbtCompound -> {
                for ((name, child) in tag.value) {
                    output.writeByte(typeOf(child))
                    output.writeUTF(name)
                    writePayload(output, child)
                }
                output.writeByte(TAG_END)
            }
            is NbtTag.NbtIntArray -> {
                output.writeInt(tag.value.size)
                for (v in tag.value) output.writeInt(v)
            }
            is NbtTag.NbtLongArray -> {
                output.writeInt(tag.value.size)
                for (v in tag.value) output.writeLong(v)
            }
        }
    }

    private fun typeOf(tag: NbtTag): Int = when (tag) {
        is NbtTag.NbtByte -> 1
        is NbtTag.NbtShort -> 2
        is NbtTag.NbtInt -> 3
        is NbtTag.NbtLong -> 4
        is NbtTag.NbtFloat -> 5
        is NbtTag.NbtDouble -> 6
        is NbtTag.NbtByteArray -> 7
        is NbtTag.NbtString -> 8
        is NbtTag.NbtList -> 9
        is NbtTag.NbtCompound -> TAG_COMPOUND
        is NbtTag.NbtIntArray -> 11
        is NbtTag.NbtLongArray -> 12
    }
}
