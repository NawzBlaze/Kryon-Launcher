package com.kryon.launcher.core.model

/**
 * Pure editing of the `resourcePacks:[...]` line in `options.txt`.
 *
 * Minecraft applies resource packs in list order — LATER packs override
 * EARLIER ones. Kryon's skin pack (`file/KryonSkinPack`) therefore has to
 * stay LAST: enabling any user pack used to append it after the skin pack,
 * and packs shipping default player textures then silently overwrote the
 * user's skin in-game.
 */
object OptionsResourcePacks {

    const val SKIN_PACK_NAME = "KryonSkinPack"

    /** Parsed entries of a `resourcePacks:[...]` value, quotes stripped. */
    fun parseEntries(line: String): List<String> {
        val inner = line.substringAfter("resourcePacks:[", "").substringBeforeLast(']').trim()
        if (inner.isEmpty()) return emptyList()
        return inner.split(',').map { it.trim().trim('"') }.filter { it.isNotEmpty() }
    }

    private fun format(entries: List<String>): String =
        entries.joinToString(separator = ",", prefix = "resourcePacks:[\"", postfix = "\"]") { "\"$it\"" }

    /**
     * Enable [packFileName] (a zip in `resourcepacks/`, or a bare folder
     * name) in an existing `resourcePacks:` line — or build one from
     * scratch. The skin pack is always moved to the end so it wins over
     * every other pack; enabling the skin pack itself also lands last.
     * Idempotent: re-enabling a pack never duplicates it.
     */
    fun enablePack(existingLine: String?, packFileName: String): String {
        val entries = existingLine?.takeIf { it.startsWith("resourcePacks:") }
            ?.let(::parseEntries)
            ?.toMutableList()
            ?: mutableListOf("vanilla")
        val entry = "file/$packFileName"
        val hadSkin = "file/$SKIN_PACK_NAME" in entries
        entries.remove(entry)
        entries.remove("file/$SKIN_PACK_NAME")
        entries += entry
        // Re-append the skin pack LAST only when it was already enabled —
        // the folder exists only for offline accounts with a skin file.
        if (hadSkin && entry != "file/$SKIN_PACK_NAME") {
            entries += "file/$SKIN_PACK_NAME"
        }
        return format(entries)
    }

    /** Remove [packFileName] (and the skin pack when requested) from a line. */
    fun disablePack(existingLine: String?, packFileName: String): String? {
        if (existingLine == null || !existingLine.startsWith("resourcePacks:")) return null
        val entries = parseEntries(existingLine).filter { it != "file/$packFileName" }
        return if (entries.isEmpty()) null else format(entries)
    }

    /** Remove only the skin pack entry; returns null when the line should be dropped. */
    fun removeSkinPack(existingLine: String?): String? =
        disablePack(existingLine, SKIN_PACK_NAME)
}
