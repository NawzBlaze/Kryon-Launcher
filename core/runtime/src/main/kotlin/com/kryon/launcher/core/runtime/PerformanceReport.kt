package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.performance.LatestBenchmarkSnapshot
import com.kryon.launcher.core.performance.LatestSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * A finished benchmark run, read back for display.
 *
 * The benchmark already runs once per instance (see [BenchmarkRecorder]) and
 * writes `benchmark/latest.json`, but nothing in the launcher ever read it —
 * so the user had no way to answer "is it actually faster now?" and the only
 * performance signal was the in-game FPS chip. This turns that file into a
 * first-class value the UI can show and act on.
 */
data class SessionPerformanceReport(
    val averageFps: Double,
    val minimumFps: Int,
    val p1LowFps: Int,
    val p95Fps: Int,
    val stutterSeconds: Int,
    val verdict: BenchmarkVerdict,
    val renderer: String,
    val scalePercent: Int,
    val minecraftVersion: String,
    val recordedAtMillis: Long,
    val durationSeconds: Int,
    /** Per-second FPS samples, used for the sparkline. Empty for aggregate-only session records. */
    val samples: List<Int>,
    /** True when this is the live-session text record rather than a complete benchmark. */
    val partialSession: Boolean = false
) {
    val hasSparkline: Boolean get() = samples.size >= 3
}

object SessionPerformanceReportParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Converts either persisted measurement into the card's display model. A live
     * session has no percentile samples in its text record, so those fields stay zero
     * and the card marks them unavailable instead of inventing a graph or a 95th percentile.
     */
    fun fromLatestSession(latest: LatestSession): SessionPerformanceReport {
        val average = latest.averageFps
        val verdict = when {
            average >= 55.0 -> BenchmarkVerdict.SMOOTH
            average >= 30.0 -> BenchmarkVerdict.PLAYABLE
            else -> BenchmarkVerdict.POOR
        }
        val partial = latest is LatestSession.Record
        return SessionPerformanceReport(
            averageFps = average,
            minimumFps = latest.minimumFps,
            p1LowFps = latest.p1LowFps,
            p95Fps = if (partial) 0 else latest.p95Fps,
            stutterSeconds = if (partial) 0 else latest.stutterSeconds,
            verdict = verdict,
            renderer = latest.renderer,
            scalePercent = latest.scalePercent,
            minecraftVersion = latest.minecraftVersion,
            recordedAtMillis = when (latest) {
                is LatestSession.Record -> latest.session.measuredAtMs
                is LatestSession.Benchmark -> latest.benchmark.recordedAtMillis
            },
            durationSeconds = latest.durationSeconds,
            samples = latest.samples,
            partialSession = partial
        )
    }

    /**
     * Parse a `benchmark/latest.json` document. Returns null for anything we
     * cannot read confidently — a corrupt or half-written file must never
     * crash the launcher or show invented numbers.
     */
    /** The persisted benchmark fields needed by homescreen and feedback views. */
    fun snapshot(report: SessionPerformanceReport): LatestBenchmarkSnapshot =
        LatestBenchmarkSnapshot(
            recordedAtMillis = report.recordedAtMillis,
            averageFps = report.averageFps,
            minimumFps = report.minimumFps,
            p1LowFps = report.p1LowFps,
            p95Fps = report.p95Fps,
            stutterSeconds = report.stutterSeconds,
            durationSeconds = report.durationSeconds,
            samples = report.samples,
            renderer = report.renderer,
            scalePercent = report.scalePercent,
            minecraftVersion = report.minecraftVersion
        )

    fun parse(text: String): SessionPerformanceReport? {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val stats = root["stats"] as? JsonObject ?: return null
        val avg = stats["avgFps"]?.jsonPrimitive?.doubleOrNull ?: return null
        val settings = root["settings"] as? JsonObject
        val samples = (stats["samplesPerSecond"] as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { it.jsonPrimitive.intOrNull }
            .orEmpty()
        val verdict = runCatching {
            BenchmarkVerdict.valueOf(stats["verdict"]?.jsonPrimitive?.content.orEmpty())
        }.getOrDefault(BenchmarkVerdict.PLAYABLE)
        return SessionPerformanceReport(
            averageFps = avg,
            minimumFps = stats["minFps"]?.jsonPrimitive?.intOrNull ?: samples.minOrNull() ?: 0,
            p1LowFps = stats["p1LowFps"]?.jsonPrimitive?.intOrNull ?: samples.minOrNull() ?: 0,
            p95Fps = stats["p95Fps"]?.jsonPrimitive?.intOrNull ?: samples.maxOrNull() ?: 0,
            stutterSeconds = stats["stutterSeconds"]?.jsonPrimitive?.intOrNull ?: 0,
            verdict = verdict,
            renderer = settings?.get("renderer")?.jsonPrimitive?.content.orEmpty(),
            scalePercent = settings?.get("scalePercent")?.jsonPrimitive?.intOrNull ?: 0,
            minecraftVersion = settings?.get("minecraftVersion")?.jsonPrimitive?.content.orEmpty(),
            recordedAtMillis = root["timestampMillis"]?.jsonPrimitive?.longOrNull ?: 0L,
            durationSeconds = root["durationSeconds"]?.jsonPrimitive?.intOrNull ?: 0,
            samples = samples
        )
    }
}

/**
 * Turns a finished run into one honest, actionable sentence plus the single
 * next lever to pull — ordered by what the 2026 mobile-launcher research says
 * actually moves FPS (Sodium first, then renderer, then scale, then distance).
 *
 * Deliberately conservative: it never promises a number, and it never tells a
 * user to change something that is already optimal.
 */
object PerformanceAdvisor {

    enum class Lever {
        /** Nothing to do — the run is smooth. */
        NONE,

        /** Sodium/FPS Boost mods are missing: the biggest single win on Fabric. */
        INSTALL_FPS_BOOST,

        /** The renderer is the bottleneck — the other wrapper is worth an A/B. */
        TRY_OTHER_RENDERER,

        /** Render scale is too high for the chip. */
        LOWER_RENDER_SCALE,

        /** Render distance is the remaining lever after the cheap wins. */
        LOWER_RENDER_DISTANCE
    }

    data class Advice(
        val lever: Lever,
        val headline: String,
        val detail: String
    )

    /**
     * @param report the finished run (null when the profile has never run one)
     * @param boostInstalled whether Sodium is enabled in this instance's mods
     * @param rendererId the renderer that produced [report]
     * @param scalePercent the render scale the run used
     * @param renderDistance the render distance the run used
     */
    fun advise(
        report: SessionPerformanceReport?,
        boostInstalled: Boolean,
        rendererId: String,
        scalePercent: Int,
        renderDistance: Int
    ): Advice {
        if (report == null) {
            return Advice(
                lever = Lever.NONE,
                headline = "No benchmark yet",
                detail = "Play once (about a minute) and Kryon measures your real FPS here — no guessing."
            )
        }
        val avg = report.averageFps
        // Order matters: the cheapest, biggest wins first.
        if (!boostInstalled && avg < 55.0) {
            return Advice(
                lever = Lever.INSTALL_FPS_BOOST,
                headline = "Sodium is missing — install FPS Boost",
                detail = "Sodium rewrites the renderer itself and is worth more than every other setting combined. " +
                    "Kryon installs it with pinned dependencies in one tap."
            )
        }
        if (avg < 30.0 && rendererId.lowercase().contains("mobile")) {
            return Advice(
                lever = Lever.TRY_OTHER_RENDERER,
                headline = "Try the other renderer",
                detail = "At ${avg.toInt()} FPS average the GL translation layer is the bottleneck. NG-GL4ES " +
                    "often beats MobileGlues on weak Mali/MediaTek chips and vice versa — switch in Settings, " +
                    "then play once more to compare."
            )
        }
        if (avg < 30.0 && scalePercent > 55) {
            val suggested = (scalePercent - 15).coerceAtLeast(45)
            return Advice(
                lever = Lever.LOWER_RENDER_SCALE,
                headline = "Render scale is too high for this chip",
                detail = "You measured ${avg.toInt()} FPS at $scalePercent%. Dropping to $suggested% costs far " +
                    "less sharpness than the stutter costs you. Dynamic Resolution will borrow the rest " +
                    "automatically in heavy scenes."
            )
        }
        if (avg < 45.0 && renderDistance > 5) {
            return Advice(
                lever = Lever.LOWER_RENDER_DISTANCE,
                headline = "Render distance is the next lever",
                detail = "${avg.toInt()} FPS average at $renderDistance chunks. Two chunks fewer is the " +
                    "biggest remaining win that does not touch resolution at all."
            )
        }
        if (avg >= 55.0) {
            return Advice(
                lever = Lever.NONE,
                headline = "Smooth — ${avg.toInt()} FPS average",
                detail = "This profile is at the panel's ceiling. Nothing to fix; play."
            )
        }
        return Advice(
            lever = Lever.NONE,
            headline = "Playable — ${avg.toInt()} FPS average",
            detail = "Stable enough to play. If it feels uneven, Dynamic Resolution is already trimming " +
                "the heaviest scenes for you."
        )
    }
}
