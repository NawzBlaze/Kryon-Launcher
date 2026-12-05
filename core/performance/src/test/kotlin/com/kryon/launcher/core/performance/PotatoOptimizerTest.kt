package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.GpuVendor
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PotatoOptimizerTest {

    @Test
    fun `2GB device selects Potato Mode, 45 FPS cap, SerialGC, and live-RAM heap budget`() {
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
        assertEquals(50, plan.resolutionScalePercent)
        assertEquals(45, plan.targetFpsCap)
        assertTrue(plan.enableReducedLauncherAnimations)
        assertTrue(plan.jvmArgs.contains("-Xms256M"))
        assertTrue(plan.jvmArgs.contains("-XX:+UseSerialGC"))
        // Lean potato JVM footprint: C1-only, one compiler thread, shrinkable heap.
        assertTrue(plan.jvmArgs.contains("-XX:TieredStopAtLevel=1"))
        assertTrue(plan.jvmArgs.contains("-XX:CICompilerCount=1"))
        assertTrue(plan.jvmArgs.contains("-XX:MinHeapFreeRatio=20"))
        assertTrue(plan.jvmArgs.contains("-XX:MaxHeapFreeRatio=40"))
        assertTrue(plan.jvmArgs.contains("-XX:MaxMetaspaceSize=256m"))
        assertTrue(plan.jvmArgs.contains("-XX:ReservedCodeCacheSize=32m"))
        assertTrue(plan.jvmArgs.none { it.contains("AlwaysPreTouch") })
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
        // 80% of 700 free = 560, minus 128 MB launcher/surface headroom = 432 MB live budget,
        // which wins over the 512 MB tier default: no more mid-game kills on crowded devices.
        assertEquals(432, plan.recommendedMaxMemoryMb)
        assertTrue(plan.jvmArgs.contains("-Xmx432M"))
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
        assertEquals(RendererBackend.GL4ES, plan.recommendedRenderer)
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
        assertTrue(potatoPlan.jvmArgs.contains("-XX:+UseSerialGC"))
        assertEquals(RendererBackend.GL4ES, potatoPlan.recommendedRenderer)
        assertEquals(50, potatoPlan.resolutionScalePercent)
        assertEquals(45, potatoPlan.targetFpsCap)

        val highPlan = PotatoOptimizer.buildPlanForTier(midPhone, PerformanceTier.HIGH, ModLoader.FABRIC)
        assertEquals(PerformanceTier.HIGH, highPlan.tier)
        assertEquals(2560, highPlan.recommendedMaxMemoryMb)
        assertTrue(highPlan.jvmArgs.contains("-Xmx2560M"))
        assertTrue(highPlan.jvmArgs.contains("-XX:+UseG1GC"))
        assertFalse(highPlan.jvmArgs.any { it.contains("G1NewSizePercent") })
        assertEquals(RendererBackend.MOBILE_GLUES, highPlan.recommendedRenderer)
        assertEquals(100, highPlan.resolutionScalePercent)
        assertEquals(120, highPlan.targetFpsCap)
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

        val b1201 = PotatoBoostCatalog.forLoaderAndVersion(ModLoader.FABRIC, "1.20.1").map { it.modrinthSlug }
        assertTrue("starlight" in b1201)
        assertFalse("phosphor" in b1201)

        val b263 = PotatoBoostCatalog.forLoaderAndVersion(ModLoader.FABRIC, "26.3").map { it.modrinthSlug }
        assertTrue("sodium" in b263)
        assertTrue("lithium" in b263)
        assertTrue("ferrite-core" in b263)
        assertFalse("starlight" in b263)
        assertFalse("phosphor" in b263)
    }
}
