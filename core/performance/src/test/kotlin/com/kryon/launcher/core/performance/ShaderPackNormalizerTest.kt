package com.kryon.launcher.core.performance

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaderPackNormalizerTest {

    private fun zip(dir: File, name: String, entries: List<String>): File {
        val f = File(dir, name)
        ZipOutputStream(f.outputStream()).use { out ->
            entries.forEach { entry ->
                out.putNextEntry(ZipEntry(entry))
                out.write("x".encodeToByteArray())
                out.closeEntry()
            }
        }
        return f
    }

    private fun entryNames(zipFile: File): List<String> =
        java.util.zip.ZipFile(zipFile).use { z ->
            z.entries().toList().filterNot { it.isDirectory }.map { it.name }.sorted()
        }

    @Test
    fun `wrapper-folder zip is repacked so shaders sits at the root`() {
        val dir = Files.createTempDirectory("kryon-normalize").toFile()
        val pack = zip(
            dir, "pack.zip",
            listOf(
                "MyPack/shaders/shaders.properties",
                "MyPack/shaders/gbuffers_terrain.vsh",
                "MyPack/lang/en_us.lang"
            )
        )

        assertTrue(ShaderPackNormalizer.normalizeIfNested(pack))
        assertEquals(
            listOf("lang/en_us.lang", "shaders/gbuffers_terrain.vsh", "shaders/shaders.properties"),
            entryNames(pack)
        )
        // Idempotent: a second pass finds a rooted pack and leaves it alone.
        assertFalse(ShaderPackNormalizer.normalizeIfNested(pack))
    }

    @Test
    fun `already-rooted pack zips are untouched`() {
        val dir = Files.createTempDirectory("kryon-normalize").toFile()
        val pack = zip(
            dir, "bsl.zip",
            listOf("shaders/shaders.properties", "shaders/lang/en_us.lang")
        )
        val before = entryNames(pack)

        assertFalse(ShaderPackNormalizer.normalizeIfNested(pack))
        assertEquals(before, entryNames(pack))
    }

    @Test
    fun `multi-root zips and packs without a shaders folder are left alone`() {
        val dir = Files.createTempDirectory("kryon-normalize").toFile()
        val multiRoot = zip(
            dir, "multi.zip",
            listOf("A/shaders/x.properties", "B/readme.txt")
        )
        assertFalse(ShaderPackNormalizer.normalizeIfNested(multiRoot))

        val noShaders = zip(dir, "docs.zip", listOf("just/a/readme.txt"))
        assertFalse(ShaderPackNormalizer.normalizeIfNested(noShaders))
        assertEquals(listOf("just/a/readme.txt"), entryNames(noShaders))
    }

    @Test
    fun `missing file is a safe no-op`() {
        val dir = Files.createTempDirectory("kryon-normalize").toFile()
        assertFalse(ShaderPackNormalizer.normalizeIfNested(File(dir, "absent.zip")))
    }
}
