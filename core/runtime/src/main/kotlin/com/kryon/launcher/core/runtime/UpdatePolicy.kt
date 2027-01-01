package com.kryon.launcher.core.runtime

import kotlinx.serialization.Serializable

/**
 * One installable release newer than what the phone runs, as parsed from the
 * GitHub "latest release" payload by [GithubReleaseJsonParser].
 *
 * [apkAssetName] is kept verbatim (e.g. `KryonLauncher-v1.3.19.apk`): the
 * downloaded file takes the same name in the updates cache, which is how the
 * stale-file cleanup later recovers which version a leftover APK belongs to.
 */
@Serializable
data class AvailableUpdate(
    val versionName: String,
    val tag: String,
    val apkUrl: String,
    val apkAssetName: String,
    val sha256Url: String?,
    val releaseUrl: String,
    val notes: String
)

/**
 * The update prompt's brain: when to ask the network, whether to show the
 * prompt, and when a downloaded APK has outlived its usefulness. Pure logic
 * over timestamps and version strings — no Android, no I/O — so every branch
 * is unit-testable and the UI layer stays a dumb renderer of [PromptDecision].
 *
 * Product rules:
 *  - A successful check is throttled to every 15 minutes. The app also polls
 *    while it is open, so a fix published minutes ago does not wait for a day.
 *  - Failed checks back off instead of hammering GitHub; a successful check
 *    resets that backoff.
 *  - The prompt is NEVER forced. Background polls only detect/cache; foreground
 *    polls and resume/cold start can present. Each tag is shown at most once per
 *    app session, and different tags have a short cooldown between prompts.
 *    "Later" snoozes only the tag the player dismissed, "Skip this version"
 *    silences that exact tag, and a different/newer fix release remains eligible.
 *    The last fetched release is cached so a network throttle cannot lose that fix.
 *  - A downloaded-but-not-installed APK is temporary disk: it is deleted once
 *    the installed build catches up with it, or after a week either way.
 */
object UpdatePolicy {

    const val DAY_MS: Long = 24L * 60L * 60L * 1000L

    /** How long between network checks, on a successful-check timestamp. */
    const val CHECK_INTERVAL_MS: Long = 15L * 60L * 1000L

    /** Foreground wake-up cadence; the network throttle above still applies. */
    const val POLL_INTERVAL_MS: Long = 60L * 1000L

    /** Minimum time between prompts for different release tags. */
    const val PROMPT_COOLDOWN_MS: Long = 15L * 60L * 1000L

    /** "Later" means: ask again about this tag in a week. */
    const val SNOOZE_MS: Long = 7L * DAY_MS

    /** A downloaded APK that was never installed is deleted after this age. */
    const val DOWNLOADED_APK_MAX_AGE_MS: Long = SNOOZE_MS

    /** Partial downloads get a full day, independent of the fast check interval. */
    const val PART_DOWNLOAD_MAX_AGE_MS: Long = DAY_MS

    /** Failed requests back off from 5 minutes to at most one hour. */
    const val FAILURE_RETRY_BASE_MS: Long = 5L * 60L * 1000L
    const val FAILURE_RETRY_MAX_MS: Long = 60L * 60L * 1000L

    enum class PromptDecision {
        /** Show the update dialog now. */
        SHOW,

        /** Nothing newer (or the fetch yielded nothing installable). */
        HIDE_UP_TO_DATE,

        /** The player said "Later" recently; stay quiet until the snooze ends. */
        HIDE_SNOOZED,

        /** The player skipped this exact release; never ask for it again. */
        HIDE_SKIPPED,

        /** Another release was prompted recently; try again on a later poll. */
        HIDE_RECENTLY_SHOWN
    }

    /**
     * True when a network check is due. [lastCheckMs] is the last successful
     * fetch; [lastAttemptMs]/[consecutiveFailures] add a separate backoff so
     * offline or rate-limited launches do not retry on every resume.
     */
    fun shouldCheck(
        nowMs: Long,
        lastCheckMs: Long,
        lastAttemptMs: Long = 0L,
        consecutiveFailures: Int = 0
    ): Boolean {
        val checkDue = if (lastCheckMs <= 0L) {
            true
        } else {
            nowMs - lastCheckMs >= CHECK_INTERVAL_MS
        }
        return checkDue && shouldRetry(nowMs, lastAttemptMs, consecutiveFailures)
    }

    /** Exponential retry delay for failed checks, capped to avoid permanent silence. */
    fun retryDelayMs(consecutiveFailures: Int): Long {
        if (consecutiveFailures <= 1) return FAILURE_RETRY_BASE_MS
        var delay = FAILURE_RETRY_BASE_MS
        repeat((consecutiveFailures - 1).coerceAtMost(10)) {
            delay = (delay * 2L).coerceAtMost(FAILURE_RETRY_MAX_MS)
        }
        return delay
    }

    fun shouldRetry(nowMs: Long, lastAttemptMs: Long, consecutiveFailures: Int): Boolean {
        if (lastAttemptMs <= 0L || consecutiveFailures <= 0) return true
        val elapsed = nowMs - lastAttemptMs
        return elapsed >= 0L && elapsed >= retryDelayMs(consecutiveFailures)
    }

    fun snoozeUntil(nowMs: Long): Long = nowMs + SNOOZE_MS

    fun decide(
        currentVersionName: String,
        update: AvailableUpdate?,
        snoozedUntilMs: Long,
        skippedTag: String?,
        nowMs: Long,
        snoozedTag: String? = null,
        lastPromptAtMs: Long = 0L
    ): PromptDecision {
        if (update == null) return PromptDecision.HIDE_UP_TO_DATE
        if (!isNewerVersion(current = currentVersionName, candidate = update.versionName)) {
            return PromptDecision.HIDE_UP_TO_DATE
        }
        if (skippedTag != null && skippedTag == update.tag) return PromptDecision.HIDE_SKIPPED
        // Snooze is per release, not a global seven-day mute. A newly
        // published fix tag must not inherit an older release's snooze.
        if (snoozedTag == update.tag && nowMs < snoozedUntilMs) {
            return PromptDecision.HIDE_SNOOZED
        }
        // A short persistent cooldown prevents a burst of hotfix releases from
        // producing a burst of dialogs. A backwards clock must not mute updates
        // indefinitely, so only a non-negative elapsed time activates it.
        if (lastPromptAtMs > 0L) {
            val sincePrompt = nowMs - lastPromptAtMs
            if (sincePrompt >= 0L && sincePrompt < PROMPT_COOLDOWN_MS) {
                return PromptDecision.HIDE_RECENTLY_SHOWN
            }
        }
        return PromptDecision.SHOW
    }

    /**
     * Whether a previously downloaded update APK should be removed from the
     * cache. True once the phone runs that version (or newer) — the file has
     * done its job — and true after [DOWNLOADED_APK_MAX_AGE_MS] regardless,
     * so an abandoned download never squats on a full disk. An unparseable
     * file name (not one of ours) is removed after a day: the updates cache
     * directory holds nothing else by construction.
     */
    fun shouldDeleteDownloadedApk(
        downloadedVersionName: String?,
        currentVersionName: String,
        downloadedAgeMs: Long
    ): Boolean {
        if (downloadedAgeMs >= DOWNLOADED_APK_MAX_AGE_MS) return true
        if (downloadedVersionName.isNullOrBlank()) return downloadedAgeMs >= DAY_MS
        return !isNewerVersion(current = currentVersionName, candidate = downloadedVersionName)
    }

    /** `"v1.3.19"` and `"1.3.19"` are the same version to us. */
    fun normalize(version: String): String =
        version.trim().removePrefix("v").removePrefix("V")

    /** True when [candidate] is a strictly newer release than [current]. */
    fun isNewerVersion(current: String, candidate: String): Boolean =
        compareVersions(candidate, current) > 0

    /**
     * Numeric dotted compare (`1.3.19 > 1.3.18`, `1.10.0 > 1.9.9`). A numeric
     * tie is broken the release-engineering way: `1.4.0` beats `1.4.0-beta1`.
     * Missing components count as zero (`1.4` == `1.4.0`).
     */
    fun compareVersions(candidate: String, current: String): Int {
        val a = normalize(candidate)
        val b = normalize(current)
        val ap = numericParts(a)
        val bp = numericParts(b)
        val len = maxOf(ap.size, bp.size)
        for (i in 0 until len) {
            val x = ap.getOrElse(i) { 0 }
            val y = bp.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        val aPre = isPreRelease(a)
        val bPre = isPreRelease(b)
        if (aPre == bPre) return 0
        return if (aPre) -1 else 1
    }

    private fun numericParts(version: String): List<Int> =
        version.split('-', '_', '+').first().split('.').map { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }

    private fun isPreRelease(version: String): Boolean {
        val tail = version.substringAfter('-', "")
        if (tail.isNotBlank()) return true
        // "1.4.0beta1" style: a letter glued to the last numeric component.
        return version.lastOrNull()?.isLetter() == true
    }
}
