package com.kryon.launcher.core.model

/**
 * JNA native-library pins for the year-based Minecraft releases, whose
 * version JSONs Mojang ships with a JNA version that must match the
 * bundled `libjnidispatch.so` directory name (Zalith 2.9.3 notes: 26.3
 * pairs with JNA 5.17.0, 26.4 with 5.19.1).
 *
 * The installer normally reads the version straight from the version
 * JSON's libraries; this table is the fallback when a launch reuses a
 * cached install without re-preparing, so the highest-installed JNA
 * directory is never picked for the wrong release.
 */
object JnaVersionPins {
    private val pins = listOf(
        "26.3" to "5.17.0",
        "26.4" to "5.19.1"
    )

    /** Returns the pinned JNA version for [minecraftVersion], or null. */
    fun forVersion(minecraftVersion: String?): String? {
        val v = minecraftVersion?.trim().orEmpty()
        if (v.isEmpty()) return null
        // Match the longest release prefix (26.3, 26.3.1, ...) so a
        // future 26.30 never collides with 26.3.
        return pins
            .filter { (prefix, _) -> v == prefix || v.startsWith("$prefix.") }
            .maxByOrNull { it.first.length }
            ?.second
    }
}
