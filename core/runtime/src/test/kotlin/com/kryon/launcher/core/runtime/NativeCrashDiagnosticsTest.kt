package com.kryon.launcher.core.runtime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NativeCrashDiagnosticsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `SDL path prefers the LWJGL override and falls back to the engine pack`() {
        val explicit = File(tmp.root, "explicitSDL.so").absolutePath
        assertEquals(
            explicit,
            NativeCrashDiagnostics.resolveSdlLibraryPath(
                listOf("${NativeCrashDiagnostics.SDL_LIBRARY_ARG}$explicit"),
                tmp.root.absolutePath
            )
        )
        assertEquals(
            File(tmp.root, "libSDL3.so").absolutePath,
            NativeCrashDiagnostics.resolveSdlLibraryPath(emptyList(), tmp.root.absolutePath)
        )
        assertNull(NativeCrashDiagnostics.resolveSdlLibraryPath(emptyList(), ""))
    }

    @Test
    fun `SDL diagnostics are limited to SDL and version 26 reports`() {
        assertTrue(NativeCrashDiagnostics.shouldIncludeSdl("26.4"))
        assertTrue(NativeCrashDiagnostics.shouldIncludeSdl("1.21.1", reportText = "libSDL3.so"))
        assertTrue(NativeCrashDiagnostics.shouldIncludeSdl("1.21.1", javaMajor = 25))
        assertFalse(NativeCrashDiagnostics.shouldIncludeSdl("1.21.1", reportText = "GLFW"))
    }

    @Test
    fun `library report includes identity hash ABI and alignment`() {
        val lib = tmp.newFile("libSDL3.so").apply { writeBytes(elf64()) }
        val report = NativeCrashDiagnostics.sdlLibraryReport(
            libraryPath = lib.absolutePath,
            rendererId = "mobile_glues",
            mainReadyStatus = "returned true",
            pageSize = PAGE_16K
        )
        assertTrue(report.contains("Resolved library: ${lib.absolutePath}"))
        assertTrue(report.contains("SHA-256: ${ArchiveSecurity.sha256Hex(lib)}"))
        assertTrue(report.contains("ELF: class=64, ABI=arm64-v8a"))
        assertTrue(report.contains("ok on 16384B pages"))
        assertTrue(report.contains("Renderer: mobile_glues"))
        assertTrue(report.contains("SDL_SetMainReady: returned true"))
    }

    @Test
    fun `engine library provenance uses the configured engine directory`() {
        val lib = tmp.newFile("libpojavexec.so").apply { writeBytes(elf64()) }
        val report = NativeCrashDiagnostics.nativeEngineLibraryReport(
            reportText = "# Problematic frame:\n# C [libpojavexec.so+0xa470] pojavInit+0x100",
            nativeEngineDir = tmp.root.absolutePath,
            rendererId = "mobile_glues",
            pageSize = PAGE_16K
        )
        assertTrue(report.contains("=== Native engine library ==="))
        assertTrue(report.contains("Library: libpojavexec.so"))
        assertTrue(report.contains("Resolved library: ${lib.absolutePath}"))
        assertTrue(report.contains("SHA-256: ${ArchiveSecurity.sha256Hex(lib)}"))
        assertTrue(report.contains("ELF: class=64, ABI=arm64-v8a"))
        assertTrue(report.contains("ok on 16384B pages"))
        assertEquals(
            "",
            NativeCrashDiagnostics.nativeEngineLibraryReport(
                reportText = "C [libc.so+0xba810]",
                nativeEngineDir = tmp.root.absolutePath
            )
        )
    }

    @Test
    fun `a missing library is reported without throwing`() {
        val report = NativeCrashDiagnostics.sdlLibraryReport(
            libraryPath = File(tmp.root, "missing.so").absolutePath,
            mainReadyStatus = "returned false"
        )
        assertTrue(report.contains("File: missing or not readable"))
        assertTrue(report.contains("SDL_SetMainReady: returned false"))
    }

    private companion object {
        const val PAGE_16K = 16_384
    }

    /** Minimal little-endian ELF64 with one 16 KB-aligned PT_LOAD segment. */
    private fun elf64(): ByteArray {
        val bytes = ByteArray(64 + 56)
        bytes[0] = 0x7f
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 2 // ELFCLASS64
        bytes[5] = 1 // little endian
        bytes[6] = 1 // ELF version
        putShort(bytes, 16, 3) // ET_DYN
        putShort(bytes, 18, 183) // EM_AARCH64
        putInt(bytes, 20, 1)
        putLong(bytes, 32, 64) // e_phoff
        putShort(bytes, 54, 56) // e_phentsize
        putShort(bytes, 56, 1) // e_phnum
        putInt(bytes, 64, 1) // PT_LOAD
        putLong(bytes, 64 + 48, 16_384) // p_align
        return bytes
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
