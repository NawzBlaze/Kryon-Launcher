package com.kryon.launcher.core.model

/**
 * Structured representation and comparator for Minecraft Java Edition version IDs,
 * supporting both traditional (`1.16.5`, `1.21.4`) and year-based (`26.1`, `26.3`) schemes.
 */
data class MinecraftVersion(
    val raw: String,
    val major: Int,
    val minor: Int,
    val patch: Int,
    val isSnapshot: Boolean = false,
    val snapshotYear: Int? = null,
    val snapshotWeek: Int? = null,
    /** Pre-release suffix such as `pre1` / `rc2`. Null means a final release. */
    val preRelease: String? = null
) : Comparable<MinecraftVersion> {

    val isYearBased: Boolean get() = !isSnapshot && major >= 26

    /** Four-digit year for year-based snapshots (23w45a -> 2023). */
    private val snapshotFullYear: Int?
        get() = snapshotYear?.let { if (it >= 100) it else 2000 + it }

    /**
     * Minimum Java major version required to run this Minecraft release.
     */
    val requiredJavaMajor: Int
        get() {
            val year = snapshotFullYear
            if (isSnapshot && year != null) {
                return when {
                    year >= 2026 -> 25
                    year >= 2024 -> 21
                    year >= 2021 -> 17
                    else -> 8
                }
            }
            return when {
                major >= 26 -> 25
                major == 1 && (minor > 20 || (minor == 20 && patch >= 5)) -> 21
                major == 1 && minor >= 17 -> 17
                else -> 8
            }
        }

    /**
     * Recommended LWJGL 3 bundle directory (`3.3.3` vs `3.4.1`).
     */
    val lwjglComponentVersion: String
        get() = if (major >= 26 || (snapshotFullYear ?: 0) >= 2026) "3.4.1" else "3.3.3"

    /**
     * Minimum heap floor per Minecraft generation, in MiB.
     *
     * Modern worlds (worldgen caches, chunk systems, modded registries) need real
     * headroom: a Potato-tier 512-768 MB heap dies on 1.16+ even on a healthy device,
     * and the JVM aborts the process before the game can show anything. The floor only
     * ever raises tiny heaps — the live-RAM budget and the tier plan still win when
     * memory is tight (see [com.kryon.launcher.core.runtime.LaunchArgsBuilder.build]).
     */
    val recommendedHeapFloorMb: Int
        get() = when {
            // Year-based releases (26.x+) are the newest engine generation.
            isYearBased -> 1400
            // Weekly snapshots carry their two-digit year as `major` via parseOrNull,
            // so this branch must run before the `major > 1` year-version check.
            isSnapshot -> if ((snapshotYear ?: 0) >= 21 || snapshotYear == null) 1152 else 640
            major > 1 -> 1400
            minor >= 21 -> 1400
            minor == 20 && patch >= 5 -> 1152
            minor >= 19 -> 960
            minor >= 17 -> 768
            minor >= 14 -> 640
            else -> 384
        }

    /**
     * True for Minecraft 1.13+ which uses LWJGL 3 natively.
     * Older LWJGL 2 versions (< 1.13) are not currently supported without an LWJGL2 bridge.
     */
    val isSupported: Boolean
        get() {
            val year = snapshotFullYear
            if (isSnapshot && year != null) return year >= 2018
            return when {
                major >= 26 -> true
                major == 1 -> minor >= 13
                else -> major > 1
            }
        }

    fun unsupportedReason(): String? {
        if (isSupported) return null
        // Say what is missing and what to pick instead. A bare "not supported"
        // left 1.7.10/1.8.9/1.12.2 players guessing whether the launcher or their
        // setup was at fault; the honest answer is the graphics layer: pre-1.13
        // games load LWJGL 2 natives, and the arm64 engine bundle ships LWJGL 3.
        return "Minecraft $raw is a LWJGL 2 game (pre-1.13). The arm64 engine ships " +
            "LWJGL 3 only, so this version cannot start here — use 1.13 or newer; " +
            "1.21.1 is the best pick for mods."
    }

    /**
     * Whether `options.txt` uses modern 1.16+ keys (`graphicsMode`, boolean `ao`, `entityDistanceScaling`).
     * Snapshots only count from 2020 on (1.16.2 era); an 18w snapshot predates
     * every modern key and would otherwise receive ignored settings.
     */
    val usesModernVideoOptions: Boolean
        get() = major >= 26 || (major == 1 && minor >= 16) || (isSnapshot && (snapshotFullYear ?: 0) >= 2020)

    /**
     * Whether `options.txt` supports `simulationDistance` (added in 1.18).
     * Snapshots only count from 2021 on (1.18 era).
     */
    val supportsSimulationDistance: Boolean
        get() = major >= 26 || (major == 1 && minor >= 18) || (isSnapshot && (snapshotFullYear ?: 0) >= 2021)

    override fun compareTo(other: MinecraftVersion): Int {
        // Unified (year, month, *) scale so traditional 1.x releases, year-based 26.x
        // releases, and YYwWWa snapshots all interleave chronologically instead of
        // snapshots sorting above every 1.x release (the pre-fix bug).
        val thisKey = effectiveComparisonTriple()
        val otherKey = other.effectiveComparisonTriple()
        for (i in 0..2) {
            val cmp = thisKey[i].compareTo(otherKey[i])
            if (cmp != 0) return cmp
        }
        // Same base version: snapshot < pre-release < release candidate < final release, and
        // within a stage the numeric suffix decides, so
        // 1.21.1 > 1.21.1-rc1 > 1.21.1-pre10 > 1.21.1-pre2 > 1.21.1-pre1.
        val preCompare = comparePreRelease(preRelease, other.preRelease)
        if (preCompare != 0) return preCompare
        return raw.compareTo(other.raw, ignoreCase = true)
    }

    private fun comparePreRelease(a: String?, b: String?): Int = when {
        a == null && b == null -> 0
        a == null -> 1   // final release wins
        b == null -> -1
        else -> comparePreReleaseIdentifiers(a, b)
    }

    private fun comparePreReleaseIdentifiers(a: String, b: String): Int {
        val rank = { id: String ->
            when {
                id.startsWith("snapshot", true) -> 0
                id.startsWith("pre", true) -> 1
                id.startsWith("rc", true) -> 2
                else -> 1
            }
        }
        val rankCompare = rank(a).compareTo(rank(b))
        if (rankCompare != 0) return rankCompare
        val aNum = a.dropWhile { it.isLetter() }.toIntOrNull() ?: 0
        val bNum = b.dropWhile { it.isLetter() }.toIntOrNull() ?: 0
        return aNum.compareTo(bNum)
    }

    /**
     * Comparison key on a unified (year, month-like, sub) scale.
     *
     * - Snapshots: (snapshotFullYear, approximateMonth, 0) where approximateMonth is derived
     *   from the week number so week 1 -> Jan, week 13 -> Apr, week 26 -> Jul, week 39 -> Oct,
     *   week 52 -> Dec.
     * - Year-based 26.x releases: (2000 + major, minor, patch) — already on the right scale.
     * - Traditional 1.x.y releases: (releaseYear, releaseMonth, patch) from a release-date
     *   lookup table, so 1.21.4 (Dec 2024) sorts above 23w45a (Nov 2023) instead of below it.
     *
     * Before this fix, traditional versions returned (major=1, minor, patch), so every
     * snapshot (first component >= 2013) sorted above every 1.x release (first component = 1).
     * That meant `13w01a` (January 2013) sorted above `1.21.4` (December 2024), breaking
     * every "is this version newer?" check that mixed snapshots and releases.
     */
    private fun effectiveComparisonTriple(): IntArray {
        snapshotFullYear?.let { year ->
            val week = snapshotWeek ?: 0
            val approxMonth = if (week <= 0) 1 else ((week - 1) * 12 / 52) + 1
            return intArrayOf(year, approxMonth, 0)
        }
        if (isYearBased) {
            return intArrayOf(2000 + major, minor, patch)
        }
        val epochMonth = traditionalReleaseEpochMonth
        return intArrayOf(epochMonth / 100, epochMonth % 100, patch)
    }

    /**
     * Release month as YYYYMM for traditional 1.x.y versions, sourced from Mojang's release
     * history. Used as the first two components of [effectiveComparisonTriple] so snapshots
     * and releases interleave chronologically. Unknown/future patches fall back to the
     * minor version's launch month.
     */
    private val traditionalReleaseEpochMonth: Int
        get() {
            val baseVersion = raw.substringBefore('-').substringBefore('+')
            return when (baseVersion) {
                "1.13" -> 201807
                "1.13.1" -> 201808
                "1.13.2" -> 201810
                "1.14" -> 201904
                "1.14.1" -> 201905
                "1.14.2" -> 201905
                "1.14.3" -> 201906
                "1.14.4" -> 201907
                "1.15" -> 201912
                "1.15.1" -> 201912
                "1.15.2" -> 202001
                "1.16" -> 202006
                "1.16.1" -> 202006
                "1.16.2" -> 202008
                "1.16.3" -> 202009
                "1.16.4" -> 202010
                "1.16.5" -> 202101
                "1.17" -> 202106
                "1.17.1" -> 202107
                "1.18" -> 202111
                "1.18.1" -> 202112
                "1.18.2" -> 202202
                "1.19" -> 202206
                "1.19.1" -> 202207
                "1.19.2" -> 202208
                "1.19.3" -> 202212
                "1.19.4" -> 202303
                "1.20" -> 202306
                "1.20.1" -> 202306
                "1.20.2" -> 202309
                "1.20.3" -> 202312
                "1.20.4" -> 202312
                "1.20.5" -> 202404
                "1.20.6" -> 202404
                "1.21" -> 202406
                "1.21.1" -> 202408
                "1.21.2" -> 202409
                "1.21.3" -> 202410
                "1.21.4" -> 202412
                "1.21.5" -> 202503
                "1.21.6" -> 202506
                "1.21.7" -> 202506
                "1.21.8" -> 202507
                "1.21.9" -> 202509
                "1.21.10" -> 202510
                else -> estimatedReleaseEpochMonth()
            }
        }

    private fun estimatedReleaseEpochMonth(): Int = when {
        // Pre-1.13 minors use their actual release months so ordering stays monotonic
        // across the 1.0-1.12 range (clumping them all into one month made the patch
        // tiebreak rank 1.10.2 above 1.11, wrongly opening version-gated features).
        major == 1 && minor == 0 -> 201111
        major == 1 && minor == 1 -> 201201
        major == 1 && minor == 2 -> 201203
        major == 1 && minor == 3 -> 201208
        major == 1 && minor == 4 -> 201210
        major == 1 && minor == 5 -> 201303
        major == 1 && minor == 6 -> 201307
        major == 1 && minor == 7 -> 201310
        major == 1 && minor == 8 -> 201409
        major == 1 && minor == 9 -> 201602
        major == 1 && minor == 10 -> 201606
        major == 1 && minor == 11 -> 201611
        major == 1 && minor == 12 -> 201706
        major == 1 && minor == 13 -> 201807
        major == 1 && minor == 14 -> 201904
        major == 1 && minor == 15 -> 201912
        major == 1 && minor == 16 -> 202006
        major == 1 && minor == 17 -> 202106
        major == 1 && minor == 18 -> 202111
        major == 1 && minor == 19 -> 202206
        major == 1 && minor == 20 -> 202306
        major == 1 && minor == 21 -> 202511
        major == 1 && minor >= 22 -> 202601
        else -> 201709
    }

    companion object {
        private val SNAPSHOT_REGEX = Regex("^(\\d{2})w(\\d{2})[a-z]$", RegexOption.IGNORE_CASE)
        private val SEMVER_REGEX = Regex("^(\\d+)\\.(\\d+)(?:\\.(\\d+))?(?:[-+].*)?$")

        fun parseOrNull(version: String): MinecraftVersion? {
            val trimmed = version.trim()
            if (trimmed.isEmpty()) return null

            SNAPSHOT_REGEX.matchEntire(trimmed)?.let { m ->
                val yy = m.groupValues[1].toIntOrNull() ?: return null
                val ww = m.groupValues[2].toIntOrNull() ?: return null
                return MinecraftVersion(
                    raw = trimmed,
                    major = yy,
                    minor = ww,
                    patch = 0,
                    isSnapshot = true,
                    snapshotYear = yy,
                    snapshotWeek = ww
                )
            }

            SEMVER_REGEX.matchEntire(trimmed)?.let { m ->
                val maj = m.groupValues[1].toIntOrNull() ?: return null
                val min = m.groupValues[2].toIntOrNull() ?: return null
                val pat = m.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
                // Keep the pre-release tag ("-pre1", "-rc2") so ordering stays correct;
                // build metadata ("+build.1") does not affect precedence and is dropped.
                val suffix = trimmed.substringAfter('-', "").substringBefore('+')
                return MinecraftVersion(
                    raw = trimmed,
                    major = maj,
                    minor = min,
                    patch = pat,
                    // Normalise to lower case: "1.21.4-RC1" and "1.21.4-rc1" are the same release,
                    // and Mojang publishes the lower-case spelling. Leaving the raw case made
                    // compareTo() return non-zero for two spellings of the same version.
                    preRelease = suffix.takeIf { it.isNotBlank() && it.first().isLetter() }?.lowercase()
                )
            }
            return null
        }

        fun parse(version: String): MinecraftVersion =
            parseOrNull(version) ?: throw IllegalArgumentException("Unrecognized Minecraft version: '$version'")

        fun isAtLeast(version: String, target: String): Boolean {
            val v = parseOrNull(version) ?: return false
            val t = parseOrNull(target) ?: return false
            return v >= t
        }
    }
}
