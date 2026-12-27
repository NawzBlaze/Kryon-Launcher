package com.kryon.launcher.core.runtime

/**
 * Which of the four boot stages a launch is in, and how much of the bar they fill.
 *
 * This used to be two private functions inside the 2,600-line Compose file that draws
 * the boot screen, keyed off the English text of the launch stage. That is exactly the
 * kind of logic that silently rots: the stage strings are produced in `GameActivity`,
 * consumed here by substring matching, and nothing tested the pair. It lives in
 * `:core:runtime` now so the mapping has tests and the UI only draws.
 *
 * The contract, deliberately loose so a reworded stage message cannot blank the bar:
 * - anything mentioning the first frame wins,
 * - then the JVM hand-off (the slowest visible step),
 * - then any other early-boot message,
 * - anything else is stage 0 (the screen has just opened).
 */
object BootProgress {

    /** Stage titles, in order. Icons stay in the UI; this is text the tests can check. */
    val STAGE_TITLES: List<String> = listOf(
        "Preparing runtime",
        "Starting Java",
        "Launching Minecraft",
        "First frame"
    )

    val STAGE_COUNT: Int get() = STAGE_TITLES.size

    /**
     * Stage markers, checked in order; the first match wins. These are fragments of the
     * exact strings `GameActivity` writes into `launchStage`, so the mapping is over real
     * messages rather than guesses — `BootProgressTest` pins each one.
     */
    private val MARKERS: List<Pair<Int, List<String>>> = listOf(
        // Terminal marker: the overlay leaves the screen as soon as a frame is drawn.
        3 to listOf("first frame"),
        2 to listOf("launchJVM", "VMLauncher returned"),
        1 to listOf("JVM boot", "environment", "exit hook", "Java launcher")
    )

    /** Stage index (0-based) for a launch-stage message. Unknown text → 0. */
    fun indexFor(stageText: String): Int {
        if (stageText.isBlank()) return 0
        for ((index, markers) in MARKERS) {
            if (markers.any { stageText.contains(it, ignoreCase = true) }) return index
        }
        return 0
    }

    fun titleFor(stageIndex: Int): String =
        STAGE_TITLES.getOrNull(stageIndex) ?: STAGE_TITLES.first()

    /**
     * Progress for a stage, as a fraction of the bar.
     *
     * A stage is only entered when the previous one finished, so the bar sits a third of
     * the way into the current step rather than at its start; it is capped below 1.0
     * because the last stage is "first frame", and a bar that reads 100 % before the game
     * has drawn anything is a lie the player can see through.
     */
    fun fractionFor(stageIndex: Int): Float {
        val steps = STAGE_COUNT.coerceAtLeast(1)
        val clamped = stageIndex.coerceIn(0, steps - 1)
        return ((clamped + 0.35f) / steps).coerceIn(0.02f, 0.97f)
    }
}
