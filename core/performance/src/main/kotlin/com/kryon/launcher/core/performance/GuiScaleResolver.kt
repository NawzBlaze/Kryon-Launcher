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
 *
 * 3. **Weak devices never pay pixels for the interface (1.3.18).** The old compact
 *    escape hatch froze the render scale at the profile value — on a 720p phone at
 *    45 % that is 720 GUI units across (GUI 1 over a 720-px surface), the smallest
 *    inventory Minecraft can draw: the "inventory feels very small" report, on
 *    exactly the phones that got the compact treatment. But lowering the surface
 *    within GUI 1 makes the interface *bigger* on screen (fewer units across the
 *    same panel) *and* cheaper to fill, so for Auto the weak-tier plan searches
 *    **downward only** — never above the profile scale — for the cheapest surface
 *    still inside the comfort window, so menus stay finger-sized. Only an explicit
 *    GUI choice (2/3/4) may
 *    raise the surface, because the player asked for that size by name.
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
    val nativeUnits: Int = 0,
    /** The comfort target this plan aimed at (0 = legacy 480-unit rule). */
    val targetUnits: Int = 0
) {
    /**
     * True when this plan is the size the full panel would draw, within
     * [GuiScaleResolver.UNIT_TOLERANCE_UP] / [GuiScaleResolver.UNIT_TOLERANCE_DOWN] of it.
     */
    val interfaceMatched: Boolean
        get() = nativeUnits > 0 && run {
            val comfort = if (targetUnits > 0) targetUnits else GuiScaleResolver.COMFORT_UNITS
            val target = minOf(nativeUnits, comfort)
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

    /** Lowest render scale for a profile slider or a strong-tier interface plan. */
    const val MIN_SURFACE_PERCENT = 30
    /** Weak-tier Auto may use one slightly smaller step to keep menus finger-sized. */
    const val MIN_WEAK_SURFACE_PERCENT = 25
    /** Highest render scale the surface helper will produce. */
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
     * Comfort target for small landscape panels (720p-class phones, at most
     * [SMALL_PANEL_MAX_LANDSCAPE_WIDTH] px on the long side). 420 units across a
     * 1600-px panel puts the 176-unit inventory at ~37 % of the screen width —
     * Bedrock-sized and fingertip-pressable — where Minecraft's own 533 units
     * (720p native) and the old compact plan's 720 units (45 % surface, GUI 1)
     * both read as tiny. It also happens to be the *cheapest* surface: on a
     * 1600×720 panel the 420-unit window's only GUI-1 rung at or under any weak
     * profile is the 30 % floor (480 units), so the bigger inventory and the
     * higher frame rate are the same surface.
     */
    const val COMFORT_UNITS_SMALL_PANEL = 420

    /** Long-side landscape width at or below which the small-panel comfort target applies. */
    const val SMALL_PANEL_MAX_LANDSCAPE_WIDTH = 1700

    /**
     * How far the closest-interface fallback may sit from the exact target density
     * (in GUI units) before a cheaper surface wins the tie. Without it, a fallback
     * can pick a 100 % surface whose units land 3 units closer to the target than
     * the 67 % surface — more than double the pixels for an invisible difference.
     */
    const val FALLBACK_EPSILON_UNITS = 16

    /**
     * How far below the profile's own scale the comfort search may go. Without a floor, a HIGH
     * profile at 100 % could be dropped to the cheapest rung that reaches the menu target
     * (45 % on a 1080p phone) — a quality choice silently thrown away.
     */
    const val COMFORT_SEARCH_SPAN = 15

    /**
     * The comfort target for a panel [landscapeWidthPx] px on its long side whose
     * own (full-resolution) density is [nativeUnits]: the small-panel target on
     * 720p-class phones, [COMFORT_UNITS] above that, never more than the panel gives.
     */
    fun targetUnitsForLandscapeWidth(landscapeWidthPx: Int, nativeUnits: Int): Int {
        val comfort = if (landscapeWidthPx in 1..SMALL_PANEL_MAX_LANDSCAPE_WIDTH) {
            COMFORT_UNITS_SMALL_PANEL
        } else {
            COMFORT_UNITS
        }
        return minOf(nativeUnits.coerceAtLeast(1), comfort)
    }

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
     * @param neverRaiseForInterface Auto must never render *more* pixels than the
     *   profile asked for just to host a bigger interface (weak tiers, 1.3.18). The
     *   search then runs downward only and takes the cheapest surface still inside
     *   the comfort window — the largest menus that keep the picture within the
     *   weak-tier search range.
     *   An explicit [desired] size is unaffected: naming GUI 2/3/4 still raises.
     * @param interfaceSearchSpan how far below [profilePercent] the Auto search may
     *   look. Weak tiers pass a span that reaches the 25 % floor: on a 720p panel
     *   the comfort window lives at the floor, and the old 15-point span (which
     *   kept a 45 % Low profile at 45 %) is precisely what made its inventory tiny.
     */
    fun plan(
        panelWidthPx: Int,
        panelHeightPx: Int,
        profilePercent: Int,
        desired: Int = AUTO,
        preferCompact: Boolean = false,
        neverRaiseForInterface: Boolean = false,
        interfaceSearchSpan: Int = COMFORT_SEARCH_SPAN
    ): GuiPlan {
        val base = profilePercent.coerceIn(MIN_SURFACE_PERCENT, MAX_SURFACE_PERCENT)
        if (panelWidthPx <= 0 || panelHeightPx <= 0) return GuiPlan(base, 1, base)
        // The launcher is portrait, the game is landscape: the GUI is laid out against the
        // long side, so that is the width everything here is measured in.
        val width = maxOf(panelWidthPx, panelHeightPx)
        val height = minOf(panelWidthPx, panelHeightPx)

        val nativeUnits = (width / resolve(AUTO, width, height).coerceAtLeast(1)).coerceAtLeast(1)
        val targetUnits = targetUnitsForLandscapeWidth(width, nativeUnits)

        fun surfaceAt(percent: Int): Pair<Int, Int> =
            (width * percent / 100) to (height * percent / 100)

        fun planAt(percent: Int, requested: Int = MAX_SCALE): GuiPlan {
            val (w, h) = surfaceAt(percent)
            val scale = resolveForSurface(requested, w, h)
            return GuiPlan(percent, scale, base, w / scale.coerceAtLeast(1), nativeUnits, targetUnits)
        }

        if (desired in 1..MAX_SCALE) {
            // Minecraft only applies scale N when the window is at least N*320 x N*240;
            // anything smaller is silently clamped down. Raise the render scale until the
            // chosen size is hostable, never lower it.
            val percentW = (100 * desired * MIN_GUI_WIDTH + width - 1) / width
            val percentH = (100 * desired * MIN_GUI_HEIGHT + height - 1) / height
            val percent = maxOf(base, percentW, percentH)
                .coerceIn(MIN_SURFACE_PERCENT, MAX_SURFACE_PERCENT)
            return planAt(percent, desired)
        }

        // Aim at the panel-aware comfort target ([targetUnitsForLandscapeWidth]),
        // but never at a *smaller* interface than the panel's own.
        val minUnits = (targetUnits * UNIT_TOLERANCE_DOWN).toInt()
        val maxUnits = (targetUnits * UNIT_TOLERANCE_UP).toInt()

        // The "max FPS" choice: the slider is the truth, the interface shrinks with it.
        if (preferCompact) return planAt(base)

        // The search range. The floor stops the comfort hunt from silently throwing
        // away a quality-first profile; the cap is the profile itself on the
        // never-raise (weak-tier) path, the full ladder otherwise.
        val minimum = if (neverRaiseForInterface) MIN_WEAK_SURFACE_PERCENT else MIN_SURFACE_PERCENT
        val floor = (base - interfaceSearchSpan).coerceAtLeast(minimum)
        val cap = if (neverRaiseForInterface) base else MAX_SURFACE_PERCENT
        val candidates = (floor..cap).map(::planAt)
        val matching = candidates.filter { it.guiUnits in minUnits..maxUnits }
        if (matching.isNotEmpty()) {
            // Legacy (strong tiers): among the scales that reach the target interface,
            // take the cheapest one that is not a cliff below the profile. Cheapest is
            // both the fastest surface and the biggest menus. On panels where the
            // 30% rung is the cheapest match it gives 480 units rather than the
            // 544 units a closest-to-the-slider rule would settle for; weak-tier
            // full search may instead use its 25% floor for a larger interface.
            // Weak tiers use the cheapest surface inside the comfort window. The
            // 25% floor gives a slightly larger inventory than the old 30% floor
            // without raising the user's profile scale; the picture remains cheaper
            // to fill, but no FPS improvement is claimed without a measurement.
            return matching.minByOrNull { it.surfacePercent }!!
        }

        // No render scale in range lands inside the window on this panel (very short
        // or very narrow screens). Report the closest interface the integer ladder
        // can offer — cheapest surface within [FALLBACK_EPSILON_UNITS] of the closest
        // density, so a few units of GUI size never cost double the pixels.
        val bestDistance = candidates.minOf { kotlin.math.abs(it.guiUnits - targetUnits) }
        return candidates
            .filter { kotlin.math.abs(it.guiUnits - targetUnits) <= bestDistance + FALLBACK_EPSILON_UNITS }
            .minByOrNull { it.surfacePercent }!!
    }

    /**
     * Plans a weak-tier interface against the Potato preset's GUI size.
     *
     * Low uses a 45% profile slider while the legacy Potato GUI reference is 40%.
     * Usually the normal Auto plan already lands on the same rung, but Compact and explicit
     * Small can freeze the higher Low surface and make the interface smaller than
     * Potato. In that case only, choose the highest surface no larger than the
     * current one whose GUI-unit count is no greater than Potato's. Fewer GUI
     * units means larger elements; an interface that is already at least as large
     * as Potato is left untouched. Explicit Normal/Large/Huge choices are not
     * rewritten. This is a visual reference, not a frame-rate promise.
     */
    fun planWithPotatoReference(
        panelWidthPx: Int,
        panelHeightPx: Int,
        profilePercent: Int,
        desired: Int = AUTO,
        preferCompact: Boolean = false,
        neverRaiseForInterface: Boolean = false,
        interfaceSearchSpan: Int = COMFORT_SEARCH_SPAN
    ): GuiPlan {
        val current = plan(
            panelWidthPx,
            panelHeightPx,
            profilePercent,
            desired,
            preferCompact,
            neverRaiseForInterface,
            interfaceSearchSpan
        )
        if (!neverRaiseForInterface || desired !in 0..1) return current

        val reference = plan(
            panelWidthPx,
            panelHeightPx,
            PotatoOptimizer.POTATO_REFERENCE_SCALE_PERCENT,
            desired,
            preferCompact,
            neverRaiseForInterface,
            interfaceSearchSpan
        )
        if (current.guiUnits <= reference.guiUnits) return current

        val width = maxOf(panelWidthPx, panelHeightPx)
        val height = minOf(panelWidthPx, panelHeightPx)
        val requested = if (desired in 1..MAX_SCALE) desired else MAX_SCALE
        val candidates = (MIN_WEAK_SURFACE_PERCENT..current.surfacePercent).map { percent ->
            val surfaceWidth = width * percent / 100
            val surfaceHeight = height * percent / 100
            val scale = resolveForSurface(requested, surfaceWidth, surfaceHeight)
            current.copy(
                surfacePercent = percent,
                guiScale = scale,
                guiUnits = surfaceWidth / scale.coerceAtLeast(1)
            )
        }
        return candidates
            .filter { it.guiUnits <= reference.guiUnits }
            .maxByOrNull { it.surfacePercent }
            ?: current
    }

    /**
     * The GUI scale Minecraft will draw at [percent] of this panel when the option
     * is [requested] (0 = auto). The public window into [resolveForSurface] with the
     * landscape normalisation [plan] uses, so the DRS band lock and the launch plan
     * can never disagree about which GUI size a surface hosts.
     */
    fun guiScaleAtPercent(
        panelWidthPx: Int,
        panelHeightPx: Int,
        percent: Int,
        requested: Int = AUTO
    ): Int {
        if (panelWidthPx <= 0 || panelHeightPx <= 0) return 1
        val width = maxOf(panelWidthPx, panelHeightPx)
        val height = minOf(panelWidthPx, panelHeightPx)
        val safePercent = percent.coerceIn(MIN_WEAK_SURFACE_PERCENT, MAX_SURFACE_PERCENT)
        return resolveForSurface(
            requested,
            width * safePercent / 100,
            height * safePercent / 100
        )
    }

    /**
     * Lowest render percent at or below [launchPercent] that still draws at the
     * same GUI scale as the launch surface. Dynamic resolution may step down to
     * this floor freely — the interface grows smoothly as pixels shrink — but
     * crossing it drops an integer GUI step and the inventory suddenly halves or
     * doubles, which is the mid-session resize players read as "the game changed
     * size". DRS therefore stops at this band floor; the measured quality ladder
     * re-plans scale + GUI together on the next launch instead.
     */
    fun sameGuiScaleFloorPercent(
        panelWidthPx: Int,
        panelHeightPx: Int,
        launchPercent: Int,
        requested: Int = AUTO
    ): Int {
        val minimum = if (launchPercent < MIN_SURFACE_PERCENT) {
            MIN_WEAK_SURFACE_PERCENT
        } else {
            MIN_SURFACE_PERCENT
        }
        val launch = launchPercent.coerceIn(minimum, MAX_SURFACE_PERCENT)
        val target = guiScaleAtPercent(panelWidthPx, panelHeightPx, launch, requested)
        var floor = launch
        for (percent in launch - 1 downTo minimum) {
            if (guiScaleAtPercent(panelWidthPx, panelHeightPx, percent, requested) == target) {
                floor = percent
            } else {
                break
            }
        }
        return floor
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
