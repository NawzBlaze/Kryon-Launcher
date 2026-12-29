package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier

/**
 * Kryon 1.0 — Adaptive Performance Engine.
 *
 * `PotatoOptimizer` answers "what preset should this phone run?" from RAM,
 * cores and SoC tokens. That decision is static, and it is made once. Real
 * frame rate is not static: a heavy shader scene, a hot SoC and a full
 * inventory are three different machines wearing the same phone.
 *
 * This engine is the live layer on top of the preset. It fuses the preset
 * ([OptimizationPlan]) with the measured GPU class ([GpuClassifier]) and
 * the current thermal state ([ThermalGovernor]) into one [AdaptiveProfile]
 * that says: start here, never go above this, cut in *this* order, and
 * give the user a plain-language reason.
 *
 * Quality-first cut order (hard rule, inherited from the 1.0 remaster):
 * resolution scale first, then render distance, then particles. Texture
 * resolution, mipmaps and shader quality are NEVER cut by this engine —
 * they cost almost no GPU time and are the first thing users notice.
 */
enum class QualityCut {
    RESOLUTION_SCALE,
    RENDER_DISTANCE,
    PARTICLES,
    ENTITY_DISTANCE,
    CLOUDS
}

data class AdaptiveProfile(
    /** 0..100 composite device score (RAM + cores + GPU class + bitness/API). */
    val deviceScore: Int,
    val gpuClass: GpuClass,
    val gpuSummary: String,
    /** Scale to start the session at — the user's pinned ceiling, GPU-capped. */
    val initialScalePercent: Int,
    /** Lowest scale dynamic resolution may borrow down to. */
    val minScalePercent: Int,
    /** Soft FPS target under the current thermal state (260 = uncapped). */
    val fpsTarget: Int,
    /** Render distance after thermal trimming (never below 2). */
    val renderDistance: Int,
    /** False when there is no headroom left to borrow (already at floor). */
    val enableDynamicResolution: Boolean,
    /** World-load grace before DRS starts sampling (ms). */
    val startupGraceMs: Long,
    /** Ordered cuts, first = cut first. Textures/shaders/mipmaps are absent by design. */
    val qualityLadder: List<QualityCut>,
    val thermalBudget: ThermalBudget,
    val description: String
)

object AdaptivePerformanceEngine {

    /** The full sanctioned cut order. Never add textures, mipmaps or shaders here. */
    val DEFAULT_QUALITY_LADDER: List<QualityCut> = listOf(
        QualityCut.RESOLUTION_SCALE,
        QualityCut.RENDER_DISTANCE,
        QualityCut.PARTICLES,
        QualityCut.ENTITY_DISTANCE,
        QualityCut.CLOUDS
    )

    /**
     * Composite 0..100 device score. A ranking aid for the UI and for
     * choosing starting scales — not a benchmark claim.
     */
    fun deviceScore(device: DeviceProfile): Int {
        val gpu = classify(device)
        val ramPoints = when {
            device.totalRamMb >= 8192 -> 40
            device.totalRamMb >= 6144 -> 34
            device.totalRamMb >= 4096 -> 28
            device.totalRamMb >= 3072 -> 22
            device.totalRamMb >= 2048 -> 14
            else -> 6
        }
        val corePoints = when {
            device.cpuCores >= 8 -> 20
            device.cpuCores >= 6 -> 16
            device.cpuCores >= 4 -> 12
            device.cpuCores >= 2 -> 8
            else -> 4
        }
        val gpuPoints = when (gpu.gpuClass) {
            GpuClass.FLAGSHIP -> 25
            GpuClass.STRONG -> 20
            GpuClass.MID -> 14
            GpuClass.WEAK -> 7
            GpuClass.LEGACY -> 3
            GpuClass.UNKNOWN -> 10
        }
        val extras = (if (device.is64Bit) 8 else 0) +
            when {
                device.androidApiLevel >= 31 -> 4
                device.androidApiLevel >= 29 -> 2
                else -> 0
            } - if (device.isLowRamDevice) 6 else 0
        return (ramPoints + corePoints + gpuPoints + extras).coerceIn(0, 100)
    }

    fun classify(device: DeviceProfile): GpuClassification = GpuClassifier.classify(
        rendererName = device.gpuGlRendererName,
        socHint = device.gpuRendererName,
        esVersion = device.gpuGlEsVersion,
        vendor = device.gpuVendor
    )

    /**
     * Build the live profile for [device] running [plan] under [thermalState].
     * The initial scale never exceeds the plan's pinned scale — the slider
     * stays a ceiling — and never drops below the GPU's floor, so weak GPUs
     * start playable while strong GPUs start at full quality.
     */
    fun profile(
        device: DeviceProfile,
        plan: OptimizationPlan,
        thermalState: ThermalState = ThermalState.NOMINAL,
        /** Curated per-SoC prior (see [SocTuningDatabase]); a second ceiling, never a raise. */
        socTuning: SocTuning? = null
    ): AdaptiveProfile {
        val gpu = classify(device)
        val budget = ThermalGovernor.budget(thermalState)
        val thermalCapped = budget.scaleCapPercent?.let { minOf(it, plan.resolutionScalePercent) }
        val initialScale = listOfNotNull(
            plan.resolutionScalePercent,
            gpu.maxRecommendedScalePercent,
            thermalCapped,
            socTuning?.startingScaleCap
        ).min().coerceIn(30, 100)
        // 30, not 35 (1.3.18): the launch GUI plan can legitimately start a weak
        // tier at the 30 % floor, and this card must not claim a 35 % start the
        // session never runs at.
        val minScale = minOf(50, initialScale - 20).coerceAtLeast(30)
        val baseRenderDistance = PotatoMinecraftOptionsTuner.renderDistanceFor(
            plan.tier, device.totalRamMb
        )
        val graceMs = when (plan.tier) {
            PerformanceTier.POTATO, PerformanceTier.LOW -> 30_000L
            PerformanceTier.BALANCED -> 20_000L
            PerformanceTier.HIGH -> 10_000L
        } + if (thermalState.ordinal >= ThermalState.SEVERE.ordinal) 15_000L else 0L
        val description = buildString {
            append("${gpu.summary} · device score ${deviceScore(device)}/100 · ")
            append("start at $initialScale% (ceiling ${plan.resolutionScalePercent}%), ")
            append("DRS floor $minScale%")
            if (budget.scaleCapPercent != null) append(", thermal cap ${budget.scaleCapPercent}%")
            if (socTuning != null) append(", tuned for ${socTuning.socLabel} (${socTuning.gpuLabel})")
            append(".")
        }
        return AdaptiveProfile(
            deviceScore = deviceScore(device),
            gpuClass = gpu.gpuClass,
            gpuSummary = gpu.summary,
            initialScalePercent = initialScale,
            minScalePercent = minScale,
            fpsTarget = budget.fpsTarget,
            renderDistance = (baseRenderDistance - budget.renderDistanceTrim).coerceAtLeast(2),
            enableDynamicResolution = initialScale > 40,
            startupGraceMs = graceMs,
            qualityLadder = DEFAULT_QUALITY_LADDER,
            thermalBudget = budget,
            description = description
        )
    }

    /** First ladder step not already applied — the next sanctioned quality cut. */
    fun nextCut(
        ladder: List<QualityCut> = DEFAULT_QUALITY_LADDER,
        alreadyApplied: Set<QualityCut> = emptySet()
    ): QualityCut? = ladder.firstOrNull { it !in alreadyApplied }
}
