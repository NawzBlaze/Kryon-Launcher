package com.kryon.launcher.core.model

import java.util.Locale

/**
 * Resource pack format (`pack.mcmeta`) values per Minecraft version, sourced
 * from the Minecraft Wiki "Pack format" / "Creating a resource pack" tables.
 *
 * Why this exists: the previous hand-rolled table in the skin-pack writer
 * declared format 64 for every 26.x release (26.1 needs 84.0, 26.2 88.0,
 * 26.3 97.1, 26.4 104) and 46 for 1.21.5–1.21.11, so every skin pack on a
 * modern version showed as incompatible. This table covers every full
 * release from 1.13 through 26.4.1; snapshots fall back to the newest
 * release at or below them (a too-low format warns but still loads, a
 * too-high one blocks the pack).
 *
 * `min_format` / `max_format` replaced `pack_format` as the authoritative
 * fields in 1.21.9 (25w31a); `supported_formats` was removed then and was
 * only ever read by 1.20.2–1.21.8.
 */
data class PackFormat(val major: Int, val minor: Int = 0) : Comparable<PackFormat> {
    override fun compareTo(other: PackFormat): Int =
        if (major != other.major) major.compareTo(other.major) else minor.compareTo(other.minor)

    /** JSON number form: `97` for whole formats, `97.1` when a minor exists. */
    fun toJsonNumber(): String = if (minor == 0) major.toString() else "$major.$minor"
}

object ResourcePackFormats {

    /** Newest full release whose resource pack format is [format]. */
    private data class Entry(val upToVersion: String, val format: PackFormat)

    // Ascending; the first entry whose version is >= the requested one wins.
    private val TABLE = listOf(
        Entry("1.14.4", PackFormat(4)),
        Entry("1.16.1", PackFormat(5)),
        Entry("1.16.5", PackFormat(6)),
        Entry("1.17.1", PackFormat(7)),
        Entry("1.18.1", PackFormat(8)),
        Entry("1.18.2", PackFormat(9)),
        Entry("1.19.2", PackFormat(10)),
        Entry("1.19.3", PackFormat(12)),
        Entry("1.19.4", PackFormat(13)),
        Entry("1.20.1", PackFormat(15)),
        Entry("1.20.2", PackFormat(18)),
        Entry("1.20.4", PackFormat(22)),
        Entry("1.20.6", PackFormat(32)),
        Entry("1.21.1", PackFormat(34)),
        Entry("1.21.3", PackFormat(42)),
        Entry("1.21.4", PackFormat(46)),
        Entry("1.21.5", PackFormat(55)),
        Entry("1.21.6", PackFormat(63)),
        Entry("1.21.8", PackFormat(64)),
        Entry("1.21.10", PackFormat(69)),
        Entry("1.21.11", PackFormat(75)),
        Entry("26.1.2", PackFormat(84)),
        Entry("26.2", PackFormat(88)),
        Entry("26.3", PackFormat(97, 1)),
        // 26.4.1 is a hotfix of 26.4; the pack format did not move.
        Entry("26.4.1", PackFormat(104))
    )

    fun forVersion(minecraftVersion: String): PackFormat {
        val parsed = MinecraftVersion.parseOrNull(minecraftVersion)
            ?: return PackFormat(4)
        // `>=` on parsed versions: the entry wins when the requested version
        // is at or below the entry's ceiling.
        for (entry in TABLE) {
            if (parsed <= MinecraftVersion.parse(entry.upToVersion)) return entry.format
        }
        // Beyond the newest known release (e.g. a future 26.5): keep the newest
        // known format rather than inventing one the game may reject.
        return TABLE.last().format
    }

    /** True when the target reads min_format/max_format (1.21.9+). */
    fun usesMinMaxFormat(minecraftVersion: String): Boolean =
        MinecraftVersion.isAtLeast(minecraftVersion, "1.21.9")

    /** True when the target reads supported_formats (1.20.2–1.21.8). */
    fun usesSupportedFormats(minecraftVersion: String): Boolean =
        MinecraftVersion.isAtLeast(minecraftVersion, "1.20.2") &&
            !usesMinMaxFormat(minecraftVersion)

    /**
     * Complete `pack.mcmeta` content for a single-version pack. `pack_format`
     * is always written (still the fallback parser for older games); modern
     * games additionally read `min_format`/`max_format`.
     */
    fun packMcmetaJson(minecraftVersion: String, description: String): String {
        val format = forVersion(minecraftVersion)
        val num = format.toJsonNumber()
        val desc = description.replace("\\", "\\\\").replace("\"", "\\\"")
        val fields = StringBuilder()
        fields.append("\"pack_format\":").append(num)
        if (usesSupportedFormats(minecraftVersion)) {
            fields.append(",\"supported_formats\":{\"min_inclusive\":4,\"max_inclusive\":").append(num).append('}')
        }
        if (usesMinMaxFormat(minecraftVersion)) {
            fields.append(",\"min_format\":").append(num)
            fields.append(",\"max_format\":").append(num)
        }
        fields.append(",\"description\":\"").append(desc).append('"')
        return "{\"pack\":{$fields}}"
    }

    /** Display helper for logs/UI, e.g. `97.1` or `104`. */
    fun formatLabel(minecraftVersion: String): String =
        String.format(Locale.US, "%s", forVersion(minecraftVersion).toJsonNumber())
}
