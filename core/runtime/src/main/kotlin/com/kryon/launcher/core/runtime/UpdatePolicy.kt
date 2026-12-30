package com.kryon.launcher.core.runtime

/**
 * One installable release newer than what the phone runs, as parsed from the
 * GitHub "latest release" payload by [GithubReleaseJsonParser].
 *
 * [apkAssetName] is kept verbatim (e.g. `KryonLauncher-v1.3.19.apk`): the
 * downloaded file takes the same name in the updates cache, which is how the
 * stale-file cleanup later recovers which version a leftover APK belongs to.
 */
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
 * Product rules the player was promised (2026-12-30 design pass):
 *  - Checking is throttled to once a day, and a failed check retries on the
 *    next launch instead of nagging.
 *  - The prompt is NEVER forced: "Later" snoozes it for a week, "Skip this
 *    version" silences that exact release forever, dismissing the dialog
 *    counts as "Later".
 *  - A downloaded-but-not-installed APK is temporary disk: it is deleted once
 *    the installed build catches up with it, or after a week either way.
 */
object UpdatePolicy {

    /** How long between network checks, on a successful-check timestamp. */
    const val CHECK_INTERVAL_MS: Long = 24L * 60L * 60L * 1000L

    /** "Later" means: ask again in a week, not never and not tomorrow. */
    const val SNOOZE_MS: Long = 7L * CHECK_INTERVAL_MS

    /** A downloaded APK that was never installed is deleted after this age. */
    const val DOWNLOADED_APK_MAX_AGE_MS: Long = SNOOZE_MS

    enum class PromptDecision {
        /** Show the update dialog now. */
        SHOW,

        /** Nothing newer (or the fetch yielded nothing installable). */
        HIDE_UP_TO_DATE,

        /** The player said "Later" recently; stay quiet until the snooze ends. */
        HIDE_SNOOZED,

        /** The player skipped this exact release; never ask for it again. */
        HIDE_SKIPPED
    }

    /**
     * True when a network check is due. A zero timestamp (never checked)
     * checks immediately; a timestamp in the future (clock moved backwards)
     * waits rather than hammering the API.
     */
    fun shouldCheck(nowMs: Long, lastCheckMs: Long): Boolean {
        if (lastCheckMs <= 0L) return true
        val elapsed = nowMs - lastCheckMs
        return elapsed >= CHECK_INTERVAL_MS
    }

    fun snoozeUntil(nowMs: Long): Long = nowMs + SNOOZE_MS

    fun decide(
        currentVersionName: String,
        update: AvailableUpdate?,
        snoozedUntilMs: Long,
        skippedTag: String?,
        nowMs: Long
    ): PromptDecision {
        if (update == null) return PromptDecision.HIDE_UP_TO_DATE
        if (!isNewerVersion(current = currentVersionName, candidate = update.versionName)) {
            return PromptDecision.HIDE_UP_TO_DATE
        }
        if (skippedTag != null && skippedTag == update.tag) return PromptDecision.HIDE_SKIPPED
        if (nowMs < snoozedUntilMs) return PromptDecision.HIDE_SNOOZED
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
        if (downloadedVersionName.isNullOrBlank()) return downloadedAgeMs >= CHECK_INTERVAL_MS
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
