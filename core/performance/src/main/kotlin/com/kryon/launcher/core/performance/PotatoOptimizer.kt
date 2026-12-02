package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.GpuVendor
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend

object PotatoOptimizer {

    fun buildPlan(
        device: DeviceProfile,
        modLoader: ModLoader = ModLoader.FABRIC,
        preferShaders: Boolean = false
    ): OptimizationPlan {
        val tier = when {
            device.totalRamMb <= 3400 || device.cpuCores <= 4 -> PerformanceTier.POTATO
            device.totalRamMb >= 6000 && !preferShaders -> PerformanceTier.BALANCED
            device.totalRamMb >= 6000 && preferShaders -> PerformanceTier.HIGH
            else -> PerformanceTier.BALANCED
        }

        // Leave enough headroom for Android OS + SurfaceFlinger + GPU driver buffers
        val maxSafeHeapMb = when {
            device.totalRamMb <= 2200 -> 768
            device.totalRamMb <= 3400 -> 1024
            device.totalRamMb <= 4400 -> 1536
            device.totalRamMb <= 6400 -> 2048
            else -> 3072
        }.coerceAtMost((device.availableRamMb * 0.72f).toInt().coerceAtLeast(640))

        // Round down to nearest 128 MB step for predictable heap sizing
        val roundedHeapMb = ((maxSafeHeapMb / 128) * 128).coerceAtLeast(640)

        val renderer = when {
            tier == PerformanceTier.POTATO -> RendererBackend.GL4ES
            preferShaders && device.gpuVendor == GpuVendor.ADRENO && device.totalRamMb >= 6000 ->
                RendererBackend.MOBILE_GLUES
            modLoader == ModLoader.FABRIC || modLoader == ModLoader.NEOFORGE ->
                RendererBackend.MOBILE_GLUES
            else -> RendererBackend.GL4ES
        }

        val resolutionScale = when (tier) {
            PerformanceTier.POTATO -> 60
            PerformanceTier.BALANCED -> 80
            PerformanceTier.HIGH -> 100
        }

        val jvmArgs = buildJvmArgs(
            heapMb = roundedHeapMb,
            tier = tier,
            cpuCores = device.cpuCores
        )

        val tips = buildList {
            if (tier == PerformanceTier.POTATO) {
                add("Potato Mode active: heap capped at ${roundedHeapMb} MB so Android won't kill the game.")
                add("Render scale set to $resolutionScale% for smoother frame pacing on ${device.gpuVendor.displayName}.")
                add("Install the 1-Click Potato Boost mod pack (Sodium + FerriteCore + EntityCulling) for 2x–3x FPS.")
            } else {
                add("Heap sized to ${roundedHeapMb} MB with low-pause GC tuning.")
                if (renderer == RendererBackend.MOBILE_GLUES) {
                    add("MobileGlues selected for Sodium & Iris shader compatibility.")
                }
            }
            if (device.gpuVendor == GpuVendor.MALI) {
                add("Mali GPU detected: MobileGlues / GL4ES recommended over Zink for best stability.")
            }
        }

        return OptimizationPlan(
            tier = tier,
            recommendedMaxMemoryMb = roundedHeapMb,
            recommendedRenderer = renderer,
            resolutionScalePercent = resolutionScale,
            enableReducedLauncherAnimations = tier == PerformanceTier.POTATO,
            jvmArgs = jvmArgs,
            tips = tips
        )
    }

    fun buildJvmArgs(
        heapMb: Int,
        tier: PerformanceTier,
        cpuCores: Int
    ): List<String> {
        val initialHeapMb = (heapMb / 2).coerceAtLeast(384)
        val common = mutableListOf(
            "-Xms${initialHeapMb}M",
            "-Xmx${heapMb}M",
            "-XX:+UnlockExperimentalVMOptions",
            "-XX:+DisableExplicitGC",
            "-XX:+AlwaysPreTouch"
        )

        return if (tier == PerformanceTier.POTATO) {
            // Fewer GC worker threads = less CPU contention on budget SoCs
            val gcThreads = (cpuCores / 2).coerceIn(1, 2)
            common + listOf(
                "-XX:+UseG1GC",
                "-XX:ParallelGCThreads=$gcThreads",
                "-XX:ConcGCThreads=1",
                "-XX:G1HeapRegionSize=8M",
                "-XX:MaxGCPauseMillis=35",
                "-XX:G1NewSizePercent=15",
                "-XX:G1ReservePercent=15"
            )
        } else {
            val gcThreads = (cpuCores / 2).coerceIn(2, 4)
            common + listOf(
                "-XX:+UseG1GC",
                "-XX:ParallelGCThreads=$gcThreads",
                "-XX:ConcGCThreads=${(gcThreads / 2).coerceAtLeast(1)}",
                "-XX:G1HeapRegionSize=16M",
                "-XX:MaxGCPauseMillis=50",
                "-XX:G1NewSizePercent=20",
                "-XX:G1ReservePercent=20"
            )
        }
    }
}
