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
        preferShaders: Boolean = false,
        instanceVersion: String? = null
    ): OptimizationPlan {
        val tier = when {
            // Android (Go edition) certification outranks the RAM number: Go hardware is
            // potato-grade even when it reports 2-3 GB total.
            device.isLowRamDevice || !device.is64Bit || device.totalRamMb <= 2400 -> PerformanceTier.POTATO
            // Entry-level silicon with plenty of RAM is still CPU/GPU-bound: field reports
            // show6 GB Adreno610-class phones (Vivo V2031 etc.) stranded on Balanced at
            // ~26 FPS while the same devices hit 60+ on lighter presets. RAM alone cannot
            // see the GPU — the curated SoC token list can.
            isEntryLevelSoc(device.gpuRendererName) -> PerformanceTier.LOW
            device.totalRamMb <= 3600 || device.cpuCores <= 4 || (device.totalRamMb <= 4200 && device.availableRamMb <= 1100) -> PerformanceTier.LOW
            device.totalRamMb >= 7500 && preferShaders -> PerformanceTier.HIGH
            else -> PerformanceTier.BALANCED
        }
        return buildPlanForTier(
            device = device,
            tier = tier,
            modLoader = modLoader,
            instanceVersion = instanceVersion
        )
    }

    /**
     * Builds a complete, internally consistent [OptimizationPlan] for the requested [tier],
     * optionally honoring a user/instance memory cap while clamping safely for 32-bit and low-RAM devices.
     *
     * When [instanceVersion] is given, the plan's heap is raised toward that version's
     * [com.kryon.launcher.core.model.MinecraftVersion.recommendedHeapFloorMb] — but never
     * past the live free-RAM budget or the device ceiling. Modern Minecraft on a stock
     * Potato 512-768 MB heap dies before the world loads; the floor only ever helps when
     * the device can actually spare the memory.
     */
    /**
     * Curated entry-level SoC tokens matched against [DeviceProfile.gpuRendererName]
     * (which holds the SoC hint — SOC_MODEL + HARDWARE + BOARD — not a GL string).
     * Covers Qualcomm SM4xx/SM6115-6225 + board codenames (atoll/trinket/bengal),
     * MediaTek Helio P/G and old MT67xx, Unisoc, entry Exynos/Kirin, and the
     * weakest Mali-G5x tokens. Deliberately conservative: mid/strong chips
     * (SM6150+, Dimensity MT68xx/69xx, Helio G9x) must keep their Balanced plan.
     */
    internal fun isEntryLevelSoc(hint: String): Boolean {
        if (hint.isBlank()) return false
        val h = hint.lowercase()
        return ENTRY_SOC_TOKENS.any { it in h }
    }

    private val ENTRY_SOC_TOKENS = listOf(
        // Qualcomm entry SoCs and their board codenames (Adreno 610/619 class)
        "sm4250", "sm4290", "sm4350", "sm4375", "sm4150",
        "sm6115", "sm6125", "sm6225",
        "msm8937", "msm8940", "msm8953", "sdm4",
        "atoll", "trinket", "bengal",
        // MediaTek Helio P/G entry + old MT67xx (Mali-G51/G52 entry class)
        "mt6735", "mt6737", "mt6739", "mt6750", "mt6753", "mt6757",
        "mt6761", "mt6762", "mt6765", "mt6768", "mt6769", "mt6771",
        // Unisoc entry platforms
        "sc9863a", "sc9832e", "ums31", "ums63", "ums71", "ums89", "ums96",
        // Samsung entry Exynos, HiSilicon entry Kirin
        "exynos7870", "exynos7880", "exynos7904", "exynos850",
        "kirin659", "kirin710",
        // Weakest Mali GPU tokens (when a GL-style string leaks into the hint)
        "mali-g51", "mali-g52"
    )

    fun buildPlanForTier(
        device: DeviceProfile,
        tier: PerformanceTier,
        modLoader: ModLoader = ModLoader.FABRIC,
        overrideMaxMemoryMb: Int? = null,
        instanceVersion: String? = null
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

        // Renderer first: the live budget below needs the native-memory reserve
        // (P0-C 7.3) — driver memory for Zink/MobileGlues/gl4es lives OUTSIDE the
        // JVM heap and can trigger LMKD kills if the heap eats all free RAM.
        val renderer = when {
            // Android Go certification is the strongest weak-GPU signal — keep the
            // proven compatibility wrapper on those devices.
            device.isLowRamDevice -> RendererBackend.GL4ES
            // Old GLES2-era stacks (pre-Android 10) and 32-bit processes can't run
            // the core-profile backends reliably (32-bit packs also lack the modern
            // libraries) — keep the compatibility wrapper there too.
            device.androidApiLevel < 29 -> RendererBackend.GL4ES
            !device.is64Bit -> RendererBackend.GL4ES
            // Mali on the weak tiers: GL4ES has well-known Mali quirks and MobileGlues
            // costs more than it wins below Balanced. NG-GL4ES reports GL 3.1 over the
            // GPU's native GLES 3.1 (P0-A renderer matrix: Mali potato/low → NG-GL4ES).
            device.gpuVendor == GpuVendor.MALI &&
                (tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW) ->
                RendererBackend.NG_GL4ES
            device.gpuVendor == GpuVendor.POWERVR -> RendererBackend.GL4ES
            // Everything modern gets MobileGlues: GL4ES emulates GL 1.2 on top of
            // GLES and costs 30-50% frame time on current Minecraft. Routing
            // non-Fabric tiers through GL4ES made Balanced bench BELOW High
            // (High forced MobileGlues while Balanced fell into GL4ES).
            else -> RendererBackend.MOBILE_GLUES
        }

        // P0-C 7.3: per-renderer native reserve, subtracted from the live budget
        // before -Xmx is computed (Zink's Mesa/Vulkan stack is the heaviest).
        val nativeReserveMb = when (renderer) {
            RendererBackend.ZINK -> 256
            RendererBackend.MOBILE_GLUES -> 128
            else -> 64 // GL4ES / NG-GL4ES / AUTO — gl4es-class wrappers
        }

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
            // P0-C 7.3: -128 launcher/surface headroom, then the renderer's native
            // reserve so driver memory cannot LMK-kill the game mid-session.
            ((device.availableRamMb * 0.80f).toInt() - 128 - nativeReserveMb)
                .coerceAtLeast(safeFloor)
                .coerceAtMost(maxSafeForDevice)
        } else {
            null
        }
        val safeHeapMb = if (liveBudgetMb != null) minOf(requestedHeapMb, liveBudgetMb) else requestedHeapMb

        // Version heap floor: modern worlds need real headroom (1.16+ chunk systems,
        // 1.18+ worldgen caches). Raise a tiny tier/override heap toward the floor, but
        // never past the live budget or the device ceiling — a busy or 32-bit device
        // keeps exactly the heap it can afford.
        val heapFloorMb = instanceVersion
            ?.let { ver -> com.kryon.launcher.core.model.MinecraftVersion.parseOrNull(ver) }
            ?.recommendedHeapFloorMb
            ?: 0
        val finalHeapMb = if (heapFloorMb > 0) {
            val capMb = if (liveBudgetMb != null) minOf(liveBudgetMb, maxSafeForDevice) else maxSafeForDevice
            minOf(maxOf(safeHeapMb, heapFloorMb), capMb)
        } else {
            safeHeapMb
        }

        val resolutionScale = when (tier) {
            // G4 (quality first): the old 50% raw downscale + forced coarse mips
            // was visibly blurry ("fake clarity"). Potato now renders at 75% and
            // MobileGlues sharp-upscales via FSR1 — native-quality textures, most
            // of the fill-rate win kept.
            PerformanceTier.POTATO -> 75
            PerformanceTier.LOW -> 55
            // 65% renders ~720p on 1080p phones, giving mid-end mobile GPUs much higher FPS
            // and thermal stability than 75% while keeping UI & blocks crisp.
            PerformanceTier.BALANCED -> 65
            PerformanceTier.HIGH -> 100
        }

        // 260 = no practical cap (was 60/60/60/120). MC renders whatever the GPU
        // can do; the ceiling only guards battery/thermal, and any current SoC hits
        // its own long before 260. Never go back to a 60 launcher cap — it capped
        // mid-end phones (e.g. a Vivo V2031 in Potato) well below their real peak.
        val fpsCap = 260

        val suggestedMc = when (tier) {
            PerformanceTier.POTATO -> "1.16.5"
            PerformanceTier.LOW -> "1.20.1"
            PerformanceTier.BALANCED -> "1.21.1"
            PerformanceTier.HIGH -> "1.21.4"
        }

        val jvmArgs = buildJvmArgs(
            heapMb = finalHeapMb,
            tier = tier,
            cpuCores = device.cpuCores,
            is64Bit = device.is64Bit,
            totalRamMb = device.totalRamMb
        )

        // Same predicate as buildJvmArgs: big-enough heaps on 64-bit get G1
        // (short young pauses), tiny/32-bit heaps keep Serial. Keep in sync.
        val gcName = if (!device.is64Bit || finalHeapMb <= 1024) "SerialGC" else "G1GC"

        val tips = buildList {
            when (tier) {
                PerformanceTier.POTATO -> {
                    add("Minimal preset: $fpsCap FPS ceiling, $resolutionScale% render scale, and $gcName. The ceiling does not guarantee that frame rate.")
                    add("Heap set to $finalHeapMb MB (fixed start = max, no resize churn); Android may still stop the game under memory pressure.")
                    if (liveBudgetMb != null && safeHeapMb < requestedHeapMb) {
                        add("Only ${device.availableRamMb} MB of RAM was free at planning time, so the heap was reduced from $requestedHeapMb MB to $safeHeapMb MB to fit current memory pressure.")
                    }
                    if (!device.is64Bit) add("32-bit ABI detected: heap clamped to <= 700 MB; older supported Minecraft versions may use less memory.")
                }
                PerformanceTier.LOW -> {
                    add("Low preset: $finalHeapMb MB heap, $gcName, $resolutionScale% scale, and a $fpsCap FPS ceiling; actual frame rate depends on the device and game.")
                    if (liveBudgetMb != null && safeHeapMb < requestedHeapMb) {
                        add("Only ${device.availableRamMb} MB of RAM was free at planning time, so the heap was reduced from $requestedHeapMb MB to $safeHeapMb MB.")
                    }
                }
                PerformanceTier.BALANCED -> {
                    add("Balanced preset: $finalHeapMb MB heap, G1GC, ${renderer.displayName}, and a $fpsCap FPS ceiling; actual frame rate depends on the device and game.")
                    if (liveBudgetMb != null && safeHeapMb < requestedHeapMb) {
                        add("Only ${device.availableRamMb} MB of RAM was free at planning time, so the heap was reduced from $requestedHeapMb MB to $safeHeapMb MB to avoid low-memory-killer termination.")
                    }
                }
                PerformanceTier.HIGH -> {
                    add("High preset: $finalHeapMb MB heap, G1GC, MobileGlues, and a $fpsCap FPS ceiling; actual frame rate depends on the device, drivers, and mods.")
                }
            }
            if (device.gpuVendor == GpuVendor.MALI) {
                add("Mali GPU detected: ${renderer.displayName} selected; test stability on your driver.")
            }
        }

        return OptimizationPlan(
            tier = tier,
            suggestedMcVersion = suggestedMc,
            recommendedMaxMemoryMb = finalHeapMb,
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
        // P0-C 7.3: 3584 MB cap — heaps past ~3.5 GB on Android trade nothing for
        // LMK risk (the report's [768M, 3584M] clamp ceiling).
        val abiCeiling = if (device.is64Bit) 3584 else 700
        // Keep a usable minimum; the actual 32-bit cap remains lower than the 64-bit cap.
        return totalRamBudget.coerceIn(384, abiCeiling)
    }

    fun buildJvmArgs(
        heapMb: Int,
        tier: PerformanceTier,
        cpuCores: Int,
        is64Bit: Boolean = true,
        totalRamMb: Int? = null
    ): List<String> {
        // Fixed heap: Xms == Xmx. The old256 MB floor + eager shrink ratios
        // (MinHeapFreeRatio=20/MaxHeapFreeRatio=40 on Potato/Low) created a
        // shrink→grow thrash: SerialGC shrank the heap after quiet moments,
        // then walking into new chunks forced an expansion, and heap expansion
        // under allocation pressure costs a stop-the-world full GC — the field
        // report's "FPS drops from 40 to 2 for 1-2 s while moving" hitch. With
        // Xms=Xmx and no AlwaysPreTouch only address space is reserved (pages
        // are touched lazily), so boot cost stays ~zero and the heap never
        // churns: young collections only, until the live set genuinely fills.
        val xmsMb = heapMb
        val base = mutableListOf(
            "-Xms${xmsMb}M",
            "-Xmx${heapMb}M",
            "-Xss512k",
            "-XX:+IgnoreUnrecognizedVMOptions",
            "-Xshare:auto",
            "-XX:-UsePerfData",
            "-XX:+ReduceSignalUsage",
            "-XX:+ExitOnOutOfMemoryError",
            "-XX:+UseFastUnorderedAccesses",
            // Minecraft and several mods call System.gc() expecting a best-effort hint, but on
            // Android's compact G1/SerialGC this triggers a full stop-the-world collection that
            // can stall the render loop for 50-200 ms. Disabling explicit GC lets the collector
            // decide when to run, eliminating the most common cause of mid-session frame spikes.
            "-XX:+DisableExplicitGC"
        )

        // GC by HEAP SIZE, not by tier. SerialGC's young collection copies the
        // whole eden — with the fixed1.4-2 GB heap that modern Minecraft needs
        // (v0.7.15 Xms=Xmx), every allocation burst while walking becomes a
        // 300-800 ms stop-the-world copy: the field report's "40 → 2 FPS for
        // 1-2 s every few seconds". G1 pauses scale with the LIVE young set
        // (mostly dead objects → tiny), so the same burst costs 10-30 ms.
        // This is also why Balanced felt steadier on the same phone: it always
        // ran G1, while Potato/Low forced Serial. Pojav/Zalith ship G1 too.
        // Serial stays where it wins: 32-bit ABIs and tiny (≤1 GB) heaps, where
        // G1's bookkeeping costs more than it saves.
        val leanGc = !is64Bit || heapMb <= 1024
        fun g1LeanArgs(): List<String> {
            val gcThreads = (cpuCores / 2).coerceIn(2, 4)
            return listOf(
                "-XX:+UseG1GC",
                "-XX:+ParallelRefProcEnabled",
                "-XX:ParallelGCThreads=$gcThreads",
                "-XX:ConcGCThreads=${(gcThreads / 2).coerceAtLeast(1)}",
                "-XX:MaxGCPauseMillis=35",
                "-XX:G1HeapRegionSize=16M",
                "-XX:G1ReservePercent=20",
                "-XX:InitiatingHeapOccupancyPercent=35",
                // Floor the young generation at 10% (default 5%): at a fixed
                // 1.4-2 GB heap that is a ~70 MB eden, which turns the first
                // minutes of chunk generation into a young-GC storm until G1
                // adapts to the pause target — the "start janky, settles later"
                // curve.10% gives the warmup phase room; G1 still sizes within
                // MaxGCPauseMillis afterwards.
                "-XX:G1NewSizePercent=10",
                "-XX:+UseStringDeduplication"
            )
        }

        return when (tier) {
            PerformanceTier.POTATO -> base + buildList {
                if (leanGc) add("-XX:+UseSerialGC") else addAll(g1LeanArgs())
                // C1-only JIT and a single compiler thread: on 1-2 GB / 32-bit SoCs the C2 compiler
                // threads compete with the render loop exactly during startup world generation.
                // Gated to ≤2.6 GB RAM: a 4 GB phone forced into Potato keeps full tiered JIT —
                // C1-only there showed up as "Potato can't hold 60 FPS" on mid-range SoCs.
                if (totalRamMb == null || totalRamMb <= 2600) {
                    add("-XX:TieredStopAtLevel=1")
                    add("-XX:CICompilerCount=1")
                    add("-XX:ReservedCodeCacheSize=32m")
                } else {
                    // Full tiered on 4GB+ potato (field report: "17 FPS at the
                    // start, only settles at ~30 after minutes"): shorten the
                    // warmup window — Tier3 compiles at2000 (the same value
                    // Balanced/High ship) instead of the default5000, a third
                    // compiler thread finishes hot loops sooner, and the code
                    // cache grows to48m so full-tiered C2 never saturates it
                    // mid-session (a full cache sweeps and recompiles = dips).
                    add("-XX:Tier3CompileThreshold=2000")
                    add("-XX:CICompilerCount=3")
                    add("-XX:ReservedCodeCacheSize=48m")
                }
                add("-XX:MaxMetaspaceSize=256m")
                add("-XX:MaxTenuringThreshold=15")
                add("-XX:SurvivorRatio=8")
            }
            PerformanceTier.LOW -> {
                val lowBase = if (leanGc) {
                    listOf(
                        "-XX:+UseSerialGC",
                        "-XX:MaxMetaspaceSize=320m",
                        "-XX:ReservedCodeCacheSize=48m",
                        "-XX:MaxTenuringThreshold=15",
                        "-XX:SurvivorRatio=8"
                    )
                } else {
                    g1LeanArgs() + listOf(
                        "-XX:MaxMetaspaceSize=320m",
                        "-XX:ReservedCodeCacheSize=48m"
                    )
                }
                if (is64Bit && cpuCores >= 4) {
                    // Allow C2 JIT on 64-bit 4+ core devices so chunk meshing and
                    // ticks run at full speed; Tier3 at2000 (same as Balanced)
                    // shortens the slow warmup minutes.
                    base + lowBase + listOf("-XX:CICompilerCount=2", "-XX:Tier3CompileThreshold=2000")
                } else {
                    base + lowBase + listOf("-XX:TieredStopAtLevel=1", "-XX:CICompilerCount=1")
                }
            }
            PerformanceTier.BALANCED, PerformanceTier.HIGH -> {
                val gcThreads = (cpuCores / 2).coerceIn(2, 4)
                base + listOf(
                    "-XX:+UseG1GC",
                    "-XX:+ParallelRefProcEnabled",
                    "-XX:ParallelGCThreads=$gcThreads",
                    "-XX:ConcGCThreads=${(gcThreads / 2).coerceAtLeast(1)}",
                    "-XX:MaxGCPauseMillis=35",
                    "-XX:G1HeapRegionSize=16M",
                    "-XX:G1ReservePercent=20",
                    "-XX:InitiatingHeapOccupancyPercent=35",
                    "-XX:+UseStringDeduplication",
                    // Defer heavy C2 JIT compilation until hot loops are established so
                    // Minecraft's DataFixerUpper & classloading boot much faster on mobile CPUs.
                    "-XX:Tier3CompileThreshold=2000",
                    "-XX:Tier4InvocationThreshold=10000",
                    "-XX:CICompilerCount=${if (tier == PerformanceTier.BALANCED) 2 else 3}",
                    "-XX:MaxMetaspaceSize=384m",
                    "-XX:ReservedCodeCacheSize=48m"
                )
            }
        }
    }
}
