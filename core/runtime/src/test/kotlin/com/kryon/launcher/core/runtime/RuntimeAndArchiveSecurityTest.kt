package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RuntimeAndArchiveSecurityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `findBestJre never falls back to older incompatible Java major`() {
        val root = tempFolder.newFolder("runtimes")
        createFakeJre(root, "jre-17", "17.0.21.1", "aarch64", elfMachine = 183)
        createFakeJre(root, "jre-21", "21.0.13.1", "aarch64", elfMachine = 183)

        val mgr = RuntimePackManager(root, activeAbiProvider = { "arm64-v8a" })

        assertEquals(17, mgr.findBestJre(17)?.majorVersion)
        assertEquals(21, mgr.findBestJre(21)?.majorVersion)
        // Must NOT fall back to Java 21 when Java 25 is required
        assertNull(mgr.findBestJre(25))
        // Must NOT use Java 17/21 when Java 8 is required for legacy mods
        assertNull(mgr.findBestJre(8))
    }

    @Test
    fun `findBestJre selects Java 25 and presetForDevice targets jre-25`() {
        val root = tempFolder.newFolder("runtimes25")
        createFakeJre(root, "jre-21", "21.0.13.1", "amd64", elfMachine = 62)
        createFakeJre(root, "jre-25", "25.0.5.1", "amd64", elfMachine = 62)

        val mgr = RuntimePackManager(root, activeAbiProvider = { "x86_64" })
        val jre25 = mgr.findBestJre(25)
        assertNotNull(jre25)
        assertEquals(25, jre25?.majorVersion)

        val preset25 = mgr.presetForDevice(25)
        assertEquals(25, preset25.majorVersion)
        assertTrue(preset25.archiveUrls.any { it.endsWith("/jre-25/bin-x86_64.tar.xz") })
    }

    @Test
    fun `rejects JRE whose ELF machine or release OS_ARCH mismatches active ABI`() {
        val root = tempFolder.newFolder("runtimes-bad-abi")
        // x86_64 ELF (62) + amd64 release on an arm64-v8a process
        createFakeJre(root, "jre-21", "21.0.13.1", "amd64", elfMachine = 62)

        val mgr = RuntimePackManager(root, activeAbiProvider = { "arm64-v8a" })
        assertTrue(mgr.listInstalledJres().isEmpty())
        val inspected = mgr.inspectJreDirectory(File(root, "jre-21"), "arm64-v8a")
        assertTrue(inspected.isFailure)
        assertTrue(inspected.exceptionOrNull()?.message?.contains("Incompatible JRE architecture") == true)
    }

    @Test
    fun `blocks zip path traversal including sibling prefix bypass`() {
        val dest = tempFolder.newFolder("dest")
        val evilZip = buildZipBytes(
            listOf(
                "../evil.txt" to "pwn".toByteArray(),
                "../dest_evil/file.txt" to "pwn".toByteArray()
            )
        )
        var failed = false
        try {
            ArchiveSecurity.extractZipSafe(ByteArrayInputStream(evilZip), dest)
        } catch (_: SecurityException) {
            failed = true
        }
        assertTrue("Expected SecurityException for ZipSlip", failed)
        assertFalse(File(dest.parentFile, "evil.txt").exists())
        assertFalse(File(dest.parentFile, "dest_evil/file.txt").exists())
    }

    @Test
    fun `blocks tar symlink escaping destination directory`() {
        val dest = tempFolder.newFolder("tar_dest")
        val baos = ByteArrayOutputStream()
        XZOutputStream(baos, LZMA2Options(1)).use { xzOut ->
            TarArchiveOutputStream(xzOut).use { tarOut ->
                val sym = TarArchiveEntry("bad_link", TarArchiveEntry.LF_SYMLINK)
                sym.linkName = "../../etc/passwd"
                tarOut.putArchiveEntry(sym)
                tarOut.closeArchiveEntry()
            }
        }
        var failed = false
        try {
            ArchiveSecurity.extractTarXzSafe(
                ByteArrayInputStream(baos.toByteArray()),
                dest,
                createSymlink = { _, _ -> }
            )
        } catch (_: SecurityException) {
            failed = true
        }
        assertTrue("Expected SecurityException for escaping symlink", failed)
    }

    @Test
    fun `enforces archive max entry size limit`() {
        val dest = tempFolder.newFolder("bomb_dest")
        val zipBytes = buildZipBytes(listOf("big.bin" to ByteArray(2048)))
        var failed = false
        try {
            ArchiveSecurity.extractZipSafe(
                ByteArrayInputStream(zipBytes),
                dest,
                maxEntryBytes = 512L
            )
        } catch (_: SecurityException) {
            failed = true
        }
        assertTrue(failed)
    }

    private fun buildZipBytes(entries: List<Pair<String, ByteArray>>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, data) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun createFakeJre(root: File, dirName: String, version: String, osArch: String, elfMachine: Int) {
        val dir = File(root, dirName).apply { mkdirs() }
        File(dir, "release").writeText("JAVA_VERSION=\"$version\"\nOS_ARCH=\"$osArch\"\nOS_NAME=\"Linux\"\n")
        val libDir = File(dir, "lib/jli").apply { mkdirs() }
        val serverDir = File(dir, "lib/server").apply { mkdirs() }
        writeFakeElf(File(libDir, "libjli.so"), elfMachine)
        writeFakeElf(File(serverDir, "libjvm.so"), elfMachine)
    }

    private fun writeFakeElf(file: File, machine: Int) {
        val bytes = ByteArray(24)
        bytes[0] = 0x7f
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 2 // ELFCLASS64
        bytes[5] = 1 // Little endian
        bytes[18] = (machine and 0xFF).toByte()
        bytes[19] = ((machine ushr 8) and 0xFF).toByte()
        file.writeBytes(bytes)
    }
}
