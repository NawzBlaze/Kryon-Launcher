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
    fun `2GB device selects Potato Mode, 30 FPS cap, SerialGC, and safe heap cap`() {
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
        assertTrue(plan.recommendedMaxMemoryMb <= 768)
        assertEquals(RendererBackend.GL4ES, plan.recommendedRenderer)
        assertEquals(50, plan.resolutionScalePercent)
        assertEquals(30, plan.targetFpsCap)
        assertTrue(plan.enableReducedLauncherAnimations)
        assertTrue(plan.jvmArgs.contains("-Xms256M"))
        assertTrue(plan.jvmArgs.contains("-XX:+UseSerialGC"))
        assertTrue(plan.jvmArgs.none { it.contains("AlwaysPreTouch") })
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
            gpuRendererName = "qcom",
            glesVersion = "3.2",
            glesMajor = 3,
            glesMinor = 2
        )

        val potatoPlan = PotatoOptimizer.buildPlanForTier(midPhone, PerformanceTier.POTATO, ModLoader.FABRIC)
        assertEquals(PerformanceTier.POTATO, potatoPlan.tier)
        assertEquals(768, potatoPlan.recommendedMaxMemoryMb)
        assertTrue(potatoPlan.jvmArgs.contains("-Xmx768M"))
        assertTrue(potatoPlan.jvmArgs.contains("-XX:+UseSerialGC"))
        assertEquals(RendererBackend.GL4ES, potatoPlan.recommendedRenderer)
        assertEquals(50, potatoPlan.resolutionScalePercent)
        assertEquals(30, potatoPlan.targetFpsCap)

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

        // The total-RAM model alone gave 563 here. That number assumed all 1024 MB is the app's
        // to divide, which ignores that this device simultaneously reports only 512 MB available -
        // a reading that says Android is already using half of it. The ceiling therefore also
        // observes availability (0.95 of it), giving 486; the hard invariant is unchanged: the
        // plan may never exceed the ceiling, and the ceiling may never exceed the ABI cap.
        val ceiling = PotatoOptimizer.safeDeviceHeapCeilingMb(lowRam32)
        assertTrue("32-bit ceiling must stay under the 700 MB ABI cap, was $ceiling", ceiling <= 700)
        assertTrue("ceiling must not exceed 55% of total RAM, was $ceiling", ceiling <= 563)
        val plan = PotatoOptimizer.buildPlanForTier(lowRam32, PerformanceTier.HIGH, overrideMaxMemoryMb = 2048)
        assertTrue("plan heap ${plan.recommendedMaxMemoryMb} must not exceed ceiling $ceiling",
            plan.recommendedMaxMemoryMb <= ceiling)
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

    @Test
    fun `MobileGlues is never selected on a device without OpenGL ES 3`() {
        // Upstream MobileGlues documents "host OpenGL ES 3.x (best on 3.2, minimum 3.0)"; GL4ES
        // needs GLES 2.0. Selecting MobileGlues on a GLES 2.x device crashed inside the game with
        // no actionable message, so the renderer choice must respect the reported capability.
        fun device(gles: String, major: Int, minor: Int) = DeviceProfile(
            deviceName = "Test",
            totalRamMb = 6144,
            availableRamMb = 4096,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 33,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "adreno",
            glesVersion = gles,
            glesMajor = major,
            glesMinor = minor
        )

        val gles20 = PotatoOptimizer.buildPlanForTier(device("2.0", 2, 0), PerformanceTier.HIGH, ModLoader.FABRIC)
        assertEquals(RendererBackend.GL4ES, gles20.recommendedRenderer)
        assertTrue(
            "the downgrade must be explained in plain language",
            gles20.tips.any { it.contains("OpenGL ES 3.0", ignoreCase = true) }
        )

        val gles30 = PotatoOptimizer.buildPlanForTier(device("3.0", 3, 0), PerformanceTier.HIGH, ModLoader.FABRIC)
        assertEquals(RendererBackend.MOBILE_GLUES, gles30.recommendedRenderer)

        val gles32 = PotatoOptimizer.buildPlanForTier(device("3.2", 3, 2), PerformanceTier.HIGH, ModLoader.FABRIC)
        assertEquals(RendererBackend.MOBILE_GLUES, gles32.recommendedRenderer)

        // Unknown capability must fall back to the renderer with the lowest requirement, never
        // silently assume ES 3.x and crash on the device.
        val unknown = PotatoOptimizer.buildPlanForTier(device("", 0, 0), PerformanceTier.HIGH, ModLoader.FABRIC)
        assertEquals(RendererBackend.GL4ES, unknown.recommendedRenderer)

        // POTATO always wants GL4ES regardless of capability.
        val potato = PotatoOptimizer.buildPlanForTier(device("3.2", 3, 2), PerformanceTier.POTATO, ModLoader.FABRIC)
        assertEquals(RendererBackend.GL4ES, potato.recommendedRenderer)
    }

    /**
     * A heap ceiling that only looks at total RAM will happily reserve 3.4 GB on a 6 GB phone that
     * currently has 1.9 GB free. `-Xmx` is a reservation, so this is not an instant failure - it
     * fails later, as the game being killed mid-world. The ceiling must observe both.
     */
    @Test
    fun `heap ceiling responds to available memory, not just total RAM`() {
        fun phone(avail: Int) = DeviceProfile(
            deviceName = "Vivo Y51A",
            totalRamMb = 6144,
            availableRamMb = avail,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 33,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "adreno",
            glesVersion = "3.2",
            glesMajor = 3,
            glesMinor = 2
        )

        val loaded = PotatoOptimizer.safeDeviceHeapCeilingMb(phone(1900))
        val idle = PotatoOptimizer.safeDeviceHeapCeilingMb(phone(4000))

        assertTrue("a loaded device must not be given a bigger ceiling, got $loaded vs $idle",
            loaded <= idle)
        assertTrue("ceiling must still respect 55% of total RAM, was $loaded",
            loaded <= (6144 * 0.55f).toInt())
        assertTrue("the clamped ceiling must stay usable (>= 1024), was $loaded", loaded >= 1024)
        // And the tier heap is clamped by it, not the other way round.
        val plan = PotatoOptimizer.buildPlanForTier(phone(1900), PerformanceTier.BALANCED)
        assertTrue(plan.recommendedMaxMemoryMb <= loaded)
    }

    @Test
    fun `an implausible availability reading does not collapse the ceiling`() {
        // Some OEM builds have shipped a zeroed/garbage availMem. Falling back to the total-RAM
        // model is better than clamping every such device to the 384 MB floor.
        val zeroed = DeviceProfile(
            deviceName = "Broken reading",
            totalRamMb = 6144,
            availableRamMb = 0,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 33,
            gpuVendor = GpuVendor.UNKNOWN,
            gpuRendererName = "unknown"
        )
        assertEquals(3379, PotatoOptimizer.safeDeviceHeapCeilingMb(zeroed))
    }

}
