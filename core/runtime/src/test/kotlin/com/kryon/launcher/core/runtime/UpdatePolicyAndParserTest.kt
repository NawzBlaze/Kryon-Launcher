package com.kryon.launcher.core.runtime

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyAndParserTest {

    private fun update(
        versionName: String = "1.3.19",
        tag: String = "v$versionName",
        apkAssetName: String = "KryonLauncher-v$versionName.apk",
        sha256Url: String? = "https://example.invalid/$apkAssetName.sha256"
    ) = AvailableUpdate(
        versionName = versionName,
        tag = tag,
        apkUrl = "https://example.invalid/$apkAssetName",
        apkAssetName = apkAssetName,
        sha256Url = sha256Url,
        releaseUrl = "https://example.invalid/releases/$tag",
        notes = "notes"
    )

    // ---- version comparison -------------------------------------------------

    @Test
    fun `newer checks compare numeric dotted versions`() {
        assertTrue(UpdatePolicy.isNewerVersion("1.3.18", "1.3.19"))
        assertTrue(UpdatePolicy.isNewerVersion("1.9.9", "1.10.0"))
        assertTrue(UpdatePolicy.isNewerVersion("1.3.18", "v1.4.0"))
        assertTrue(UpdatePolicy.isNewerVersion("1.3.18", "2.0.0"))
        assertFalse(UpdatePolicy.isNewerVersion("1.3.18", "1.3.18"))
        assertFalse(UpdatePolicy.isNewerVersion("1.3.19", "1.3.18"))
        // A pre-release of the same numbers loses to the plain release.
        assertFalse(UpdatePolicy.isNewerVersion("1.4.0", "1.4.0-beta1"))
        assertTrue(UpdatePolicy.isNewerVersion("1.4.0-beta1", "1.4.0"))
        // Missing components are zero.
        assertFalse(UpdatePolicy.isNewerVersion("1.4.0", "1.4"))
    }

    // ---- check throttle -----------------------------------------------------

    @Test
    fun `checks are throttled to fifteen minutes after a success`() {
        assertEquals(15L * 60L * 1000L, UpdatePolicy.CHECK_INTERVAL_MS)
        val now = 10L * UpdatePolicy.CHECK_INTERVAL_MS
        assertTrue(UpdatePolicy.shouldCheck(now, lastCheckMs = 0L))
        assertFalse(UpdatePolicy.shouldCheck(now, lastCheckMs = now - 1))
        assertFalse(
            UpdatePolicy.shouldCheck(
                now,
                lastCheckMs = now - UpdatePolicy.CHECK_INTERVAL_MS + 1
            )
        )
        assertTrue(
            UpdatePolicy.shouldCheck(
                now,
                lastCheckMs = now - UpdatePolicy.CHECK_INTERVAL_MS
            )
        )
        // Clock moved backwards: wait, don't hammer the API.
        assertFalse(UpdatePolicy.shouldCheck(now, lastCheckMs = now + 60_000))
    }

    // ---- prompt decision ----------------------------------------------------

    @Test
    fun `the prompt shows only for a newer unskipped unsnoozed release`() {
        val now = 5_000_000L
        assertEquals(
            UpdatePolicy.PromptDecision.SHOW,
            UpdatePolicy.decide("1.3.18", update(), snoozedUntilMs = 0, skippedTag = null, now)
        )
        assertEquals(
            UpdatePolicy.PromptDecision.HIDE_UP_TO_DATE,
            UpdatePolicy.decide("1.3.18", null, snoozedUntilMs = 0, skippedTag = null, now)
        )
        assertEquals(
            UpdatePolicy.PromptDecision.HIDE_UP_TO_DATE,
            UpdatePolicy.decide("1.3.19", update(), snoozedUntilMs = 0, skippedTag = null, now)
        )
        assertEquals(
            UpdatePolicy.PromptDecision.HIDE_SKIPPED,
            UpdatePolicy.decide(
                "1.3.18", update(), snoozedUntilMs = 0, skippedTag = "v1.3.19", now
            )
        )
        assertEquals(
            UpdatePolicy.PromptDecision.HIDE_SNOOZED,
            UpdatePolicy.decide(
                "1.3.18",
                update(),
                snoozedUntilMs = now + 1,
                skippedTag = null,
                nowMs = now,
                snoozedTag = "v1.3.19"
            )
        )
        // Snooze expired exactly now: show again.
        assertEquals(
            UpdatePolicy.PromptDecision.SHOW,
            UpdatePolicy.decide(
                "1.3.18",
                update(),
                snoozedUntilMs = now,
                skippedTag = null,
                nowMs = now,
                snoozedTag = "v1.3.19"
            )
        )
        // Skipping an old version must not silence a newer one.
        assertEquals(
            UpdatePolicy.PromptDecision.SHOW,
            UpdatePolicy.decide(
                "1.3.18",
                update(versionName = "1.3.20"),
                snoozedUntilMs = 0,
                skippedTag = "v1.3.19",
                now
            )
        )
    }

    @Test
    fun `snooze lasts seven days independently of the fast check interval`() {
        val now = 123_456L
        assertEquals(now + UpdatePolicy.SNOOZE_MS, UpdatePolicy.snoozeUntil(now))
        assertEquals(7L * UpdatePolicy.DAY_MS, UpdatePolicy.SNOOZE_MS)
    }

    @Test
    fun `a newer fix release is not hidden by an older releases snooze`() {
        val now = 5_000_000L
        val oldRelease = update(versionName = "1.3.26")
        val fixedRelease = update(versionName = "1.3.27")
        assertEquals(
            UpdatePolicy.PromptDecision.HIDE_SNOOZED,
            UpdatePolicy.decide(
                "1.3.25",
                oldRelease,
                snoozedUntilMs = now + 1,
                skippedTag = null,
                nowMs = now,
                snoozedTag = oldRelease.tag
            )
        )
        assertEquals(
            UpdatePolicy.PromptDecision.SHOW,
            UpdatePolicy.decide(
                "1.3.25",
                fixedRelease,
                snoozedUntilMs = now + 1,
                skippedTag = oldRelease.tag,
                nowMs = now,
                snoozedTag = oldRelease.tag
            )
        )
        // Installs from the old global-snooze implementation must not mute a
        // different fix release after upgrading to this policy.
        assertEquals(
            UpdatePolicy.PromptDecision.SHOW,
            UpdatePolicy.decide(
                "1.3.25",
                fixedRelease,
                snoozedUntilMs = now + 1,
                skippedTag = null,
                nowMs = now,
                snoozedTag = null
            )
        )
    }

    @Test
    fun `a short cooldown limits prompts for rapid hotfix releases`() {
        val now = 10L * UpdatePolicy.DAY_MS
        val oldRelease = update(versionName = "1.3.26")
        val fixedRelease = update(versionName = "1.3.27")

        assertEquals(
            UpdatePolicy.PromptDecision.HIDE_RECENTLY_SHOWN,
            UpdatePolicy.decide(
                "1.3.25",
                fixedRelease,
                snoozedUntilMs = 0,
                skippedTag = null,
                nowMs = now,
                lastPromptAtMs = now - 1_000L
            )
        )
        // The old tag's prompt does not permanently mute a different fix.
        assertEquals(
            UpdatePolicy.PromptDecision.SHOW,
            UpdatePolicy.decide(
                "1.3.25",
                fixedRelease,
                snoozedUntilMs = 0,
                skippedTag = oldRelease.tag,
                nowMs = now,
                lastPromptAtMs = now - UpdatePolicy.PROMPT_COOLDOWN_MS
            )
        )
        // A clock adjustment backwards must not mute updates forever.
        assertEquals(
            UpdatePolicy.PromptDecision.SHOW,
            UpdatePolicy.decide(
                "1.3.25",
                fixedRelease,
                snoozedUntilMs = 0,
                skippedTag = null,
                nowMs = now,
                lastPromptAtMs = now + 1_000L
            )
        )
    }

    @Test
    fun `failed checks back off without becoming permanent`() {
        val now = 10L * UpdatePolicy.DAY_MS
        assertFalse(
            UpdatePolicy.shouldCheck(
                now,
                lastCheckMs = 0L,
                lastAttemptMs = now - 1_000L,
                consecutiveFailures = 1
            )
        )
        assertTrue(
            UpdatePolicy.shouldCheck(
                now,
                lastCheckMs = 0L,
                lastAttemptMs = now - UpdatePolicy.FAILURE_RETRY_BASE_MS,
                consecutiveFailures = 1
            )
        )
        assertFalse(
            UpdatePolicy.shouldCheck(
                now,
                lastCheckMs = 0L,
                lastAttemptMs = now - UpdatePolicy.FAILURE_RETRY_BASE_MS,
                consecutiveFailures = 2
            )
        )
        assertEquals(
            UpdatePolicy.FAILURE_RETRY_MAX_MS,
            UpdatePolicy.retryDelayMs(consecutiveFailures = 100)
        )
    }

    // ---- downloaded APK cleanup --------------------------------------------

    @Test
    fun `downloaded apks are deleted once installed or once a week old`() {
        val day = UpdatePolicy.DAY_MS
        // Already running that version (or newer): the file did its job.
        assertTrue(
            UpdatePolicy.shouldDeleteDownloadedApk("1.3.19", "1.3.19", downloadedAgeMs = 0)
        )
        assertTrue(
            UpdatePolicy.shouldDeleteDownloadedApk("1.3.19", "1.3.20", downloadedAgeMs = 0)
        )
        // Newer and fresh: keep — the player may still tap install.
        assertFalse(
            UpdatePolicy.shouldDeleteDownloadedApk("1.3.19", "1.3.18", downloadedAgeMs = day)
        )
        // Newer but a week old: abandoned downloads do not squat on disk.
        assertTrue(
            UpdatePolicy.shouldDeleteDownloadedApk(
                "1.3.19", "1.3.18", downloadedAgeMs = 7 * day
            )
        )
        // Foreign files in our cache: gone after a day.
        assertTrue(UpdatePolicy.shouldDeleteDownloadedApk(null, "1.3.18", downloadedAgeMs = day))
        assertFalse(UpdatePolicy.shouldDeleteDownloadedApk(null, "1.3.18", downloadedAgeMs = 0))
    }

    @Test
    fun `the last available update survives the local cache round trip`() {
        val original = update(versionName = "1.3.27").copy(notes = "crash fix")
        val encoded = Json.encodeToString(AvailableUpdate.serializer(), original)
        assertEquals(original, Json.decodeFromString(AvailableUpdate.serializer(), encoded))
    }

    // ---- GitHub payload parsing --------------------------------------------

    @Test
    fun `the parser extracts the installable assets from a release payload`() {
        val payload = """
            {
              "tag_name": "v1.3.19",
              "name": "Kryon Launcher v1.3.19",
              "html_url": "https://github.com/NawzBlaze/Kryon-Launcher/releases/tag/v1.3.19",
              "prerelease": false,
              "draft": false,
              "body": "## What's new\r\n- stuff",
              "assets": [
                {
                  "name": "KryonLauncher-v1.3.19.apk",
                  "browser_download_url": "https://github.com/NawzBlaze/Kryon-Launcher/releases/download/v1.3.19/KryonLauncher-v1.3.19.apk"
                },
                {
                  "name": "KryonLauncher-v1.3.19.apk.sha256",
                  "browser_download_url": "https://github.com/NawzBlaze/Kryon-Launcher/releases/download/v1.3.19/KryonLauncher-v1.3.19.apk.sha256"
                },
                {
                  "name": "source.zip",
                  "browser_download_url": "https://example.invalid/source.zip"
                }
              ]
            }
        """.trimIndent()

        val parsed = GithubReleaseJsonParser.parse(payload)
        assertNotNull(parsed)
        parsed!!
        assertEquals("1.3.19", parsed.versionName)
        assertEquals("v1.3.19", parsed.tag)
        assertEquals("KryonLauncher-v1.3.19.apk", parsed.apkAssetName)
        assertTrue(parsed.apkUrl.endsWith("KryonLauncher-v1.3.19.apk"))
        assertTrue(parsed.sha256Url!!.endsWith(".apk.sha256"))
        assertTrue(parsed.releaseUrl.contains("/releases/tag/v1.3.19"))
        assertTrue(parsed.notes.contains("stuff"))
    }

    @Test
    fun `sha256 text parser accepts only a complete hexadecimal digest`() {
        val hash = "a".repeat(64)
        assertEquals(hash, LatestReleaseFetcher.parseSha256("$hash  KryonLauncher-v1.3.19.apk"))
        assertEquals(hash, LatestReleaseFetcher.parseSha256(hash.uppercase() + "\n"))
        assertNull(LatestReleaseFetcher.parseSha256("not a checksum"))
        assertNull(LatestReleaseFetcher.parseSha256("a".repeat(63)))
        assertNull(LatestReleaseFetcher.parseSha256("g".repeat(64)))
        assertNull(LatestReleaseFetcher.parseSha256(null))
    }

    @Test
    fun `a release without its matching checksum is not installable`() {
        val payload = """
            {
              "tag_name": "v1.3.19",
              "assets": [
                {
                  "name": "KryonLauncher-v1.3.19.apk",
                  "browser_download_url": "https://example.invalid/KryonLauncher-v1.3.19.apk"
                },
                {
                  "name": "KryonLauncher-v1.3.18.apk.sha256",
                  "browser_download_url": "https://example.invalid/wrong.sha256"
                }
              ]
            }
        """.trimIndent()
        assertNull(GithubReleaseJsonParser.parse(payload))
    }

    @Test
    fun `a release without the launcher apk offers nothing`() {
        val payload = """
            {
              "tag_name": "v1.3.20",
              "html_url": "https://example.invalid/r",
              "body": "",
              "assets": [
                { "name": "source.zip", "browser_download_url": "https://example.invalid/s.zip" }
              ]
            }
        """.trimIndent()
        assertNull(GithubReleaseJsonParser.parse(payload))
        assertNull(GithubReleaseJsonParser.parse("not json at all"))
        assertNull(GithubReleaseJsonParser.parse("""{"assets":[]}"""))
    }
}
