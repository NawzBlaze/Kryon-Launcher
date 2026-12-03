package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.Assume.assumeNoException
import org.junit.rules.TemporaryFolder
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import com.kryon.launcher.core.model.RendererBackend
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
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
    fun `Java readiness compatibility mirrors version-specific runtime fallback rules`() {
        assertTrue(JavaRuntimeCompatibility.isMajorCompatible(8, 8))
        assertFalse(JavaRuntimeCompatibility.isMajorCompatible(21, 8))
        assertTrue(JavaRuntimeCompatibility.isMajorCompatible(17, 11))
        assertFalse(JavaRuntimeCompatibility.isMajorCompatible(21, 17))
        assertTrue(JavaRuntimeCompatibility.isMajorCompatible(21, 19))
        assertFalse(JavaRuntimeCompatibility.isMajorCompatible(17, 21))
        assertTrue(JavaRuntimeCompatibility.isMajorCompatible(25, 25))
        assertFalse(JavaRuntimeCompatibility.isMajorCompatible(21, 25))
        assertTrue(JavaRuntimeCompatibility.isMajorCompatible(26, 25))
    }

    @Test
    fun `preset selection refuses to silently substitute Java 25 for newer requirements`() {
        val error = runCatching { RuntimePackManager.resolvePresetMajor(26) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error?.message.orEmpty().contains("required Java 26"))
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
    fun `rejects Java launcher ELF ABI mismatch even when libjli and libjvm match`() {
        val root = tempFolder.newFolder("runtimes-java-abi")
        createFakeJre(root, "jre-21", "21.0.13.1", "aarch64", elfMachine = 183)
        writeFakeElf(File(root, "jre-21/bin/java"), machine = 62)

        val inspected = RuntimePackManager(root, activeAbiProvider = { "arm64-v8a" })
            .inspectJreDirectory(File(root, "jre-21"), "arm64-v8a")
        assertTrue(inspected.isFailure)
        assertTrue(inspected.exceptionOrNull()?.message?.contains("bin/java ELF: x86_64") == true)
    }

    @Test
    fun `tar extraction preserves owner execute mode and leaves data files non executable`() {
        val dest = tempFolder.newFolder("tar_mode_dest")
        val tarBytes = buildTarBytes(
            listOf(
                Triple("bin/java", "launcher".toByteArray(), 0b111_101_101),
                Triple("conf/release", "metadata".toByteArray(), 0b110_100_100)
            )
        )
        ArchiveSecurity.extractTarXzSafe(ByteArrayInputStream(tarBytes), dest)
        assumePosixPermissions(File(dest, "bin/java"))

        assertTrue(File(dest, "bin/java").canExecute())
        assertFalse(File(dest, "conf/release").canExecute())
    }

    @Test
    fun `post preparation restores owner execute for launcher after mode loss`() {
        val root = tempFolder.newFolder("runtime-mode-restore")
        val jre = File(root, "jre-21")
        createFakeJre(root, "jre-21", "21.0.13.1", "aarch64", elfMachine = 183)
        val java = File(jre, "bin/java")
        val binDir = java.parentFile
        assumePosixPermissions(java)
        assertTrue(java.setExecutable(false, false))
        assertTrue(binDir.setExecutable(false, false))
        assertFalse(java.canExecute())
        assertFalse(binDir.canExecute())

        RuntimePackManager(root, activeAbiProvider = { "arm64-v8a" })
            .postPrepareJre(jre, engineDir = null, activeAbi = "arm64-v8a")

        assertTrue(java.canExecute())
        assertTrue(binDir.canExecute())
    }

    @Test
    fun `launch diagnostics separate file ABI mode mount policy and Android app-data policy`() {
        val root = tempFolder.newFolder("diagnostics")
        val java = File(root, "bin/java").apply { parentFile?.mkdirs() }
        writeFakeElf(java, machine = 183)
        assumePosixPermissions(java)
        java.setExecutable(false, false)
        val mounts = "tmpfs / tmpfs rw,nosuid,nodev,noexec,relatime 0 0\n"

        val diagnostic = JavaLaunchDiagnostics.inspect(
            javaFile = java,
            expectedAbi = "arm64-v8a",
            androidApi = 35,
            targetSdk = 35,
            mountTable = mounts
        )

        assertTrue(diagnostic.exists)
        assertTrue(diagnostic.isRegularFile)
        assertEquals("arm64-v8a", diagnostic.elfAbi)
        assertEquals("0644", diagnostic.mode)
        assertFalse(diagnostic.ownerExecuteBit)
        assertTrue(diagnostic.parentDirectoriesTraversable)
        assertEquals(true, diagnostic.noExecMount)
        assertFalse(diagnostic.androidDataExecPolicyMayDeny)
        assertTrue(diagnostic.toReportString().contains("canonical path"))
        assertTrue(diagnostic.toReportString().contains("ELF64"))

        val appDataRisk = JavaLaunchDiagnostics.inspect(
            javaFile = File("/data/user/0/example/files/runtimes/jre-21/bin/java"),
            expectedAbi = "arm64-v8a",
            androidApi = 35,
            targetSdk = 35,
            mountTable = null,
            selinuxContext = "u:object_r:app_data_file:s0"
        )
        assertTrue(appDataRisk.androidDataExecPolicyMayDeny)
        assertTrue(appDataRisk.toReportString().contains("SELinux context=u:object_r:app_data_file:s0"))
    }

    @Test
    fun `launch diagnostics identify broken Java symlink separately from missing file`() {
        val root = tempFolder.newFolder("broken-java-link")
        val java = File(root, "bin/java").apply { parentFile?.mkdirs() }
        try {
            Files.createSymbolicLink(java.toPath(), File("missing-java-target").toPath())
        } catch (error: Exception) {
            assumeNoException("Symbolic links are not available on this test host", error)
        }

        val diagnostic = JavaLaunchDiagnostics.inspect(
            javaFile = java,
            expectedAbi = "arm64-v8a",
            androidApi = 35,
            targetSdk = 35,
            mountTable = null
        )

        assertFalse(diagnostic.exists)
        assertTrue(diagnostic.isSymbolicLink)
        assertEquals("broken symlink", diagnostic.fileType)
        assertNull(diagnostic.elfAbi)
    }

    @Test
    fun `process library path excludes JRE server while native linker path retains it`() {
        val root = tempFolder.newFolder("paths")
        val jre = File(root, "jre-21").apply { mkdirs() }
        File(jre, "lib/server").mkdirs()
        val appNative = File(root, "app-lib").apply { mkdirs() }
        val manager = RendererPackManager(root, activeAbiProvider = { "arm64-v8a" })

        val processPath = manager.buildProcessLibraryPath(
            nativeLibDir = appNative.absolutePath,
            backend = RendererBackend.MOBILE_GLUES
        )
        val runtimePath = manager.buildNativeLibraryPath(
            nativeLibDir = appNative.absolutePath,
            backend = RendererBackend.MOBILE_GLUES,
            jreRootDir = jre
        )

        assertFalse(processPath.split(File.pathSeparator).any { it == File(jre, "lib/server").absolutePath })
        assertTrue(runtimePath.split(File.pathSeparator).contains(File(jre, "lib/server").absolutePath))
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

    private fun assumePosixPermissions(file: File) {
        try {
            Files.getPosixFilePermissions(file.toPath())
        } catch (error: Exception) {
            assumeNoException("POSIX mode bits are not available on this test host", error)
        }
    }

    private fun buildTarBytes(entries: List<Triple<String, ByteArray, Int>>): ByteArray {
        val baos = ByteArrayOutputStream()
        XZOutputStream(baos, LZMA2Options(1)).use { xzOut ->
            TarArchiveOutputStream(xzOut).use { tarOut ->
                entries.forEach { (name, bytes, mode) ->
                    val entry = TarArchiveEntry(name).apply {
                        size = bytes.size.toLong()
                        this.mode = mode
                    }
                    tarOut.putArchiveEntry(entry)
                    tarOut.write(bytes)
                    tarOut.closeArchiveEntry()
                }
            }
        }
        return baos.toByteArray()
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
        val binDir = File(dir, "bin").apply { mkdirs() }
        val libDir = File(dir, "lib/jli").apply { mkdirs() }
        val serverDir = File(dir, "lib/server").apply { mkdirs() }
        writeFakeElf(File(binDir, "java"), elfMachine).setExecutable(true, false)
        writeFakeElf(File(libDir, "libjli.so"), elfMachine)
        writeFakeElf(File(serverDir, "libjvm.so"), elfMachine)
    }

    private fun writeFakeElf(file: File, machine: Int): File {
        file.parentFile?.mkdirs()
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
        return file
    }

    @Test
    fun `a runtime archive with the wrong digest is rejected before it is unpacked`() {
        val archive = tempFolder.newFile("jre-part.tar.xz")
        archive.writeBytes(ByteArray(4096) { (it % 251).toByte() })

        val actual = RuntimePackManager().sha256Hex(archive)
        assertEquals(64, actual.length)

        // Correct digest: accepted.
        RuntimePackManager().verifyArchiveDigest(archive, actual)
        RuntimePackManager().verifyArchiveDigest(archive, actual.uppercase())

        // Wrong digest: must throw, and the message must say it was not installed.
        var thrown: Throwable? = null
        try {
            RuntimePackManager().verifyArchiveDigest(archive, "0".repeat(64))
        } catch (e: Throwable) {
            thrown = e
        }
        assertNotNull("a digest mismatch must fail the install", thrown)
        val message = thrown!!.message.orEmpty()
        assertTrue("message should name the archive: $message", message.contains("jre-part.tar.xz"))
        assertTrue("message should say it was not installed: $message", message.contains("not installed"))

        // No pinned digest: documented as allowed so an unpinned runtime still installs.
        RuntimePackManager().verifyArchiveDigest(archive, null)
        RuntimePackManager().verifyArchiveDigest(archive, "")
    }

    @Test
    fun `runtime download size limit is a sane bound above real archives`() {
        // Real Zalith runtime parts are roughly 60-120 MB; the guard must not reject those.
        assertTrue(
            "download limit must allow normal runtime archives",
            RuntimePackManager.MAX_RUNTIME_ARCHIVE_BYTES >= 512L * 1024 * 1024
        )
        assertTrue(
            "download limit must still bound the download",
            RuntimePackManager.MAX_RUNTIME_ARCHIVE_BYTES <= 4L * 1024 * 1024 * 1024
        )
    }
}
