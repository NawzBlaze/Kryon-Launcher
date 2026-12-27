package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * ABI detection decides which natives are loaded. Getting it wrong is not a cosmetic
 * bug: a mismatch surfaces as `UnsatisfiedLinkError` at launch, after the user has
 * waited through the whole install. These tests cover the pure decisions —
 * `activeProcessAbi()` needs a live Android process and is exercised on-device.
 */
class AbiUtilsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `runtime release file yields version, major and arch`() {
        val release = File(tempFolder.newFolder("jre"), "release")
        release.writeText(
            """
            IMPLEMENTOR="Eclipse Adoptium"
            JAVA_VERSION="21.0.5"
            OS_ARCH="aarch64"
            OS_NAME="Linux"
            """.trimIndent()
        )

        val info = AbiUtils.parseReleaseFile(release)

        assertEquals("21.0.5", info?.javaVersion)
        assertEquals(21, info?.majorVersion)
        assertEquals("aarch64", info?.osArch)
        assertEquals("Linux", info?.osName)
    }

    @Test
    fun `legacy one-dot java version is read as its own major`() {
        assertEquals(8, AbiUtils.parseJavaMajor("1.8.0_292"))
        assertEquals(17, AbiUtils.parseJavaMajor("17"))
        assertEquals(17, AbiUtils.parseJavaMajor("17.0.1+12"))
        assertEquals(21, AbiUtils.parseJavaMajor("21-ea"))
        assertNull(AbiUtils.parseJavaMajor("not-a-version"))
    }

    @Test
    fun `release file without a java version is rejected instead of guessed`() {
        val release = File(tempFolder.newFolder("broken"), "release")
        release.writeText("OS_ARCH=\"aarch64\"")

        assertNull(AbiUtils.parseReleaseFile(release))
        assertNull(AbiUtils.parseReleaseFile(File(tempFolder.root, "missing")))
    }

    @Test
    fun `jre directory names per abi cover both spellings`() {
        assertEquals(listOf("aarch64", "arm64"), AbiUtils.jreArchSubdirs("arm64-v8a"))
        assertEquals(listOf("arm", "aarch32"), AbiUtils.jreArchSubdirs("arm"))
        assertEquals(listOf("amd64", "x86_64"), AbiUtils.jreArchSubdirs("x86_64"))
        assertTrue(AbiUtils.jreArchSubdirs("mips").isEmpty())
    }

    @Test
    fun `zalith arch name maps to the runtime pack directory names`() {
        assertEquals("arm64", AbiUtils.zalithArchName("aarch64"))
        assertEquals("arm", AbiUtils.zalithArchName("armeabi-v7a"))
        assertEquals("x86_64", AbiUtils.zalithArchName("amd64"))
        // An unknown ABI must fail loudly: guessing would load the wrong natives.
        assertTrue(runCatching { AbiUtils.zalithArchName("riscv64") }.isFailure)
    }

    @Test
    fun `elf header machine decides the abi and non-elf is rejected`() {
        val dir = tempFolder.newFolder("lib")
        assertEquals("arm64-v8a", AbiUtils.readElfAbi(elfFile(dir, "libarm64.so", machine = 183)))
        assertEquals("armeabi-v7a", AbiUtils.readElfAbi(elfFile(dir, "libarm.so", machine = 40)))
        assertEquals("x86_64", AbiUtils.readElfAbi(elfFile(dir, "libx64.so", machine = 62)))
        assertEquals("x86", AbiUtils.readElfAbi(elfFile(dir, "libx86.so", machine = 3)))
        assertEquals("unknown-244", AbiUtils.readElfAbi(elfFile(dir, "librv.so", machine = 244)))

        val notElf = File(dir, "libstdc++.so").apply { writeBytes(ByteArray(32)) }
        assertNull(AbiUtils.readElfAbi(notElf))
        assertNull(AbiUtils.readElfAbi(File(dir, "absent.so")))
    }

    @Test
    fun `big endian elf headers are read the other way round`() {
        val file = elfFile(tempFolder.newFolder("be"), "libbe.so", machine = 183, littleEndian = false)
        assertEquals("arm64-v8a", AbiUtils.readElfAbi(file))
    }

    @Test
    fun `compatibility fails closed when nothing can be checked`() {
        // Nothing known about the runtime at all: refuse rather than load a guess.
        assertFalse(AbiUtils.isAbiCompatible(osArch = "", elfAbi = null, activeAbi = "arm64-v8a"))
        // The release file alone is enough.
        assertTrue(AbiUtils.isAbiCompatible(osArch = "aarch64", elfAbi = null, activeAbi = "arm64-v8a"))
        // The ELF header alone is enough.
        assertTrue(AbiUtils.isAbiCompatible(osArch = "", elfAbi = "arm64-v8a", activeAbi = "arm64-v8a"))
    }

    @Test
    fun `a 32-bit jre on a 64-bit device is rejected`() {
        assertFalse(AbiUtils.isAbiCompatible(osArch = "arm", elfAbi = null, activeAbi = "arm64-v8a"))
        assertFalse(AbiUtils.isAbiCompatible(osArch = "aarch64", elfAbi = "x86_64", activeAbi = "arm64-v8a"))
    }

    private fun elfFile(
        dir: File,
        name: String,
        machine: Int,
        littleEndian: Boolean = true
    ): File {
        val header = ByteArray(64)
        header[0] = 0x7f
        header[1] = 'E'.code.toByte()
        header[2] = 'L'.code.toByte()
        header[3] = 'F'.code.toByte()
        header[4] = 2                    // ELFCLASS64
        header[5] = if (littleEndian) 1 else 2
        header[6] = 1                    // EV_CURRENT
        if (littleEndian) {
            header[18] = (machine and 0xFF).toByte()
            header[19] = ((machine shr 8) and 0xFF).toByte()
        } else {
            header[18] = ((machine shr 8) and 0xFF).toByte()
            header[19] = (machine and 0xFF).toByte()
        }
        return File(dir, name).apply { writeBytes(header) }
    }
}
