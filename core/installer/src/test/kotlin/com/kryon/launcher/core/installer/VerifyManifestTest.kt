package com.kryon.launcher.core.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VerifyManifestTest {

    private fun tempDir(): File = Files.createTempDirectory("kryon-verify").toFile()

    private class CountingHasher {
        var count = 0
        fun hash(file: File): String {
            count++
            return VerifyManifest.sha1Hex(file)
        }
    }

    @Test
    fun `unchanged file is not hashed again, even across instances`() {
        val dir = tempDir()
        val file = File(dir, "lib.jar").apply { writeText("abc") }
        val manifestFile = File(dir, "verify.json")
        val hasher = CountingHasher()

        VerifyManifest(manifestFile) { hasher.hash(it) }.verify(listOf(file))
        assertEquals(1, hasher.count)

        // A fresh instance reads the persisted manifest: size + mtime still match.
        VerifyManifest(manifestFile) { hasher.hash(it) }.verify(listOf(file))
        assertEquals(1, hasher.count)
    }

    @Test
    fun `changed mtime forces a re-hash`() {
        val dir = tempDir()
        val file = File(dir, "lib.jar").apply { writeText("abc") }
        val manifest = VerifyManifest(File(dir, "verify.json"))
        manifest.verify(listOf(file))

        file.setLastModified(file.lastModified() + 5_000)
        val hasher = CountingHasher()
        VerifyManifest(File(dir, "verify.json")) { hasher.hash(it) }.verify(listOf(file))
        assertEquals(1, hasher.count)
    }

    @Test
    fun `missing entry is hashed`() {
        val dir = tempDir()
        val file = File(dir, "lib.jar").apply { writeText("abc") }
        val hasher = CountingHasher()
        VerifyManifest(File(dir, "verify.json")) { hasher.hash(it) }.verify(listOf(file))
        assertEquals(1, hasher.count)
    }

    @Test
    fun `full verify ignores the cache`() {
        val dir = tempDir()
        val file = File(dir, "lib.jar").apply { writeText("abc") }
        val hasher = CountingHasher()
        val manifest = VerifyManifest(File(dir, "verify.json")) { hasher.hash(it) }
        manifest.verify(listOf(file))
        manifest.verify(listOf(file), fullVerify = true)
        assertEquals(2, hasher.count)
    }

    @Test
    fun `corrupt manifest is rebuilt instead of crashing`() {
        val dir = tempDir()
        val file = File(dir, "lib.jar").apply { writeText("abc") }
        val manifestFile = File(dir, "verify.json").apply { writeText("{not valid json") }

        val hashes = VerifyManifest(manifestFile).verify(listOf(file))
        assertEquals(VerifyManifest.sha1Hex(file), hashes.getValue(file.absolutePath))
        // The rewritten manifest is valid and reusable.
        val hasher = CountingHasher()
        VerifyManifest(manifestFile) { hasher.hash(it) }.verify(listOf(file))
        assertEquals(0, hasher.count)
    }

    @Test
    fun `content change with a new mtime is detected as a different hash`() {
        val dir = tempDir()
        val file = File(dir, "lib.jar").apply { writeText("abc") }
        val manifest = VerifyManifest(File(dir, "verify.json"))
        val before = manifest.verify(listOf(file)).getValue(file.absolutePath)

        file.writeText("abcd")
        file.setLastModified(file.lastModified() + 5_000)
        val after = manifest.verify(listOf(file)).getValue(file.absolutePath)
        assertTrue(before != after)
    }
}
