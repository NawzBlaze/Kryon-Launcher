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

        // Base heap on totalMem (not transient availMem), clamped safely for 32-bit address space
        var safeHeapMb = when (tier) {
            PerformanceTier.POTATO -> if (!device.is64Bit) 640 else 768
            PerformanceTier.LOW -> 1024
            PerformanceTier.BALANCED -> if (device.totalRamMb >= 5500) 2048 else 1536
            PerformanceTier.HIGH -> 2560
        }
        if (!device.is64Bit) {
            safeHeapMb = safeHeapMb.coerceAtMost(700)
        }

        val renderer = when {
            tier == PerformanceTier.POTATO -> RendererBackend.GL4ES
            tier == PerformanceTier.LOW && device.androidApiLevel < 29 -> RendererBackend.GL4ES
            modLoader == ModLoader.FABRIC -> RendererBackend.MOBILE_GLUES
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
                    add("Potato Mode: 30 FPS thermal cap + 50% scale keeps budget phones smooth without throttling.")
                    add("Heap capped at ${safeHeapMb} MB with SerialGC & -Xms256M so Android won't kill the game.")
                    if (!device.is64Bit) add("32-bit OS detected: MC 1.16.5 + GL4ES strongly recommended.")
                }
                PerformanceTier.LOW -> {
                    add("Low-End Mode: ${safeHeapMb} MB heap with SerialGC + 75% scale for steady 60 FPS.")
                }
                PerformanceTier.BALANCED -> {
                    add("Balanced Mode: ${safeHeapMb} MB heap + MobileGlues for Sodium & smooth 60 FPS.")
                }
                PerformanceTier.HIGH -> {
                    add("High Mode: ${safeHeapMb} MB heap + MobileGlues shader-ready setup.")
                }
            }
            if (device.gpuVendor == GpuVendor.MALI) {
                add("Mali GPU tuned: MobileGlues / GL4ES selected for maximum stability.")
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

    fun buildJvmArgs(
        heapMb: Int,
        tier: PerformanceTier,
        cpuCores: Int
    ): List<String> {
        val base = mutableListOf(
            "-Xms256M",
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
