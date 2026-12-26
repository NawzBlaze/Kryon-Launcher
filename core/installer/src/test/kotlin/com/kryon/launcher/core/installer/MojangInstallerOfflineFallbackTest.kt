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
 * Regression tests for the offline-manifest fallback in [MojangInstaller.fetchVersionManifest].
 *
 * Before the fix, every call to [MojangInstaller.installVanilla] (and therefore every
 * launch) required a live network round-trip to piston-meta.mojang.com because the
 * manifest was always re-downloaded and the on-disk cache at
 * `<root>/version_manifest_v2.json` was written but never read back. A device that had
 * already downloaded the version JSON, client JAR, libraries and assets could not launch
 * Minecraft without an internet connection.
 *
 * These tests inject an OkHttpClient whose every call throws, then verify that:
 * 1. A previously cached manifest is returned when the network is down.
 * 2. A clear, actionable error is raised when the network is down AND no cache exists.
 * 3. The cache-read helper handles missing, empty and valid files correctly.
 */
class MojangInstallerOfflineFallbackTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /** A client whose every call fails with a simulated network outage. */
    private val failingClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { _ -> throw IOException("Simulated network failure") }
        .build()

    private val sampleManifestJson = """
        {
          "latest": { "release": "1.21.4", "snapshot": "25w02a" },
          "versions": [
            { "id": "1.21.4", "type": "release", "url": "https://example.com/1.21.4.json", "sha1": "abc123" },
            { "id": "1.20.1", "type": "release", "url": "https://example.com/1.20.1.json", "sha1": "def456" }
          ]
        }
    """.trimIndent()

    @Test
    fun `fetchVersionManifest returns cached manifest when network fails`() = runBlocking {
        val root = tempFolder.newFolder("kryon")
        // Seed the cache with a previously-fetched manifest, simulating a device that has
        // already been online at least once.
        File(root, "version_manifest_v2.json").writeText(sampleManifestJson)

        val installer = MojangInstaller(root, failingClient)
        val result = installer.fetchVersionManifest()

        assertTrue(
            "Expected cached manifest on network failure, got: ${result.exceptionOrNull()}",
            result.isSuccess
        )
        val manifest = result.getOrThrow()
        assertEquals("1.21.4", manifest.latest.release)
        assertEquals("25w02a", manifest.latest.snapshot)
        assertEquals(2, manifest.versions.size)
        assertEquals("1.21.4", manifest.versions[0].id)
        assertEquals("abc123", manifest.versions[0].sha1)
        assertEquals("1.20.1", manifest.versions[1].id)
    }

    @Test
    fun `fetchVersionManifest fails clearly when offline and no cache exists`() = runBlocking {
        val root = tempFolder.newFolder("kryon")
        // No cache file written — simulates a fresh install with no prior network access.
        val installer = MojangInstaller(root, failingClient)
        val result = installer.fetchVersionManifest()

        assertTrue("Expected failure when offline with no cache", result.isFailure)
        val error = result.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error is IOException)
        assertTrue(
            "Error message should explain the offline + no-cache condition, got: ${error?.message}",
            error?.message?.contains("Network unavailable") == true
        )
        assertTrue(
            "Underlying network error should be preserved as the cause, got: ${error?.cause}",
            error?.cause is IOException
        )
    }

    @Test
    fun `readCachedManifestBody returns null for missing cache file`() {
        val root = tempFolder.newFolder("kryon")
        val installer = MojangInstaller(root, failingClient)
        val missingCache = File(root, "version_manifest_v2.json")

        assertNull(installer.readCachedManifestBody(missingCache))
    }

    @Test
    fun `readCachedManifestBody returns null for empty cache file`() {
        val root = tempFolder.newFolder("kryon")
        val installer = MojangInstaller(root, failingClient)
        val emptyCache = File(root, "version_manifest_v2.json").apply { writeText("") }

        assertNull(installer.readCachedManifestBody(emptyCache))
    }

    @Test
    fun `readCachedManifestBody returns content for valid cache file`() {
        val root = tempFolder.newFolder("kryon")
        val installer = MojangInstaller(root, failingClient)
        val cache = File(root, "version_manifest_v2.json").apply { writeText(sampleManifestJson) }

        val content = installer.readCachedManifestBody(cache)
        assertNotNull(content)
        assertTrue(content!!.contains("1.21.4"))
        assertTrue(content.contains("25w02a"))
    }

    /**
     * Storage preflight must scale with work actually left to do.
     *
     * The old code demanded 650 MB on every call, so a fully downloaded and
     * verified profile refused to launch on a phone with a few hundred MB free —
     * the "it worked for weeks, now it says not enough storage" report. A verified
     * install only needs room for logs, saves and a crash report.
     */
    @Test
    fun `storage preflight asks for a working set when the install is already verified`() {
        assertEquals(
            MojangInstaller.FRESH_INSTALL_BYTES,
            MojangInstaller.requiredFreeBytes(alreadyInstalled = false)
        )
        assertEquals(
            MojangInstaller.VERIFIED_INSTALL_BYTES,
            MojangInstaller.requiredFreeBytes(alreadyInstalled = true)
        )
        assertTrue(
            "a verified install must not be asked for the full download budget",
            MojangInstaller.requiredFreeBytes(alreadyInstalled = true) <
                MojangInstaller.requiredFreeBytes(alreadyInstalled = false)
        )
        assertTrue(
            "logs, saves and a crash report need real headroom",
            MojangInstaller.VERIFIED_INSTALL_BYTES >= 32L * 1024L * 1024L
        )
    }
}
