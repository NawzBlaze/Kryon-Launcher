package com.kryon.launcher.core.model

/**
 * Names for profiles the launcher creates by itself (modpack imports).
 *
 * A pack's own name is what the player should see, so it is kept as-is — but importing the
 * same pack twice, or a pack whose name collides with a profile they already made, must not
 * produce two identical rows in the list that cannot be told apart. This used to be handled
 * by refusing the import ("you already have a profile for X"), which is a dead end for a
 * player who genuinely wants a second copy.
 */
object ProfileNaming {

    /** Used when a pack declares no name at all — never an empty row in the list. */
    const val FALLBACK = "Imported pack"

    /** Longest base name kept; pack names carry tags and brackets that add nothing here. */
    const val MAX_LENGTH = 48

    /**
     * [desired] when free, otherwise the first free `"<desired> (n)"` for n >= 2.
     *
     * Collision is case-insensitive and whitespace-trimmed, because the launcher lists these
     * names and the filesystem/UI do not distinguish "Cobblemon" from "cobblemon ".
     */
    fun unique(desired: String, existing: Collection<String>): String {
        val base = base(desired)
        val taken = existing.mapTo(HashSet(existing.size)) { it.trim().lowercase() }
        if (base.lowercase() !in taken) return base
        var counter = 2
        while (true) {
            val candidate = "$base ($counter)"
            if (candidate.lowercase() !in taken) return candidate
            counter++
        }
    }

    /** The name a pack's own title becomes: trimmed, bounded, never blank. */
    fun base(desired: String): String {
        val trimmed = desired.trim().replace(Regex("""\s+"""), " ")
        if (trimmed.isEmpty()) return FALLBACK
        if (trimmed.length <= MAX_LENGTH) return trimmed
        return trimmed.take(MAX_LENGTH).trimEnd()
    }
}
