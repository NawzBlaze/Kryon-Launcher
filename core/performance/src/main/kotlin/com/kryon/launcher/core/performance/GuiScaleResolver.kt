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
data class GuiPlan(
    /** Render scale this session must actually run at. */
    val surfacePercent: Int,
    /** The only GUI scale that is stable at that render scale. */
    val guiScale: Int,
    /** What the profile's slider asked for, so the UI can show the difference. */
    val profilePercent: Int = surfacePercent,
    /** GUI units across the screen. Native (full panel) is [nativeUnits]. */
    val guiUnits: Int = 0,
    /** GUI units the full panel would give — the size everything is compared to. */
    val nativeUnits: Int = 0
) {
    /** True when the interface forced more pixels than the profile asked for. */
    val raisedForInterface: Boolean get() = surfacePercent > profilePercent

    /** True when the interface allowed fewer pixels than the profile asked for. */
    val loweredForInterface: Boolean get() = surfacePercent < profilePercent
}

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

    /**
     * The scale Minecraft will ACTUALLY end up using in a window of this size.
     *
     * `Window#calculateScale` clamps even an explicit value: it walks up from 1
     * only while `width / scale >= 320 && height / scale >= 240`. Kryon renders
     * into a scaled surface, so an explicit 3 written from the panel becomes 1
     * inside a 540-px-wide window — the inventory that looks tiny on world
     * entry — and then 3 once dynamic resolution has grown the window back.
     * That is the field report "small at the start, normal after a while",
     * which the v1.0.8 explicit-scale fix could not cure because the option
     * itself was being clamped.
     */
    fun resolveForSurface(requested: Int, surfaceWidthPx: Int, surfaceHeightPx: Int): Int {
        if (surfaceWidthPx <= 0 || surfaceHeightPx <= 0) return 1
        val ceiling = minOf(
            MAX_SCALE,
            surfaceWidthPx / MIN_GUI_WIDTH,
            surfaceHeightPx / MIN_GUI_HEIGHT
        ).coerceAtLeast(1)
        return if (requested in 1..MAX_SCALE) minOf(requested, ceiling) else ceiling
    }

    /**
     * The scale Minecraft itself will use in a window of this size — the HUD's copy of
     * `Window#calculateScale`.
     *
     * This is NOT the same question as [resolveForSurface]. That one answers "what option
     * should Kryon write into options.txt", and may only return 1..4 because that is what
     * the slider accepts. This one answers "the game has this window and this option
     * value; how many pixels per GUI unit is it drawing at?" — the HUD has to match it
     * button-for-button, and the answer depends on the window the game was given, which
     * is the *scaled* render surface, not the panel.
     *
     * The `guiScale:0` (auto) case walks up until the GUI would no longer fit 320×240
     * units; an explicit value keeps walking only while it fits. Both are capped at
     * [MAX_SCALE] because the game's own option can never exceed it — without that cap a
     * 4K tablet computed 9 here while Minecraft drew at 4, and every HUD button was laid
     * out at a density the game never used.
     *
     * @param requested the value written in options.txt: 0 = auto, 1..4 = explicit
     */
    fun vanillaScale(windowWidthPx: Int, windowHeightPx: Int, requested: Int = AUTO): Int {
        if (windowWidthPx <= 0 || windowHeightPx <= 0) return 1
        val target = if (requested <= 0) MAX_SCALE else minOf(requested, MAX_SCALE)
        var scale = 1
        while (scale < target &&
            windowWidthPx / (scale + 1) >= MIN_GUI_WIDTH &&
            windowHeightPx / (scale + 1) >= MIN_GUI_HEIGHT
        ) {
            scale++
        }
        return scale.coerceAtLeast(1)
    }

    /**
     * One render scale and one GUI scale for the whole session.
     *
     * Integer GUI scales quantise the interface: elements are `scale` pixels
     * per GUI unit, so the on-screen density is decided by
     * `surfaceWidth / scale`. Rendering below the size a scale needs makes the
     * GUI jump as the surface grows — the surface therefore stays put, and the
     * scale is chosen for it. [surfacePercent] is the profile's render scale
     * raised, only when necessary, to the smallest value that still fits the
     * interface at the density the full panel would give.
     */
    fun plan(panelWidthPx: Int, panelHeightPx: Int, profilePercent: Int): GuiPlan =
        plan(panelWidthPx, panelHeightPx, profilePercent, AUTO)

    /**
     * @param desired the profile's GUI-scale choice: 0 = auto (density-matched
     *   to the full panel), 1..4 = the player picked a size and gets exactly it,
     *   with the render scale raised as far as needed to host it.
     */
    fun plan(panelWidthPx: Int, panelHeightPx: Int, profilePercent: Int, desired: Int): GuiPlan =
        plan(panelWidthPx, panelHeightPx, profilePercent, desired, preferCompact = false)

    /**
     * @param preferCompact keep the profile's render scale exactly and accept whatever
     *   interface size that window allows. This is the "max FPS" choice: on a 720x1600
     *   phone at 60 % the game can only manage GUI 1 (432 units across instead of the
     *   panel's 360), so the inventory is visibly smaller. It is a choice, not a bug.
     */
    fun plan(
        panelWidthPx: Int,
        panelHeightPx: Int,
        profilePercent: Int,
        desired: Int,
        preferCompact: Boolean
    ): GuiPlan {
        val base = profilePercent.coerceIn(35, 100)
        if (panelWidthPx > 0 && panelHeightPx > 0 && desired in 1..MAX_SCALE) {
            // Minecraft only applies scale N when the window is at least
            // N*320 x N*240; anything smaller is silently clamped down.
            val neededW = desired * MIN_GUI_WIDTH
            val neededH = desired * MIN_GUI_HEIGHT
            val percentW = (100 * neededW + panelWidthPx - 1) / panelWidthPx
            val percentH = (100 * neededH + panelHeightPx - 1) / panelHeightPx
            val percent = maxOf(base, percentW, percentH).coerceIn(35, 100)
            val scale = resolveForSurface(desired, panelWidthPx * percent / 100, panelHeightPx * percent / 100)
            val units = (panelWidthPx * percent / 100) / scale
            return GuiPlan(percent, scale, base, units, panelWidthPx / resolve(AUTO, panelWidthPx, panelHeightPx))
        }
        if (panelWidthPx <= 0 || panelHeightPx <= 0) return GuiPlan(base, 1, base)
        val nativeScale = resolve(AUTO, panelWidthPx, panelHeightPx)
        val nativeUnits = (panelWidthPx / nativeScale).coerceAtLeast(1)

        fun planAt(percent: Int): GuiPlan {
            val width = panelWidthPx * percent / 100
            val height = panelHeightPx * percent / 100
            val scale = resolveForSurface(MAX_SCALE, width, height)
            return GuiPlan(percent, scale, base, width / scale, nativeUnits)
        }

        if (preferCompact) return planAt(base)

        // Readable interface: the GUI must never be drawn SMALLER than it would be on
        // the full panel, and it should stay as close to that size as the render scale
        // allows. Both meters are "GUI units across the screen": fewer units means
        // bigger buttons, and the full panel is the reference everything is compared to.
        //
        // Searching DOWNWARD from the profile is what makes this cheap: on a 720x1600
        // phone a 60 % surface shows 432 units (a fifth smaller than the panel's 360, the
        // reported small inventory) while 50 % shows exactly 360 at a scale 1 — so the fix
        // for the interface is also 28 % fewer pixels to fill. Only when no scale at or
        // below the profile can host the panel's density is the render scale raised, which
        // is the 1080p @ 50 % case (needs 60 % to host scale 2).
        for (percent in base downTo 35) {
            val candidate = planAt(percent)
            if (candidate.guiUnits <= nativeUnits) return candidate
        }
        for (percent in base + 1..100) {
            val candidate = planAt(percent)
            if (candidate.guiUnits <= nativeUnits) return candidate
        }
        return planAt(100)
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
