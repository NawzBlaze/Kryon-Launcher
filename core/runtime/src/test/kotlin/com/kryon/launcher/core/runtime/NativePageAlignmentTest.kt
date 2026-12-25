package com.kryon.launcher.core.runtime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativePageAlignmentTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `a 16 KB aligned library is loadable on a 16 KB page device`() {
        val lib = writeLib("libjvm.so", elf64(listOf(16384, 16384)))
        val result = NativePageAlignment.inspect(lib)
        assertTrue(result.isElf)
        assertEquals(64, result.elfClass)
        assertEquals(16384, result.minLoadAlign)
        assertTrue(result.isCompatibleWith(NativePageAlignment.PAGE_16K))
        assertTrue(result.describe(NativePageAlignment.PAGE_16K).contains("ok on 16384B pages"))
    }

    @Test
    fun `a 4 KB aligned library is rejected on a 16 KB page device`() {
        // This is the shape of an Android 15+ native-load failure: the linker
        // cannot map the segments, the download of libjvm.so never becomes code.
        val lib = writeLib("libjvm.so", elf64(listOf(4096, 4096)))
        val result = NativePageAlignment.inspect(lib)
        assertEquals(4096, result.minLoadAlign)
        assertFalse(result.isCompatibleWith(NativePageAlignment.PAGE_16K))
        assertTrue(result.describe(NativePageAlignment.PAGE_16K).contains("MISALIGNED"))
        // ...and is perfectly fine on the 4 KB devices the launcher already supports.
        assertTrue(result.isCompatibleWith(NativePageAlignment.PAGE_4K))
    }

    @Test
    fun `mixed segments are judged by the smallest alignment`() {
        val lib = writeLib("libmixed.so", elf64(listOf(16384, 4096)))
        val result = NativePageAlignment.inspect(lib)
        assertEquals(4096, result.minLoadAlign)
        assertEquals(16384, result.maxLoadAlign)
        assertFalse(result.isCompatibleWith(NativePageAlignment.PAGE_16K))
    }

    @Test
    fun `32-bit ELF headers are parsed with their own program header layout`() {
        val lib = writeLib("libjli32.so", elf32(listOf(4096)))
        val result = NativePageAlignment.inspect(lib)
        assertTrue(result.isElf)
        assertEquals(32, result.elfClass)
        assertEquals(4096, result.minLoadAlign)
    }

    @Test
    fun `non-ELF and truncated files are reported, never thrown`() {
        val text = tmp.newFile("notes.txt").apply { writeText("not a library at all, just text") }
        assertFalse(NativePageAlignment.inspect(text).isElf)
        assertNull(NativePageAlignment.inspect(text).minLoadAlign)

        val truncated = tmp.newFile("truncated.so").apply { writeBytes(elf64(listOf(4096)).copyOf(40)) }
        val result = NativePageAlignment.inspect(truncated)
        assertTrue(result.file == "truncated.so")

        val missing = File(tmp.root, "missing.so")
        assertFalse(NativePageAlignment.inspect(missing).isElf)
    }

    @Test
    fun `only the misaligned libraries are listed as incompatibilities`() {
        val good = writeLib("libgood.so", elf64(listOf(16384)))
        val bad = writeLib("libbad.so", elf64(listOf(4096)))
        val list = NativePageAlignment.incompatibilities(listOf(good, bad), NativePageAlignment.PAGE_16K)
        assertEquals(1, list.size)
        assertEquals("libbad.so", list.first().file)
        // On a 4 KB device nothing is ever incompatible, so no false alarms there.
        assertTrue(NativePageAlignment.incompatibilities(listOf(good, bad), NativePageAlignment.PAGE_4K).isEmpty())
    }

    private fun writeLib(name: String, bytes: ByteArray): File =
        tmp.newFile(name).apply { writeBytes(bytes) }

    /** Minimal little-endian ELF64 with one PT_LOAD per alignment in [aligns]. */
    private fun elf64(aligns: List<Int>): ByteArray {
        val phoff = 64
        val phentsize = 56
        val bytes = ByteArray(phoff + phentsize * aligns.size)
        magic(bytes, is64 = true, machine = 183)
        putLong(bytes, 32, phoff.toLong())
        putShort(bytes, 54, phentsize)
        putShort(bytes, 56, aligns.size)
        aligns.forEachIndexed { index, align ->
            val base = phoff + index * phentsize
            putInt(bytes, base, 1)              // p_type = PT_LOAD
            putLong(bytes, base + 32, 0x1000)   // p_filesz
            putLong(bytes, base + 40, 0x1000)   // p_memsz
            putLong(bytes, base + 48, align.toLong()) // p_align
        }
        return bytes
    }

    /** Minimal little-endian ELF32 with one PT_LOAD per alignment in [aligns]. */
    private fun elf32(aligns: List<Int>): ByteArray {
        val phoff = 52
        val phentsize = 32
        val bytes = ByteArray(phoff + phentsize * aligns.size)
        magic(bytes, is64 = false, machine = 40)
        putInt(bytes, 28, phoff)      // e_phoff
        putShort(bytes, 42, phentsize)
        putShort(bytes, 44, aligns.size)
        aligns.forEachIndexed { index, align ->
            val base = phoff + index * phentsize
            putInt(bytes, base, 1)            // p_type = PT_LOAD
            putInt(bytes, base + 16, 0x1000)  // p_filesz
            putInt(bytes, base + 20, 0x1000)  // p_memsz
            putInt(bytes, base + 28, align)   // p_align
        }
        return bytes
    }

    private fun magic(bytes: ByteArray, is64: Boolean, machine: Int) {
        bytes[0] = 0x7f
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = if (is64) 2 else 1 // EI_CLASS
        bytes[5] = 1                  // EI_DATA = little endian
        bytes[6] = 1                  // EI_VERSION
        putShort(bytes, 16, 3)        // e_type = ET_DYN
        putShort(bytes, 18, machine)  // e_machine
        putInt(bytes, 20, 1)          // e_version
    }

    private fun putShort(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xff).toByte()
        bytes[offset + 1] = ((value shr 8) and 0xff).toByte()
    }

    private fun putInt(bytes: ByteArray, offset: Int, value: Int) {
        for (i in 0..3) bytes[offset + i] = ((value shr (8 * i)) and 0xff).toByte()
    }

    private fun putLong(bytes: ByteArray, offset: Int, value: Long) {
        for (i in 0..7) bytes[offset + i] = ((value shr (8 * i)) and 0xff).toByte()
    }
}
