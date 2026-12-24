package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ModLoader
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MrpackInstallerTest {

    private fun tempDir(): File = Files.createTempDirectory("kryon-mrpack").toFile()

    private fun shaHex(algo: String, bytes: ByteArray): String =
        MessageDigest.getInstance(algo).digest(bytes).joinToString("") { "%02x".format(it) }

    private fun writePack(
        dir: File,
        indexJson: String,
        overrides: Map<String, ByteArray> = emptyMap()
    ): File {
        val pack = File(dir, "pack.mrpack")
        ZipOutputStream(pack.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("modrinth.index.json"))
            zip.write(indexJson.encodeToByteArray())
            zip.closeEntry()
            for ((path, bytes) in overrides) {
                zip.putNextEntry(ZipEntry("overrides/$path"))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return pack
    }

    @Test
    fun `installs pinned files with hash verification and extracts overrides`() = runBlocking {
        val root = tempDir()
        val instance = File(root, "instance").apply { mkdirs() }
        val jarBytes = "fake-sodium-jar".encodeToByteArray()
        val index = """
            {"formatVersion":1,"game":"minecraft","versionId":"1","name":"Test Pack",
             "dependencies":{"minecraft":"1.20.1","fabric-loader":"0.15.11"},
             "files":[{"path":"mods/sodium.jar",
                       "hashes":{"sha1":"${shaHex("sha1", jarBytes)}","sha512":"${shaHex("sha512", jarBytes)}"},
                       "downloads":["https://cdn.modrinth.com/data/sodium.jar"]}]
            }
        """.trimIndent()
        val pack = writePack(root, index)

        val installer = MrpackInstaller(downloader = { _, file -> file.writeBytes(jarBytes) })
        val summary = installer.install(pack, instance)

        assertTrue(summary.isSuccess)
        assertEquals("Test Pack", summary.packName)
        assertEquals(1, summary.installedFiles)
        assertEquals("fabric-loader", summary.requiredLoader)
        assertEquals("0.15.11", summary.requiredLoaderVersion)
        assertTrue(File(instance, "mods/sodium.jar").readBytes().contentEquals(jarBytes))
    }

    @Test
    fun `hash mismatch fails the entry and leaves no corrupt jar behind`() = runBlocking {
        val root = tempDir()
        val instance = File(root, "instance").apply { mkdirs() }
        val index = """
            {"formatVersion":1,"game":"minecraft","name":"Bad Hash",
             "files":[{"path":"mods/evil.jar",
                       "hashes":{"sha1":"${"0".repeat(40)}"},
                       "downloads":["https://cdn.modrinth.com/evil.jar"]}]
            }
        """.trimIndent()
        val pack = writePack(root, index)

        val installer = MrpackInstaller(downloader = { _, file -> file.writeBytes("tampered bytes".encodeToByteArray()) })
        val summary = installer.install(pack, instance)

        assertFalse(summary.isSuccess)
        assertEquals(1, summary.failed.size)
        assertTrue(summary.failed[0].second.contains("sha1 mismatch"))
        assertFalse(File(instance, "mods/evil.jar").exists())
    }

    @Test
    fun `client-unsupported files are skipped honestly, not failed`() = runBlocking {
        val root = tempDir()
        val instance = File(root, "instance").apply { mkdirs() }
        val index = """
            {"formatVersion":1,"game":"minecraft","name":"Server Side",
             "files":[{"path":"mods/server-only.jar",
                       "hashes":{"sha1":"${shaHex("sha1", "x".encodeToByteArray())}"},
                       "downloads":["https://cdn.modrinth.com/s.jar"],
                       "env":{"client":"unsupported","server":"required"}}]
            }
        """.trimIndent()
        val pack = writePack(root, index)

        val installer = MrpackInstaller(downloader = { _, file -> file.writeBytes("x".encodeToByteArray()) })
        val summary = installer.install(pack, instance)

        assertTrue(summary.isSuccess)
        assertEquals(1, summary.skippedClientUnsupported)
        assertEquals(0, summary.installedFiles)
        assertFalse(File(instance, "mods/server-only.jar").exists())
    }

    @Test
    fun `zip-slip paths in overrides and index are blocked`() = runBlocking {
        val root = tempDir()
        val instance = File(root, "instance").apply { mkdirs() }
        val index = """
            {"formatVersion":1,"game":"minecraft","name":"Hostile",
             "files":[{"path":"../outside.jar",
                       "downloads":["https://cdn.modrinth.com/x.jar"]}]
            }
        """.trimIndent()
        val pack = writePack(
            root, index,
            overrides = mapOf("../../escaped.txt" to "pwn".encodeToByteArray())
        )

        val installer = MrpackInstaller(downloader = { _, file -> file.writeBytes("payload".encodeToByteArray()) })
        val summary = installer.install(pack, instance)

        assertFalse(summary.isSuccess)
        assertTrue(summary.failed.any { it.first == "../outside.jar" })
        assertTrue(summary.failed.any { it.first == "../../escaped.txt" })
        assertFalse(File(root, "outside.jar").exists())
        assertFalse(File(root.parentFile, "escaped.txt").exists())
    }

    @Test
    fun `non-minecraft packs are rejected with a readable error`() = runBlocking {
        val root = tempDir()
        val instance = File(root, "instance").apply { mkdirs() }
        val pack = writePack(
            root,
            """{"formatVersion":1,"game":"terraria","name":"Wrong Game","files":[]}"""
        )
        val installer = MrpackInstaller(downloader = { _, file -> file.writeBytes(ByteArray(0)) })
        val err = runCatching { installer.install(pack, instance) }.exceptionOrNull()
        assertNotNull(err)
        assertTrue(err!!.message!!.contains("terraria"))
    }

    @Test
    fun `loaderForPackKey maps pack dependencies to supported loaders`() {
        // No loader key at all = a Vanilla pack.
        assertEquals(ModLoader.VANILLA, MrpackInstaller.loaderForPackKey(null))
        assertEquals(ModLoader.FABRIC, MrpackInstaller.loaderForPackKey("fabric-loader"))
        // Everything else is unsupported — null, and the caller keeps the raw
        // key so the user sees exactly what the pack needs.
        assertNull(MrpackInstaller.loaderForPackKey("forge"))
        assertNull(MrpackInstaller.loaderForPackKey("neoforge"))
        assertNull(MrpackInstaller.loaderForPackKey("quilt"))
    }

    @Test
    fun `resolveInside accepts normal paths and rejects escapes`() {
        val root = tempDir()
        assertNotNull(MrpackInstaller.resolveInside(root, "mods/sodium.jar"))
        assertNotNull(MrpackInstaller.resolveInside(root, "config/some/mod.toml"))
        assertNull(MrpackInstaller.resolveInside(root, "../evil"))
        assertNull(MrpackInstaller.resolveInside(root, "/abs/path"))
        assertNull(MrpackInstaller.resolveInside(root, "a/../../b"))
        assertNull(MrpackInstaller.resolveInside(root, ""))
    }
}
