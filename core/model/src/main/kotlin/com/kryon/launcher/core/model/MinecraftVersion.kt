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
    val snapshotWeek: Int? = null
) : Comparable<MinecraftVersion> {

    val isYearBased: Boolean get() = major >= 26

    /**
     * Minimum Java major version required to run this Minecraft release.
     */
    val requiredJavaMajor: Int
        get() = when {
            isSnapshot && snapshotYear != null -> when {
                snapshotYear >= 26 -> 25
                snapshotYear >= 24 -> 21
                snapshotYear >= 21 -> 17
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
        get() = if (major >= 26 || (isSnapshot && (snapshotYear ?: 0) >= 26)) "3.4.1" else "3.3.3"

    /**
     * True for Minecraft 1.13+ which uses LWJGL 3 natively.
     * Older LWJGL 2 versions (< 1.13) are not currently supported without an LWJGL2 bridge.
     */
    val isSupported: Boolean
        get() = when {
            isSnapshot && snapshotYear != null -> snapshotYear >= 18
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
        get() = major >= 26 || (major == 1 && minor >= 16) || (isSnapshot && (snapshotYear ?: 0) >= 20)

    /**
     * Whether `options.txt` supports `simulationDistance` (added in 1.18).
     */
    val supportsSimulationDistance: Boolean
        get() = major >= 26 || (major == 1 && minor >= 18) || (isSnapshot && (snapshotYear ?: 0) >= 21)

    override fun compareTo(other: MinecraftVersion): Int {
        // Year-based 26.x releases are newer than all 1.x releases.
        val thisKey = effectiveComparisonTriple()
        val otherKey = other.effectiveComparisonTriple()
        for (i in 0..2) {
            val cmp = thisKey[i].compareTo(otherKey[i])
            if (cmp != 0) return cmp
        }
        return raw.compareTo(other.raw)
    }

    private fun effectiveComparisonTriple(): IntArray {
        if (isSnapshot && snapshotYear != null && snapshotWeek != null) {
            return intArrayOf(snapshotYear, snapshotWeek, 0)
        }
        if (major >= 26) {
            return intArrayOf(major, minor, patch)
        }
        // Map traditional 1.x.y below year-based 26.x while preserving full ordering among 1.x.y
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
                return MinecraftVersion(
                    raw = trimmed,
                    major = maj,
                    minor = min,
                    patch = pat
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
