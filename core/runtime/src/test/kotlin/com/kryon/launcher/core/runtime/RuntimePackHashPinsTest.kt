package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * KRY-S2 guardrails. The JRE is downloaded, extracted and executed in-process, so:
 *  - every archive [RuntimePackManager.presetForDevice] can produce must have a SHA-256 pin,
 *  - every pin must be a well-formed SHA-256 digest,
 *  - the download source must be an immutable commit, never a mutable tag.
 * These tests run fully offline; they protect against silently unpinning downloads.
 */
class RuntimePackHashPinsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun managerFor(abi: String): RuntimePackManager =
        RuntimePackManager(
            // presetForDevice is pure logic and never touches this directory; a single shared
            // root avoids TemporaryFolder.newFolder clashing across the (major, abi) matrix.
            runtimesRootDir = tempFolder.root,
            activeAbiProvider = { abi }
        )

    @Test
    fun `every preset archive for every major and abi is covered by a pin`() {
        val abis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        val referencedKeys = mutableSetOf<String>()
        var checkedUrls = 0
        for (requiredMajor in listOf(8, 17, 21, 25, 26)) {
            for (abi in abis) {
                val preset = runCatching { managerFor(abi).presetForDevice(requiredMajor) }.getOrNull()
                if (preset == null) {
                    // Known unsupported combos: majors beyond 25 and Java 25 on 32-bit x86.
                    continue
                }
                assertTrue("Preset must include the universal archive", preset.archiveUrls.isNotEmpty())
                preset.archiveUrls.forEach { url ->
                    val key = url.substringAfter("/runtimes/")
                    assertTrue(
                        "Runtime archive '$key' has no SHA-256 pin; downloads would fail closed.",
                        key in RuntimePackManager.ARCHIVE_SHA256
                    )
                    referencedKeys.add(key)
                    checkedUrls++
                }
            }
        }
        // 4 supported majors x 4 ABIs = 15 presets (Java 25/x86 is rejected) x 2 archives = 30.
        assertEquals("Expected the full preset matrix to be exercised", 30, checkedUrls)
        // Every archive the launcher can download is exactly the pin table; no orphans, no gaps.
        assertEquals(RuntimePackManager.ARCHIVE_SHA256.keys, referencedKeys)
    }

    @Test
    fun `pins are well-formed sha-256 digests and unique`() {
        assertEquals("Pin table size changed; recompute and review before shipping", 19, RuntimePackManager.ARCHIVE_SHA256.size)
        val seen = mutableSetOf<String>()
        RuntimePackManager.ARCHIVE_SHA256.forEach { (key, pin) ->
            assertTrue("Pin for $key must be 64 lowercase hex chars", pin.matches(Regex("^[0-9a-f]{64}$")))
            assertTrue("Archive $key must not share a digest with another archive", seen.add(pin))
        }
    }

    @Test
    fun `pin keys reference real runtime paths`() {
        RuntimePackManager.ARCHIVE_SHA256.keys.forEach { key ->
            val match = Regex("^jre-(8|17|21|25)/(universal|bin-(arm64|arm|x86|x86_64))\\.tar\\.xz$").matchEntire(key)
            assertTrue("Pin key '$key' does not look like a Zalith runtime archive", match != null)
        }
    }

    @Test
    fun `runtime downloads go through an immutable commit, not the mutable tag`() {
        val base = RuntimePackManager.ZALITH_RUNTIMES_BASE
        assertTrue(
            "Base URL must be pinned to commit ${RuntimePackManager.ZALITH_RUNTIMES_COMMIT}",
            base.contains(RuntimePackManager.ZALITH_RUNTIMES_COMMIT)
        )
        assertTrue("Base URL must not reference the mutable 2.9.2 tag", !base.contains("/2.9.2/"))
        val url = managerFor("arm64-v8a").presetForDevice(17).archiveUrls.first()
        assertTrue(url.startsWith(RuntimePackManager.ZALITH_RUNTIMES_BASE))
    }

    @Test
    fun `preset urls resolve to keys the pin table accepts`() {
        val manager = managerFor("x86_64")
        val url = manager.presetForDevice(21).archiveUrls.first()
        val key = url.substringAfter("/runtimes/", missingDelimiterValue = "")
        assertEquals("jre-21/universal.tar.xz", key)
        assertTrue(key in RuntimePackManager.ARCHIVE_SHA256)
    }
}
