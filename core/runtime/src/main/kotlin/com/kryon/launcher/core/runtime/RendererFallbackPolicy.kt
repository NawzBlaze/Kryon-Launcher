package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.RendererBackend

/**
 * Which renderer to try next after a launch died before its first frame.
 *
 * The policy only walks down the capability ladder, never up, and it remembers which
 * backends already failed for the instance, so a second crash moves one more step instead
 * of repeating or reversing. Walking up is unsafe: MOBILE_GLUES needs a GLES 3.2 stack,
 * while GL4ES runs down to GLES 2.0.
 *
 * - `MOBILE_GLUES` → `GL4ES`
 * - `ZINK` → `MOBILE_GLUES` when the probe proved GLES 3.2, otherwise `GL4ES`
 * - `NG_GL4ES` → `GL4ES`
 * - `GL4ES` → nothing; it is the final rung
 * - `AUTO` → `GL4ES`
 */
object RendererFallbackPolicy {

    /**
     * Renderers to try after [failed], in order of preference.
     *
     * Only entries strictly *less* demanding than (or equivalent to) [failed]
     * ever appear: a fallback must never ask more of the device than the backend
     * that just failed on it.
     */
    fun chainFor(failed: RendererBackend, requiresCoreGl: Boolean = false): List<RendererBackend> =
        if (requiresCoreGl) {
            when (failed) {
                RendererBackend.MOBILE_GLUES -> listOf(RendererBackend.ZINK, RendererBackend.NG_GL4ES)
                RendererBackend.ZINK -> listOf(RendererBackend.MOBILE_GLUES, RendererBackend.NG_GL4ES)
                RendererBackend.NG_GL4ES -> listOf(RendererBackend.MOBILE_GLUES, RendererBackend.ZINK)
                RendererBackend.GL4ES -> listOf(RendererBackend.MOBILE_GLUES, RendererBackend.ZINK, RendererBackend.NG_GL4ES)
                RendererBackend.AUTO -> listOf(RendererBackend.MOBILE_GLUES, RendererBackend.ZINK, RendererBackend.NG_GL4ES)
            }
        } else {
            when (failed) {
                RendererBackend.MOBILE_GLUES -> listOf(RendererBackend.GL4ES)
                RendererBackend.ZINK -> listOf(RendererBackend.MOBILE_GLUES, RendererBackend.GL4ES)
                RendererBackend.NG_GL4ES -> listOf(RendererBackend.GL4ES)
                // Terminal: the compatibility wrapper is the floor of the whole engine
                // pack. Anything "lighter" than GL4ES does not exist here.
                RendererBackend.GL4ES -> emptyList()
                RendererBackend.AUTO -> listOf(RendererBackend.GL4ES)
            }
        }

    fun nextAfter(
        failed: RendererBackend,
        tried: Set<RendererBackend>,
        probeEsMajor: Int,
        probeEsMinor: Int,
        requiresCoreGl: Boolean = false
    ): RendererBackend? = chainFor(failed, requiresCoreGl).firstOrNull { candidate ->
        candidate !in tried && isSupportedByProbe(candidate, probeEsMajor, probeEsMinor)
    }

    /**
     * Whether the measured GLES level can host [candidate].
     *
     * Unknown (probe not run, 0) counts as *not proven*: the fallback path is the
     * worst possible moment to guess, so a backend that needs a modern stack is
     * skipped unless the probe says the stack exists. GL4ES is always supported.
     */
    fun isSupportedByProbe(candidate: RendererBackend, probeEsMajor: Int, probeEsMinor: Int): Boolean =
        when (candidate) {
            RendererBackend.GL4ES -> true
            RendererBackend.NG_GL4ES,
            RendererBackend.MOBILE_GLUES,
            RendererBackend.ZINK -> probeEsMajor > 3 || (probeEsMajor == 3 && probeEsMinor >= 2)
            RendererBackend.AUTO -> false
        }

    /** One plain sentence for the banner when nothing safer is left to try. */
    fun exhaustedMessage(failed: RendererBackend): String =
        "${failed.displayName} stopped before its first frame and there is no safer " +
            "graphics backend left to try on this phone. Pick an older Minecraft version " +
            "in the profile (1.16.5 is the lightest supported pick) or lower the render scale."
}
