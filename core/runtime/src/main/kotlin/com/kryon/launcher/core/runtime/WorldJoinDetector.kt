package com.kryon.launcher.core.runtime

/**
 * Answers one question: has the player actually entered a world?
 *
 * Why this exists (2026-12, field feedback): the touch HUD used to appear the
 * moment the engine reported a pointer grab, which on some ports happens at the
 * main menu — a joystick floating over the title screen looks unserious and
 * steals taps from the menu, and the whole session then reads as "the launcher
 * is broken". The opposite failure is worse: hiding controls until the *game*
 * says so and the game never saying it, which leaves the player unable to move.
 *
 * So this is one signal of several, never the only one: [isWorldJoin] recognises
 * the handful of lines Minecraft prints when a world becomes playable, and
 * `GameActivity` shows the controls when either this or the grab latch fires,
 * with a timed fallback so a version that prints none of them still gets a HUD.
 *
 * Every needle below is a line Minecraft itself prints on joining a world, client
 * side (single-player runs the integrated server in the same process):
 *
 * - `Preparing spawn area: 42%` — the integrated server carving out spawn chunks
 *   right before the player can move.
 * - `Time elapsed: 1234 ms` — printed when the world finishes loading.
 * - `Loaded 2458 advancements` — client-side advancement sync on join. This is
 *   deliberately NOT the bare word "Loaded": the title screen prints
 *   `Loaded 812 recipes` and thousands of resource lines, which is why matching
 *   on "loaded" alone made the HUD show up in the menu.
 * - `Changing to world` / `Joined the game` — multiplayer joins.
 *
 * Nothing here is a guess about player intent; each string is a log line, so the
 * pure function is unit-testable without Android or a running game.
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
