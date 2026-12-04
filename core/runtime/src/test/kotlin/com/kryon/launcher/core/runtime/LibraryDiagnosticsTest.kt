package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LibraryDiagnosticsTest {

    @get:Rule
    val temp = TemporaryFolder()

    /** Minimal but valid ELF64 little-endian header with the given e_machine. */
    private fun elfFile(name: String, machine: Int): File {
        val bytes = ByteArray(64)
        bytes[0] = 0x7f
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 2   // ELFCLASS64
        bytes[5] = 1   // little endian
        bytes[18] = (machine and 0xFF).toByte()
        bytes[19] = ((machine shr 8) and 0xFF).toByte()
        return temp.newFile(name).apply { writeBytes(bytes) }
    }

    @Test
    fun `jre library is classified separately from external engine libraries`() {
        val jreRoot = temp.newFolder("jre")
        val server = File(jreRoot, "lib/aarch64/server").apply { mkdirs() }
        val jvm = File(server, "libjvm.so").apply { writeBytes(ByteArray(64)) }
        val jli = File(jreRoot, "lib/aarch64/libjli.so").apply { writeBytes(ByteArray(64)) }
        val engine = temp.newFolder("engine")
        File(engine, "libpojavexec.so").writeBytes(ByteArray(64))

        val entries = LibraryDiagnostics.collect(
            jreRoot = jreRoot.absolutePath,
            libJliPath = jli.absolutePath,
            jreArchSubdirs = listOf("aarch64"),
            engineDir = engine.absolutePath,
            extraEngineLibs = emptyList(),
            rendererLibPath = "",
            activeAbi = "arm64-v8a",
            loadLog = null
        )

        val jvmEntry = entries.first { it.name == "libjvm.so" }
        assertEquals(LibraryDiagnostics.Origin.JRE, jvmEntry.origin)
        assertTrue(jvmEntry.exists)

        val pojav = entries.first { it.name == "libpojavexec.so" }
        assertEquals(
            "an engine library must never be described as repo-verified",
            LibraryDiagnostics.Origin.EXTERNAL_ENGINE,
            pojav.origin
        )
        assertTrue(pojav.origin.label.contains("NOT built by this repository"))
    }

    @Test
    fun `elf abi is read and mismatches are called out`() {
        val engine = temp.newFolder("engine2")
        // 183 = EM_AARCH64 (arm64-v8a), 40 = EM_ARM (armeabi-v7a)
        val arm64 = elfFile("libjvm.so", 183)
        val arm32 = elfFile("libpojavexec.so", 40)
        arm64.renameTo(File(engine, "libjvm.so"))
        arm32.renameTo(File(engine, "libpojavexec.so"))

        val entries = LibraryDiagnostics.collect(
            jreRoot = "",
            libJliPath = "",
            jreArchSubdirs = emptyList(),
            engineDir = engine.absolutePath,
            extraEngineLibs = listOf("libjvm.so"),
            rendererLibPath = "",
            activeAbi = "arm64-v8a",
            loadLog = null
        )
        val report = LibraryDiagnostics.render(entries, "arm64-v8a")
        assertTrue("the 32-bit library must be flagged", report.contains("ABI MISMATCH"))
        assertTrue(report.contains("libpojavexec.so"))
        assertTrue(report.contains("built for armeabi-v7a"))
    }

    @Test
    fun `sha256 prefix is stable and short`() {
        val f = temp.newFile("x.so").apply { writeText("kryon") }
        val a = LibraryDiagnostics.sha256Prefix(f)
        val b = LibraryDiagnostics.sha256Prefix(f)
        assertTrue(a != null && b != null)
        assertEquals("must be deterministic", a, b)
        assertEquals("16 hex chars by default", 16, a!!.length)
        assertTrue(a.matches(Regex("[0-9a-f]{16}")))
    }

    @Test
    fun `missing libraries are reported as absent, not as loaded`() {
        val engine = temp.newFolder("empty")
        val entries = LibraryDiagnostics.collect(
            jreRoot = "",
            libJliPath = "",
            jreArchSubdirs = emptyList(),
            engineDir = engine.absolutePath,
            extraEngineLibs = emptyList(),
            rendererLibPath = "",
            activeAbi = "arm64-v8a",
            loadLog = null
        )
        val pojav = entries.first { it.name == "libpojavexec.so" }
        assertFalse(pojav.exists)
        assertNull(pojav.sha256Prefix)
        assertTrue(pojav.render().contains("not attempted"))
    }

    @Test
    fun `recorded load failures appear in the rendered report`() {
        val engine = temp.newFolder("engine3")
        File(engine, "libpojavexec.so").writeBytes(ByteArray(16))
        val log = LibraryDiagnostics.LoadLog()
        log.record("libpojavexec.so", LibraryDiagnostics.LoadResult.Failed("dlopen failed: empty/missing DT_HASH"))

        val entries = LibraryDiagnostics.collect(
            jreRoot = "",
            libJliPath = "",
            jreArchSubdirs = emptyList(),
            engineDir = engine.absolutePath,
            extraEngineLibs = emptyList(),
            rendererLibPath = "",
            activeAbi = "arm64-v8a",
            loadLog = log
        )
        val report = LibraryDiagnostics.render(entries, "arm64-v8a")
        assertTrue(report.contains("LOAD FAILURES"))
        assertTrue(report.contains("DT_HASH"))
        assertTrue("external behaviour must be disclaimed", report.contains("cannot be"))
    }
}
