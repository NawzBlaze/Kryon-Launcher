package com.kryon.launcher.core.performance

/**
 * Resolves Minecraft's `guiScale` option against the **physical** screen
 * instead of leaving the game to guess from its window.
 *
 * The bug this fixes (field report, 2026-12): "inventory looks small right
 * after entering a world, then a bit later it grows back to normal".
 *
 * Minecraft's auto GUI scale (`guiScale:0`) is computed from the window size
 * it renders into — and Kryon renders into a *scaled* surface (50-70% of the
 * panel for FPS). At 55% on a 720×1600 phone the game sees a 396×880 window,
 * and its own rule (largest scale keeping the GUI at least 320×240 units)
 * yields **1** instead of the **2** it would pick on the real screen. Every
 * dynamic-resolution step and every surface resize re-runs that maths, so the
 * GUI keeps changing size mid-session: small on world entry, normal again once
 * the surface grows back.
 *
 * Writing an explicit scale computed from the physical panel makes the GUI
 * independent of the render scale: the inventory is the same size at 35% and
 * at 100%, before and after a DRS step. World looks whichever way the user
 * likes; the interface stays put.
 */
object GuiScaleResolver {

    /** `guiScale:0` in Minecraft means "auto". */
    const val AUTO = 0

    /** Minecraft clamps the option to 1..4. */
    const val MAX_SCALE = 4

    /** Minecraft's own auto rule: the GUI must fit at least this many units. */
    const val MIN_GUI_WIDTH = 320
    const val MIN_GUI_HEIGHT = 240

    /**
     * @param userChoice the profile setting: 0 = auto, 1..4 = explicit
     * @param physicalWidthPx physical panel width in pixels (not the scaled
     *   render surface, which is what caused the mismatch)
     */
    fun resolve(userChoice: Int, physicalWidthPx: Int, physicalHeightPx: Int): Int {
        if (userChoice in 1..MAX_SCALE) return userChoice
        if (physicalWidthPx <= 0 || physicalHeightPx <= 0) return 1
        var best = 1
        for (candidate in 2..MAX_SCALE) {
            val fitsWidth = physicalWidthPx / candidate >= MIN_GUI_WIDTH
            val fitsHeight = physicalHeightPx / candidate >= MIN_GUI_HEIGHT
            if (fitsWidth && fitsHeight) best = candidate else break
        }
        return best
    }

    /** Human label for Settings ("Auto (2)", "Large (3)"). */
    fun describe(userChoice: Int, resolved: Int): String = when (userChoice) {
        AUTO -> "Auto (GUI $resolved)"
        1 -> "Small (GUI 1)"
        2 -> "Normal (GUI 2)"
        3 -> "Large (GUI 3)"
        4 -> "Huge (GUI 4)"
        else -> "GUI $resolved"
    }
}
