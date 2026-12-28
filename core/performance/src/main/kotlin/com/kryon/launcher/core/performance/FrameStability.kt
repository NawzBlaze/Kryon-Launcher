package com.kryon.launcher.core.performance

/**
 * Frame-rate stability: what the frame ceiling should be, and what a session sustained.
 *
 * The ceiling is **the panel's own rate** ([recommendCap]). It is never lowered from a
 * measurement: a cap below the panel presents fewer frames than the screen can show, and a
 * cap above what the device holds turns every frame into a missed deadline. What a session
 * measured ([sustainedFps], `session_perf.txt`, the opt-in report) describes the device; it
 * does not rewrite the ceiling. A phone that cannot hold its panel rate shows that as frame
 * time, which dynamic resolution and the thermal governor trade pixels to fix.
 *
 * Pure arithmetic, no Android and no IO; [SessionPerformance] is the record it reads.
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
     * A cap is a ceiling, not a prediction. Never derive it from a measurement: a cap below
     * the panel presents fewer frames than the screen can show, and a cap above what the
     * device holds turns every frame into a missed deadline. What a session measured is
     * recorded and displayed, but it does not rewrite the ceiling; a device that cannot hold
     * its panel rate shows that as frame time, which dynamic resolution and the thermal
     * governor trade pixels to fix.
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
     * "PEAK" (cap at the panel rate, vsync off) is kept on every device —
     * including ones that cannot hold the panel, where vsync-on quantized
     * their frames to whole vsync intervals (see the body). The player's
     * explicit DISPLAY_SYNC choice is returned untouched.
     */
    fun effectivePacing(requested: String, panelHz: Int, sustainedFps: Int, weakDevice: Boolean): String {
        // PEAK (vsync off, cap = panel rate) is kept even — especially — on
        // devices that cannot hold the panel. Collapsing them to DISPLAY_SYNC
        // turned enableVsync on, and a swap that misses its vsync waits a
        // whole extra interval: a phone rendering in 20 ms/frame presents at
        // 30 FPS instead of ~50. Vsync-off + maxFps at the panel rate lets
        // SurfaceFlinger latch the newest finished frame, which is strictly
        // more frames and less latency on weak hardware. DISPLAY_SYNC remains
        // available as the player's explicit cool/tear-free choice.
        return requested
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
