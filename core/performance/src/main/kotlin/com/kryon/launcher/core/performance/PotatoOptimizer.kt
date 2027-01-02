package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.GpuVendor
import com.kryon.launcher.core.model.InstanceSettings
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend

object PotatoOptimizer {

    /**
     * The legacy 40% rung used as a GUI-size reference for weak-tier profiles.
     * This is an interface benchmark, independent of Potato's 30% throughput scale.
     */
    const val POTATO_REFERENCE_SCALE_PERCENT = 40

    /**
     * Supported builds to fall back to, newest first, when the tier's preferred
     * version needs more heap than this device can actually be given.
     *
     * Every entry is 1.13+ (LWJGL 3, the only path the engine pack ships) and the
     * ladder stops at 1.16.5: the oldest line with a real optimization story
     * (Sodium/Fabric support) and the community standard for low-end phones.
     * Recommending anything older would trade "this may be tight" for "there are
     * no performance mods for it".
     */
    private val VERSION_LADDER = listOf(
        "1.21.1", "1.20.4", "1.20.1", "1.19.4", "1.18.2", "1.16.5"
    )

    /**
     * How much of a version's memory floor this plan must be able to meet before
     * that version is worth recommending.
     *
     * Deliberately the same 0.65 that `LaunchViability` uses to refuse a launch:
     * a suggestion must never be something the launcher's own memory verdict will
     * veto. A strict `floor <= heap` rule would downgrade a healthy 4 GB phone
     * (1382 MB planned vs. 1.21.4's 1400 MB floor) for a rounding error.
     */
    private const val VERSION_FIT_RATIO = 0.65f

    fun buildPlan(
        device: DeviceProfile,
        modLoader: ModLoader = ModLoader.FABRIC,
        preferShaders: Boolean = false,
        instanceVersion: String? = null
    ): OptimizationPlan {
        val baseTier = baseTierFor(device)
        val tier = when {
            baseTier != PerformanceTier.BALANCED -> baseTier
            // High is a hardware workload, not a RAM-only reward. Reuse the same
            // base-tier and GPU/GLES policy as the Play-screen confirmation so
            // automatic shader setup and a manual High selection agree.
            preferShaders && HighPerformancePolicy.isHighEndCapable(device) -> PerformanceTier.HIGH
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
     * The existing RAM/core/SoC verdict before an optional High/shader upgrade.
     * Keeping this separate lets the Play-screen High warning use exactly the same
     * base-device decision as automatic profile setup.
     */
    internal fun baseTierFor(device: DeviceProfile): PerformanceTier = when {
        // Android (Go edition) certification outranks the RAM number: Go hardware is
        // potato-grade even when it reports 2-3 GB total.
        device.isLowRamDevice || !device.is64Bit || device.totalRamMb <= 2400 -> PerformanceTier.POTATO
        // Entry-level silicon with plenty of RAM is still CPU/GPU-bound: field reports
        // show 6 GB Adreno610-class phones (Vivo V2031 etc.) stranded on Balanced at
        // ~26 FPS while the same devices hit 60+ on lighter presets. RAM alone cannot
        // see the GPU — the curated SoC token list can.
        isEntryLevelSoc(device.gpuRendererName) -> PerformanceTier.LOW
        device.totalRamMb <= 3600 || device.cpuCores <= 4 ||
            (device.totalRamMb <= 4200 && device.availableRamMb <= 1100) -> PerformanceTier.LOW
        else -> PerformanceTier.BALANCED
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
    /**
     * True for entry-level SoC hints (T606/SM6115 class). Public (not
     * internal) because the :app launch path needs the same predicate for
     * Sodium builder-thread sizing — one definition of "entry silicon"
     * across the repo, never two token lists drifting apart.
     */
    fun isEntryLevelSoc(hint: String): Boolean {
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
        // Unisoc entry platforms. ums92/ums93 cover the ums9230/ums9310 boards
        // (T606/T608/T612/T616/T618-class: 4 GB T616 phones were invisible here
        // and stranded on Balanced at ~26 FPS); bare t606/t612/t616/t618 catch
        // the model strings Android reports for them (e.g. "sm-t606").
        "sc9863a", "sc9832e", "ums31", "ums63", "ums71", "ums89", "ums96",
        "ums92", "ums93", "t606", "t612", "t616", "t618",
        // Samsung entry Exynos, HiSilicon entry Kirin
        "exynos7870", "exynos7880", "exynos7904", "exynos850",
        "kirin659", "kirin710",
        // Weakest Mali GPU tokens (when a GL-style string leaks into the hint)
        "mali-g51", "mali-g52"
    )

    /**
     * The newest supported version whose [MinecraftVersion.recommendedHeapFloorMb]
     * this plan can actually meet — using the heap that is really going to be
     * passed to the JVM, after the 32-bit ceiling, the live free-RAM budget and the
     * renderer's native reserve have all had their say.
     *
     * The tier's preferred build wins when it fits. Otherwise the suggestion walks
     * [VERSION_LADDER] down to the first build that does, so a low-end phone is
     * never pointed at a version the launcher would then refuse to launch: on a
     * 2 GB phone the plan is ~512 MB, 1.21.x wants ~1400 MB, and "1.21.1" used to
     * be recommended anyway — leaving the player with a veto dialog or a JVM that
     * died before the title screen. If nothing in the ladder fits, the lightest
     * supported build is returned and the memory verdict explains the rest.
     */
    internal fun suggestVersionFor(
        tier: PerformanceTier,
        heapMb: Int,
        entryLevelSoc: Boolean = false
    ): String {
        // Entry silicon (T606 class) is CPU-bound, not heap-bound: 1.20.1's
        // mature Sodium stack and lighter meshing hold a steadier frame at
        // larger render distances there than 1.21.1 does, so entry-tier
        // plans start one step older. Suggestion only — the player can pick
        // any version from the list, and the heap-fit walk below still
        // applies, so this can never suggest an unlaunchable build.
        val preferred = when {
            entryLevelSoc && (tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW) -> "1.20.1"
            tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW -> "1.21.1"
            else -> "1.21.4"
        }
        if (fitsWithinHeap(preferred, heapMb)) return preferred
        val preferredVersion = MinecraftVersion.parseOrNull(preferred)
        return VERSION_LADDER.firstOrNull { candidate ->
            val parsed = MinecraftVersion.parseOrNull(candidate) ?: return@firstOrNull false
            fitsWithinHeap(candidate, heapMb) && (preferredVersion == null || parsed <= preferredVersion)
        } ?: VERSION_LADDER.last()
    }

    /**
     * Whether [heapMb] is enough to start this build at all, by the same ratio the
     * launch veto uses. Kept in sync with `LaunchViability.BLOCK_RATIO` (that lives
     * in `:core:runtime`, which this module cannot depend on); the cross-module
     * test in `LaunchViabilityTest` fails if the two ever drift apart.
     */
    private fun fitsWithinHeap(version: String, heapMb: Int): Boolean {
        val floor = MinecraftVersion.parseOrNull(version)?.recommendedHeapFloorMb ?: return false
        return heapMb >= floor * VERSION_FIT_RATIO
    }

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
            // 4 GB+ LOW phones get 1536 MB: at 1024 MB Sodium/modded 1.21 worlds
            // young-GC thrash (constant 20-50 ms pauses read as low FPS). The live
            // free-RAM budget below still clamps this on busy devices.
            PerformanceTier.LOW -> if (device.totalRamMb >= 4096) 1536 else 1024
            PerformanceTier.BALANCED -> if (device.totalRamMb >= 5500) 2048 else 1536
            PerformanceTier.HIGH -> 2560
        }

        val maxSafeForDevice = safeDeviceHeapCeilingMb(device)
        val requestedHeapMb = (overrideMaxMemoryMb ?: tierDefaultHeapMb)
            .coerceIn(384, maxSafeForDevice)

        // Renderer first: the live budget below needs the native-memory reserve
        // (P0-C 7.3) — driver memory for Zink/MobileGlues/gl4es lives OUTSIDE the
        // JVM heap and can trigger LMKD kills if the heap eats all free RAM.
        // SoC prior (last resort only): specific silicon with field-proven
        // renderer behaviour — e.g. Adreno 610/612/615/618 run GL4ES far
        // better than MobileGlues, and Unisoc T606/Mali-G52 MC2 runs
        // MobileGlues far better than the NG-GL4ES wrapper. The hard safety
        // rules below always win, and RendererAutoPick still A/B-flips on
        // device. Computed once so the Mali weak-tier rule and the default
        // arm share one lookup.
        val socTuning = SocTuningDatabase.lookup(device.gpuRendererName, device.gpuGlRendererName)
        val renderer = when {
            // 32-bit processes and old GLES2-era stacks (pre-Android 10) can't run
            // the core-profile backends reliably (32-bit packs also lack the modern
            // libraries) — keep the compatibility wrapper there.
            !device.is64Bit -> RendererBackend.GL4ES
            device.androidApiLevel < 29 -> RendererBackend.GL4ES
            // P2 GPU probe: a measured GLES < 3.1 stack cannot host the
            // core-profile backends (MobileGlues' EGL contract needs 3.1+) —
            // route to the GL4ES compatibility wrapper regardless of tier.
            // 0 = probe not run yet (the launch path now waits for it via
            // GpuProbe.awaitResult), so this rule only fires on a real measurement.
            device.gpuGlEsVersion in 1..30 -> RendererBackend.GL4ES
            // No probe result (0) AND no vendor could be resolved from the SoC
            // hints: this launcher knows nothing about the GL stack. MobileGlues
            // needs GLES 3.1+ to create its context, and picking it blind is how a
            // first launch ends on a black screen that "fixes itself" after a
            // restart (by then the one-shot probe has written gpu_probe.json).
            // GL4ES runs on every driver, and RendererAutoPick can still A/B it up
            // to the modern backend once the probe lands.
            device.gpuGlEsVersion == 0 && device.gpuVendor == GpuVendor.UNKNOWN ->
                RendererBackend.GL4ES
            device.gpuVendor == GpuVendor.POWERVR -> RendererBackend.GL4ES
            // Mali on the weak tiers: GL4ES has well-known Mali quirks and MobileGlues
            // costs more than it wins below Balanced. NG-GL4ES reports GL 3.1 over the
            // GPU's native GLES 3.1 (P0-A renderer matrix: Mali potato/low → NG-GL4ES).
            // Exception: a curated SoC rule (T606, Mali-G52 MC2/MC4) has measured
            // MobileGlues winning on this silicon, so it overrides the wrapper.
            device.gpuVendor == GpuVendor.MALI &&
                (tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW) ->
                socTuning?.recommendedRenderer ?: RendererBackend.NG_GL4ES
            // NOTE: the old `isLowRamDevice -> GL4ES` rule is gone on purpose.
            // Android Go hardware is 64-bit, API 29+, GLES3-capable — but GL4ES
            // reports GL 2.1, which makes Sodium refuse to start, i.e. the rule
            // cost the target class its biggest FPS lever while buying only a
            // compatibility wrapper those devices do not need (the API<29 rule
            // still catches genuine old stacks).
            // Everything modern gets MobileGlues: GL4ES emulates GL 1.2 on top of
            // GLES and costs 30-50% frame time on current Minecraft. Routing
            // non-Fabric tiers through GL4ES made Balanced bench BELOW High
            // (High forced MobileGlues while Balanced fell into GL4ES).
            //
            else -> socTuning?.recommendedRenderer ?: RendererBackend.MOBILE_GLUES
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
            // Tiers must be monotonic: Potato is the weakest-device preset and
            // needs the most fill-rate headroom. Field target (V2031-class, 6 GB,
            // LOW tier) measured 30-55 FPS at 55%: the old 55% left no headroom
            // for terrain spikes and DRS was disabled, so the surface never
            // borrowed pixels back. 45% starting scale + live DRS (floor 35%)
            // is what actually holds the panel rate; texture readability comes
            // from mipmaps, not from the raw scale.
            // Potato is the throughput tier, not a slightly cheaper Balanced
            // preset. Reuse the launcher's existing max-speed floor: 30% keeps
            // the world recognisable while removing most fill-rate cost. The
            // GUI planner may choose a lower effective surface for readable menus;
            // that effective value is reported separately from this profile choice.
            PerformanceTier.POTATO -> SpeedPreset.maxSpeed(device.totalRamMb).scalePercent
            PerformanceTier.LOW -> 45
            // 60% renders ~648p on 1080p phones, giving mid-end mobile GPUs much higher FPS
            // and thermal stability than 75% while keeping UI & blocks crisp.
            PerformanceTier.BALANCED -> 60
            PerformanceTier.HIGH -> 100
        }

        // 260 is vanilla's stored unlimited sentinel (was 60/60/60/120), not a
        // numeric 260 FPS cap. Non-Potato Peak profiles resolve it to render-ahead;
        // Potato's default resolves to unlimited through effectiveFramePacing so
        // a 60 Hz panel does not silently turn this tier into a 120 FPS profile.
        // Never go back to a 60 launcher cap — it capped mid-end phones well below
        // their real peak.
        val fpsCap = 260

        // Recommended starting version, per tier — filtered by what this device can
        // actually be given.
        //
        // 1.16.5 and 1.20.1 used to be the Potato/Low suggestions because they are
        // cheap to run. They are also years behind: the interface, the world
        // generation, the mod ecosystem and every screenshot the player sees online
        // are 1.21.x. Getting dropped into an old build reads as "this launcher is
        // broken", not as "this is optimised for my phone". The floor is 1.21.1 for
        // the weak tiers and 1.21.4 for the strong ones.
        //
        // But recommending a version the phone cannot host is worse than
        // recommending an older one: a 2 GB phone plans to a 448-512 MB heap, and
        // 1.21.x needs ~1400 MB. It used to be told "1.21.1", then refused by
        // LaunchViability (or, with "start anyway", killed by the JVM before the
        // title screen) — which reads as "the launcher won't launch anything".
        // The suggestion now walks down [VERSION_LADDER] until the build fits the
        // heap in this very plan, so Play starts something that can actually boot.
        // The render distance, scale and heap still do the performance work, and
        // the player can pick any version from the list.
        val suggestedMc = suggestVersionFor(
            tier, finalHeapMb,
            entryLevelSoc = isEntryLevelSoc(device.gpuRendererName)
        )

        val jvmArgs = buildJvmArgs(
            heapMb = finalHeapMb,
            tier = tier,
            cpuCores = device.cpuCores,
            is64Bit = device.is64Bit,
            totalRamMb = device.totalRamMb
        )

        // Same predicate as buildJvmArgs: every 64-bit device runs G1 (tiny or
        // lean profile by heap size); 32-bit keeps Serial. Keep in sync.
        val gcName = if (!device.is64Bit) "SerialGC" else "G1GC"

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
            tips = tips,
            // Potato keeps a deeper DRS floor than the legacy min(50, ceiling-10) = 40.
            // On the weakest GPU class a 50% ceiling still blows the frame budget in
            // dense terrain, and the floor is the only room dynamic resolution has to
            // trade pixels for frames when the scene is heavy. 35% is the floor this
            // project already trusts for weak Mali silicon (SocTuningDatabase), and the
            // quality-first rule still holds: DRS only binds under proven load, and
            // resolution is the first rung of the ladder.
            drsFloorPercent = socTuning?.drsFloorPercent
                ?: if (tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW) 35 else null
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

    /**
     * One-time retune for profiles saved by older builds.
     *
     * New profiles are created from the current tier plan, but an existing
     * V2031-class profile can still carry the old defaults (55% scale, RD6,
     * a 1024 MB LOW heap) long after the plan that produced them changed.
     * Launch-time DRS and pacing help such a profile, but its stored ceiling
     * remains the old, heavier one. This maps those stored values down/up to
     * the current tier recommendations — never above them on the weak tiers —
     * and normalizes the legacy 60/120 FPS-cap values to the stored 260
     * no-numeric-cap sentinel. The launch boundary then lets the selected
     * pacing mode resolve that sentinel instead of re-imposing a hard cap.
     *
     * The caller runs this once (a persisted pref flag), so a player who
     * raises the slider afterwards is never fought by the launcher.
     */
    fun retuneLegacySettings(
        settings: InstanceSettings,
        tier: PerformanceTier,
        recommendedScalePercent: Int,
        recommendedHeapMb: Int,
        recommendedRenderDistance: Int,
        shadersActive: Boolean
    ): InstanceSettings {
        val normalizedCap = when (settings.targetFpsCap) {
            60, 120 -> 260
            else -> settings.targetFpsCap
        }
        if (tier == PerformanceTier.HIGH) {
            return settings.copy(targetFpsCap = normalizedCap).sanitized()
        }
        // Shader sessions keep their own view-distance ceiling (the pack's
        // profile carries the cost); outside shaders the tier distance wins.
        val renderDistance = if (shadersActive) {
            minOf(settings.renderDistance, 6)
        } else {
            minOf(settings.renderDistance, recommendedRenderDistance.coerceIn(2, 32))
        }
        return settings.copy(
            maxMemoryMb = maxOf(settings.maxMemoryMb, recommendedHeapMb.coerceIn(384, 3584)),
            resolutionScalePercent = minOf(
                settings.resolutionScalePercent,
                recommendedScalePercent.coerceIn(30, 100)
            ),
            targetFpsCap = normalizedCap,
            renderDistance = renderDistance.coerceIn(2, 32)
        ).sanitized()
    }

    /**
     * Migrate only the stock Potato profile created by the pre-throughput-tier build.
     * The old default was 40% scale and RD3 on ≤4 GB devices (RD4 otherwise). Custom
     * scale/distance, a numeric FPS cap, and Match display are deliberately left alone.
     * This lets installations that already completed the older retune receive the new
     * throughput default without repeatedly fighting a player's slider.
     */
    fun retunePotatoThroughputDefaults(
        settings: InstanceSettings,
        deviceTotalRamMb: Int?
    ): InstanceSettings {
        if (settings.framePacing != PotatoMinecraftOptionsTuner.FramePacing.PEAK.id ||
            settings.targetFpsCap != 260
        ) {
            return settings
        }
        val oldDefaultDistance = if (deviceTotalRamMb != null && deviceTotalRamMb <= 4000) 3 else 4
        if (settings.resolutionScalePercent != POTATO_REFERENCE_SCALE_PERCENT ||
            settings.renderDistance != oldDefaultDistance
        ) {
            return settings
        }
        return settings.copy(
            resolutionScalePercent = SpeedPreset.maxSpeed(deviceTotalRamMb ?: 0).scalePercent,
            renderDistance = 3
        ).sanitized()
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
            // Zalith parity: pin UTF-8 for the JVM and both streams so log
            // lines (and the boot screen's live output) never mojibake on
            // devices whose default charset is not UTF-8.
            "-Dfile.encoding=UTF-8",
            "-Dsun.stdout.encoding=UTF-8",
            "-Dsun.stderr.encoding=UTF-8",
            // (There used to be a "-XX:+UseFastUnorderedAccesses" here. It is not a
            // HotSpot flag — IgnoreUnrecognizedVMOptions swallowed it silently — so
            // it never did anything. Removed rather than left in as decoration.)
            // Minecraft and several mods call System.gc() expecting a best-effort hint, but on
            // Android's compact G1/SerialGC this triggers a full stop-the-world collection that
            // can stall the render loop for 50-200 ms. Disabling explicit GC lets the collector
            // decide when to run, eliminating the most common cause of mid-session frame spikes.
            "-XX:+DisableExplicitGC"
        )

        // Heap-wall policy. Every tier used to exit the process on the first
        // OutOfMemoryError. On Potato that is the opposite of helpful: its heap is
        // 448-768 MB, so a heap failure is the *most likely* failure there, and
        // ExitOnOutOfMemoryError turns it into "process died, exit code 1, no Java
        // exception" — which the crash dialog can only report as an opaque native
        // death. With the flag off, the OutOfMemoryError is thrown inside Minecraft,
        // lands in the log, and CrashCauseClassifier reads it as OUT_OF_MEMORY so
        // the player is told the instance ran out of heap. Balanced/High keep the
        // hard exit: their heaps are large enough that a wall means something is
        // genuinely wrong, and a limping JVM is worse than a clean restart.
        val oomExitArgs =
            if (tier == PerformanceTier.POTATO) emptyList()
            else listOf("-XX:+ExitOnOutOfMemoryError")

        // GC by HEAP SIZE, not by tier. SerialGC's young collection copies the
        // whole eden — with the fixed1.4-2 GB heap that modern Minecraft needs
        // (v0.7.15 Xms=Xmx), every allocation burst while walking becomes a
        // 300-800 ms stop-the-world copy: the field report's "40 → 2 FPS for
        // 1-2 s every few seconds". G1 pauses scale with the LIVE young set
        // (mostly dead objects → tiny), so the same burst costs 10-30 ms.
        // This is also why Balanced felt steadier on the same phone: it always
        // ran G1, while Potato/Low forced Serial. Pojav/Zalith ship G1 too.
        // Serial stays only where it wins: 32-bit ABIs (G1's bookkeeping costs
        // more than it saves in a 32-bit process). Heaps <= 1 GB on 64-bit now
        // run a TINY G1 profile instead of Serial: even a 512 MB heap's Serial
        // young collection copies the whole eden (the documented "40 → 2 FPS
        // for 1-2 s while walking" hitch), and G1 with 4M regions / a 20 ms
        // target keeps those pauses at 10-30 ms.
        val serialGc = !is64Bit
        fun g1TinyArgs(): List<String> {
            // GC threads scale with the CPU like the lean profile: a 6-8 core
            // LOW/Balanced device with a <=1 GB heap was pinned to 2+1 GC
            // threads while Zalith/Mojo (HotSpot ergonomics) run 4-5 there —
            // allocation bursts (chunk meshing) queued behind two threads.
            val gcThreads = (cpuCores / 2).coerceIn(2, 4)
            return listOf(
            "-XX:+UseG1GC",
            // Parity with lean/balanced: parallel reference processing (MC's
            // WeakRef-heavy heap) was the one G1 flag tiny never shipped.
            "-XX:+ParallelRefProcEnabled",
            "-XX:ParallelGCThreads=$gcThreads",
            "-XX:ConcGCThreads=${(gcThreads / 2).coerceAtLeast(1)}",
            "-XX:MaxGCPauseMillis=20",
            "-XX:G1HeapRegionSize=4M",
            "-XX:G1ReservePercent=25",
            "-XX:InitiatingHeapOccupancyPercent=40",
            "-XX:+UseStringDeduplication",
            // Same young-gen floor as lean/balanced (v0.7.18/v0.7.21 lesson,
            // previously missed on tiny): the first minutes of chunk generation
            // turn into a young-GC storm at the default 5% floor on a fixed
            // heap — the "start janky, settles later" curve, worst on the
            // 512-1024 MB potato/low heaps this profile serves. Experimental
            // flag: the unlock MUST precede it (v0.7.19 field crash).
            "-XX:+UnlockExperimentalVMOptions",
            "-XX:G1NewSizePercent=10",
            // Client-tuned G1 (brucethemoose client flags, cross-checked
            // against Aikar's server set): Minecraft's old-gen churn is low,
            // so mixed collections should be few and lazy, and young pauses
            // stay invisible. These four flags change collection shape only,
            // never heap sizing.
            "-XX:SurvivorRatio=32",
            "-XX:G1MixedGCCountTarget=3",
            "-XX:G1MixedGCLiveThresholdPercent=90",
            "-XX:G1HeapWastePercent=20",
            )
        }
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
                //
                // G1NewSizePercent is EXPERIMENTAL on HotSpot: without the
                // unlock in front of it the JVM refuses to start outright
                // ("VM option 'G1NewSizePercent' is experimental and must be
                // enabled via -XX:+UnlockExperimentalVMOptions" — field crash
                // on v0.7.19, exit 1 before the first frame). IgnoreUnrecognized
                // does NOT cover this: the option is known, just locked — and
                // the unlock MUST precede the option it unlocks.
                "-XX:+UnlockExperimentalVMOptions",
                "-XX:G1NewSizePercent=10",
                "-XX:+UseStringDeduplication",
                // Client-tuned G1 (brucethemoose client flags, cross-checked
                // against Aikar's server set): Minecraft's old-gen churn is low,
                // so mixed collections should be few and lazy, and young pauses
                // stay invisible. These four flags change collection shape only,
                // never heap sizing.
                "-XX:SurvivorRatio=32",
                "-XX:G1MixedGCCountTarget=3",
                "-XX:G1MixedGCLiveThresholdPercent=90",
                "-XX:G1HeapWastePercent=20",
            )
        }

        val tierArgs: List<String> = when (tier) {
            PerformanceTier.POTATO -> buildList {
                if (serialGc) add("-XX:+UseSerialGC")
                else if (heapMb <= 1024) addAll(g1TinyArgs())
                else addAll(g1LeanArgs())
                // Full tiered C2 on EVERY device (was:32-bit / <=1.7 GB got
                // TieredStopAtLevel=1). C1-only traded 20-40% steady-state FPS
                // for startup speed (the P0-C handoff's own number) and its A/B
                // never ran on device (BENCHMARK_LOG still pending) — Zalith and
                // Mojo ship HotSpot defaults (always C2) and are the field FPS
                // reference. Tier4 at HotSpot's default 5000 (was 10000) halves
                // the wait before frame-loop methods promote to C2: at 60 FPS a
                // per-frame method needs ~83 s to reach 5000 invocations vs
                // ~167 s at 10000 — the "17 FPS at start, settles after
                // minutes" curve. No ReservedCodeCacheSize override: HotSpot's
                // 240 MB default cannot sweep mid-session the way the old
                // 32-64m caps could ("settles then dips" on modded instances).
                add("-XX:Tier3CompileThreshold=2000")
                add("-XX:Tier4InvocationThreshold=5000")
                add("-XX:CICompilerCount=${compilerThreads(cpuCores)}")
                add("-XX:MaxMetaspaceSize=256m")
                add("-XX:MaxTenuringThreshold=15")
                // g1TinyArgs()/g1LeanArgs() already set SurvivorRatio=32 for the G1
                // tiers; appending 8 as well shipped two conflicting values on the
                // same command line (the JVM silently takes the last one, which
                // cancelled the young-gen tuning those flags exist for). Only the
                // SerialGC path needs to state it.
                if (serialGc) add("-XX:SurvivorRatio=8")
            }
            PerformanceTier.LOW -> {
                val lowGcArgs = when {
                    serialGc -> listOf(
                        "-XX:+UseSerialGC",
                        "-XX:MaxTenuringThreshold=15",
                        "-XX:SurvivorRatio=8"
                    )
                    heapMb <= 1024 -> g1TinyArgs()
                    else -> g1LeanArgs()
                }
                // C1-only arm removed (was: !is64Bit || cpuCores < 4) — same
                // rationale as POTATO: full tiered C2 on every device, HotSpot-
                // default Tier4 (5000, was 10000), no code-cache cap (was 48m),
                // compiler threads scaled to the CPU.
                val lowBase = lowGcArgs + listOf(
                    "-XX:MaxMetaspaceSize=320m"
                )
                lowBase + listOf(
                    "-XX:CICompilerCount=${compilerThreads(cpuCores)}",
                    "-XX:Tier3CompileThreshold=2000",
                    "-XX:Tier4InvocationThreshold=5000"
                )
            }
            PerformanceTier.BALANCED, PerformanceTier.HIGH -> {
                val gcThreads = (cpuCores / 2).coerceIn(2, 4)
                listOf(
                    "-XX:+UseG1GC",
                    "-XX:+ParallelRefProcEnabled",
                    "-XX:ParallelGCThreads=$gcThreads",
                    "-XX:ConcGCThreads=${(gcThreads / 2).coerceAtLeast(1)}",
                    "-XX:MaxGCPauseMillis=35",
                    "-XX:G1HeapRegionSize=16M",
                    "-XX:G1ReservePercent=20",
                    "-XX:InitiatingHeapOccupancyPercent=35",
                    "-XX:+UseStringDeduplication",
                    // Same young-gen floor as the potato/low lean profile (v0.7.18
                    // rationale): the first minutes of chunk generation turn into a
                    // young-GC storm at the default 5% floor on a fixed heap — the
                    // "start janky, settles later" curve. Experimental flag, so the
                    // unlock MUST precede it (v0.7.19 field crash lesson).
                    "-XX:+UnlockExperimentalVMOptions",
                    "-XX:G1NewSizePercent=10",
                    // Client-tuned G1 (see g1TinyArgs): lazy mixed collections
                    // and a roomy survivor space for low old-gen churn.
                    "-XX:SurvivorRatio=32",
                    "-XX:G1MixedGCCountTarget=3",
                    "-XX:G1MixedGCLiveThresholdPercent=90",
                    "-XX:G1HeapWastePercent=20",
                    // Tier3/Tier4: sooner C2. The old Tier4=10000 (2x HotSpot's
                    // default 5000) delayed frame-loop promotion by minutes
                    // ("settles after minutes"); no ReservedCodeCacheSize —
                    // HotSpot's 240 MB default can't sweep mid-session like the
                    // old 48m cap could on modded instances.
                    "-XX:Tier3CompileThreshold=2000",
                    "-XX:Tier4InvocationThreshold=5000",
                    "-XX:CICompilerCount=${compilerThreads(cpuCores)}",
                    "-XX:MaxMetaspaceSize=384m"
                )
            }
        }
        // Base flags first, then the tier's heap-wall policy, then the collector.
        return base + oomExitArgs + tierArgs
    }

    /**
     * C2 compiler threads per HotSpot's ergonomic shape (cores/2, clamped to
     * 2..4): 4-core stays at 2 (the old shipped value), 8-core gets 4 instead
     * of the hardcoded 2/3 — matching what Zalith/Mojo get from HotSpot
     * ergonomics on the same silicon, so warmup finishes sooner.
     */
    private fun compilerThreads(cpuCores: Int): Int = (cpuCores / 2).coerceIn(2, 4)
}
