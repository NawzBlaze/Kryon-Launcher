package com.kryon.launcher.core.performance

/**
 * Frame-rate stability: what the frame ceiling should be, and what a session sustained.
 *
 * Match display uses **the panel's own rate** ([recommendCap]). Peak and Uncapped can
 * render above it for headroom, but never change what the physical panel can present.
 * A session measurement ([sustainedFps], `session_perf.txt`, the opt-in report) describes
 * the device; it does not rewrite the ceiling. A phone that cannot hold its panel rate
 * shows that as frame time, which dynamic resolution and the thermal governor trade pixels
 * to fix.
 *
 * Pure arithmetic, no Android and no IO; [SessionPerformance] is the record it reads.
 */
object FrameStability {

    /** Below this a cap is not a game, it is a slideshow. */
    const val MIN_CAP = 30

    /**
     * Vanilla's stored frame-cap value (`maxFps:260`), retained for saved-profile
     * compatibility. Its practical meaning is decided together with pacing: UNCAPPED
     * leaves the engine unthrottled, while PEAK/DISPLAY_SYNC also honour it as the
     * engine ceiling. It is not a guaranteed 260 FPS frame rate.
     */
    const val MAX_CAP = 260

    /**
     * How close to the panel rate counts as "held it" — used by the performance report's
     * summary, not by the panel-capped Match display target.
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
     * The Match display `maxFps` target: **the panel's own rate.** Peak uses
     * [capFor] instead, because its render-ahead target can be higher.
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
     * Convert a stored profile value into the tuner's optional numeric override.
     *
     * 60/120 were legacy defaults and 260 was the old no-practical-cap sentinel.
     * None is a deliberate new hard limit: returning null lets Peak use its historical
     * 2× panel target (or vanilla's unlimited sentinel when the panel is unknown), while an
     * explicit lower value such as 45 remains honored. Uncapped mode ignores this
     * value and always writes the [MAX_CAP] unlimited sentinel.
     */
    fun storedCapFor(userCap: Int): Int? = when (userCap) {
        60, 120, MAX_CAP -> null
        else -> userCap.coerceIn(MIN_CAP, MAX_CAP)
    }

    /**
     * The `maxFps` ceiling a launch gets, from the panel and the player's choice.
     *
     * The default is the 1.0.7/1.0.15 **Peak** behavior: 2× the panel when
     * `userCap` is null (120 on a 60 Hz phone), bounded by vanilla's unlimited
     * sentinel. A numeric value is an explicit override; an explicit lower
     * value such as 45 is still honored. Legacy 60/120 values are normalized to
     * null here as well, so direct callers cannot accidentally restore a hard cap.
     * `pacing = "sync"` selects the panel-capped behavior instead. Use
     * [storedCapFor] for values loaded from existing profiles; it also turns their
     * legacy 260 no-cap sentinel into null.
     *
     * [uncapped] true, or `pacing = "uncapped"`, always writes the unlimited sentinel.
     * A higher render rate does not make a 60 Hz panel present more than 60 distinct
     * frames; it gives the game headroom and keeps VSync off.
     *
     * @return a value in [MIN_CAP]..[MAX_CAP].
     */
    fun capFor(
        panelHz: Int,
        userCap: Int?,
        uncapped: Boolean = false,
        pacing: String = "peak"
    ): Int {
        val mode = when (pacing.trim().lowercase()) {
            "sync" -> "sync"
            "uncapped" -> "uncapped"
            else -> "peak"
        }
        if (uncapped || mode == "uncapped") return MAX_CAP
        val normalizedOverride = when (userCap) {
            60, 120 -> null
            else -> userCap
        }
        return PotatoMinecraftOptionsTuner.maxFpsFor(
            if (mode == "sync") {
                PotatoMinecraftOptionsTuner.FramePacing.DISPLAY_SYNC
            } else {
                PotatoMinecraftOptionsTuner.FramePacing.PEAK
            },
            panelHz.takeIf { it >= MIN_CAP },
            normalizedOverride
        )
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
     * "PEAK" (render ahead, vsync off) is kept on every device — including
     * ones that cannot hold the panel, where vsync-on quantized their frames
     * to whole vsync intervals (see the body). The player's explicit
     * DISPLAY_SYNC choice is returned untouched.
     */
    fun effectivePacing(requested: String, panelHz: Int, sustainedFps: Int, weakDevice: Boolean): String {
        // PEAK (render ahead, vsync off) is kept even — especially — on
        // devices that cannot hold the panel. Collapsing them to DISPLAY_SYNC
        // turned enableVsync on, and a swap that misses its vsync waits a
        // whole extra interval: a phone rendering in 20 ms/frame presents at
        // 30 FPS instead of ~50. Vsync-off render-ahead lets SurfaceFlinger
        // latch the newest finished frame, which is strictly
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
        durationSeconds: Int = 0,
        renderer: String = "",
        scalePercent: Int = 0,
        minecraftVersion: String = ""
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
        // These fields describe the measurement, not the profile's later edits.
        // Keep them optional so records from older builds remain readable.
        if (renderer.isNotBlank()) {
            append(";renderer=").append(renderer.replace(';', '_'))
        }
        if (scalePercent > 0) {
            append(";scale=").append(scalePercent.coerceIn(0, 100))
        }
        if (minecraftVersion.isNotBlank()) {
            append(";mc=").append(minecraftVersion.replace(';', '_'))
        }
    }

    /**
     * Picks the persisted measurement that best describes the latest completed game
     * session, without mixing fields from two different runs.
     *
     * `session_perf.txt` is written continuously during gameplay, but it can contain a
     * partial measurement when the game is closed or killed. A complete auto-benchmark in
     * `benchmark/latest.json` is the richer, more reliable record. Prefer it only when it
     * is actually newer; otherwise use the latest session record. Never fall back to an
     * older benchmark when a newer partial session exists—that is exactly how the homescreen
     * became stale.
     */
    fun latestSession(
        session: SessionPerformance?,
        benchmark: LatestBenchmarkSnapshot?
    ): LatestSession? {
        if (session == null && benchmark == null) return null
        val newestBenchmarkWins = benchmark != null &&
            (session == null || benchmark.recordedAtMillis > session.measuredAtMs)
        return if (newestBenchmarkWins) {
            LatestSession.Benchmark(benchmark!!)
        } else if (session != null) {
            LatestSession.Record(session)
        } else {
            LatestSession.Benchmark(benchmark!!)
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
            durationSeconds = (fields["secs"]?.toIntOrNull() ?: 0).coerceIn(0, 24 * 3600),
            renderer = fields["renderer"].orEmpty(),
            scalePercent = (fields["scale"]?.toIntOrNull() ?: 0).coerceIn(0, 100),
            minecraftVersion = fields["mc"].orEmpty()
        )
    }
}

/** The small part of a benchmark report needed to choose which launch measurement is newest. */
data class LatestBenchmarkSnapshot(
    val recordedAtMillis: Long,
    val averageFps: Double,
    val minimumFps: Int,
    val p1LowFps: Int,
    val p95Fps: Int,
    val stutterSeconds: Int,
    val durationSeconds: Int,
    val samples: List<Int>,
    /** Measurement-time settings; defaults keep older test/fixture construction source-compatible. */
    val renderer: String = "",
    val scalePercent: Int = 0,
    val minecraftVersion: String = ""
)

/** One coherent measurement from either the live-session record or a completed benchmark. */
sealed interface LatestSession {
    val averageFps: Double
    val minimumFps: Int
    val p1LowFps: Int
    val p95Fps: Int
    val stutterSeconds: Int
    val durationSeconds: Int
    val samples: List<Int>
    val renderer: String
    val scalePercent: Int
    val minecraftVersion: String

    data class Record(val session: SessionPerformance) : LatestSession {
        // Records written by older builds have no avg field; their sustained value is
        // still a real measurement and is better than displaying a fabricated 0 FPS.
        override val averageFps: Double get() =
            if (session.averageFps > 0) session.averageFps.toDouble() else session.sustainedFps.toDouble()
        override val minimumFps: Int get() = session.worstFps
        override val p1LowFps: Int get() = session.worstFps
        override val p95Fps: Int get() = session.sustainedFps
        override val stutterSeconds: Int get() = 0
        override val durationSeconds: Int get() = session.durationSeconds
        // The text record stores aggregate statistics, not the original per-second
        // samples. Do not invent a flat sparkline from the average.
        override val samples: List<Int> get() = emptyList()
        override val renderer: String get() = session.renderer
        override val scalePercent: Int get() = session.scalePercent
        override val minecraftVersion: String get() = session.minecraftVersion
    }

    data class Benchmark(val benchmark: LatestBenchmarkSnapshot) : LatestSession {
        override val averageFps: Double get() = benchmark.averageFps
        override val minimumFps: Int get() = benchmark.minimumFps
        override val p1LowFps: Int get() = benchmark.p1LowFps
        override val p95Fps: Int get() = benchmark.p95Fps
        override val stutterSeconds: Int get() = benchmark.stutterSeconds
        override val durationSeconds: Int get() = benchmark.durationSeconds
        override val samples: List<Int> get() = benchmark.samples
        override val renderer: String get() = benchmark.renderer
        override val scalePercent: Int get() = benchmark.scalePercent
        override val minecraftVersion: String get() = benchmark.minecraftVersion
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
    val durationSeconds: Int = 0,
    /** Measurement-time metadata; empty/zero when reading an older record. */
    val renderer: String = "",
    val scalePercent: Int = 0,
    val minecraftVersion: String = ""
)
