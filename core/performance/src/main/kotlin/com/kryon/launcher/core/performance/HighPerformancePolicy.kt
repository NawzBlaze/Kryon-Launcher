package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.PerformanceTier

/**
 * Shared decision for the High graphics profile.
 *
 * The base RAM/core/SoC verdict comes from [PotatoOptimizer], so this policy does not
 * introduce a second, arbitrary RAM cutoff. The GPU verdict comes from [GpuClassifier],
 * with [SocTuningDatabase] as a fallback for SoC-only flagship hints. Performance/flagship
 * GPUs or curated high-end SoC signals can pass. Unknown hardware and measured GLES
 * 3.0/3.1 stacks keep the warning. This is a static
 * hardware heuristic, not a benchmark or a promise that High will be smooth.
 */
object HighPerformancePolicy {

    /** True when selecting High should show the Balanced-first warning dialog. */
    fun shouldShowHighWarning(device: DeviceProfile?): Boolean = !isHighEndCapable(device)

    /** Whether the existing hardware signals are strong enough to skip the warning. */
    fun isHighEndCapable(device: DeviceProfile?): Boolean {
        if (device == null || device.androidApiLevel < 29) return false
        if (PotatoOptimizer.baseTierFor(device) != PerformanceTier.BALANCED) return false
        if (device.gpuGlEsVersion in 1..31) return false

        val gpu = GpuClassifier.classify(
            rendererName = device.gpuGlRendererName,
            socHint = device.gpuRendererName,
            esVersion = device.gpuGlEsVersion,
            vendor = device.gpuVendor
        )
        val capableClass = gpu.gpuClass == GpuClass.STRONG || gpu.gpuClass == GpuClass.FLAGSHIP
        // A real GL renderer is stronger evidence than a marketing SoC name. Only
        // when that renderer is unavailable may the curated SoC database supply a
        // high-end fallback (for example, a Snapdragon 8 Gen 2 board hint).
        val capableSoc = device.gpuGlRendererName.isBlank() &&
            SocTuningDatabase.lookup(device.gpuRendererName, device.gpuGlRendererName)
                ?.startingScaleCap?.let { it >= 85 } == true
        // STRONG has an 85% ceiling and FLAGSHIP 100%. Measured GLES 3.0/3.1
        // stacks were rejected above; with no completed probe, either existing
        // classifier can still provide the hardware signal.
        return (capableClass && gpu.maxRecommendedScalePercent >= 85) || capableSoc
    }
}
