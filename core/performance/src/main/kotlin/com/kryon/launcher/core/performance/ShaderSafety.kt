package com.kryon.launcher.core.performance

/**
 * Shader packs, told honestly: which ones this phone can run, and what to do when
 * one of them takes the game down.
 *
 * Two field behaviours this exists for (2026-12):
 *
 * 1. **A pack that cannot compile looks like a launcher bug.** Iris fails the
 *    program, Minecraft dies or renders nothing, and the player sees "the game
 *    crashed" with no mention of the pack they just applied. The pack is the
 *    cause in the overwhelming majority of shader-related deaths, and the log
 *    says so in a handful of stable phrases — [diagnose] reads those.
 * 2. **Some packs are physically impossible here.** A path-traced pack
 *    (SEUS PTGI, Continuum RT, Kappa) asks for hardware ray-tracing throughput
 *    that an Adreno 610 or Mali-G52 does not have at *any* setting. Installing it
 *    and waiting for 2 FPS is not a quality problem, so [verdict] says so before
 *    the launch instead of after it.
 *
 * Everything here is pure string/maths work: no Android, no IO, no network, so
 * the whole policy is unit-testable on the JVM.
 */
object ShaderSafety {

    /**
     * Written into the instance log by the launcher's own fail-safes before they
     * abort a session. A stable token, so [diagnose] can recognise it in a later
     * launch without matching prose that may be translated or reworded.
     */
    const val ZERO_FRAME_MARKER = "kryon:zero-frames"

    /** What the log says went wrong with the shader pipeline. */
    enum class Failure {
        /** The pack could not be read or is not built for this Iris/OptiFine version. */
        PACK_INCOMPATIBLE,

        /** A GLSL program failed to build — the pack's shaders do not compile on this driver. */
        COMPILE_ERROR,

        /** Programs compiled but would not link (usually a driver limit or a broken pack). */
        LINK_ERROR,

        /** The driver ran out of GPU memory building the pack's targets. */
        OUT_OF_MEMORY,

        /**
         * The window stayed alive but never presented a frame — Kryon's own 20 s
         * fail-safe ([ZERO_FRAME_MARKER]) had to abort the session.
         *
         * Weaker evidence than the four above: it says the render loop was dead,
         * not what killed it. It is still useful, because a pack that hangs the
         * first frame leaves no log line at all.
         */
        NO_FRAMES,

        /** Nothing shader-specific in the log. */
        NONE
    }

    data class Diagnosis(
        val failure: Failure,
        /** The log line that produced the verdict, trimmed — the evidence, not a guess. */
        val evidence: String = ""
    ) {
        val isShaderFailure: Boolean get() = failure != Failure.NONE
    }

    /**
     * Reads a Minecraft/Iris log for shader-pipeline failures.
     *
     * Deliberately narrow: every phrase below is one Iris, the GL driver or
     * Minecraft itself prints, so a verdict here is evidence rather than a
     * keyword coincidence. "iris" or "shader" alone never decide anything — the
     * mod prints those words on a healthy launch too.
     */
    fun diagnose(logText: String): Diagnosis {
        if (logText.isBlank()) return Diagnosis(Failure.NONE)
        val lines = logText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
        fun firstLine(vararg needles: String): String? =
            lines.firstOrNull { line ->
                val lower = line.lowercase()
                needles.any { it in lower }
            }

        // Most specific first: a GL out-of-memory during shader setup is a
        // different fix (lower the shadow budget) from a compile error (drop the
        // pack), and the line usually contains "shader" as well.
        firstLine("gl_out_of_memory", "out of memory (gl)", "gl out of memory")?.let {
            return Diagnosis(Failure.OUT_OF_MEMORY, it.take(240))
        }
        firstLine(
            "shader compilation failed",
            "failed to compile shader",
            "could not compile shader",
            "shader compile error",
            "error: 0(",
            "glsl compile"
        )?.let {
            return Diagnosis(Failure.COMPILE_ERROR, it.take(240))
        }
        firstLine("failed to link", "link error", "linking failed", "program link failed")?.let {
            return Diagnosis(Failure.LINK_ERROR, it.take(240))
        }
        firstLine(
            "failed to load shaderpack",
            "failed to load shader pack",
            "shaderpack is not compatible",
            "incompatible shaderpack",
            "shaderpack not supported",
            "could not find shaders/",
            "no shaderpack selected"
        )?.let {
            return Diagnosis(Failure.PACK_INCOMPATIBLE, it.take(240))
        }
        // Last, because it is the least specific: the markers below only say the
        // render loop died, and a compile error above is the real story.
        lines.firstOrNull { ZERO_FRAME_MARKER in it.lowercase() }?.let {
            return Diagnosis(Failure.NO_FRAMES, it.take(240))
        }
        return Diagnosis(Failure.NONE)
    }

    /** One sentence a player can act on. */
    fun explain(failure: Failure): String = when (failure) {
        Failure.PACK_INCOMPATIBLE ->
            "This shader pack is not built for the Iris version on this profile, so it could not be " +
                "loaded. Kryon turned shaders off for this profile; pick a different pack."
        Failure.COMPILE_ERROR ->
            "The pack's shaders do not compile on this device's graphics driver. Kryon turned shaders " +
                "off so the world keeps launching; a lighter pack will work."
        Failure.LINK_ERROR ->
            "The pack's shaders compiled but the driver refused to link them. Kryon turned shaders off " +
                "for this profile — this driver cannot run that pack."
        Failure.OUT_OF_MEMORY ->
            "The GPU ran out of memory building the pack's render targets. Kryon turned shaders off; " +
                "re-applying it with a smaller shadow budget may work."
        Failure.NO_FRAMES ->
            "The game window opened but never drew a frame, so the launcher had to stop it. With a " +
                "shader pack on, this is usually the pack stalling in its first frame — Kryon turned " +
                "shaders off for this profile so the world launches."
        Failure.NONE ->
            "No shader-pipeline failure was found in the log."
    }

    // ---------------------------------------------------------------- packs ---

    /** How a pack renders, which decides whether it is possible on a given GPU. */
    enum class RuntimeClass {
        /** Ray/path-traced lighting: wants hardware RT throughput no phone has. */
        PATH_TRACED,

        /** Voxel global illumination (Rethinking Voxels and friends): very heavy. */
        VOXEL_GI,

        /** Ordinary deferred/forward shading with shadow maps — the mobile default. */
        DEFERRED,

        /** Not recognised by name; judged by the GPU class alone. */
        UNKNOWN
    }

    /**
     * Packs recognised by name. A curated list (like [SocTuningDatabase]) rather
     * than keyword guessing: "PTGI" appears in a pack's file name, "ultra" does
     * not mean anything consistent.
     */
    private val KNOWN_PACKS: List<Pair<List<String>, RuntimeClass>> = listOf(
        listOf("seus ptgi", "ptgi", "path trac", "continuum rt", "kappa", "solaris", "nostalgia rt", "bliss rt")
            to RuntimeClass.PATH_TRACED,
        listOf("rethinking voxels", "voxelgi", "voxel gi", "complementary voxel")
            to RuntimeClass.VOXEL_GI,
        listOf(
            "complementary", "bsl", "sildur", "chocapic", "makeup", "photon", "solas", "vanilla plus",
            "bliss", "derivative", "nucleus", "projectluma", "luma", "tea", "insanity", "vibrant"
        ) to RuntimeClass.DEFERRED
    )

    fun classifyPack(packName: String, description: String = ""): RuntimeClass {
        val haystack = "$packName $description".lowercase()
        if (haystack.isBlank()) return RuntimeClass.UNKNOWN
        for ((tokens, kind) in KNOWN_PACKS) {
            if (tokens.any { it in haystack }) return kind
        }
        return RuntimeClass.UNKNOWN
    }

    /**
     * Whether a pack can run on a GPU class, and what to expect.
     *
     * @param packClass [classifyPack] result.
     * @param gpu the device's [GpuClass] from [GpuClassifier].
     */
    fun verdict(packClass: RuntimeClass, gpu: GpuClass): Compatibility {
        val weak = gpu == GpuClass.LEGACY || gpu == GpuClass.WEAK
        val mid = gpu == GpuClass.MID
        return when (packClass) {
            RuntimeClass.PATH_TRACED -> when {
                weak -> Compatibility(
                    runs = false,
                    headline = "Not runnable on this device",
                    detail = "This pack path-traces the world. It needs hardware ray-tracing throughput that " +
                        "entry GPUs do not have. Kryon will not apply it here; choose a shadow-map pack instead."
                )
                mid -> Compatibility(
                    runs = true,
                    headline = "Very heavy for this device",
                    detail = "Path tracing is very heavy on a mid-range mobile GPU. Kryon can apply the lowest " +
                        "profile and reduced render scale, but your benchmark must decide whether it is usable."
                )
                else -> Compatibility(
                    runs = true,
                    headline = "Runs, at a cost",
                    detail = "Path tracing is expensive even on strong hardware; keep the render scale and " +
                        "shadow budget where Kryon set them."
                )
            }
            RuntimeClass.VOXEL_GI -> when {
                weak -> Compatibility(
                    runs = false,
                    headline = "Not runnable on this device",
                    detail = "Voxel global illumination builds and samples a 3D light volume every frame — " +
                        "far past what an entry GPU can do. Pick a shadow-map pack instead."
                )
                mid -> Compatibility(
                    runs = true,
                    headline = "Heavy for this device",
                    detail = "Voxel GI is very heavy on a mid-range GPU. Kryon keeps the shadow budget low; " +
                        "lower render distance if your benchmark shows stutter."
                )
                else -> Compatibility(
                    runs = true,
                    headline = "Runs",
                    detail = "Voxel GI is heavy everywhere; Kryon's profile keeps volumetrics and shadow " +
                        "cost down so the lighting stays affordable."
                )
            }
            RuntimeClass.DEFERRED, RuntimeClass.UNKNOWN -> when {
                weak -> Compatibility(
                    runs = true,
                    headline = "Runs at the lowest profile",
                    detail = "Kryon applies this pack's cheapest profile with a 1024px shadow map and short " +
                        "shadow distance. Check the benchmark for stutter and thermal throttling."
                )
                mid -> Compatibility(
                    runs = true,
                    headline = "Tuned for this device",
                    detail = "This is the pack class mobile GPUs are built for. Kryon applies its tuned " +
                        "low-cost profile; use the benchmark to confirm the result."
                )
                else -> Compatibility(
                    runs = true,
                    headline = "Runs",
                    detail = "Kryon keeps the profile conservative; your benchmark is the final check."
                )
            }
        }
    }

    /**
     * A verdict plus its wording. [runs] is false only when the pack is physically
     * impossible on this GPU class — never because it is merely slow.
     */
    data class Compatibility(
        val runs: Boolean,
        val headline: String,
        val detail: String
    )
}
