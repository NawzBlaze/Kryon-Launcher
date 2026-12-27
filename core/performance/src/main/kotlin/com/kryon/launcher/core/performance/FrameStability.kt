package com.kryon.launcher.core.performance

/**
 * Frame-rate **stability**, as opposed to frame-rate peak.
 *
 * The field report this exists for (2026-12, Galaxy A14 / Vivo V2031): "FPS is
 * never stable — sometimes 60, sometimes 30, sometimes 1". Three separate
 * mechanisms produce that on Android, and none of them is fixed by rendering
 * harder:
 *
 * 1. **An uncapped render loop cannot be steady.** The launcher used to pace
 *    `maxFps` to `max(120, 2 × panel)` ("PEAK") on every device. On a phone that
 *    sustains 45 FPS that is simply "unlimited": the GPU runs flat out, heats up,
 *    and the frame rate wanders with scene load and thermals. A cap the device
 *    can actually hold turns a wandering 30–60 into a flat line.
 * 2. **A cap that is not a whole fraction of the panel judders.** Android's
 *    compositor presents on the panel's vsync. 45 FPS on a 60 Hz panel alternates
 *    16.7 ms and 33.3 ms frames — visibly uneven even though the average is fine.
 *    The caps worth offering are the panel rate and its integer divisors
 *    (60 → 60/30, 90 → 90/45/30, 120 → 120/60/40/30).
 * 3. **A cap above what the device holds means every frame is a missed deadline.**
 *    One missed vsync costs a whole extra refresh interval, so the *perceived*
 *    rate collapses to fractions of the panel rate.
 *
 * So: measure what the device actually sustained last session, and only then
 * pick the cadence. This object is the arithmetic half — pure, no Android, no
 * IO — and [SessionPerformance] is the little record it reads and writes.
 */
object FrameStability {

    /** Below this a cap is not a game, it is a slideshow. */
    const val MIN_CAP = 30

    /** The engine's own ceiling (`maxFps:260` = effectively uncapped). */
    const val MAX_CAP = 260

    /**
     * How close to the panel rate counts as "held it".
     *
     * 85 %: a device averaging 80 on a 90 Hz panel is not a device that failed —
     * one drop in ten is normal play. Halving its cadence to the next divisor
     * would throw away most of the frames it *can* show. Below 85 % the misses are
     * frequent enough that the frame-time pattern flips between two vsync
     * intervals, which is the judder a cap is meant to remove.
     */
    const val NEAR_PANEL_PERCENT = 85

    /**
     * Caps that land on whole vsync intervals of [panelHz], highest first.
     *
     * Divisors only: 45 on a 60 Hz panel is *not* here, because SurfaceFlinger
     * can only present on vsync boundaries and a non-divisor cadence alternates
     * between two frame intervals forever.
     */
    fun alignedCaps(panelHz: Int): List<Int> {
        val panel = panelHz.coerceIn(MIN_CAP, 240)
        val caps = linkedSetOf<Int>()
        for (divisor in 1..4) {
            val candidate = panel / divisor
            if (candidate >= MIN_CAP) caps += candidate
        }
        // An odd panel (e.g. 90 Hz) may offer nothing for divisor 4; the panel
        // rate itself is always a legal cadence.
        caps += panel
        return caps.sortedDescending()
    }

    /**
     * The sustained rate implied by a session's per-second FPS samples.
     *
     * Uses the 20th percentile rather than the mean: the mean of "60, 60, 60, 30,
     * 12" is 44 and describes nothing a player felt, while p20 says "one in five
     * seconds ran at or below this" — which is the number that decides whether a
     * cap is holdable. Samples of 0 or below are stalls (world load, shader
     * compile) and are dropped; a session made only of stalls returns 0.
     */
    fun sustainedFps(samples: List<Int>): Int {
        val usable = samples.filter { it > 1 }.sorted()
        if (usable.isEmpty()) return 0
        val index = ((usable.size - 1) * 0.20).toInt()
        return usable[index]
    }

    /**
     * The `maxFps` this device should run at next session.
     *
     * @param panelHz the panel's fastest refresh rate (30..240).
     * @param sustainedFps [sustainedFps] of the previous session, 0 when unknown.
     * @param drsHitFloor true when dynamic resolution spent its whole range and
     *   still could not hold the frame budget — the only case in which lowering
     *   the cadence is better than lowering the picture.
     * @return a cap from [alignedCaps], or [MAX_CAP] when the panel is unknown.
     *
     * The rules, in order:
     * - No measurement yet, or the device held the panel rate: cap at the panel
     *   rate. Capping at the panel rate (not 2× it) is the whole point: the extra
     *   frames cannot be shown, they only cost heat.
     * - Resolution was still available: keep the panel rate. Resolution exists to
     *   buy frames with pixels; the cadence is the last lever to touch.
     * - Resolution is exhausted and the device is short of the panel rate by more
     *   than [NEAR_PANEL_PERCENT]: drop to the highest aligned cap it holds. That
     *   is what turns "30–60 wandering" into a steady number.
     * - Nothing holds: the lowest aligned cap — a steady slow cadence still beats
     *   a lurching one.
     */
    fun recommendCap(panelHz: Int, sustainedFps: Int, drsHitFloor: Boolean): Int {
        if (panelHz < MIN_CAP) return MAX_CAP
        val panel = panelHz.coerceIn(MIN_CAP, 240)
        val caps = alignedCaps(panel)
        val measured = sustainedFps.coerceAtMost(MAX_CAP)
        // No measurement, or the device held the panel rate.
        if (measured <= 0 || measured >= panel) return panel
        // Close enough: dropping to the next divisor would cost more than the
        // occasional missed vsync this device actually shows.
        if (measured * 100 >= panel * NEAR_PANEL_PERCENT) return panel
        // Resolution range left: that lever is cheaper than halving the cadence.
        if (!drsHitFloor) return panel
        return caps.firstOrNull { it <= measured && it < panel } ?: caps.last()
    }

    /**
     * Whether the launcher should pace to the panel at all.
     *
     * "PEAK" (render ahead of the display) is a real feature on hardware that has
     * frames to spare: it lowers touch latency. On a device that cannot hold the
     * panel rate it is indistinguishable from "unlimited", so the mode collapses
     * to display-sync there. Anything else the player chose is returned untouched.
     */
    fun effectivePacing(requested: String, panelHz: Int, sustainedFps: Int, weakDevice: Boolean): String {
        val wantsPeak = requested.trim().equals("peak", ignoreCase = true)
        if (!wantsPeak) return requested
        val sustained = sustainedFps.coerceAtMost(MAX_CAP)
        val cannotHoldPanel = sustained > 0 && panelHz >= MIN_CAP && sustained < panelHz
        return if (weakDevice || cannotHoldPanel) "sync" else requested
    }

    /**
     * One line of the session record, written by the game activity and read at the
     * next launch. Text (not a binary format) because it sits beside
     * `dynamic_scale_v3.txt` in the instance folder and the support flow already
     * asks players to paste that folder.
     *
     * Format: `sustained=<fps>;drsFloor=<0|1>;panel=<hz>;at=<epochMs>`
     */
    fun formatRecord(sustainedFps: Int, drsHitFloor: Boolean, panelHz: Int, atMs: Long): String =
        "sustained=${sustainedFps.coerceIn(0, MAX_CAP)};" +
            "drsFloor=${if (drsHitFloor) 1 else 0};" +
            "panel=${panelHz.coerceIn(0, 240)};" +
            "at=$atMs"

    /** Parses [formatRecord]; null when the text is missing or malformed. */
    fun parseRecord(text: String?): SessionPerformance? {
        if (text.isNullOrBlank()) return null
        val fields = text.trim().split(';')
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null else part.substring(0, idx).trim().lowercase() to part.substring(idx + 1).trim()
            }
            .toMap()
        val sustained = fields["sustained"]?.toIntOrNull() ?: return null
        val panel = fields["panel"]?.toIntOrNull() ?: return null
        if (panel !in 0..240) return null
        return SessionPerformance(
            sustainedFps = sustained.coerceIn(0, MAX_CAP),
            drsHitFloor = fields["drsfloor"] == "1",
            panelHz = panel,
            measuredAtMs = fields["at"]?.toLongOrNull() ?: 0L
        )
    }
}

/** What the previous session measured, as persisted by [FrameStability.formatRecord]. */
data class SessionPerformance(
    val sustainedFps: Int,
    val drsHitFloor: Boolean,
    val panelHz: Int,
    val measuredAtMs: Long
)
