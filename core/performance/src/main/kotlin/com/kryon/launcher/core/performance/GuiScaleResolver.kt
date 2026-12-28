package com.kryon.launcher.core.performance

/**
 * Sizes Minecraft's interface against the **physical** panel, not against the surface it
 * renders into.
 *
 * Minecraft picks an integer GUI scale from its window and clamps an explicit value to what
 * that window can host (320x240 GUI units per scale step). Kryon renders into a reduced
 * surface, so a low render scale shrinks the interface with it: on a 720x1600 phone a 60 %
 * surface can only host GUI 1, which shows 432 units across against the panel's own 360.
 *
 * The plan therefore keeps the interface at the size the full panel gives, choosing the
 * render scale that delivers it. Fewer GUI units across the screen means larger elements;
 * [GuiPlan.guiUnits] is the meter and [GuiPlan.nativeUnits] the reference.
 *
 * Two rules keep that honest:
 *
 * 1. **The game runs in landscape.** The panel's own proportions are portrait, but Minecraft
 *    is handed the long side as its window width, and the GUI is laid out against that. A
 *    plan computed from portrait numbers matched nothing: a 1080x2400 phone planned as if it
 *    were 1080 wide chose 60 % (needs 640 px to host GUI 2), and the landscape surface that
 *    the game actually got (1440x648) then drew GUI 2 over 720 units instead of the panel's
 *    600 — the "inventory still looks small in Potato" report.
 * 2. **Matching the panel is a window, not an equality.** Integer GUI scales land the
 *    interface on coarse steps, so the plan accepts anything within
 *    [UNIT_TOLERANCE_UP]..[UNIT_TOLERANCE_DOWN] of the panel's density and takes the
 *    cheapest render scale in that window, which is also the fastest one.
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
    /**
     * True when this plan is the size the full panel would draw, within
     * [GuiScaleResolver.UNIT_TOLERANCE_UP] / [GuiScaleResolver.UNIT_TOLERANCE_DOWN] of it.
     */
    val interfaceMatched: Boolean
        get() = nativeUnits > 0 && run {
            val target = minOf(nativeUnits, GuiScaleResolver.COMFORT_UNITS)
            guiUnits <= (target * GuiScaleResolver.UNIT_TOLERANCE_UP).toInt() &&
                guiUnits >= (target * GuiScaleResolver.UNIT_TOLERANCE_DOWN).toInt()
        }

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

    /** Lowest and highest render scale the surface helper will produce. */
    const val MIN_SURFACE_PERCENT = 30
    const val MAX_SURFACE_PERCENT = 100

    /**
     * How far the interface may sit from the target density before the plan moves the render
     * scale. `UP` is the "menus too small" line (552 units against a 480 target: still a
     * comfortable press, and the cheapest rung that reaches it is usually far cheaper than a
     * 480-exact one, because GUI scales are integers). `DOWN` is the "menus absurdly large"
     * line: 384 units, a quarter bigger than the target, is the point where screen is wasted.
     */
    const val UNIT_TOLERANCE_UP = 1.15f
    const val UNIT_TOLERANCE_DOWN = 0.80f

    /**
     * The interface size the plan aims for: **480 GUI units across**, never more than the
     * panel's own density.
     *
     * Matching the panel exactly (600 units on a 1080p phone, 533 on a 720p one) reproduces
     * Minecraft's own menu size, which on a 5-7 inch screen is a fingertip too small to press
     * comfortably — the repeated "buttons bohot choti hain" report. Forty pixels per unit less
     * than the panel is ~11 % bigger buttons and text, and because GUI units are `surface
     * width / guiScale`, it is usually reached by rendering *fewer* pixels rather than more:
     * on a 720p phone 480 units is a 30 % surface at GUI 1 instead of a 35 % one.
     *
     * Tablets get the same 480-unit interface, which is the point: a 3200-px-wide panel at the
     * full 800 units is unreadable at arm's length.
     */
    const val COMFORT_UNITS = 480

    /**
     * How far below the profile's own scale the comfort search may go. Without a floor, a HIGH
     * profile at 100 % could be dropped to the cheapest rung that reaches the menu target
     * (45 % on a 1080p phone) — a quality choice silently thrown away.
     */
    const val COMFORT_SEARCH_SPAN = 15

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
     * The scale Minecraft will actually end up using in a window of this size.
     *
     * The game clamps even an explicit option: it walks up from 1 only while
     * `width / scale >= 320 && height / scale >= 240`. Kryon renders into a reduced surface,
     * so an explicit 3 becomes 1 inside a 540-px-wide window; the option and the window have
     * to be planned together, which is what [plan] does.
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
     * Integer GUI scales quantise the interface: elements are `scale` pixels per GUI unit, so
     * the on-screen density is `surfaceWidth / scale`. The surface therefore stays put for the
     * session and the scale is chosen for it — see the object KDoc for why the panel is read
     * in the game's own landscape orientation and why "the panel's size" is a window.
     *
     * @param panelWidthPx physical panel width in pixels, in either orientation: the plan
     *   normalises to the landscape surface Minecraft is actually handed.
     * @param profilePercent the profile's render scale.
     * @param desired the profile's GUI-scale choice: 0 = auto (size-matched to the full
     *   panel), 1..4 = the player picked a size and gets exactly it, with the render scale
     *   raised as far as needed to host it.
     * @param preferCompact keep the profile's render scale exactly and accept whatever
     *   interface size that window allows — the "max FPS, smaller menus" choice.
     */
    fun plan(
        panelWidthPx: Int,
        panelHeightPx: Int,
        profilePercent: Int,
        desired: Int = AUTO,
        preferCompact: Boolean = false
    ): GuiPlan {
        val base = profilePercent.coerceIn(MIN_SURFACE_PERCENT, MAX_SURFACE_PERCENT)
        if (panelWidthPx <= 0 || panelHeightPx <= 0) return GuiPlan(base, 1, base)
        // The launcher is portrait, the game is landscape: the GUI is laid out against the
        // long side, so that is the width everything here is measured in.
        val width = maxOf(panelWidthPx, panelHeightPx)
        val height = minOf(panelWidthPx, panelHeightPx)

        fun surfaceAt(percent: Int): Pair<Int, Int> =
            (width * percent / 100) to (height * percent / 100)

        fun planAt(percent: Int): GuiPlan {
            val (w, h) = surfaceAt(percent)
            val scale = resolveForSurface(MAX_SCALE, w, h)
            return GuiPlan(percent, scale, base, w / scale.coerceAtLeast(1), width / resolve(AUTO, width, height))
        }

        if (desired in 1..MAX_SCALE) {
            // Minecraft only applies scale N when the window is at least N*320 x N*240;
            // anything smaller is silently clamped down. Raise the render scale until the
            // chosen size is hostable, never lower it.
            val percentW = (100 * desired * MIN_GUI_WIDTH + width - 1) / width
            val percentH = (100 * desired * MIN_GUI_HEIGHT + height - 1) / height
            val percent = maxOf(base, percentW, percentH)
                .coerceIn(MIN_SURFACE_PERCENT, MAX_SURFACE_PERCENT)
            return planAt(percent)
        }

        val nativeUnits = (width / resolve(AUTO, width, height).coerceAtLeast(1)).coerceAtLeast(1)
        // Aim at [COMFORT_UNITS], but never at a *smaller* interface than the panel's own.
        val targetUnits = minOf(nativeUnits, COMFORT_UNITS)
        val minUnits = (targetUnits * UNIT_TOLERANCE_DOWN).toInt()
        val maxUnits = (targetUnits * UNIT_TOLERANCE_UP).toInt()

        // The "max FPS" choice: the slider is the truth, the interface shrinks with it.
        if (preferCompact) return planAt(base)

        // Every render scale, then the ones whose interface lands in the window.
        val candidates = (MIN_SURFACE_PERCENT..MAX_SURFACE_PERCENT).map(::planAt)
        val matching = candidates.filter { it.guiUnits in minUnits..maxUnits }
        if (matching.isNotEmpty()) {
            // Among the scales that reach the target interface, take the cheapest one that is
            // not a cliff below the profile: `COMFORT_SEARCH_SPAN` points. Cheapest is both
            // the fastest surface and the biggest menus, which is why a 40 % Potato profile
            // comes out at 30-32 % (480-512 units) rather than at the 544 units a
            // closest-to-the-slider rule would settle for.
            val floor = (base - COMFORT_SEARCH_SPAN).coerceAtLeast(MIN_SURFACE_PERCENT)
            return matching.filter { it.surfacePercent >= floor }.minByOrNull { it.surfacePercent }
                ?: matching.minByOrNull { kotlin.math.abs(it.surfacePercent - base) }!!
        }

        // No render scale lands inside the window on this panel (very short or very narrow
        // screens). Report the closest interface the integer ladder can offer.
        return candidates.minByOrNull { kotlin.math.abs(it.guiUnits - targetUnits) }!!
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
