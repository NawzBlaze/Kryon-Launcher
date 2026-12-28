package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.RendererBackend
import java.io.File

/**
 * Renderer A/B auto-pick: measures both backends once and keeps the faster one.
 *
 * The 60-second benchmark window is the measurement. When its average lands below
 * [targetFps] and a safe alternative exists, the `:game` process writes a flip request to
 * `renderer_ab.txt`; the launcher honours it on the next launch, because a renderer cannot
 * swap under a live GL context. The B leg re-runs the benchmark, the higher average wins,
 * and the file closes to `done`. Delete it to cancel.
 *
 * Safety: MOBILE_GLUES needs OpenGL ES 3.2, proved by the GPU probe; without that proof
 * the alternative is null and the test never starts.
 *
 * File format (plain `key=value`, one per line — written by `:game`, read by the launcher):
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

    /**
     * A/B trigger for a panel of [panelHz]: 92 % of the panel, but never below [TARGET_FPS].
     *
     * The flat 45 meant a phone that sits at 50-54 FPS on a 60 Hz screen — the most common
     * "almost there" result, and exactly the one worth testing the other backend on — never
     * ran the test at all. 55 on a 60 Hz panel, 83 on 90 Hz, 110 on 120 Hz.
     */
    fun targetFps(panelHz: Int): Int =
        if (panelHz in 30..240) maxOf(TARGET_FPS, Math.round(panelHz * 0.92f)) else TARGET_FPS
    const val FILE_NAME = "renderer_ab.txt"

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
