package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.GpuVendor
import com.kryon.launcher.core.model.InstanceSettings
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PotatoOptimizerTest {

    @Test
    fun `suggested version always fits the heap the plan can actually hand out`() {
        // The regression this guards: Potato/Low used to recommend a fixed "1.21.1"
        // no matter what the device could be given. A 2 GB phone plans to ~448-512 MB,
        // 1.21.x wants ~1400 MB, so the recommendation was a version LaunchViability
        // then refused (or the JVM died on before the title screen). Every tier must
        // now suggest something this very plan can start, on every device shape.
        val devices = listOf(
            DeviceProfile(
                deviceName = "2GB 32-bit", totalRamMb = 2048, availableRamMb = 800,
                cpuCores = 4, is64Bit = false, primaryAbi = "armeabi-v7a",
                androidApiLevel = 29, gpuVendor = GpuVendor.UNKNOWN, gpuRendererName = "mt6762"
            ),
            DeviceProfile(
                deviceName = "2GB 64-bit", totalRamMb = 2048, availableRamMb = 900,
                cpuCores = 4, is64Bit = true, primaryAbi = "arm64-v8a",
                androidApiLevel = 29, gpuVendor = GpuVendor.MALI, gpuRendererName = "mali-g52"
            ),
            DeviceProfile(
                deviceName = "3GB", totalRamMb = 3072, availableRamMb = 1200,
                cpuCores = 8, is64Bit = true, primaryAbi = "arm64-v8a",
                androidApiLevel = 33, gpuVendor = GpuVendor.MALI, gpuRendererName = "ums9230 t606"
            ),
            DeviceProfile(
                deviceName = "4GB", totalRamMb = 4096, availableRamMb = 2048,
                cpuCores = 8, is64Bit = true, primaryAbi = "arm64-v8a",
                androidApiLevel = 31, gpuVendor = GpuVendor.ADRENO, gpuRendererName = "Adreno 618"
            ),
            DeviceProfile(
                deviceName = "8GB flagship", totalRamMb = 8192, availableRamMb = 5000,
                cpuCores = 8, is64Bit = true, primaryAbi = "arm64-v8a",
                androidApiLevel = 34, gpuVendor = GpuVendor.ADRENO, gpuRendererName = "Adreno 740"
            )
        )
        val fitRatio = 0.65f
        devices.forEach { device ->
            PerformanceTier.entries.forEach { tier ->
                val plan = PotatoOptimizer.buildPlanForTier(device, tier)
                val suggested = com.kryon.launcher.core.model.MinecraftVersion
                    .parseOrNull(plan.suggestedMcVersion)
                assertTrue(
                    "${device.deviceName}/${tier.name} must suggest a parseable version, " +
                        "got ${plan.suggestedMcVersion}",
                    suggested != null
                )
                val floor = suggested!!.recommendedHeapFloorMb
                val heap = plan.recommendedMaxMemoryMb
                assertTrue(
                    "${device.deviceName}/${tier.name} suggests ${plan.suggestedMcVersion} " +
                        "(needs $floor MB) with a $heap MB heap — the launcher's own memory " +
                        "verdict would refuse this launch",
                    heap >= (floor * fitRatio).toInt()
                )
            }
        }
    }

    @Test
    fun `capable devices still get a modern suggested version`() {
        // The fit filter must not quietly downgrade phones that can run current builds:
        // a healthy 4 GB Balanced plan can land a few MB under 1.21.4's 1400 MB floor,
        // which is a rounding error, not a reason to recommend an older game.
        assertEquals("1.21.4", PotatoOptimizer.suggestVersionFor(PerformanceTier.BALANCED, 1382))
        assertEquals("1.21.4", PotatoOptimizer.suggestVersionFor(PerformanceTier.HIGH, 2560))
        assertEquals("1.21.1", PotatoOptimizer.suggestVersionFor(PerformanceTier.POTATO, 1400))
    }

    @Test
    fun `weak heaps walk the ladder down instead of recommending an unlaunchable build`() {
        // 2 GB phone, 32-bit: the live budget leaves ~448 MB.
        assertEquals("1.16.5", PotatoOptimizer.suggestVersionFor(PerformanceTier.POTATO, 448))
        // 2 GB phone, 64-bit: ~512 MB, which can host 1.18.2 but not 1.21.x.
        assertEquals("1.18.2", PotatoOptimizer.suggestVersionFor(PerformanceTier.POTATO, 512))
        // 3 GB phone, Low tier: 768 MB fits 1.20.4.
        assertEquals("1.20.4", PotatoOptimizer.suggestVersionFor(PerformanceTier.LOW, 768))
        // Nothing in the ladder fits a 384 MB budget: return the lightest build and let
        // LaunchViability explain the numbers rather than suggesting something newer.
        assertEquals("1.16.5", PotatoOptimizer.suggestVersionFor(PerformanceTier.POTATO, 384))
    }

    @Test
    fun `entry-level silicon is suggested the lighter 1_20_1 build`() {
        // CPU-bound class: 1.20.1's mature stack holds steadier frames at
        // larger render distances than 1.21.1 on the same silicon. This is
        // a suggestion only; the player can still pick any version.
        assertEquals("1.20.1", PotatoOptimizer.suggestVersionFor(PerformanceTier.POTATO, 1400, entryLevelSoc = true))
        assertEquals("1.20.1", PotatoOptimizer.suggestVersionFor(PerformanceTier.LOW, 1400, entryLevelSoc = true))
        // Higher tiers keep their modern suggestion even with an entry hint.
        assertEquals("1.21.4", PotatoOptimizer.suggestVersionFor(PerformanceTier.BALANCED, 2560, entryLevelSoc = true))
        // Heap fit still gates the suggestion: too small for 1.20.1 walks
        // the ladder exactly as before.
        assertEquals("1.18.2", PotatoOptimizer.suggestVersionFor(PerformanceTier.POTATO, 512, entryLevelSoc = true))
    }

    @Test
    fun `2GB device selects Potato Mode, uncapped 260 FPS ceiling, tiny-G1, full tiered JIT, and live-RAM heap budget`() {
        val potatoPhone = DeviceProfile(
            deviceName = "Redmi 9A",
            totalRamMb = 2048,
            availableRamMb = 900,
            cpuCores = 4,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 29,
            gpuVendor = GpuVendor.POWERVR,
            gpuRendererName = "mt6762"
        )

        val plan = PotatoOptimizer.buildPlan(potatoPhone, ModLoader.FABRIC, preferShaders = false)

        assertEquals(PerformanceTier.POTATO, plan.tier)
        // <=2 GB 64-bit devices get a 512 MB default (768 MB + JVM overhead + surfaces was
        // LMK-bait), and 512 is within the live budget (80% of 900 free - 128 headroom = 592).
        assertEquals(512, plan.recommendedMaxMemoryMb)
        assertTrue(plan.jvmArgs.contains("-Xmx512M"))
        assertEquals(RendererBackend.GL4ES, plan.recommendedRenderer)
        // Potato is the throughput preset: the existing 30% max-speed floor,
        // below Low's 45%, with unlimited rendering rather than a panel cap.
        assertEquals(30, plan.resolutionScalePercent)
        // Never cap at 60: 260 = engine ceiling, MC renders whatever the GPU can do.
        assertEquals(260, plan.targetFpsCap)
        assertTrue(plan.enableReducedLauncherAnimations)
        // Fixed heap: Xms == Xmx — the old256 MB floor + shrink ratios caused
        // SerialGC shrink→grow thrash (the 1-2 s full-GC hitch while walking).
        assertTrue(plan.jvmArgs.contains("-Xms512M"))
        // 64-bit now always runs G1 — the 512 MB heap gets the tiny profile
        // (4M regions, 20 ms target) instead of Serial's whole-eden copy
        // (the documented "40 → 2 FPS for 1-2 s" walking hitch).
        assertTrue(plan.jvmArgs.contains("-XX:+UseG1GC"))
        assertFalse(plan.jvmArgs.contains("-XX:+UseSerialGC"))
        assertTrue(plan.jvmArgs.contains("-XX:G1HeapRegionSize=4M"))
        assertTrue(plan.jvmArgs.contains("-XX:MaxGCPauseMillis=20"))
        // Full tiered JIT: the old ≤2600 C1-only gate kept exactly this 2-3 GB
        // target class off C2 (20-40% steady-state FPS). C1-only is gone
        // entirely (v0.7.23) — Tier4 at HotSpot's default 5000 (was 10000), no
        // code-cache override (the 240m default can't sweep mid-session).
        assertFalse(plan.jvmArgs.contains("-XX:TieredStopAtLevel=1"))
        assertTrue(plan.jvmArgs.contains("-XX:Tier3CompileThreshold=2000"))
        assertTrue(plan.jvmArgs.contains("-XX:Tier4InvocationThreshold=5000"))
        assertTrue(plan.jvmArgs.contains("-XX:CICompilerCount=2"))
        assertFalse(plan.jvmArgs.any { it.startsWith("-XX:ReservedCodeCacheSize") })
        assertFalse(plan.jvmArgs.any { it.startsWith("-XX:MinHeapFreeRatio") })
        assertFalse(plan.jvmArgs.any { it.startsWith("-XX:MaxHeapFreeRatio") })
        assertTrue(plan.jvmArgs.contains("-XX:MaxMetaspaceSize=256m"))
        assertTrue(plan.jvmArgs.none { it.contains("AlwaysPreTouch") })
        // Explicit-GC disable + tenuring tuning; the survivor ratio comes from the G1
        // profile this device selects (tiny-G1), and must appear exactly once.
        assertTrue(plan.jvmArgs.contains("-XX:+DisableExplicitGC"))
        assertTrue(plan.jvmArgs.contains("-XX:MaxTenuringThreshold=15"))
        assertEquals(
            listOf("-XX:SurvivorRatio=32"),
            plan.jvmArgs.filter { it.startsWith("-XX:SurvivorRatio") }
        )
    }

    @Test
    fun `entry-level SoC with plenty of RAM plans LOW instead of Balanced`() {
        // Vivo V2031 class:6 GB RAM +8 cores used to land on Balanced at ~26 FPS;
        // the entry SoC (Adreno610-class) must route to the lighter Low preset.
        val entryPhone = DeviceProfile(
            deviceName = "Vivo V2031",
            totalRamMb = 6144,
            availableRamMb = 3000,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 30,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "qcom atoll SM6115"
        )

        // Version matters: without it the heap floor is0 and LOW stays at its
        // 1024 default (Serial). Real launches always pass the instance version,
        // which raises the heap past 1 GB → G1.
        val plan = PotatoOptimizer.buildPlan(entryPhone, instanceVersion = "1.21.1")

        assertEquals(PerformanceTier.LOW, plan.tier)
        assertEquals(45, plan.resolutionScalePercent)
        // 1.21 floor (1400 MB) on 64-bit → G1 (Serial young GCs copy the whole
        // eden: the 1-2 s walking freeze the field reported on this class).
        assertTrue(plan.jvmArgs.contains("-XX:+UseG1GC"))
        assertFalse(plan.jvmArgs.contains("-XX:+UseSerialGC"))

        // Strong silicon with the same RAM must keep the Balanced plan.
        val flagship = entryPhone.copy(
            deviceName = "Flagship",
            totalRamMb = 8144,
            availableRamMb = 4000,
            gpuRendererName = "qcom kona SM8150"
        )
        assertEquals(PerformanceTier.BALANCED, PotatoOptimizer.buildPlan(flagship).tier)

        // Fixed heap on every tier: Xms must equal Xmx (no expand/shrink churn).
        val balancedArgs = PotatoOptimizer.buildPlanForTier(entryPhone, PerformanceTier.BALANCED)
        val balancedXmx = balancedArgs.jvmArgs.first { it.startsWith("-Xmx") }
        assertTrue(balancedArgs.jvmArgs.contains(balancedXmx.replace("-Xmx", "-Xms")))
    }

    @Test
    fun `entry-level SoC token matcher is conservative`() {
        assertTrue(PotatoOptimizer.isEntryLevelSoc("mt6768 Helio G80"))
        assertTrue(PotatoOptimizer.isEntryLevelSoc("SM4250"))
        assertTrue(PotatoOptimizer.isEntryLevelSoc("trinket"))
        assertTrue(PotatoOptimizer.isEntryLevelSoc("mali-g52 MC2"))
        // Unisoc T6xx-class (ums9230 board / model strings):4 GB T616 phones
        // were stranded on Balanced at ~26 FPS without these tokens.
        assertTrue(PotatoOptimizer.isEntryLevelSoc("ums9230"))
        assertTrue(PotatoOptimizer.isEntryLevelSoc("UMS9630"))
        assertFalse(PotatoOptimizer.isEntryLevelSoc("sm8150 kona"))
        assertFalse(PotatoOptimizer.isEntryLevelSoc("mt6895 Dimensity 1200"))
        assertFalse(PotatoOptimizer.isEntryLevelSoc(""))
        assertFalse(PotatoOptimizer.isEntryLevelSoc("unknown"))
    }

    @Test
    fun `live available RAM clamps the heap below the tier default under memory pressure`() {
        val busyPotato = DeviceProfile(
            deviceName = "Busy 2GB Phone",
            totalRamMb = 2048,
            availableRamMb = 700,
            cpuCores = 4,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 29,
            gpuVendor = GpuVendor.MALI,
            gpuRendererName = "mali-g51"
        )

        val plan = PotatoOptimizer.buildPlan(busyPotato, ModLoader.FABRIC)

        assertEquals(PerformanceTier.POTATO, plan.tier)
        // P0-C 7.3: 80% of 700 free = 560, minus 128 MB launcher/surface headroom,
        // minus the 64 MB NG-GL4ES native reserve = 368 MB, floored at the 384 MB
        // safety floor — still below the 512 MB tier default, so the budget wins.
        assertEquals(384, plan.recommendedMaxMemoryMb)
        assertTrue(plan.jvmArgs.contains("-Xmx384M"))
    }

    @Test
    fun `Android Go low-RAM flag forces Potato Mode even with otherwise mid-range RAM`() {
        val goEdition = DeviceProfile(
            deviceName = "Android Go 3GB",
            totalRamMb = 3072,
            availableRamMb = 1600,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 30,
            gpuVendor = GpuVendor.MALI,
            gpuRendererName = "unisoc ums512",
            isLowRamDevice = true
        )

        // Without the flag this device would land on LOW (<=3600 MB); Android Go certification
        // is the stronger signal, so it must get the Minimal plan.
        val plan = PotatoOptimizer.buildPlan(goEdition, ModLoader.FABRIC)

        assertEquals(PerformanceTier.POTATO, plan.tier)
        // Go certification no longer forces GL4ES: Go hardware is 64-bit,
        // API 29+, GLES3-capable, while GL4ES reports GL 2.1 (Sodium refuses
        // to start). Mali potato still routes to NG-GL4ES.
        assertEquals(RendererBackend.NG_GL4ES, plan.recommendedRenderer)
    }

    @Test
    fun `Mali potato and low tiers recommend NG-GL4ES while balanced and high stay MobileGlues`() {
        // P0-A renderer matrix: Mali has well-known GL4ES quirks, so the weak tiers
        // route to NG-GL4ES (GL 3.1 over the GPU's native GLES 3.1). Modern Mali on
        // Balanced/High keeps MobileGlues — no untested switches on capable GPUs.
        val maliPhone = DeviceProfile(
            deviceName = "Budget Mali",
            totalRamMb = 6144,
            availableRamMb = 3000,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 33,
            gpuVendor = GpuVendor.MALI,
            gpuRendererName = "mali-g52"
        )

        assertEquals(RendererBackend.NG_GL4ES,
            PotatoOptimizer.buildPlanForTier(maliPhone, PerformanceTier.POTATO, ModLoader.FABRIC).recommendedRenderer)
        assertEquals(RendererBackend.NG_GL4ES,
            PotatoOptimizer.buildPlanForTier(maliPhone, PerformanceTier.LOW, ModLoader.FABRIC).recommendedRenderer)
        assertEquals(RendererBackend.MOBILE_GLUES,
            PotatoOptimizer.buildPlanForTier(maliPhone, PerformanceTier.BALANCED, ModLoader.FABRIC).recommendedRenderer)
        assertEquals(RendererBackend.MOBILE_GLUES,
            PotatoOptimizer.buildPlanForTier(maliPhone, PerformanceTier.HIGH, ModLoader.FABRIC).recommendedRenderer)

        // Android Go no longer forces GL4ES (Go = 64-bit/API29+/GLES3; GL4ES's
        // GL 2.1 blocks Sodium) — Mali potato keeps NG-GL4ES.
        val goMali = maliPhone.copy(isLowRamDevice = true, totalRamMb = 3072, availableRamMb = 1500)
        assertEquals(RendererBackend.NG_GL4ES,
            PotatoOptimizer.buildPlanForTier(goMali, PerformanceTier.POTATO, ModLoader.FABRIC).recommendedRenderer)

        // 32-bit Mali never picks NG — 32-bit packs lack the modern libraries.
        val thirtyTwoBit = maliPhone.copy(is64Bit = false)
        assertEquals(RendererBackend.GL4ES,
            PotatoOptimizer.buildPlanForTier(thirtyTwoBit, PerformanceTier.POTATO, ModLoader.FABRIC).recommendedRenderer)
    }

    @Test
    fun `Unisoc T606 Vivo class gets LOW, MobileGlues and a 35 percent DRS floor`() {
        // Vivo V2031 class: entry Unisoc T606 + Mali-G52 MC2, 3-4 GB RAM.
        // The SoC prior overrides the generic Mali weak-tier NG-GL4ES route:
        // MobileGlues translates GL cheaper on this silicon, and the deep
        // DRS floor gives dynamic resolution room below the classic 50%.
        val vivo = DeviceProfile(
            deviceName = "Vivo V2031",
            totalRamMb = 3072,
            availableRamMb = 1500,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 33,
            gpuVendor = GpuVendor.MALI,
            gpuRendererName = "ums9230 t606",
            gpuGlRendererName = "Mali-G52 MC2"
        )
        val plan = PotatoOptimizer.buildPlan(vivo, ModLoader.FABRIC)
        assertEquals(PerformanceTier.LOW, plan.tier)
        assertEquals(RendererBackend.MOBILE_GLUES, plan.recommendedRenderer)
        assertEquals(35, plan.drsFloorPercent)
        // The floor is a DRS property, not a resolution change: the pinned
        // starting scale stays the tier default.
        assertEquals(45, plan.resolutionScalePercent)
    }

    @Test
    fun `P2 GPU probe gates MobileGlues on the measured GLES level`() {
        val adrenoPhone = DeviceProfile(
            deviceName = "Probed Adreno",
            totalRamMb = 6144,
            availableRamMb = 3000,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 34,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "qcom atoll SM6115"
        )

        // No probe yet (gpuGlEsVersion = 0): the gate is inactive — behavior
        // must be exactly what shipped before P2.
        assertEquals(RendererBackend.MOBILE_GLUES,
            PotatoOptimizer.buildPlanForTier(adrenoPhone, PerformanceTier.POTATO, ModLoader.FABRIC).recommendedRenderer)

        // Measured GLES 3.0: MobileGlues' EGL contract needs 3.1+ — the
        // compatibility wrapper wins regardless of tier or SoC hint.
        assertEquals(RendererBackend.GL4ES,
            PotatoOptimizer.buildPlanForTier(adrenoPhone.copy(gpuGlEsVersion = 30), PerformanceTier.POTATO, ModLoader.FABRIC).recommendedRenderer)

        // Measured GLES 3.2: MobileGlues stays unlocked (the modern path).
        assertEquals(RendererBackend.MOBILE_GLUES,
            PotatoOptimizer.buildPlanForTier(adrenoPhone.copy(gpuGlEsVersion = 32), PerformanceTier.POTATO, ModLoader.FABRIC).recommendedRenderer)

        // Mali weak tier: NG-GL4ES only when the stack can actually host it
        // (NG reports GL 3.1 over native GLES 3.1); GLES 3.0 falls to GL4ES.
        val maliPhone = adrenoPhone.copy(
            gpuVendor = GpuVendor.MALI,
            gpuRendererName = "mali-g52"
        )
        assertEquals(RendererBackend.NG_GL4ES,
            PotatoOptimizer.buildPlanForTier(maliPhone.copy(gpuGlEsVersion = 32), PerformanceTier.POTATO, ModLoader.FABRIC).recommendedRenderer)
        assertEquals(RendererBackend.GL4ES,
            PotatoOptimizer.buildPlanForTier(maliPhone.copy(gpuGlEsVersion = 30), PerformanceTier.POTATO, ModLoader.FABRIC).recommendedRenderer)
    }

    @Test
    fun `buildPlanForTier recomputes consistent heap, GC, renderer, scale, and FPS across tiers`() {
        val midPhone = DeviceProfile(
            deviceName = "Mid Phone",
            totalRamMb = 6144,
            availableRamMb = 3200,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 34,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "qcom"
        )

        val potatoPlan = PotatoOptimizer.buildPlanForTier(midPhone, PerformanceTier.POTATO, ModLoader.FABRIC)
        assertEquals(PerformanceTier.POTATO, potatoPlan.tier)
        assertEquals(768, potatoPlan.recommendedMaxMemoryMb)
        assertTrue(potatoPlan.jvmArgs.contains("-Xmx768M"))
        // 64-bit tiny heap (768 ≤ 1024): tiny G1 profile, not Serial.
        assertTrue(potatoPlan.jvmArgs.contains("-XX:+UseG1GC"))
        assertTrue(potatoPlan.jvmArgs.contains("-XX:G1HeapRegionSize=4M"))
        assertFalse(potatoPlan.jvmArgs.contains("-XX:+UseSerialGC"))
        // Modern 64-bit non-PowerVR hardware gets MobileGlues even on Potato — GL4ES
        // emulation is what made Potato bench below expectations on mid-range SoCs.
        assertEquals(RendererBackend.MOBILE_GLUES, potatoPlan.recommendedRenderer)
        // Potato pins the max-speed 30% floor — monotonic below Low (45%).
        assertEquals(30, potatoPlan.resolutionScalePercent)
        assertEquals(260, potatoPlan.targetFpsCap)

        val highPlan = PotatoOptimizer.buildPlanForTier(midPhone, PerformanceTier.HIGH, ModLoader.FABRIC)
        assertEquals(PerformanceTier.HIGH, highPlan.tier)
        assertEquals(2560, highPlan.recommendedMaxMemoryMb)
        assertTrue(highPlan.jvmArgs.contains("-Xmx2560M"))
        assertTrue(highPlan.jvmArgs.contains("-XX:+UseG1GC"))
        // v0.7.21: every G1 arm ships the young-gen floor (same rationale as
        // potato/low) — with the experimental unlock in front of it.
        assertTrue(highPlan.jvmArgs.contains("-XX:+UnlockExperimentalVMOptions"))
        assertTrue(highPlan.jvmArgs.contains("-XX:G1NewSizePercent=10"))
        assertTrue(
            highPlan.jvmArgs.indexOf("-XX:+UnlockExperimentalVMOptions") <
                highPlan.jvmArgs.indexOf("-XX:G1NewSizePercent=10")
        )
        assertEquals(RendererBackend.MOBILE_GLUES, highPlan.recommendedRenderer)
        assertEquals(100, highPlan.resolutionScalePercent)
        assertEquals(260, highPlan.targetFpsCap)
        // New: G1GC tiers get explicit-GC disable + string dedup.
        assertTrue(highPlan.jvmArgs.contains("-XX:+DisableExplicitGC"))
        assertTrue(highPlan.jvmArgs.contains("-XX:+UseStringDeduplication"))
        // Client-tuned G1: lazy mixed collections, roomy survivor space.
        assertTrue(highPlan.jvmArgs.contains("-XX:SurvivorRatio=32"))
        assertTrue(highPlan.jvmArgs.contains("-XX:G1MixedGCCountTarget=3"))
        assertTrue(highPlan.jvmArgs.contains("-XX:G1MixedGCLiveThresholdPercent=90"))
        assertTrue(highPlan.jvmArgs.contains("-XX:G1HeapWastePercent=20"))
    }

    @Test
    fun `all G1 profiles ship the client-tuned mixed-collection flags`() {
        val phone = DeviceProfile(
            totalRamMb = 4096, availableRamMb = 2000, cpuCores = 6, is64Bit = true,
            androidApiLevel = 33, gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "SM6375", gpuGlRendererName = "Adreno (TM) 642L", gpuGlEsVersion = 32
        )
        for (tier in PerformanceTier.entries) {
            val plan = PotatoOptimizer.buildPlanForTier(phone, tier, ModLoader.FABRIC)
            assertTrue("$tier missing SurvivorRatio=32", plan.jvmArgs.contains("-XX:SurvivorRatio=32"))
            assertTrue("$tier missing G1MixedGCCountTarget=3", plan.jvmArgs.contains("-XX:G1MixedGCCountTarget=3"))
            assertTrue("$tier missing G1MixedGCLiveThresholdPercent=90", plan.jvmArgs.contains("-XX:G1MixedGCLiveThresholdPercent=90"))
            assertTrue("$tier missing G1HeapWastePercent=20", plan.jvmArgs.contains("-XX:G1HeapWastePercent=20"))
        }
    }

    @Test
    fun `heap ceilings honor low total RAM and 32-bit ABI limits`() {
        val lowRam32 = DeviceProfile(
            deviceName = "Low RAM 32-bit",
            totalRamMb = 1024,
            availableRamMb = 512,
            cpuCores = 4,
            is64Bit = false,
            primaryAbi = "armeabi-v7a",
            androidApiLevel = 29,
            gpuVendor = GpuVendor.UNKNOWN,
            gpuRendererName = "unknown"
        )

        assertEquals(563, PotatoOptimizer.safeDeviceHeapCeilingMb(lowRam32))
        val plan = PotatoOptimizer.buildPlanForTier(lowRam32, PerformanceTier.HIGH, overrideMaxMemoryMb = 2048)
        // The live budget (80% of 512 free - 128 headroom, floored at 384) wins over both the
        // requested 2048 and the static 563 ceiling: 1 GB devices need the aggressive floor.
        assertEquals(384, plan.recommendedMaxMemoryMb)
        assertTrue(plan.jvmArgs.contains("-Xmx${plan.recommendedMaxMemoryMb}M"))
    }

    @Test
    fun `PotatoBoostCatalog handles 1_16_5, 1_20_1, 1_21_4, and year-based 26_3 correctly`() {
        val b1165 = PotatoBoostCatalog.forLoaderAndVersion(ModLoader.FABRIC, "1.16.5").map { it.modrinthSlug }
        assertTrue("phosphor" in b1165)
        assertFalse("starlight" in b1165)
        // Chunk-load trio must be offered on the oldest supported line too —
        // that is exactly where late pop-in hurts most.
        assertTrue("c2me" in b1165)

        val b1201 = PotatoBoostCatalog.forLoaderAndVersion(ModLoader.FABRIC, "1.20.1").map { it.modrinthSlug }
        assertTrue("starlight" in b1201)
        assertFalse("phosphor" in b1201)
        assertTrue("noisium" in b1201)
        assertTrue("moreculling" in b1201)
        // Round-2 additions must be offered wherever the rest of the pack is.
        assertTrue("enhanced-block-entities" in b1201)
        assertTrue("memoryleakfix" in b1201)
        assertTrue("memoryleakfix" in b1165)
        // Dynamic FPS's unfocused cap misfired under our overlay window setup
        // ("stuck at ~17 FPS until the session settles") — must stay gone.
        assertFalse("dynamic-fps" in b1201)

        val b263 = PotatoBoostCatalog.forLoaderAndVersion(ModLoader.FABRIC, "26.3").map { it.modrinthSlug }
        assertTrue("sodium" in b263)
        assertTrue("lithium" in b263)
        assertTrue("ferrite-core" in b263)
        assertTrue("memoryleakfix" in b263)
        assertFalse("starlight" in b263)
        assertFalse("phosphor" in b263)
    }

    @Test
    fun `boost self-heal recognises real jar names and keeps sodium separate from sodium-extra`() {
        // The fragments are the whole point of the 1.3.18 round-2 self-heal:
        // Modrinth file names are not slugs, and a miss here means either a
        // needless reinstall loop or a catalog mod an existing profile never gets.
        val files = listOf(
            "sodium-fabric-0.5.11+mc1.21.1.jar",
            "sodium-extra-fabric-0.6.0+mc1.21.1.jar",
            "lithium-fabric-mc1.21.1-0.15.0.jar",
            "ferritecore-7.0.1-fabric.jar",
            "enhancedblockentities-fabric-1.6.2+1.21.jar",
            "memoryleakfix-fabric-0.5.3+1.21.1.jar",
            "c2me-fabric-mc1.21.1-0.3.0.jar.disabled"
        )
        assertTrue(PotatoBoostCatalog.isPresentAsFile("sodium", files))
        assertTrue(PotatoBoostCatalog.isPresentAsFile("sodium-extra", files))
        assertTrue(PotatoBoostCatalog.isPresentAsFile("lithium", files))
        assertTrue(PotatoBoostCatalog.isPresentAsFile("ferrite-core", files))
        assertTrue(PotatoBoostCatalog.isPresentAsFile("enhanced-block-entities", files))
        assertTrue(PotatoBoostCatalog.isPresentAsFile("memoryleakfix", files))
        // A player-disabled jar counts as present: the self-heal respects the choice.
        assertTrue(PotatoBoostCatalog.isPresentAsFile("c2me", files))
        // Sodium Extra alone must not satisfy plain Sodium, and vice versa.
        assertFalse(PotatoBoostCatalog.isPresentAsFile("sodium", listOf("sodium-extra-fabric-0.6.0.jar")))
        assertFalse(PotatoBoostCatalog.isPresentAsFile("sodium-extra", listOf("sodium-fabric-0.5.11.jar")))
        assertFalse(PotatoBoostCatalog.isPresentAsFile("noisium", files))
    }

    // --- New tests for the Phase 2 performance pass ---

    @Test
    fun `4GB phone on Balanced gets live-RAM clamp when free RAM is low`() {
        // The core Phase 2 fix: a 4 GB phone on BALANCED previously got a fixed 1536 MB heap
        // with no live-RAM check. With only 1.8 GB free, that left ~260 MB for the OS +
        // surfaces + launcher, triggering LMK mid-game. The clamp must now apply to BALANCED.
        val fourGbPhoneBusy = DeviceProfile(
            deviceName = "4GB Busy Phone",
            totalRamMb = 4096,
            availableRamMb = 1800,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 33,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "qcom"
        )

        val plan = PotatoOptimizer.buildPlan(fourGbPhoneBusy, ModLoader.FABRIC)

        assertEquals(PerformanceTier.BALANCED, plan.tier)
        // P0-C 7.3: live budget = 80% of 1800 free - 128 headroom - 128 MobileGlues
        // native reserve = 1440 - 256 = 1184 MB. This wins over the 1536 MB Balanced
        // default, so the heap is reduced to 1184 MB (driver memory stays accounted).
        assertEquals(1184, plan.recommendedMaxMemoryMb)
        assertTrue(plan.jvmArgs.contains("-Xmx1184M"))
        // The tip must explain the reduction so the user understands why the heap shrank.
        assertTrue(plan.tips.any { it.contains("1800 MB of RAM was free") })
    }

    @Test
    fun `4GB phone on Balanced keeps full heap when free RAM is plentiful`() {
        // When free RAM is plentiful, the live budget must NOT shrink the heap below the tier
        // default. This test guards against over-aggressive clamping.
        val fourGbPhoneIdle = DeviceProfile(
            deviceName = "4GB Idle Phone",
            totalRamMb = 4096,
            availableRamMb = 2800,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 33,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "qcom"
        )

        val plan = PotatoOptimizer.buildPlan(fourGbPhoneIdle, ModLoader.FABRIC)

        assertEquals(PerformanceTier.BALANCED, plan.tier)
        // Live budget = 80% of 2800 - 128 = 2240 - 128 = 2112 MB. This is above the 1536 MB
        // tier default, so the tier default wins and the heap stays at 1536 MB.
        assertEquals(1536, plan.recommendedMaxMemoryMb)
        assertTrue(plan.jvmArgs.contains("-Xmx1536M"))
    }

    @Test
    fun `Balanced tier includes DisableExplicitGC and UseStringDeduplication for G1GC`() {
        val phone = DeviceProfile(
            deviceName = "Balanced Phone",
            totalRamMb = 6144,
            availableRamMb = 3200,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 34,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "qcom"
        )

        val plan = PotatoOptimizer.buildPlanForTier(phone, PerformanceTier.BALANCED, ModLoader.FABRIC)

        assertTrue(
            "DisableExplicitGC must be present on Balanced to prevent System.gc() stalls",
            plan.jvmArgs.contains("-XX:+DisableExplicitGC")
        )
        assertTrue(
            "UseStringDeduplication must be present on Balanced G1GC to save 50-100 MB",
            plan.jvmArgs.contains("-XX:+UseStringDeduplication")
        )
        assertTrue(plan.jvmArgs.contains("-XX:+UseG1GC"))
        // v0.7.21: Balanced G1 arm carries the young-gen floor too (with its
        // unlock — order is load-bearing, see the v0.7.19 field crash).
        assertTrue(plan.jvmArgs.contains("-XX:+UnlockExperimentalVMOptions"))
        assertTrue(plan.jvmArgs.contains("-XX:G1NewSizePercent=10"))
        assertTrue(
            plan.jvmArgs.indexOf("-XX:+UnlockExperimentalVMOptions") <
                plan.jvmArgs.indexOf("-XX:G1NewSizePercent=10")
        )
    }

    @Test
    fun `Low tier on a small fixed heap runs the tiny G1 profile and keeps Xms = Xmx`() {
        // Small free-RAM fixture → heap ≤1 GB on 64-bit → the TINY G1 profile
        // (Serial is now 32-bit-only; big-heap Low takes the lean profile,
        // covered by the 6 GB G1 test below).
        val phone = DeviceProfile(
            deviceName = "Low Phone",
            totalRamMb = 3072,
            availableRamMb = 1200,
            cpuCores = 4,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 29,
            gpuVendor = GpuVendor.MALI,
            gpuRendererName = "mali-g52"
        )

        val plan = PotatoOptimizer.buildPlanForTier(phone, PerformanceTier.LOW, ModLoader.FABRIC)

        // 64-bit ≤1 GB → tiny G1 (4M regions, 20 ms target): Serial's young
        // copy is the 1-2 s walking hitch even on small heaps.
        assertTrue(plan.jvmArgs.contains("-XX:+UseG1GC"))
        assertTrue(plan.jvmArgs.contains("-XX:G1HeapRegionSize=4M"))
        assertFalse(plan.jvmArgs.contains("-XX:+UseSerialGC"))
        // This fixture (64-bit, 4 cores) takes the full-tiered Low arm — every
        // tier ships the same warmup pair, Tier4 at HotSpot's default (v0.7.23).
        assertTrue(plan.jvmArgs.contains("-XX:Tier3CompileThreshold=2000"))
        assertTrue(plan.jvmArgs.contains("-XX:Tier4InvocationThreshold=5000"))
        // Shrink ratios are gone on Low too — fixed heap (Xms == Xmx) instead of
        // shrink→grow thrash; Xms must match Xmx exactly.
        assertFalse(plan.jvmArgs.any { it.startsWith("-XX:MinHeapFreeRatio") })
        assertFalse(plan.jvmArgs.any { it.startsWith("-XX:MaxHeapFreeRatio") })
        val lowXmx = plan.jvmArgs.first { it.startsWith("-Xmx") }
        assertTrue(plan.jvmArgs.contains(lowXmx.replace("-Xmx", "-Xms")))
        assertTrue(plan.jvmArgs.contains("-XX:+DisableExplicitGC"))
    }

    @Test
    fun `Potato on a 6GB phone uses G1 — Serial young GCs on a big fixed heap were the1-2s freeze`() {
        // Field report: V2031 (6 GB, heap1.4-2 GB fixed) froze40 →2 FPS for
        // 1-2 s every few seconds while walking. SerialGC young collections
        // copy the WHOLE eden — hundreds of ms per burst — while G1 pauses
        // scale with the live young set (tiny). This is why Balanced (always
        // G1) felt steadier than Potato on the same phone.
        val sixGbPhone = DeviceProfile(
            deviceName = "Vivo V2031",
            totalRamMb = 6144,
            availableRamMb = 3000,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 30,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "qcom atoll SM6115"
        )

        // The instance version is what makes the heap big on-device: the 1.21
        // floor (1400 MB) lifts Potato's 768 default past the G1 gate. Real
        // launches always pass the selected version (as KryonViewModel does).
        val potato = PotatoOptimizer.buildPlanForTier(
            sixGbPhone, PerformanceTier.POTATO, ModLoader.FABRIC, instanceVersion = "1.21.1"
        )
        assertTrue("Big-heap Potato must run G1", potato.jvmArgs.contains("-XX:+UseG1GC"))
        assertFalse(potato.jvmArgs.contains("-XX:+UseSerialGC"))
        // The lean-JVM extras survive the GC swap.
        assertTrue(potato.jvmArgs.contains("-XX:+DisableExplicitGC"))
        assertTrue(potato.jvmArgs.contains("-XX:+ParallelRefProcEnabled"))
        // Warmup contract (field: "17 FPS at start, settles at ~30 after
        // minutes"): sooner Tier3 + HotSpot-default Tier4 (5000, was 10000 —
        // the old value doubled the wait before frame-loop methods reached C2),
        // compiler threads scaled to this 8-core fixture (4), no code-cache cap
        // (the old 48-64m caps could fill on modded instances and force a
        // mid-session sweep+recompile dip), and a bigger initial young gen.
        assertTrue(potato.jvmArgs.contains("-XX:Tier3CompileThreshold=2000"))
        assertTrue(potato.jvmArgs.contains("-XX:Tier4InvocationThreshold=5000"))
        assertTrue(potato.jvmArgs.contains("-XX:CICompilerCount=4"))
        assertFalse(potato.jvmArgs.any { it.startsWith("-XX:ReservedCodeCacheSize") })
        assertTrue(potato.jvmArgs.contains("-XX:G1NewSizePercent=10"))
        // The unlock must PRECEDE the experimental option — order is load-bearing:
        // a JVM that sees G1NewSizePercent first exits before the first frame
        // (field crash on v0.7.19: "must be enabled via -XX:+Unlock...").
        val unlockIdx = potato.jvmArgs.indexOf("-XX:+UnlockExperimentalVMOptions")
        val newSizeIdx = potato.jvmArgs.indexOf("-XX:G1NewSizePercent=10")
        assertTrue("G1NewSizePercent must be preceded by UnlockExperimentalVMOptions", unlockIdx >= 0)
        assertTrue("UnlockExperimentalVMOptions must precede G1NewSizePercent", unlockIdx < newSizeIdx)

        val low = PotatoOptimizer.buildPlanForTier(
            sixGbPhone, PerformanceTier.LOW, ModLoader.FABRIC, instanceVersion = "1.21.1"
        )
        assertTrue("Big-heap Low must run G1", low.jvmArgs.contains("-XX:+UseG1GC"))
        assertFalse(low.jvmArgs.contains("-XX:+UseSerialGC"))

        // Tiny 64-bit heaps: tiny G1 profile (Serial is 32-bit-only now) and
        // full tiered JIT — 2048 > the 1700 C1 gate, so the 2-3 GB class gets C2.
        val tiny = PotatoOptimizer.buildPlanForTier(
            sixGbPhone.copy(totalRamMb = 2048, availableRamMb = 900),
            PerformanceTier.POTATO,
            ModLoader.FABRIC
        )
        assertTrue(tiny.jvmArgs.contains("-XX:+UseG1GC"))
        assertTrue(tiny.jvmArgs.contains("-XX:G1HeapRegionSize=4M"))
        assertFalse(tiny.jvmArgs.contains("-XX:+UseSerialGC"))
        assertTrue(tiny.jvmArgs.contains("-XX:Tier3CompileThreshold=2000"))
        assertTrue(tiny.jvmArgs.contains("-XX:CICompilerCount=4"))
        assertFalse(tiny.jvmArgs.contains("-XX:TieredStopAtLevel=1"))
        // v0.7.23: tiny finally ships the young-gen floor + parallel reference
        // processing that lean/balanced already had — the 512-1024 MB heaps
        // this profile serves are exactly where the "start janky, settles"
        // young-GC storm bites worst.
        assertTrue(tiny.jvmArgs.contains("-XX:+ParallelRefProcEnabled"))
        assertTrue(tiny.jvmArgs.contains("-XX:G1NewSizePercent=10"))
        val tinyUnlock = tiny.jvmArgs.indexOf("-XX:+UnlockExperimentalVMOptions")
        val tinyNewSize = tiny.jvmArgs.indexOf("-XX:G1NewSizePercent=10")
        assertTrue("tiny unlock must precede G1NewSizePercent", tinyUnlock >= 0 && tinyUnlock < tinyNewSize)

        // 32-bit keeps the Serial GC contract (G1 bookkeeping costs more than
        // it saves there); the JIT side changed in v0.7.23 — C1-only is gone
        // everywhere, so 32-bit runs full tiered C2 too (Zalith/Mojo parity:
        // they never gate JIT by bitness either).
        val thirtyTwo = PotatoOptimizer.buildPlanForTier(
            sixGbPhone.copy(is64Bit = false, totalRamMb = 2048, availableRamMb = 900),
            PerformanceTier.POTATO,
            ModLoader.FABRIC
        )
        assertTrue(thirtyTwo.jvmArgs.contains("-XX:+UseSerialGC"))
        assertFalse(thirtyTwo.jvmArgs.contains("-XX:+UseG1GC"))
        assertFalse(thirtyTwo.jvmArgs.contains("-XX:TieredStopAtLevel=1"))
        assertTrue(thirtyTwo.jvmArgs.contains("-XX:CICompilerCount=4"))
    }

    @Test
    fun `High tier includes DisableExplicitGC and UseStringDeduplication`() {
        val phone = DeviceProfile(
            deviceName = "High Phone",
            totalRamMb = 8192,
            availableRamMb = 5000,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 34,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "qcom"
        )

        val plan = PotatoOptimizer.buildPlanForTier(phone, PerformanceTier.HIGH, ModLoader.FABRIC)

        assertTrue(plan.jvmArgs.contains("-XX:+UseG1GC"))
        assertTrue(plan.jvmArgs.contains("-XX:+DisableExplicitGC"))
        assertTrue(plan.jvmArgs.contains("-XX:+UseStringDeduplication"))
    }

    @Test
    fun `instanceVersion heap floor raises small tiers only when the live budget allows it`() {
        val fourGb = DeviceProfile(
            deviceName = "6GB Phone",
            totalRamMb = 6144,
            availableRamMb = 3200,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 34,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "qcom"
        )

        // Modern MC on a 6 GB device: the Potato default (768) is raised to the 1.21
        // floor (1400) because the live budget (80% × 3200 − 128 − 128 MobileGlues
        // reserve = 2304) can afford it.
        val potatoPlan = PotatoOptimizer.buildPlanForTier(
            fourGb, PerformanceTier.POTATO, ModLoader.FABRIC, instanceVersion = "1.21.1"
        )
        assertEquals(1400, potatoPlan.recommendedMaxMemoryMb)
        assertTrue(potatoPlan.jvmArgs.contains("-Xmx1400M"))

        // Busy device: the floor can never push the heap past the live budget
        // (80% × 700 − 128 headroom − 128 MobileGlues native reserve = 304 MB,
        // floored at the 384 MB safety floor).
        val busy = fourGb.copy(availableRamMb = 700)
        val busyPlan = PotatoOptimizer.buildPlanForTier(
            busy, PerformanceTier.POTATO, ModLoader.FABRIC, instanceVersion = "1.21.1"
        )
        assertEquals(384, busyPlan.recommendedMaxMemoryMb)

        // Without a version the legacy tier default is untouched (existing callers/tests).
        val legacyPlan = PotatoOptimizer.buildPlanForTier(fourGb, PerformanceTier.POTATO, ModLoader.FABRIC)
        assertEquals(768, legacyPlan.recommendedMaxMemoryMb)

        // Old MC keeps its modest floor instead of jumping to the modern one.
        val oldMcPlan = PotatoOptimizer.buildPlanForTier(
            fourGb, PerformanceTier.POTATO, ModLoader.FABRIC, instanceVersion = "1.16.5"
        )
        assertEquals(768, oldMcPlan.recommendedMaxMemoryMb)
    }

    @Test
    fun `Potato tier includes MaxTenuringThreshold and SurvivorRatio for SerialGC`() {
        val phone = DeviceProfile(
            deviceName = "Potato Phone",
            totalRamMb = 2048,
            availableRamMb = 900,
            cpuCores = 4,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 29,
            gpuVendor = GpuVendor.POWERVR,
            gpuRendererName = "mt6762"
        )

        val plan = PotatoOptimizer.buildPlanForTier(phone, PerformanceTier.POTATO, ModLoader.FABRIC)

        // 64-bit tiny heap → tiny G1, which sets SurvivorRatio=32 as part of the G1
        // shape. Adding a second, different value on top (the old behaviour) meant the
        // JVM silently took the last one and cancelled the tuning above it.
        assertTrue(plan.jvmArgs.contains("-XX:+UseG1GC"))
        assertTrue(plan.jvmArgs.contains("-XX:MaxTenuringThreshold=15"))
        assertEquals(
            listOf("-XX:SurvivorRatio=32"),
            plan.jvmArgs.filter { it.startsWith("-XX:SurvivorRatio") }
        )
        assertTrue(plan.jvmArgs.contains("-XX:+DisableExplicitGC"))

        // The 32-bit sibling takes SerialGC, which is where SurvivorRatio=8 belongs.
        val serial = PotatoOptimizer.buildPlanForTier(
            phone.copy(is64Bit = false, primaryAbi = "armeabi-v7a", totalRamMb = 2048),
            PerformanceTier.POTATO,
            ModLoader.FABRIC
        )
        assertTrue(serial.jvmArgs.contains("-XX:+UseSerialGC"))
        assertEquals(
            listOf("-XX:SurvivorRatio=8"),
            serial.jvmArgs.filter { it.startsWith("-XX:SurvivorRatio") }
        )
    }

    @Test
    fun `no tier ever passes the same -XX flag twice`() {
        // A duplicate flag does not fail: the JVM takes the last value and the earlier
        // tuning is silently cancelled. The potato profile shipped exactly that
        // (SurvivorRatio=32 from the G1 block, then 8), so this walks every tier on
        // both word sizes and fails on any repeated -XX name.
        val devices = listOf(
            DeviceProfile(
                deviceName = "2 GB 64-bit",
                totalRamMb = 2048, availableRamMb = 900, cpuCores = 4, is64Bit = true,
                primaryAbi = "arm64-v8a", androidApiLevel = 29,
                gpuVendor = GpuVendor.POWERVR, gpuRendererName = "mt6762"
            ),
            DeviceProfile(
                deviceName = "2 GB 32-bit",
                totalRamMb = 2048, availableRamMb = 700, cpuCores = 4, is64Bit = false,
                primaryAbi = "armeabi-v7a", androidApiLevel = 29,
                gpuVendor = GpuVendor.POWERVR, gpuRendererName = "mt6762"
            ),
            DeviceProfile(
                deviceName = "4 GB mid",
                totalRamMb = 4096, availableRamMb = 2400, cpuCores = 8, is64Bit = true,
                primaryAbi = "arm64-v8a", androidApiLevel = 33,
                gpuVendor = GpuVendor.ADRENO, gpuRendererName = "Adreno (TM) 610"
            ),
            DeviceProfile(
                deviceName = "8 GB flagship",
                totalRamMb = 8192, availableRamMb = 5200, cpuCores = 8, is64Bit = true,
                primaryAbi = "arm64-v8a", androidApiLevel = 34,
                gpuVendor = GpuVendor.ADRENO, gpuRendererName = "Adreno (TM) 730"
            )
        )
        for (device in devices) {
            for (tier in PerformanceTier.entries) {
                val plan = PotatoOptimizer.buildPlanForTier(device, tier, ModLoader.FABRIC)
                val flags = plan.jvmArgs.filter { it.startsWith("-XX:") }
                    .map { it.substringBefore('=') }
                val duplicated = flags.groupingBy { it }.eachCount().filterValues { it > 1 }
                assertTrue(
                    "${device.deviceName} / $tier passes the same flag twice: $duplicated",
                    duplicated.isEmpty()
                )
            }
        }
    }

    @Test
    fun `unprobed device with no resolvable vendor gets the compatibility renderer`() {
        // Cold install: the GPU probe has not written its cache yet, so
        // gpuGlEsVersion is 0 and the "measured GLES < 3.1" gate is inactive. When the
        // SoC hints also resolve no vendor there is nothing to route on, and MobileGlues
        // (which needs GLES 3.1+ for its context) is a coin flip that lands on a black
        // screen. GL4ES runs everywhere.
        val unknown = DeviceProfile(
            deviceName = "Unknown stack",
            totalRamMb = 3072,
            availableRamMb = 1500,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 33,
            gpuVendor = GpuVendor.UNKNOWN,
            gpuRendererName = ""
        )
        assertEquals(RendererBackend.GL4ES,
            PotatoOptimizer.buildPlanForTier(unknown, PerformanceTier.BALANCED, ModLoader.FABRIC).recommendedRenderer)

        // A probed stack keeps the modern backend even with the same hint, because the
        // measurement is real (this is the state after GpuProbe.awaitResult).
        assertEquals(RendererBackend.MOBILE_GLUES,
            PotatoOptimizer.buildPlanForTier(unknown.copy(gpuGlEsVersion = 32), PerformanceTier.BALANCED, ModLoader.FABRIC).recommendedRenderer)
    }

    @Test
    fun `potato tier keeps the JVM alive on a heap wall so OOM stays diagnosable`() {
        // ExitOnOutOfMemoryError turns the most likely Potato failure into "process
        // died, exit 1, no exception" — unclassifiable. With the flag off, Minecraft
        // throws the OutOfMemoryError and CrashCauseClassifier can say OUT_OF_MEMORY.
        val phone = DeviceProfile(
            deviceName = "Potato Phone",
            totalRamMb = 2048,
            availableRamMb = 800,
            cpuCores = 4,
            is64Bit = false,
            primaryAbi = "armeabi-v7a",
            androidApiLevel = 29,
            gpuVendor = GpuVendor.UNKNOWN,
            gpuRendererName = "mt6762"
        )
        val potato = PotatoOptimizer.buildPlanForTier(phone, PerformanceTier.POTATO, ModLoader.FABRIC)
        assertFalse(
            "Potato must not hard-exit on OOM",
            potato.jvmArgs.contains("-XX:+ExitOnOutOfMemoryError")
        )
        // Bigger tiers keep the clean exit: their heaps are large enough that a wall
        // means something is genuinely wrong, and a limping JVM is worse.
        PerformanceTier.entries
            .filter { it != PerformanceTier.POTATO }
            .forEach { tier ->
                val args = PotatoOptimizer.buildPlanForTier(phone.copy(is64Bit = true), tier, ModLoader.FABRIC).jvmArgs
                assertTrue("$tier should keep the hard OOM exit", args.contains("-XX:+ExitOnOutOfMemoryError"))
            }
    }

    @Test
    fun `potato tier keeps a deeper DRS floor for weak GPUs`() {
        // With no SoC rule to override it, Potato gets the 35% floor this project
        // already trusts for weak Mali silicon: at a 50% ceiling a weak GPU still blows
        // the frame budget in dense terrain, and the floor is DRS's only room to trade
        // pixels for frames. Higher tiers keep the legacy floor (quality-first).
        val plain = DeviceProfile(
            deviceName = "No SoC rule",
            totalRamMb = 2048,
            availableRamMb = 900,
            cpuCores = 4,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 29,
            gpuVendor = GpuVendor.POWERVR,
            gpuRendererName = "unknown-gpu"
        )
        assertEquals(
            35,
            PotatoOptimizer.buildPlanForTier(plain, PerformanceTier.POTATO, ModLoader.FABRIC).drsFloorPercent
        )
        assertNull(
            PotatoOptimizer.buildPlanForTier(plain, PerformanceTier.BALANCED, ModLoader.FABRIC).drsFloorPercent
        )
    }

    @Test
    fun `legacy retune brings an old LOW profile onto the current tier defaults`() {
        // The profile shape older builds saved on a V2031-class phone: 55% scale,
        // RD6, a 1024 MB heap and the legacy 60 "cap" that launch paths already
        // read as uncapped. The one-time retune must land exactly on today's
        // LOW recommendations without touching anything else.
        val legacy = InstanceSettings(
            maxMemoryMb = 1024,
            resolutionScalePercent = 55,
            targetFpsCap = 60,
            renderDistance = 6
        )
        val retuned = PotatoOptimizer.retuneLegacySettings(
            settings = legacy,
            tier = PerformanceTier.LOW,
            recommendedScalePercent = 45,
            recommendedHeapMb = 1536,
            recommendedRenderDistance = 4,
            shadersActive = false
        )
        assertEquals(1536, retuned.maxMemoryMb)
        assertEquals(45, retuned.resolutionScalePercent)
        assertEquals(260, retuned.targetFpsCap)
        assertEquals(4, retuned.renderDistance)
        // Idempotent: a second pass changes nothing.
        assertEquals(
            retuned,
            PotatoOptimizer.retuneLegacySettings(
                retuned, PerformanceTier.LOW, 45, 1536, 4, shadersActive = false
            )
        )
    }

    @Test
    fun `legacy retune respects shader distance and leaves HIGH profiles alone`() {
        val legacy = InstanceSettings(
            maxMemoryMb = 2560,
            resolutionScalePercent = 100,
            targetFpsCap = 120,
            renderDistance = 12
        )
        // Under shaders the view distance keeps the pack ceiling (6), not the
        // tier's bare-metal distance.
        val shaderRetuned = PotatoOptimizer.retuneLegacySettings(
            settings = legacy.copy(resolutionScalePercent = 55, maxMemoryMb = 1024),
            tier = PerformanceTier.LOW,
            recommendedScalePercent = 45,
            recommendedHeapMb = 1536,
            recommendedRenderDistance = 4,
            shadersActive = true
        )
        assertEquals(6, shaderRetuned.renderDistance)
        assertEquals(45, shaderRetuned.resolutionScalePercent)
        // HIGH keeps its stored shape (only the legacy cap is normalized).
        val high = PotatoOptimizer.retuneLegacySettings(
            settings = legacy,
            tier = PerformanceTier.HIGH,
            recommendedScalePercent = 100,
            recommendedHeapMb = 2560,
            recommendedRenderDistance = 12,
            shadersActive = false
        )
        assertEquals(100, high.resolutionScalePercent)
        assertEquals(12, high.renderDistance)
        assertEquals(260, high.targetFpsCap)
    }

    @Test
    fun `potato throughput retune only migrates the stock legacy profile`() {
        val lowRamLegacy = InstanceSettings(
            resolutionScalePercent = 40,
            renderDistance = 3,
            targetFpsCap = 260,
            framePacing = "peak"
        )
        val lowRamRetuned = PotatoOptimizer.retunePotatoThroughputDefaults(lowRamLegacy, 2048)
        assertEquals(30, lowRamRetuned.resolutionScalePercent)
        assertEquals(3, lowRamRetuned.renderDistance)
        assertEquals(lowRamRetuned, PotatoOptimizer.retunePotatoThroughputDefaults(lowRamRetuned, 2048))

        val highRamLegacy = lowRamLegacy.copy(renderDistance = 4)
        val highRamRetuned = PotatoOptimizer.retunePotatoThroughputDefaults(highRamLegacy, 8192)
        assertEquals(30, highRamRetuned.resolutionScalePercent)
        assertEquals(3, highRamRetuned.renderDistance)

        val custom = lowRamLegacy.copy(resolutionScalePercent = 55, renderDistance = 8)
        assertEquals(custom, PotatoOptimizer.retunePotatoThroughputDefaults(custom, 2048))
        val synced = lowRamLegacy.copy(framePacing = "sync")
        assertEquals(synced, PotatoOptimizer.retunePotatoThroughputDefaults(synced, 2048))
        val numericCap = lowRamLegacy.copy(targetFpsCap = 45)
        assertEquals(numericCap, PotatoOptimizer.retunePotatoThroughputDefaults(numericCap, 2048))
    }

    @Test
    fun `dead JVM flags are not shipped`() {
        // UseFastUnorderedAccesses is not a HotSpot flag; IgnoreUnrecognizedVMOptions
        // swallowed it silently, so it was pure decoration in every tier's arg list.
        DeviceProfile().let { device ->
            PerformanceTier.entries.forEach { tier ->
                val args = PotatoOptimizer.buildPlanForTier(device, tier, ModLoader.FABRIC).jvmArgs
                assertFalse("$tier ships a non-existent JVM flag", args.contains("-XX:+UseFastUnorderedAccesses"))
            }
        }
    }
}
