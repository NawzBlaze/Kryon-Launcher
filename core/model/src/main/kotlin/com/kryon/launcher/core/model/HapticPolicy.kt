package com.kryon.launcher.core.model

/**
 * Minimal seam for device vibration so the safety/throttling policy is JVM-testable.
 * Implementations must never let platform exceptions escape [vibrate].
 */
fun interface HapticSink {
    fun vibrate(durationMs: Long, amplitude: Int)
}

/**
 * Decides when a HUD haptic may fire and runs the sink defensively.
 *
 * Per-button repeats are throttled for [REPEAT_THROTTLE_MS] and a global minimum gap of
 * [MIN_GAP_MS] is enforced. The sink is always called inside runCatching: a missing
 * vibrator or a SecurityException must never reach the caller.
 */
class HapticPolicy(
    private val sink: HapticSink,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private val lastPerKey = mutableMapOf<String, Long>()
    private var lastAnyMs: Long? = null

    fun perform(key: String, intensity: Float, longPulse: Boolean = false) {
        val now = nowMs()
        val lastKey = lastPerKey[key]
        if (lastKey != null && now - lastKey < REPEAT_THROTTLE_MS) return
        val lastGlobal = lastAnyMs
        if (lastGlobal != null && now - lastGlobal < MIN_GAP_MS) return

        val clamped = intensity.coerceIn(0f, 1f)
        if (clamped <= 0f) return
        // Record the attempt even if the sink throws: never replay a storm on the next frame.
        lastPerKey[key] = now
        lastAnyMs = now

        val durationMs = if (longPulse) 45L else (10L + 14L * clamped).toLong()
        val amplitude = (255 * clamped).toInt().coerceIn(1, 255)
        runCatching { sink.vibrate(durationMs, amplitude) }
    }

    companion object {
        const val REPEAT_THROTTLE_MS = 100L
        const val MIN_GAP_MS = 40L
    }
}
