package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.RendererBackend

/**
 * Which renderer to try next after a launch died **before its first frame**.
 *
 * The launcher already arms a one-shot flip when a session dies pre-frame
 * (`renderer_fallback_pending`). The flip target used to be "the other one":
 *
 * ```
 * if (requested == MOBILE_GLUES) GL4ES else MOBILE_GLUES
 * ```
 *
 * That is only safe in one direction. MOBILE_GLUES needs a GLES 3.2 stack
 * (MobileGlues translates desktop GL 3.3+), while GL4ES runs on anything down to
 * GLES 2.0. So when the backend that died was GL4ES — the compatibility wrapper,
 * i.e. the *safest* backend there is — the old rule answered with the *heavier*
 * one and the next launch died the same way, on exactly the weak phones that
 * needed the wrapper. A crash that should have been a one-off became a loop.
 *
 * This policy only ever walks **down** the capability ladder, never up, and it
 * remembers which backends already failed for the instance so a second crash
 * moves one more step instead of repeating or reversing.
 *
 * Ladder:
 * - `MOBILE_GLUES` → `GL4ES`
 * - `ZINK` (experimental Vulkan/GL) → `MOBILE_GLUES` when the GPU probe proved
 *   GLES 3.2, otherwise `GL4ES`
 * - `NG_GL4ES` → `GL4ES`
 * - `GL4ES` → nothing. It is the final rung; there is no safer backend to try,
 *   and pretending otherwise is what produced the loop above.
 * - `AUTO` (never resolved to a real library, so it cannot fail): → `GL4ES`
 */
object RendererFallbackPolicy {

    /**
     * Renderers to try after [failed], in order of preference.
     *
     * Only entries strictly *less* demanding than (or equivalent to) [failed]
     * ever appear: a fallback must never ask more of the device than the backend
     * that just failed on it.
     */
    fun chainFor(failed: RendererBackend): List<RendererBackend> = when (failed) {
        RendererBackend.MOBILE_GLUES -> listOf(RendererBackend.GL4ES)
        RendererBackend.ZINK -> listOf(RendererBackend.MOBILE_GLUES, RendererBackend.GL4ES)
        RendererBackend.NG_GL4ES -> listOf(RendererBackend.GL4ES)
        // Terminal: the compatibility wrapper is the floor of the whole engine
        // pack. Anything "lighter" than GL4ES does not exist here.
        RendererBackend.GL4ES -> emptyList()
        RendererBackend.AUTO -> listOf(RendererBackend.GL4ES)
    }

    /**
     * The next backend to try, or null when the device has run out of options.
     *
     * @param failed the backend whose launch died before the first frame
     * @param tried every backend already attempted for this instance (including
     *   [failed]) — a backend is never retried, so two crashes can never bounce
     *   between the same pair
     * @param probeEsMajor `GpuProbe` ES major, 0 when the probe has not run
     * @param probeEsMinor `GpuProbe` ES minor, 0 when the probe has not run
     */
    fun nextAfter(
        failed: RendererBackend,
        tried: Set<RendererBackend>,
        probeEsMajor: Int,
        probeEsMinor: Int
    ): RendererBackend? = chainFor(failed).firstOrNull { candidate ->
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
