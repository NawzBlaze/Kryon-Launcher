package com.kryon.launcher.core.runtime

/**
 * Kryon 1.0 wave 2 — benchmark verdicts and quality-first recommendations.
 *
 * The 60-second harness recorded averages and a coarse p1-low, but a user
 * staring at `avgFps: 47.3` has no idea whether that is good, and no idea
 * what to change. This analyzer adds the missing percentiles (p5/p95,
 * nearest-rank), counts "stutter seconds" (seconds below half the mean —
 * the field reports' "40 → 2 FPS" hitches), and turns the numbers into a
 * verdict plus the *next sanctioned cut* from the same quality-first
 * ladder the adaptive engine uses: scale first, render distance second,
 * particles third — never textures, mipmaps or shaders.
 *
 * Pure functions over per-second samples; unit-tested on the JVM.
 */
enum class BenchmarkVerdict {
    SMOOTH,     // >= 55 avg and < 10% stutter seconds
    PLAYABLE,   // >= 30 avg
    POOR        // < 30 avg, or heavy stuttering
}

data class BenchmarkAnalysis(
    val averageFps: Double,
    val p5Fps: Int,
    val p1LowFps: Int,
    val p95Fps: Int,
    val stutterSeconds: Int,
    val verdict: BenchmarkVerdict,
    /** Next quality-first cut to try, or null when the run is already smooth. */
    val recommendation: String?
)

object BenchmarkAnalyzer {

    /** Nearest-rank percentile over ascending samples (same convention as BenchmarkStats.p1Low). */
    fun percentile(samples: List<Int>, percent: Int): Int {
        if (samples.isEmpty()) return 0
        val sorted = samples.sorted()
        val rank = Math.ceil(percent / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    fun analyze(samples: List<Int>): BenchmarkAnalysis {
        val avg = BenchmarkStats.average(samples)
        val stutter = if (avg <= 0.0) 0 else samples.count { it < avg / 2.0 }
        val stutterRatio = if (samples.isEmpty()) 0.0 else stutter.toDouble() / samples.size
        val verdict = when {
            avg >= 55.0 && stutterRatio < 0.10 -> BenchmarkVerdict.SMOOTH
            avg >= 30.0 && stutterRatio < 0.25 -> BenchmarkVerdict.PLAYABLE
            else -> BenchmarkVerdict.POOR
        }
        val recommendation = when (verdict) {
            BenchmarkVerdict.SMOOTH -> null
            BenchmarkVerdict.PLAYABLE ->
                "Playable, but not smooth. Next cut: lower the render scale one step (DRS floor 50%) before touching anything else."
            BenchmarkVerdict.POOR ->
                if (stutterRatio >= 0.25) {
                    "Heavy stutter detected. Next cut: lower the render scale, then render distance — stutter is a frame-time problem, not a quality problem."
                } else {
                    "Below 30 FPS on average. Next cut: lower the render scale one step, then render distance. Textures and shaders stay untouched."
                }
        }
        return BenchmarkAnalysis(
            averageFps = avg,
            p5Fps = percentile(samples, 5),
            p1LowFps = BenchmarkStats.p1Low(samples),
            p95Fps = percentile(samples, 95),
            stutterSeconds = stutter,
            verdict = verdict,
            recommendation = recommendation
        )
    }
}
