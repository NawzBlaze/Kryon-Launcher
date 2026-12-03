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
            !device.is64Bit || device.totalRamMb <= 2400 -> PerformanceTier.POTATO
            device.totalRamMb <= 3600 || device.cpuCores <= 4 -> PerformanceTier.LOW
            device.totalRamMb >= 7500 && preferShaders -> PerformanceTier.HIGH
            else -> PerformanceTier.BALANCED
        }
        return buildPlanForTier(
            device = device,
            tier = tier,
            modLoader = modLoader
        )
    }

    /**
     * Builds a complete, internally consistent [OptimizationPlan] for the requested [tier],
     * optionally honoring a user/instance memory cap while clamping safely for 32-bit and low-RAM devices.
     */
    fun buildPlanForTier(
        device: DeviceProfile,
        tier: PerformanceTier,
        modLoader: ModLoader = ModLoader.FABRIC,
        overrideMaxMemoryMb: Int? = null
    ): OptimizationPlan {
        val tierDefaultHeapMb = when (tier) {
            PerformanceTier.POTATO -> if (!device.is64Bit) 640 else 768
            PerformanceTier.LOW -> 1024
            PerformanceTier.BALANCED -> if (device.totalRamMb >= 5500) 2048 else 1536
            PerformanceTier.HIGH -> 2560
        }

        val maxSafeForDevice = safeDeviceHeapCeilingMb(device)
        val safeHeapMb = (overrideMaxMemoryMb ?: tierDefaultHeapMb)
            .coerceIn(384, maxSafeForDevice)

        val renderer = when {
            tier == PerformanceTier.POTATO -> RendererBackend.GL4ES
            tier == PerformanceTier.LOW && device.androidApiLevel < 29 -> RendererBackend.GL4ES
            modLoader == ModLoader.FABRIC -> RendererBackend.MOBILE_GLUES
            tier == PerformanceTier.HIGH -> RendererBackend.MOBILE_GLUES
            else -> RendererBackend.GL4ES
        }

        val resolutionScale = when (tier) {
            PerformanceTier.POTATO -> 50
            PerformanceTier.LOW -> 75
            PerformanceTier.BALANCED -> 100
            PerformanceTier.HIGH -> 100
        }

        val fpsCap = when (tier) {
            PerformanceTier.POTATO -> 30
            PerformanceTier.LOW -> 60
            PerformanceTier.BALANCED -> 60
            PerformanceTier.HIGH -> 120
        }

        val suggestedMc = when (tier) {
            PerformanceTier.POTATO -> "1.16.5"
            PerformanceTier.LOW -> "1.20.1"
            PerformanceTier.BALANCED -> "1.21.1"
            PerformanceTier.HIGH -> "1.21.4"
        }

        val jvmArgs = buildJvmArgs(
            heapMb = safeHeapMb,
            tier = tier,
            cpuCores = device.cpuCores
        )

        val tips = buildList {
            when (tier) {
                PerformanceTier.POTATO -> {
                    add("Potato Preset: $fpsCap FPS cap + $resolutionScale% render scale + SerialGC.")
                    add("Heap set to $safeHeapMb MB with -Xms256M to avoid Android Low Memory Killer.")
                    if (!device.is64Bit) add("32-bit ABI detected: heap clamped to <= 700 MB; MC 1.16.5 + GL4ES recommended.")
                }
                PerformanceTier.LOW -> {
                    add("Low-End Preset: $safeHeapMb MB heap with SerialGC + $resolutionScale% scale (up to $fpsCap FPS cap).")
                }
                PerformanceTier.BALANCED -> {
                    add("Balanced Preset: $safeHeapMb MB heap with G1GC + ${renderer.displayName} (up to $fpsCap FPS cap).")
                }
                PerformanceTier.HIGH -> {
                    add("High Preset: $safeHeapMb MB heap with G1GC + MobileGlues (up to $fpsCap FPS cap; actual FPS depends on GPU/mods).")
                }
            }
            if (device.gpuVendor == GpuVendor.MALI) {
                add("Mali GPU detected: ${renderer.displayName} selected; test stability on your driver.")
            }
        }

        return OptimizationPlan(
            tier = tier,
            suggestedMcVersion = suggestedMc,
            recommendedMaxMemoryMb = safeHeapMb,
            recommendedRenderer = renderer,
            resolutionScalePercent = resolutionScale,
            targetFpsCap = fpsCap,
            enableReducedLauncherAnimations = tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW,
            jvmArgs = jvmArgs,
            tips = tips
        )
    }

    fun safeDeviceHeapCeilingMb(device: DeviceProfile): Int {
        if (!device.is64Bit) return 700
        // Leave headroom for ART, surface/EGL buffers, and Android OS
        val halfRam = (device.totalRamMb * 0.55f).toInt()
        return halfRam.coerceIn(768, 4096)
    }

    fun buildJvmArgs(
        heapMb: Int,
        tier: PerformanceTier,
        cpuCores: Int
    ): List<String> {
        val xmsMb = minOf(256, heapMb)
        val base = mutableListOf(
            "-Xms${xmsMb}M",
            "-Xmx${heapMb}M",
            "-Xss512k",
            "-XX:MaxMetaspaceSize=384m",
            "-XX:ReservedCodeCacheSize=48m",
            "-XX:-UsePerfData",
            "-XX:+ReduceSignalUsage",
            "-XX:+ExitOnOutOfMemoryError"
        )

        return when (tier) {
            PerformanceTier.POTATO -> base + listOf(
                "-XX:+UseSerialGC",
                "-XX:TieredStopAtLevel=1"
            )
            PerformanceTier.LOW -> base + listOf(
                "-XX:+UseSerialGC"
            )
            PerformanceTier.BALANCED, PerformanceTier.HIGH -> {
                val gcThreads = (cpuCores / 2).coerceIn(2, 4)
                base + listOf(
                    "-XX:+UseG1GC",
                    "-XX:ParallelGCThreads=$gcThreads",
                    "-XX:ConcGCThreads=${(gcThreads / 2).coerceAtLeast(1)}",
                    "-XX:G1HeapRegionSize=16M",
                    "-XX:MaxGCPauseMillis=45",
                    "-XX:G1NewSizePercent=20",
                    "-XX:G1ReservePercent=20"
                )
            }
        }
    }
}
