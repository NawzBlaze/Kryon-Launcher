package com.kryon.launcher.core.runtime

/**
 * P0-C 7.4: built-in 60-second benchmark foundation.
 *
 * The engine already tracks REAL rendered frames (CallbackBridge.getCurrentFps is
 * fed by the host's swap path), so the harness samples that counter once per
 * second instead of adding a second, potentially divergent counter in
 * kryon_bridge.c. Per-second sampling is exactly what the performance handoff
 * prescribes; the 1%-low is the nearest-rank percentile over those samples
 * (with 60 samples it lands on the worst second — stated honestly in the JSON
 * as `p1LowFps`, never as a frame-level percentile we did not measure).
 *
 * Results are written to `<instance>/benchmark/latest.json` so repeated runs can
 * be compared for the ±5% repeatability gate in the handoff.
 */
class BenchmarkRecorder(
    val durationSeconds: Int = DEFAULT_DURATION_SECONDS
) {
    private val recorded = mutableListOf<Int>()

    /** Feed one per-second FPS sample (engine counter, already an integer). */
    fun addSample(fps: Int) {
        recorded += fps.coerceAtLeast(0)
    }

    val samples: List<Int> get() = recorded

    val isFinished: Boolean get() = recorded.size >= durationSeconds

    /**
     * Assemble the result JSON once [isFinished] is true. [device] and [settings]
     * are flat string maps so the recorder stays free of Android dependencies and
     * unit-testable on the JVM. Returns null until enough samples exist.
     */
    fun toJson(device: Map<String, String>, settings: Map<String, String>): String? {
        if (!isFinished) return null
        val avg = BenchmarkStats.average(recorded)
        val min = BenchmarkStats.minimum(recorded)
        val p1 = BenchmarkStats.p1Low(recorded)
        val analysis = BenchmarkAnalyzer.analyze(recorded)
        val hash = BenchmarkStats.settingsHash(
            settings.entries.joinToString("|") { "${it.key}=${it.value}" }
        )
        return buildString {
            appendLine("{")
            appendLine("  \"schema\": \"kryon-benchmark-v1\",")
            appendLine("  \"timestampMillis\": ${System.currentTimeMillis()},")
            appendLine("  \"durationSeconds\": $durationSeconds,")
            appendLine("  \"device\": ${BenchmarkStats.jsonObject(device)},")
            appendLine("  \"settings\": ${BenchmarkStats.jsonObject(settings)},")
            appendLine("  \"settingsHash\": \"$hash\",")
            appendLine("  \"stats\": {")
            appendLine("    \"avgFps\": $avg,")
            appendLine("    \"minFps\": $min,")
            appendLine("    \"p1LowFps\": $p1,")
            appendLine("    \"p5Fps\": ${analysis.p5Fps},")
            appendLine("    \"p95Fps\": ${analysis.p95Fps},")
            appendLine("    \"stutterSeconds\": ${analysis.stutterSeconds},")
            appendLine("    \"verdict\": \"${analysis.verdict.name}\",")
            appendLine("    \"samplesPerSecond\": [${recorded.joinToString(", ")}]")
            appendLine("  }")
            append("}")
        }
    }

    companion object {
        const val DEFAULT_DURATION_SECONDS = 60

        /** Relative path (inside the instance directory) of the latest run. */
        const val RESULT_RELATIVE_PATH = "benchmark/latest.json"
    }
}

/** Pure statistics for the benchmark harness — kept trivial and testable. */
object BenchmarkStats {
    fun average(samples: List<Int>): Double {
        if (samples.isEmpty()) return 0.0
        val sum = samples.fold(0L) { acc, v -> acc + v }
        // One decimal keeps JSON diffs readable without fake precision.
        return Math.round(sum * 10.0 / samples.size) / 10.0
    }

    fun minimum(samples: List<Int>): Int = samples.minOrNull() ?: 0

    /**
     * Nearest-rank 1st percentile over per-second samples (ascending). With the
     * standard60 samples this is the worst recorded second — an honest, coarse
     * 1%-low proxy, not a frame-level percentile.
     */
    fun p1Low(samples: List<Int>): Int {
        if (samples.isEmpty()) return 0
        val sorted = samples.sorted()
        val rank = Math.ceil(0.01 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    /** Stable16-hex-char digest of the settings tuple for run-to-run comparison. */
    fun settingsHash(settingsTuple: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(settingsTuple.toByteArray(Charsets.UTF_8))
        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }

    fun jsonObject(entries: Map<String, String>): String =
        entries.entries.joinToString(", ", prefix = "{", postfix = "}") { (k, v) ->
            "\"${escape(k)}\": \"${escape(v)}\""
        }

    fun escape(value: String): String = buildString(value.length + 4) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
    }
}
