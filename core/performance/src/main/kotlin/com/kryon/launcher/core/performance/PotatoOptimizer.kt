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

        // MobileGlues runs Minecraft's desktop OpenGL on top of the *host* OpenGL ES driver:
        // upstream documents "host OpenGL ES 3.x (best on 3.2, minimum 3.0)". GL4ES needs GLES 2.0.
        // Selecting MobileGlues on a GLES < 3.0 device originally surfaced as an opaque driver
        // crash inside the game. Unknown capability must not be assumed to be 3.x.
        val glesMajor = device.glesMajor
        val supportsMobileGlues = glesMajor >= 3
        val renderer = when {
            tier == PerformanceTier.POTATO -> RendererBackend.GL4ES
            tier == PerformanceTier.LOW && device.androidApiLevel < 29 -> RendererBackend.GL4ES
            !supportsMobileGlues -> RendererBackend.GL4ES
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
                    add("Minimal preset: $fpsCap FPS ceiling, $resolutionScale% render scale, and SerialGC. The ceiling does not guarantee that frame rate.")
                    add("Heap set to $safeHeapMb MB with -Xms256M; Android may still stop the game under memory pressure.")
                    if (!device.is64Bit) add("32-bit ABI detected: heap clamped to <= 700 MB; older supported Minecraft versions may use less memory.")
                }
                PerformanceTier.LOW -> {
                    add("Low preset: $safeHeapMb MB heap, SerialGC, $resolutionScale% scale, and a $fpsCap FPS ceiling; actual frame rate depends on the device and game.")
                }
                PerformanceTier.BALANCED -> {
                    add("Balanced preset: $safeHeapMb MB heap, G1GC, ${renderer.displayName}, and a $fpsCap FPS ceiling; actual frame rate depends on the device and game.")
                }
                PerformanceTier.HIGH -> {
                    add("High preset: $safeHeapMb MB heap, G1GC, MobileGlues, and a $fpsCap FPS ceiling; actual frame rate depends on the device, drivers, and mods.")
                }
            }
            if (device.gpuVendor == GpuVendor.MALI) {
                add("Mali GPU detected: ${renderer.displayName} selected; test stability on your driver.")
            }
            if (!supportsMobileGlues && (modLoader == ModLoader.FABRIC || tier == PerformanceTier.HIGH)) {
                val detected = device.glesVersion.ifBlank { "unknown" }
                add(
                    "GL4ES selected because MobileGlues needs OpenGL ES 3.0 or newer and this device " +
                        "reported GLES $detected. To enable Sodium or shaders, check for a driver update."
                )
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

    /**
     * Highest `-Xmx` this device should ever be given.
     *
     * `-Xmx` is a reservation ceiling, not an allocation: the JVM reserves address space and only
     * commits pages as the heap grows, and on a phone most of what it commits is file-backed
     * (classes, resources) and therefore reclaimable under pressure. That is why the total-RAM
     * fraction stays the primary signal - a fixed fraction of physical RAM is exactly how much the
     * VM may ever take from the system, and it can be committed gradually.
     *
     * What total RAM alone ignores is the *floor*: on a device that has already handed most of its
     * memory to other apps, reserving 3.4 GB for the game is a promise that cannot be kept, and the
     * symptom is the game being killed mid-world rather than a clean refusal. So the ceiling is also
     * held to a fraction of what Android currently reports as available. The availability term is
     * deliberately generous (0.95): `availMem` includes reclaimable page cache, it is quantised by
     * the kernel, and it moves while the user watches the screen. It is a guard rail against wild
     * over-commitment on a loaded device, not the primary model.
     *
     * The ceiling never *raises* what a tier asks for; [buildPlanForTier] still picks the tier heap
     * and merely clamps it to this value.
     */
    fun safeDeviceHeapCeilingMb(device: DeviceProfile): Int {
        // Leave room for ART, the launcher, surfaces/EGL buffers, and Android itself.
        val totalRamBudget = (device.totalRamMb * 0.55f).toInt()
        val abiCeiling = if (device.is64Bit) 4096 else 700

        // Guard against an implausible/zeroed availability reading: only apply the headroom rule
        // when the value is believable, otherwise fall back to the total-RAM model alone. A device
        // reporting 0 MB available would otherwise be clamped to the floor.
        val headroomBudget = if (device.availableRamMb > 0) {
            (device.availableRamMb * 0.95f).toInt()
        } else {
            Int.MAX_VALUE
        }

        // Keep a usable minimum; the actual 32-bit cap remains lower than the 64-bit cap.
        return minOf(totalRamBudget, abiCeiling, headroomBudget).coerceIn(384, abiCeiling)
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
                    "-XX:G1ReservePercent=20"
                )
            }
        }
    }
}
