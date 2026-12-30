package com.kryon.launcher.core.performance

/**
 * Decides what is actually limiting a measured session: the GPU's pixel work
 * or the CPU's simulation/meshing work — by watching how frame time responds
 * when the render scale changes between two measured sessions.
 *
 * Why this exists (field lesson, vivo V2031-class phones): on an entry CPU the
 * 60-second ladder window could cut render scale 45 % → 37 % → 30 % and gain
 * almost nothing, because the wall was never pixels — it was chunk meshing and
 * entity ticking through a GL translator. Pixels are the expensive-looking
 * lever, so a naive ladder keeps pulling it. This classifier is the evidence
 * that tells the ladder to stop: when frame time does not track pixel count,
 * resolution is not the bottleneck, and the remaining levers are render
 * distance and simulation load instead.
 *
 * The signal is frame-time *responsiveness* to pixel change:
 *
 * ```
 * responsiveness = (ΔframeTime / frameTime) / (Δpixels / pixels)
 * ```
 *
 * A purely fill-bound session scores ≈ 1.0 (halve the pixels, halve the pixel
 * time). A CPU-bound session scores ≈ 0.0 — scale moved, frame time didn't.
 * Anything needing a verdict from less than [MIN_PIXEL_DELTA] of pixel change
 * or a panel-capped reading (a vsync/pacing ceiling hides the true cost) is
 * [Bottleneck.UNKNOWN], and callers must treat UNKNOWN as "no evidence, behave
 * exactly as before". The classifier never guesses from one session.
 *
 * Render-distance changes are the one confound: the ladder moves scale and RD
 * together, and RD shifts CPU work and pixels at once. A confounded pair can
 * still prove one direction — if cutting *both* bought no frame time, the wall
 * is neither pixels nor meshing distance — so both-down/no-gain reads as
 * [Bottleneck.CPU_SIM], while any confounded improvement stays UNKNOWN (it
 * cannot say which lever worked).
 */
object BottleneckClassifier {

    enum class Bottleneck {
        /** Frame time tracks pixel count: resolution cuts/ raises really work. */
        GPU_FILL,

        /** Frame time ignores pixel count: CPU simulation/meshing is the wall. */
        CPU_SIM,

        /** Responds to pixels, but only partially — both sides share the cost. */
        MIXED,

        /** Not enough clean evidence; keep the previous behaviour. */
        UNKNOWN
    }

    /** One ladder measurement: the tuning that produced [averageFps]. */
    data class Measurement(
        val scalePercent: Int,
        val averageFps: Int,
        val renderDistance: Int
    )

    /**
     * Smallest pixel-count change worth trusting. One ladder step is 8 scale
     * points: at 45 % that's a ×0.68 pixel change, at 92 % only ×0.84 — below
     * ~15 % the ordinary session noise (a chest opened, a chunk burst) eats
     * the signal whole.
     */
    const val MIN_PIXEL_DELTA = 0.15

    /** At/above this responsiveness the session is treated as fill-bound. */
    const val GPU_RESPONSIVENESS = 0.55

    /**
     * At/below this responsiveness the session is treated as CPU-bound. A
     * *negative* responsiveness (FPS fell after a scale cut — thermal weather,
     * a busier scene) lands here too, deliberately: whatever the cause,
     * cutting more pixels just proved it does not buy frames right now.
     */
    const val CPU_RESPONSIVENESS = 0.18

    /**
     * Classify [current] against the session measured just before it.
     *
     * @param panelHz panel refresh rate when known; readings at/above ~98 % of
     *   it are ceiling-capped and carry no cost signal, so they yield UNKNOWN.
     */
    fun classify(
        previous: Measurement?,
        current: Measurement,
        panelHz: Int = 0
    ): Bottleneck {
        if (previous == null) return Bottleneck.UNKNOWN
        if (previous.averageFps <= 0 || current.averageFps <= 0) return Bottleneck.UNKNOWN
        if (previous.scalePercent <= 0 || current.scalePercent <= 0) return Bottleneck.UNKNOWN
        if (panelHz in 30..240) {
            val cap = panelHz * 0.98
            if (previous.averageFps >= cap || current.averageFps >= cap) {
                return Bottleneck.UNKNOWN
            }
        }

        val prevPixels = previous.scalePercent.toDouble() * previous.scalePercent
        val curPixels = current.scalePercent.toDouble() * current.scalePercent
        val pixelDelta = (curPixels - prevPixels) / prevPixels
        if (kotlin.math.abs(pixelDelta) < MIN_PIXEL_DELTA) return Bottleneck.UNKNOWN

        val prevFrameMs = 1000.0 / previous.averageFps
        val curFrameMs = 1000.0 / current.averageFps
        val frameDelta = (curFrameMs - prevFrameMs) / prevFrameMs
        val responsiveness = frameDelta / pixelDelta

        if (previous.renderDistance != current.renderDistance) {
            // Confounded pair: only the no-gain direction is attributable.
            val bothDown = pixelDelta < 0 &&
                current.renderDistance < previous.renderDistance
            return if (bothDown && responsiveness <= CPU_RESPONSIVENESS) {
                Bottleneck.CPU_SIM
            } else {
                Bottleneck.UNKNOWN
            }
        }

        return when {
            responsiveness >= GPU_RESPONSIVENESS -> Bottleneck.GPU_FILL
            responsiveness <= CPU_RESPONSIVENESS -> Bottleneck.CPU_SIM
            else -> Bottleneck.MIXED
        }
    }
}
