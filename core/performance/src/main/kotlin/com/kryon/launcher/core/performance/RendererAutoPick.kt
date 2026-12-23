package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.RendererBackend
import java.io.File

/**
 * P3 — renderer A/B auto-pick (field brief).
 *
 * The launcher's 60-second auto-benchmark (GameActivity) is the measurement
 * window. When its average lands below [TARGET_FPS] and a SAFE alternative
 * backend exists, the `:game` process writes a flip request into the instance
 * dir (`renderer_ab.txt`); the launcher honors it on the next buildSpec
 * (renderers cannot swap under a live GL context). The following session
 * measures the B leg — its benchmark marker was cleared so it re-runs — and
 * the higher average wins; the file closes to `done` and every later launch
 * uses the winner.
 *
 * Safety: MobileGlues requires OpenGL ES 3.2, which the GPU probe proves
 * (`GpuProbe.readCache`); without that proof the alternative is `null` and
 * the A/B never starts. Delete `renderer_ab.txt` to cancel at any point.
 *
 * File format (plain `key=value`, one per line — written by `:game`, read by
 * the launcher process; properties keep the cross-process handshake trivial):
 *
 * ```
 * phase=flip_pending | done
 * rendererA=GL4ES          (enum NAME, valueOf-able)
 * avgA=38
 * rendererB=MOBILE_GLUES
 * avgB=47                  (done only)
 * winner=MOBILE_GLUES      (done only)
 * ```
 */
object RendererAutoPick {

    /** Field-brief DoD floor: below this average the A/B is worth running. */
    const val TARGET_FPS = 45
    const val FILE_NAME = "renderer_ab.txt"

    /**
     * P5 anti-noise margin: the B leg only wins when its average beats A by this
     * factor (a full 10%). The 60 s benchmark samples a once-per-second FPS counter,
     * so run-to-run noise of a few percent is normal — a 44→46 "win" is measurement
     * noise, not a renderer verdict, and flipping the file for it trades a proven
     * renderer for an unproven one. Under the margin the A leg stays and the A/B
     * still closes as done, so the instance is never re-tested forever.
     */
    const val AB_WIN_MARGIN_FACTOR = 1.10

    /**
     * The A/B winner under the anti-noise margin: B must beat A by strictly more
     * than [AB_WIN_MARGIN_FACTOR] (10%) to take over; anything else — including a
     * tie, a small win, or a loss — keeps renderer A.
     */
    fun abWinner(avgA: Double, avgB: Double, rendererA: RendererBackend, rendererB: RendererBackend): RendererBackend =
        if (avgB > avgA * AB_WIN_MARGIN_FACTOR) rendererB else rendererA

    fun fileIn(instanceDir: File): File = File(instanceDir, FILE_NAME)

    /**
     * The safe opposite leg for an A/B. MobileGlues -> GL4ES is always safe
     * (GL4ES runs where MobileGlues does). GL4ES/NG-GL4ES -> MobileGlues only
     * when the probe proved ES 3.2+ — otherwise the "upgrade" could produce a
     * black screen on exactly the weak phones the conservative pick exists
     * for. `AUTO` is resolved to a concrete backend before this is called.
     */
    fun pickAlternative(current: RendererBackend, esMajor: Int, esMinor: Int): RendererBackend? =
        when (current) {
            RendererBackend.MOBILE_GLUES -> RendererBackend.GL4ES
            RendererBackend.ZINK -> RendererBackend.GL4ES
            RendererBackend.GL4ES, RendererBackend.NG_GL4ES ->
                if (esMajor > 3 || (esMajor == 3 && esMinor >= 2)) {
                    RendererBackend.MOBILE_GLUES
                } else {
                    null
                }

            RendererBackend.AUTO -> null
        }

    /** Raw A/B state, or null when absent/unreadable/structurally empty. */
    fun read(instanceDir: File): Map<String, String>? {
        val file = fileIn(instanceDir)
        if (!file.isFile) return null
        return runCatching {
            file.readLines()
                .mapNotNull { line ->
                    val t = line.trim()
                    if (t.isEmpty() || t.startsWith("#") || '=' !in t) null
                    else t.substringBefore('=').trim() to t.substringAfter('=').trim()
                }
                .toMap()
                .takeIf { it.isNotEmpty() && "phase" in it }
        }.getOrNull()
    }

    /**
     * Launch-time override honoring the A/B state: `flip_pending` launches the
     * B leg, `done` launches the winner, anything else keeps the configured
     * backend untouched (probe plan / user setting — this never overrides a
     * hasGl3Mod-forced MobileGlues, the caller applies that force first).
     */
    fun effectiveRenderer(instanceDir: File, configured: RendererBackend): RendererBackend {
        val state = read(instanceDir) ?: return configured
        val key = when (state["phase"]) {
            "flip_pending" -> state["rendererB"]
            "done" -> state["winner"]
            else -> null
        } ?: return configured
        return runCatching { RendererBackend.valueOf(key) }.getOrDefault(configured)
    }

    /** The closed A/B's winner, or null while the test is still open. */
    fun winnerOrNull(instanceDir: File): RendererBackend? {
        val state = read(instanceDir) ?: return null
        if (state["phase"] != "done") return null
        val key = state["winner"] ?: return null
        return runCatching { RendererBackend.valueOf(key) }.getOrNull()
    }

    fun writeFlipPending(instanceDir: File, rendererA: RendererBackend, avgA: Int, rendererB: RendererBackend) {
        fileIn(instanceDir).writeText(
            "# Kryon renderer A/B (P3) — delete this file to cancel the test.\n" +
                "phase=flip_pending\n" +
                "rendererA=${rendererA.name}\n" +
                "avgA=$avgA\n" +
                "rendererB=${rendererB.name}\n"
        )
    }

    /** Close the A/B with the B-leg measurement; [winner] is chosen by the caller. */
    fun writeDone(instanceDir: File, previous: Map<String, String>, avgB: Int, winner: RendererBackend) {
        fileIn(instanceDir).writeText(
            "# Kryon renderer A/B (P3) — closed; delete to re-test from scratch.\n" +
                "phase=done\n" +
                "rendererA=${previous["rendererA"] ?: ""}\n" +
                "avgA=${previous["avgA"] ?: ""}\n" +
                "rendererB=${previous["rendererB"] ?: ""}\n" +
                "avgB=$avgB\n" +
                "winner=${winner.name}\n"
        )
    }

    fun cancel(instanceDir: File) {
        runCatching { fileIn(instanceDir).delete() }
    }
}
