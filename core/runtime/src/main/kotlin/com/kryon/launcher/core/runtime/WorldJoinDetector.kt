package com.kryon.launcher.core.runtime

/**
 * Answers one question: has the player actually entered a world?
 *
 * A pointer grab alone cannot answer it — some ports grab at the title screen — and hiding
 * the HUD until the game says so is worse, because a version that never says it leaves the
 * player unable to move. So this is one signal of several: [isWorldJoin] matches the lines
 * Minecraft prints when a world becomes playable, and GameActivity shows the controls when
 * this or the grab latch fires, with a timed fallback behind both.
 *
 * Matched lines: `Preparing spawn area`, `Time elapsed`, `Loaded <n> advancements`,
 * `Changing to world`, `Joined the game`. The advancement line is matched in full on
 * purpose: the bare word "Loaded" also appears for recipes and resources at the title
 * screen.
 */
object WorldJoinDetector {

    private val MARKERS = listOf(
        "preparing spawn area",
        "time elapsed:",
        " advancements",
        "changing to world",
        "joined the game",
        "started serving on"
    )

    /**
     * Lines that contain a marker but are never a join.
     *
     * `Loaded 812 recipes` / `Loaded 341 languages` are resource-reload lines that
     * print on every boot and every F3+T, long before a world exists.
     */
    private val NOT_JOIN = listOf(
        " recipes",
        " languages",
        " font",
        " sounds",
        " textures",
        " shaders"
    )

    /**
     * Precompiled once. It used to be built inline on every matching line — a `Pattern`
     * compile per log line that mentions advancements, i.e. work on the JVM logging thread
     * during the busiest seconds of a launch.
     */
    private val ADVANCEMENTS_JOIN = Regex(
        """\bloaded\s+\d+\s+advancement""",
        RegexOption.IGNORE_CASE
    )

    /**
     * True when [line] is evidence that a world became playable.
     *
     * Matched case-insensitively instead of lowercasing the line first: this runs on every
     * log line until the world is joined, and a lowercased copy per line is an allocation
     * per line for no gain. Plain `contains` is also what these needles are — the previous
     * version allocated a lowercase string to then do substring searches in it.
     */
    fun isWorldJoin(line: String): Boolean {
        if (line.isBlank()) return false
        if (NOT_JOIN.any { line.contains(it, ignoreCase = true) }) return false
        // "advancements" only means a join when it follows a count ("loaded 2458
        // advancements"); a pack or a mod name mentioning the word does not count.
        if (line.contains(" advancements", ignoreCase = true)) {
            return ADVANCEMENTS_JOIN.containsMatchIn(line) ||
                line.contains("synced advancements", ignoreCase = true)
        }
        return MARKERS.any { line.contains(it, ignoreCase = true) }
    }

    /**
     * True when any line in [logTail] is a join marker.
     *
     * Bounded by the caller (a log tail, not the whole file): the game can print a
     * hundred thousand lines and this is called per line as they arrive, so the
     * scan here is only used when re-reading a saved log.
     */
    fun containsWorldJoin(logTail: String): Boolean =
        logTail.lineSequence().any { isWorldJoin(it) }
}
