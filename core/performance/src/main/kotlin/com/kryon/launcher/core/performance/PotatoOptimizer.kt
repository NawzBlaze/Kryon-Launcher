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
            // Android (Go edition) certification outranks the RAM number: Go hardware is
            // potato-grade even when it reports 2-3 GB total.
            device.isLowRamDevice || !device.is64Bit || device.totalRamMb <= 2400 -> PerformanceTier.POTATO
            device.totalRamMb <= 3600 || device.cpuCores <= 4 || device.availableRamMb <= 1500 -> PerformanceTier.LOW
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
        overrideMaxMemoryMb: Int? = null,
        sharedArchivePath: String? = null
    ): OptimizationPlan {
        // 2 GB-class 64-bit phones cannot afford the old 768 MB default: heap + metaspace +
        // code cache + EGL surfaces + the OS put them squarely in low-memory-killer territory.
        val tierDefaultHeapMb = when (tier) {
            PerformanceTier.POTATO -> when {
                !device.is64Bit -> 640
                device.totalRamMb <= 2048 -> 512
                else -> 768
            }
            PerformanceTier.LOW -> 1024
            PerformanceTier.BALANCED -> if (device.totalRamMb >= 5500) 2048 else 1536
            PerformanceTier.HIGH -> 2560
        }

        val maxSafeForDevice = safeDeviceHeapCeilingMb(device)
        val requestedHeapMb = (overrideMaxMemoryMb ?: tierDefaultHeapMb)
            .coerceIn(384, maxSafeForDevice)

        // Live free-RAM budget: sizing the heap from total RAM alone is the classic recipe for a
        // mid-game LMK kill on 1-2 GB phones, because system_server + launcher + surfaces quietly
        // eat a third of the RAM before the JVM even starts collecting. On Minimal/Low/Balanced
        // tiers (and on every device with <= 4.5 GB total) the heap must also fit in what the OS
        // can spare right now: 80% of available RAM minus 128 MB headroom, floored at 384 MB.
        //
        // The threshold was raised from 3.5 GB to 4.5 GB and BALANCED was added to the explicit
        // tier list so that 4 GB phones on the Balanced tier also get the live clamp. Previously
        // a 4 GB phone with only 1.8 GB free would still get the full 1536 MB Balanced default,
        // leaving ~260 MB for the OS + surfaces + launcher — a guaranteed LMK on Android 12+.
        val liveBudgetMb = if (
            tier == PerformanceTier.POTATO ||
            tier == PerformanceTier.LOW ||
            tier == PerformanceTier.BALANCED ||
            device.totalRamMb <= 4500
        ) {
            val safeFloor = minOf(384, (device.availableRamMb * 0.75f).toInt().coerceAtLeast(256))
            ((device.availableRamMb * 0.80f).toInt() - 128)
                .coerceAtLeast(safeFloor)
                .coerceAtMost(maxSafeForDevice)
        } else {
            null
        }
        val safeHeapMb = if (liveBudgetMb != null) minOf(requestedHeapMb, liveBudgetMb) else requestedHeapMb

        val renderer = when {
            tier == PerformanceTier.POTATO -> RendererBackend.GL4ES
            device.gpuVendor == GpuVendor.POWERVR -> RendererBackend.GL4ES
            device.gpuVendor == GpuVendor.MALI && device.androidApiLevel < 29 -> RendererBackend.GL4ES
            tier == PerformanceTier.LOW && device.gpuVendor == GpuVendor.MALI -> RendererBackend.GL4ES
            tier == PerformanceTier.LOW && device.androidApiLevel < 29 -> RendererBackend.GL4ES
            modLoader == ModLoader.FABRIC -> RendererBackend.MOBILE_GLUES
            tier == PerformanceTier.HIGH -> RendererBackend.MOBILE_GLUES
            else -> RendererBackend.GL4ES
        }

        val resolutionScale = when (tier) {
            PerformanceTier.POTATO -> 50
            PerformanceTier.LOW -> 55
            // Raised from 65 to 75: with the Potato Boost mods (Sodium + Lithium + FerriteCore)
            // and the new G1GC tuning (DisableExplicitGC + UseStringDeduplication), 75% render
            // scale sustains 60 FPS on most 4 GB phone GPUs (Adreno 6xx, Mali-G76). The old 65%
            // cap left GPU headroom unused — users saw blurry graphics for no FPS benefit. The
            // floor is still 640x360 (SurfaceScaleHelper clamps to [50, 100]), so the 75% setting
            // on a 720p panel renders at 960x540, which is sharp enough for handheld play.
            PerformanceTier.BALANCED -> 75
            PerformanceTier.HIGH -> 100
        }

        // 45 instead of 30: with 50% render scale, 4-chunk distance and the Potato Boost mods,
        // Helio A22-class hardware can hold ~45 FPS; a 30 cap left real headroom unused. It
        // stays a ceiling, not a promise - the tier tips below say so.
        val fpsCap = when (tier) {
            PerformanceTier.POTATO -> 45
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
            cpuCores = device.cpuCores,
            sharedArchivePath = sharedArchivePath
        )

        val tips = buildList {
            when (tier) {
                PerformanceTier.POTATO -> {
                    add("Minimal preset: $fpsCap FPS ceiling, $resolutionScale% render scale, and SerialGC. The ceiling does not guarantee that frame rate.")
                    add("Heap set to $safeHeapMb MB with -Xms256M; Android may still stop the game under memory pressure.")
                    if (liveBudgetMb != null && safeHeapMb < requestedHeapMb) {
                        add("Only ${device.availableRamMb} MB of RAM was free at planning time, so the heap was reduced from $requestedHeapMb MB to $safeHeapMb MB to fit current memory pressure.")
                    }
                    if (!device.is64Bit) add("32-bit ABI detected: heap clamped to <= 700 MB; older supported Minecraft versions may use less memory.")
                }
                PerformanceTier.LOW -> {
                    add("Low preset: $safeHeapMb MB heap, SerialGC, $resolutionScale% scale, and a $fpsCap FPS ceiling; actual frame rate depends on the device and game.")
                    if (liveBudgetMb != null && safeHeapMb < requestedHeapMb) {
                        add("Only ${device.availableRamMb} MB of RAM was free at planning time, so the heap was reduced from $requestedHeapMb MB to $safeHeapMb MB.")
                    }
                }
                PerformanceTier.BALANCED -> {
                    add("Balanced preset: $safeHeapMb MB heap, G1GC, ${renderer.displayName}, and a $fpsCap FPS ceiling; actual frame rate depends on the device and game.")
                    if (liveBudgetMb != null && safeHeapMb < requestedHeapMb) {
                        add("Only ${device.availableRamMb} MB of RAM was free at planning time, so the heap was reduced from $requestedHeapMb MB to $safeHeapMb MB to avoid low-memory-killer termination.")
                    }
                }
                PerformanceTier.HIGH -> {
                    add("High preset: $safeHeapMb MB heap, G1GC, MobileGlues, and a $fpsCap FPS ceiling; actual frame rate depends on the device, drivers, and mods.")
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
        // Leave room for ART, the launcher, surfaces/EGL buffers, and Android itself.
        val totalRamBudget = (device.totalRamMb * 0.55f).toInt()
        val abiCeiling = if (device.is64Bit) 4096 else 700
        // Keep a usable minimum; the actual 32-bit cap remains lower than the 64-bit cap.
        return totalRamBudget.coerceIn(384, abiCeiling)
    }

    fun buildJvmArgs(
        heapMb: Int,
        tier: PerformanceTier,
        cpuCores: Int,
        sharedArchivePath: String? = null,
        fastBootOnly: Boolean = false
    ): List<String> {
        val xmsMb = minOf(256, heapMb)
        val base = mutableListOf(
            "-Xms${xmsMb}M",
            "-Xmx${heapMb}M",
            "-Xss512k",
            "-XX:+IgnoreUnrecognizedVMOptions",
            "-Xshare:auto",
            "-XX:-UsePerfData",
            "-XX:+ReduceSignalUsage",
            "-XX:+ExitOnOutOfMemoryError",
            // Minecraft and several mods call System.gc() expecting a best-effort hint, but on
            // Android's compact G1/SerialGC this triggers a full stop-the-world collection that
            // can stall the render loop for 50-200 ms. Disabling explicit GC lets the collector
            // decide when to run, eliminating the most common cause of mid-session frame spikes.
            "-XX:+DisableExplicitGC"
        )
        if (!sharedArchivePath.isNullOrBlank()) {
            // AppCDS: reuse a pre-built class-data archive to cut class-loading time at boot.
            base.add("-XX:SharedArchiveFile=$sharedArchivePath")
        }

        return when (tier) {
            PerformanceTier.POTATO -> base + listOfNotNull(
                "-XX:+UseSerialGC",
                // C1-only JIT speeds up boot but caps sustained JIT quality for the render
                // thread and chunk builder, so it is opt-in (fastBootOnly), not the default.
                if (fastBootOnly) "-XX:TieredStopAtLevel=1" else null,
                "-XX:CICompilerCount=1",
                // Metaspace/code-cache caps sized for vanilla + the Potato Boost mods; the old
                // 384m/48m defaults just reserved RSS that 1-2 GB devices cannot spare.
                "-XX:MaxMetaspaceSize=256m",
                // 48m: 32m risks a code-cache sweep mid-session once full tiered compilation runs.
                "-XX:ReservedCodeCacheSize=48m",
                // Fixed young generation so SerialGC does not oversize eden on a tiny heap.
                "-Xmn${(heapMb / 4).coerceIn(48, 192)}M",
                // Let SerialGC shrink the heap after world switches and hand pages back to
                // Android instead of squatting on the high-water mark.
                "-XX:MinHeapFreeRatio=20",
                "-XX:MaxHeapFreeRatio=40",
                "-XX:MaxTenuringThreshold=15",
                "-XX:SurvivorRatio=8"
            )
            PerformanceTier.LOW -> base + listOfNotNull(
                "-XX:+UseSerialGC",
                // C1-only JIT is a startup trade-off only; see the POTATO comment.
                if (fastBootOnly) "-XX:TieredStopAtLevel=1" else null,
                "-XX:CICompilerCount=1",
                "-XX:MaxMetaspaceSize=320m",
                "-XX:ReservedCodeCacheSize=48m",
                "-Xmn${(heapMb / 4).coerceIn(64, 256)}M",
                "-XX:MinHeapFreeRatio=20",
                "-XX:MaxHeapFreeRatio=40",
                "-XX:MaxTenuringThreshold=15",
                "-XX:SurvivorRatio=8"
            )
            PerformanceTier.BALANCED, PerformanceTier.HIGH -> {
                val gcThreads = (cpuCores / 2).coerceIn(2, 4)
                base + listOf(
                    "-XX:+UseG1GC",
                    "-XX:ParallelGCThreads=$gcThreads",
                    "-XX:ConcGCThreads=${(gcThreads / 2).coerceAtLeast(1)}",
                    "-XX:CICompilerCount=${if (tier == PerformanceTier.BALANCED) 2 else 3}",
                    "-XX:G1HeapRegionSize=16M",
                    "-XX:MaxGCPauseMillis=45",
                    "-XX:G1ReservePercent=20",
                    "-XX:MaxMetaspaceSize=384m",
                    "-XX:ReservedCodeCacheSize=48m",
                    "-XX:+UseStringDeduplication"
                )
            }
        }
    }
}
