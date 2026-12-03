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
        get() = when {
            isSnapshot && snapshotFullYear != null -> when {
                snapshotFullYear!! >= 2026 -> 25
                snapshotFullYear!! >= 2024 -> 21
                snapshotFullYear!! >= 2021 -> 17
                else -> 8
            }
            major >= 26 -> 25
            major == 1 && (minor > 20 || (minor == 20 && patch >= 5)) -> 21
            major == 1 && minor >= 17 -> 17
            else -> 8
        }

    /**
     * Recommended LWJGL 3 bundle directory (`3.3.3` vs `3.4.1`).
     */
    val lwjglComponentVersion: String
        get() = if (major >= 26 || (snapshotFullYear ?: 0) >= 2026) "3.4.1" else "3.3.3"

    /**
     * True for Minecraft 1.13+ which uses LWJGL 3 natively.
     * Older LWJGL 2 versions (< 1.13) are not currently supported without an LWJGL2 bridge.
     */
    val isSupported: Boolean
        get() = when {
            isSnapshot && snapshotFullYear != null -> snapshotFullYear!! >= 2018
            major >= 26 -> true
            major == 1 -> minor >= 13
            else -> major > 1
        }

    fun unsupportedReason(): String? {
        if (isSupported) return null
        return "Minecraft $raw uses LWJGL 2 (< 1.13), which is not supported in this release."
    }

    /**
     * Whether `options.txt` uses modern 1.16+ keys (`graphicsMode`, boolean `ao`, `entityDistanceScaling`).
     */
    val usesModernVideoOptions: Boolean
        get() = major >= 26 || (major == 1 && minor >= 16) || (isSnapshot && snapshotYear != null)

    /**
     * Whether `options.txt` supports `simulationDistance` (added in 1.18).
     */
    val supportsSimulationDistance: Boolean
        get() = major >= 26 || (major == 1 && minor >= 18) || (isSnapshot && snapshotYear != null)

    override fun compareTo(other: MinecraftVersion): Int {
        // Year-based 26.x releases are newer than all 1.x releases.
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

    private fun effectiveComparisonTriple(): IntArray {
        // One linear key so 1.x.y < 26.x and year-based snapshots sit inside their own year rather
        // than sorting as if the year were "2" or "23".
        snapshotFullYear?.let { year ->
            return intArrayOf(year, snapshotWeek ?: 0, 0)
        }
        if (isYearBased) {
            return intArrayOf(2000 + major, minor, patch)
        }
        // Traditional 1.x.y sorts below every year-based release/snapshot.
        return intArrayOf(major, minor, patch)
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
