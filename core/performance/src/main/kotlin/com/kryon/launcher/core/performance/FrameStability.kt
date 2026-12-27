package com.kryon.launcher.core.performance

/**
 * Frame-rate **stability**, as opposed to frame-rate peak.
 *
 * The field report this object was born from (2026-12, Galaxy A14 / Vivo V2031): "FPS is
 * never stable — sometimes 60, sometimes 30, sometimes 1". Three mechanisms produce that on
 * Android, and none of them is fixed by rendering harder:
 *
 * 1. **An uncapped render loop cannot be steady.** The launcher used to pace `maxFps` to
 *    `max(120, 2 × panel)` ("PEAK") on every device. On a phone that sustains 45 FPS that is
 *    simply "unlimited": the GPU runs flat out, heats up, and the frame rate wanders with
 *    scene load and thermals.
 * 2. **A cap above what the device holds means every frame is a missed deadline**, so the
 *    *perceived* rate collapses to fractions of the panel rate.
 * 3. **A cap that is not the panel rate shows fewer frames than the screen can present**,
 *    and the FPS counter reads lower than the display's own limit.
 *
 * The fix landed in two steps, and the second one reversed part of the first. Step one
 * capped the session at a divisor of the panel rate the device had *measured* it could hold.
 * That quietly punished good hardware: a 120 Hz phone with one bad session (a busy world, a
 * hot afternoon) was locked to 60 FPS for every session after it. Field report 2026-12:
 * *"fps ko true karo, display 120 Hz support karta hai to 120 tak aana chahiye"* — and the
 * player is right.
 *
 * What the cap is now: **the panel's own rate** ([recommendCap]). What the measurement is
 * for: telling the player and the team what the device actually sustained ([sustainedFps],
 * `session_perf.txt`, the opt-in performance report) — never for lowering the ceiling. If a
 * phone cannot hold 120, that shows up as frame *time*, which the thermal governor and
 * dynamic resolution trade pixels to fix.
 *
 * This object is the arithmetic half — pure, no Android, no IO — and [SessionPerformance] is
 * the little record it reads and writes.
 */
object FrameStability {

    /** Below this a cap is not a game, it is a slideshow. */
    const val MIN_CAP = 30

    /** The engine's own ceiling (`maxFps:260` = effectively uncapped). */
    const val MAX_CAP = 260

    /**
     * How close to the panel rate counts as "held it" — used by the performance report's
     * summary, not by the cap (the cap is the panel rate).
     *
     * 85 %: a device averaging 80 on a 90 Hz panel is not a device that failed — one drop in
     * ten is normal play — so the report says "close to the panel" instead of inventing a
     * failure. Below that, "under the panel" is the honest description.
     */
    const val NEAR_PANEL_PERCENT = 85

    /**
     * The sustained rate implied by a session's per-second FPS samples.
     *
     * Uses the 20th percentile rather than the mean: the mean of "60, 60, 60, 30,
     * 12" is 44 and describes nothing a player felt, while p20 says "one in five
     * seconds ran at or below this" — which is what the player experienced in the slow
     * parts of the session, and what the report compares to the panel rate. Samples of
     * 0 or below are stalls (world load, shader compile) and are dropped; a session made
     * only of stalls returns 0.
     */
    fun sustainedFps(samples: List<Int>): Int {
        val usable = samples.filter { it > 1 }.sorted()
        if (usable.isEmpty()) return 0
        val index = ((usable.size - 1) * 0.20).toInt()
        return usable[index]
    }

    /**
     * The `maxFps` this profile should run at: **the panel's own rate.**
     *
     * A cap is a ceiling, not a prediction. This used to halve the cadence after a
     * session that measured short of the panel rate while dynamic resolution sat at
     * its floor — which meant a 120 Hz phone that had one bad session (a busy world,
     * a hot afternoon) silently ran at 60 FPS for every session after it. Field
     * report 2026-12: *"fps ko true karo, display 120 Hz support karta hai to 120 tak
     * aana chahiye"*. The player is right: the cap must not hide headroom, and a cap
     * below the panel makes the FPS counter read lower than the screen can show.
     *
     * The measurement is still recorded and still shown (`session_perf.txt`, the HUD
     * chip, the performance report); it just no longer rewrites the ceiling. If the
     * device cannot hold the panel rate, that is visible as frame time, not disguised
     * as a 30/60 cap — and the thermal governor and dynamic resolution still trade
     * pixels for frames.
     *
     * @param panelHz the panel's fastest refresh rate (30..240).
     * @return the panel rate, or [MAX_CAP] when the panel rate is unknown.
     */
    fun recommendCap(panelHz: Int): Int {
        if (panelHz < MIN_CAP) return MAX_CAP
        return panelHz.coerceIn(MIN_CAP, 240)
    }

    /**
     * The `maxFps` ceiling a launch gets, from the panel and the player's choice.
     *
     * Default ([uncapped] false): the panel rate, or a lower number the player picked
     * for a specific profile (a 45 FPS battery profile on a 120 Hz screen). A profile
     * that carries the historical "no cap" values (60/120 were old defaults before
     * `maxFps:260` meant uncapped) is read as "no numeric cap", not as a 60 FPS wish —
     * that is why those two are mapped here instead of being taken literally.
     *
     * [uncapped] true: the engine ceiling, whatever the panel says. That is the one
     * mode where the frame counter may exceed the refresh rate, because the player
     * asked to see how fast the device can actually go — heat and battery are theirs
     * to spend. It is opt-in per profile, never a default.
     *
     * @return a value in [MIN_CAP]..[MAX_CAP].
     */
    fun capFor(panelHz: Int, userCap: Int, uncapped: Boolean = false): Int {
        if (uncapped) return MAX_CAP
        val panelCap = recommendCap(panelHz)
        val requested = when (userCap) {
            // Pre-uncap legacy values: 60/120 used to mean "leave it alone".
            60, 120 -> MAX_CAP
            else -> userCap.coerceIn(MIN_CAP, MAX_CAP)
        }
        return if (requested >= MAX_CAP) panelCap else minOf(panelCap, requested)
    }

    /**
     * The refresh rate to pace to when more than one source reported one.
     *
     * The launcher's device probe and the game session disagree in the field: a probe
     * taken before the window asked for a fast display mode often says 60, while the
     * session (which requested the fastest mode, then measured) says 120. Taking the
     * largest is the only choice that cannot silently throttle a 120 Hz phone.
     */
    fun panelTarget(vararg reportedHz: Int): Int {
        val best = reportedHz.filter { it >= MIN_CAP }.maxOrNull() ?: return 0
        return best.coerceAtMost(240)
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
     * Format: `sustained=<fps>;drsFloor=<0|1>;panel=<hz>;at=<epochMs>` plus the optional
     * session statistics (`avg`, `worst`, `n`, `secs`). They are optional so a record
     * written by an older build still parses; the performance report reads them to say
     * more than "one number" about the session.
     */
    fun formatRecord(
        sustainedFps: Int,
        drsHitFloor: Boolean,
        panelHz: Int,
        atMs: Long,
        averageFps: Int = 0,
        worstFps: Int = 0,
        sampleCount: Int = 0,
        durationSeconds: Int = 0
    ): String = buildString {
        append("sustained=").append(sustainedFps.coerceIn(0, MAX_CAP))
        append(";drsFloor=").append(if (drsHitFloor) 1 else 0)
        append(";panel=").append(panelHz.coerceIn(0, 240))
        append(";at=").append(atMs)
        if (sampleCount > 0) {
            append(";avg=").append(averageFps.coerceIn(0, MAX_CAP))
            append(";worst=").append(worstFps.coerceIn(0, MAX_CAP))
            append(";n=").append(sampleCount)
            append(";secs=").append(durationSeconds.coerceIn(0, 24 * 3600))
        }
    }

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
            measuredAtMs = fields["at"]?.toLongOrNull() ?: 0L,
            averageFps = (fields["avg"]?.toIntOrNull() ?: 0).coerceIn(0, MAX_CAP),
            worstFps = (fields["worst"]?.toIntOrNull() ?: 0).coerceIn(0, MAX_CAP),
            sampleCount = (fields["n"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
            durationSeconds = (fields["secs"]?.toIntOrNull() ?: 0).coerceIn(0, 24 * 3600)
        )
    }
}

/** What the previous session measured, as persisted by [FrameStability.formatRecord]. */
data class SessionPerformance(
    val sustainedFps: Int,
    val drsHitFloor: Boolean,
    val panelHz: Int,
    val measuredAtMs: Long,
    /** Mean FPS of the samples, or 0 when the record predates the statistic. */
    val averageFps: Int = 0,
    /** Lowest sample, i.e. the worst second of the session. */
    val worstFps: Int = 0,
    /** One-second samples behind [sustainedFps]: how much of a session this is. */
    val sampleCount: Int = 0,
    val durationSeconds: Int = 0
)
