package com.kryon.launcher.core.performance

/**
 * The one report a player can send after a session, and the rules for building it.
 *
 * Why this exists (2026-12): the launcher already measures everything that decides whether
 * a device runs Minecraft well — the panel rate it asked for, what the session actually
 * sustained, whether dynamic resolution spent its whole range, the tier, the renderer, the
 * mod count. All of it sat on the phone in files nobody reads: `session_perf.txt`, the boot
 * log, the crash reports. The one number the project could never get was *the same number
 * from enough phones* — "90 Hz panel, held 78 FPS with 42 mods on a Helio G99" is worth more
 * than a hundred opinions, and it is already measured.
 *
 * So the report is opt-in, one tap, and says exactly what it contains. It carries no account,
 * no identifiers, no server addresses, no chat — only the numbers above, plus the phone model
 * string Android reports publicly.
 *
 * Pure JVM (no Android, no network) so the payload is unit-tested: a report that leaks or
 * lies is worse than no report.
 */
object PerformanceFeedback {

    /** Bumped when a field changes meaning, so stored reports stay readable. */
    const val SCHEMA = 1

    /** The server caps `logcat` at 50 000 chars; leave room for the JSON wrapper. */
    const val MAX_PAYLOAD_CHARS = 48_000

    /** Fewer samples than this is a splash screen, not a session. */
    const val MIN_SAMPLES = 10

    /**
     * Within 5% of the panel counts as holding it. Frame counts are integers rounded down
     * and one refresher tick is lost to composition, so 118 of 120 is a held panel — calling
     * that "under" would make every good session look like a failure.
     */
    const val HELD_PANEL_PERCENT = 95

    /** What the device reported about itself. Public Android facts only. */
    data class Device(
        val model: String = "",
        val manufacturer: String = "",
        val android: String = "",
        val abi: String = "",
        val cores: Int = 0,
        val ramMb: Int = 0,
        val soc: String = "",
        val gpu: String = ""
    )

    /** What the profile was set up as. */
    data class Profile(
        val minecraftVersion: String = "",
        val loader: String = "",
        val renderer: String = "",
        val tier: String = "",
        val heapMb: Int = 0,
        val renderScalePercent: Int = 0,
        val modCount: Int = 0,
        val shaderPack: String = "",
        val framePacing: String = ""
    )

    /** What the session measured. */
    data class Session(
        val panelHz: Int = 0,
        val sustainedFps: Int = 0,
        val averageFps: Int = 0,
        val worstFps: Int = 0,
        val samples: Int = 0,
        val drsHitFloor: Boolean = false,
        val durationSeconds: Int = 0,
        val maxFpsWritten: Int = 0
    )

    data class Report(
        val appVersion: String,
        val device: Device = Device(),
        val profile: Profile = Profile(),
        val session: Session = Session(),
        val userNote: String = ""
    )

    /**
     * Whether a session is worth a report at all.
     *
     * A launch that never reached a world has nothing to say about frame rate, and asking
     * a player to send "0 FPS" wastes their time. [MIN_SAMPLES] one-second samples is the
     * shortest window where the numbers mean anything.
     */
    fun isWorthSending(report: Report): Boolean =
        report.session.samples >= MIN_SAMPLES && report.session.panelHz >= 30

    /**
     * The human line that goes in the message field — what the team reads first.
     *
     * It states the comparison that matters (held the panel rate or not) instead of a
     * number with no scale: "78 of 90 FPS" says more than "78 FPS".
     */
    fun summary(report: Report): String {
        val session = report.session
        val panel = session.panelHz.coerceIn(0, 240)
        val sustained = session.sustainedFps.coerceIn(0, FrameStability.MAX_CAP)
        val held = when {
            panel <= 0 -> "unknown panel"
            sustained * 100 >= panel * HELD_PANEL_PERCENT -> "held the $panel Hz panel"
            sustained * 100 >= panel * FrameStability.NEAR_PANEL_PERCENT -> "close to the $panel Hz panel"
            else -> "under the $panel Hz panel"
        }
        val device = listOf(report.device.manufacturer, report.device.model)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Unknown device" }
        val profile = listOf(
            report.profile.minecraftVersion.takeIf { it.isNotBlank() }?.let { "MC $it" },
            report.profile.loader.takeIf { it.isNotBlank() },
            report.profile.tier.takeIf { it.isNotBlank() }?.let { "$it tier" },
            report.profile.modCount.takeIf { it > 0 }?.let { "$it mods" }
        ).filterNotNull().joinToString(" · ")
        val head = "$device · $sustained FPS sustained ($held)"
        val tail = if (profile.isBlank()) "Kryon ${report.appVersion}" else "$profile · Kryon ${report.appVersion}"
        val note = report.userNote.trim().take(300)
        return if (note.isBlank()) "$head\n$tail" else "$head\n$tail\n\n$note"
    }

    /**
     * The machine-readable payload, as JSON text, bounded to [MAX_PAYLOAD_CHARS].
     *
     * Hand-written rather than `org.json`/kotlinx so this module stays dependency-free and
     * the escaping is testable: [escape] is the only way text reaches the output, and the
     * session's sample list is summarised (not shipped) because a 30-minute session would
     * otherwise be 1 800 numbers nobody plots.
     */
    fun toJson(report: Report): String {
        val body = buildString {
            append('{')
            number("schema", SCHEMA.toLong())
            field("appVersion", report.appVersion)
            append(",\"device\":{")
            field("model", report.device.model)
            field("manufacturer", report.device.manufacturer)
            field("android", report.device.android)
            field("abi", report.device.abi)
            number("cores", report.device.cores.toLong())
            number("ramMb", report.device.ramMb.toLong())
            field("soc", report.device.soc)
            field("gpu", report.device.gpu)
            append('}')
            append(",\"profile\":{")
            field("minecraftVersion", report.profile.minecraftVersion)
            field("loader", report.profile.loader)
            field("renderer", report.profile.renderer)
            field("tier", report.profile.tier)
            number("heapMb", report.profile.heapMb.toLong())
            number("renderScalePercent", report.profile.renderScalePercent.toLong())
            number("modCount", report.profile.modCount.toLong())
            field("shaderPack", report.profile.shaderPack)
            field("framePacing", report.profile.framePacing)
            append('}')
            append(",\"session\":{")
            number("panelHz", report.session.panelHz.toLong())
            number("sustainedFps", report.session.sustainedFps.toLong())
            number("averageFps", report.session.averageFps.toLong())
            number("worstFps", report.session.worstFps.toLong())
            number("samples", report.session.samples.toLong())
            bool("drsHitFloor", report.session.drsHitFloor)
            number("durationSeconds", report.session.durationSeconds.toLong())
            number("maxFpsWritten", report.session.maxFpsWritten.toLong())
            append('}')
            append('}')
        }
        return if (body.length <= MAX_PAYLOAD_CHARS) body else body.take(MAX_PAYLOAD_CHARS)
    }

    /**
     * JSON string escaping. The only place text enters the payload, so a world named
     * `My "hardcore" world` cannot produce a payload the server has to reject.
     */
    fun escape(value: String): String = buildString {
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                // Control characters are legal in Kotlin strings and illegal raw in JSON.
                in '\u0000'..'\u001f' -> append(String.format("\\u%04x", ch.code))
                else -> append(ch)
            }
        }
    }

    /** `,"key":"value"` — with the leading comma only when something came before. */
    private fun StringBuilder.field(key: String, value: String) {
        separator()
        append('"').append(escape(key)).append("\":\"").append(escape(value.trim())).append('"')
    }

    /** `,"key":123` — numbers stay numbers so the stored report is easy to chart. */
    private fun StringBuilder.number(key: String, value: Long) {
        separator()
        append('"').append(escape(key)).append("\":").append(value)
    }

    private fun StringBuilder.bool(key: String, value: Boolean) {
        separator()
        append('"').append(escape(key)).append("\":").append(value)
    }

    private fun StringBuilder.separator() {
        if (length > 1) append(',')
    }
}
