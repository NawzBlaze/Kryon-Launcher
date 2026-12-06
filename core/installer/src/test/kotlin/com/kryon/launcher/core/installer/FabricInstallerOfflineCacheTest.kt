package com.kryon.launcher.core.installer

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * Regression tests for the offline-cache + SHA-1 verification changes in [FabricInstaller].
 *
 * Before the fix, installFabric always hit meta.fabricmc.net twice (loader list + profile
 * JSON) with no caching, so every Fabric instance launch required network access even when
 * all Fabric libraries were already on disk. Fabric libraries were also downloaded with an
 * empty SHA-1, so downloadWithSha1 skipped integrity verification.
 *
 * These tests inject an OkHttpClient whose every call throws, then verify that:
 * 1. A previously cached loader-list + profile is used when the network is down, and the
 *    merged classpath + mainClass are returned correctly.
 * 2. A clear IOException is raised when offline AND no cache exists.
 * 3. The FabricLibrary.checksums.sha1 field is parsed from Fabric Meta JSON so it can be
 *    passed to downloadWithSha1 for integrity verification.
 * 4. mergeClasspathPreferringLoader still deduplicates by group/artifact so Fabric's
 *    library versions override older Vanilla versions.
 */
class FabricInstallerOfflineCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /** A client whose every call fails with a simulated network outage. */
    private val failingClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { _ -> throw IOException("Simulated network failure") }
        .build()

    /** Fixed dummy jar bytes + their real SHA-1 so downloadWithSha1 skips them when offline. */
    private val dummyJarBytes = ByteArray(64) { it.toByte() }
    private val dummySha1 = java.security.MessageDigest.getInstance("SHA-1")
        .digest(dummyJarBytes)
        .joinToString("") { "%02x".format(it) }

    private val loaderListJson = """
        [
          {
            "loader": { "version": "0.16.10", "stable": true }
          },
          {
            "loader": { "version": "0.16.9", "stable": false }
          }
        ]
    """.trimIndent()

    private val profileJson = """
        {
          "id": "fabric-loader-0.16.10-1.21.4",
          "mainClass": "net.fabricmc.loader.impl.launch.knot.KnotClient",
          "libraries": [
            {
              "name": "net.fabricmc:fabric-loader:0.16.10",
              "url": "https://maven.fabricmc.net/",
              "checksums": { "sha1": "$dummySha1", "sha-512": "longhash" }
            },
            {
              "name": "org.ow2.asm:asm:9.7",
              "url": "https://maven.fabricmc.net/"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `installFabric uses cached loader list and profile when network fails`() = runBlocking {
        val root = tempFolder.newFolder("kryon")
        val fabricCacheDir = File(root, "fabric-meta").apply { mkdirs() }
        File(fabricCacheDir, "loader-1.21.4.json").writeText(loaderListJson)
        File(fabricCacheDir, "profile-1.21.4.json").writeText(profileJson)

        // A minimal MojangInstaller stub — we only need downloadBatch to be callable.
        // Since the network is simulated as down, downloadWithSha1 will skip files that
        // already exist, so no real download is attempted.
        val mojangInstaller = MojangInstaller(root, failingClient)
        val fabricInstaller = FabricInstaller(root, mojangInstaller, failingClient)

        val vanillaFiles = PreparedGameFiles(
            minecraftVersion = "1.21.4",
            mainClass = "net.minecraft.client.main.Main",
            requiredJavaMajor = 21,
            assetIndexId = "1.21.4",
            assetsDirPath = File(root, "assets").absolutePath,
            clientJarPath = File(root, "1.21.4.jar").absolutePath,
            classpathJars = listOf(File(root, "vanilla.jar").absolutePath),
            jnaVersion = null
        )

        // Pre-create the Fabric library files so downloadBatch skips them (they "exist").
        val librariesDir = File(root, "libraries").apply { mkdirs() }
        File(librariesDir, "net/fabricmc/fabric-loader/0.16.10/fabric-loader-0.16.10.jar").apply {
            parentFile?.mkdirs()
            writeBytes(dummyJarBytes)
        }
        File(librariesDir, "org/ow2/asm/asm/9.7/asm-9.7.jar").apply {
            parentFile?.mkdirs()
            writeBytes(dummyJarBytes)
        }

        val result = fabricInstaller.installFabric(vanillaFiles)

        assertTrue(
            "Expected cached Fabric install to succeed offline, got: ${result.exceptionOrNull()}",
            result.isSuccess
        )
        val prepared = result.getOrThrow()
        assertEquals("net.fabricmc.loader.impl.launch.knot.KnotClient", prepared.mainClass)
        assertEquals("1.21.4", prepared.minecraftVersion)
        // Merged classpath should contain both Fabric jars + the vanilla jar (deduped by group/artifact).
        assertTrue(prepared.classpathJars.size >= 3)
    }

    @Test
    fun `installFabric fails clearly when offline and no cache exists`() = runBlocking {
        val root = tempFolder.newFolder("kryon")
        val mojangInstaller = MojangInstaller(root, failingClient)
        val fabricInstaller = FabricInstaller(root, mojangInstaller, failingClient)

        val vanillaFiles = PreparedGameFiles(
            minecraftVersion = "1.21.4",
            mainClass = "net.minecraft.client.main.Main",
            requiredJavaMajor = 21,
            assetIndexId = "1.21.4",
            assetsDirPath = File(root, "assets").absolutePath,
            clientJarPath = File(root, "1.21.4.jar").absolutePath,
            classpathJars = emptyList(),
            jnaVersion = null
        )

        val result = fabricInstaller.installFabric(vanillaFiles)

        assertTrue("Expected failure when offline with no cache", result.isFailure)
        val error = result.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error is IOException)
        assertTrue(
            "Error should mention the cache + offline condition, got: ${error?.message}",
            error?.message?.contains("Network unavailable") == true
        )
    }

    @Test
    fun `FabricLibrary parses sha1 checksum from Fabric Meta JSON`() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val parsed = json.decodeFromString<FabricProfileJson>(profileJson)

        assertEquals(2, parsed.libraries.size)
        val loaderLib = parsed.libraries[0]
        assertEquals("net.fabricmc:fabric-loader:0.16.10", loaderLib.name)
        assertNotNull("checksums should be parsed when present", loaderLib.checksums)
        assertEquals(dummySha1, loaderLib.checksums?.sha1)

        val asmLib = parsed.libraries[1]
        assertEquals("org.ow2.asm:asm:9.7", asmLib.name)
        assertNull("checksums should be null when absent", asmLib.checksums)
    }

    @Test
    fun `mergeClasspathPreferringLoader dedupes by group artifact so Fabric wins`() {
        val root = tempFolder.newFolder("kryon")
        val librariesRoot = File(root, "libraries").apply { mkdirs() }

        // Fabric ships ASM 9.7; Vanilla manifest lists ASM 9.5. Both have the same
        // group/artifact (org.ow2.asm:asm) so only the Fabric version should survive.
        val fabricJar = File(librariesRoot, "org/ow2/asm/asm/9.7/asm-9.7.jar").absolutePath
        val vanillaJar = File(librariesRoot, "org/ow2/asm/asm/9.5/asm-9.5.jar").absolutePath
        val uniqueVanillaJar = File(librariesRoot, "com/mojang/authlib/6.0.52/authlib-6.0.52.jar").absolutePath

        val merged = FabricInstaller.mergeClasspathPreferringLoader(
            loaderJars = listOf(fabricJar),
            vanillaJars = listOf(vanillaJar, uniqueVanillaJar),
            librariesRoot = librariesRoot
        )

        assertTrue("Fabric ASM 9.7 should win over Vanilla ASM 9.5", merged.contains(fabricJar))
        assertTrue("Vanilla ASM 9.5 should be dropped (same group/artifact)", !merged.contains(vanillaJar))
        assertTrue("Unique Vanilla jar should be kept", merged.contains(uniqueVanillaJar))
        assertEquals("Expected 2 jars after dedup", 2, merged.size)
    }
}
