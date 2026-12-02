package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.GpuVendor
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PotatoOptimizerTest {

    @Test
    fun `2GB device selects Potato Mode and safe heap cap`() {
        val potatoPhone = DeviceProfile(
            totalRamMb = 2048,
            availableRamMb = 1100,
            cpuCores = 4,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 30,
            gpuVendor = GpuVendor.MALI,
            gpuRendererName = "Mali-G52"
        )

        val plan = PotatoOptimizer.buildPlan(potatoPhone, ModLoader.FABRIC, preferShaders = false)

        assertEquals(PerformanceTier.POTATO, plan.tier)
        assertTrue(plan.recommendedMaxMemoryMb <= 768)
        assertEquals(RendererBackend.GL4ES, plan.recommendedRenderer)
        assertEquals(60, plan.resolutionScalePercent)
        assertTrue(plan.enableReducedLauncherAnimations)
    }

    @Test
    fun `8GB Adreno device selects MobileGlues for Fabric`() {
        val flagshipPhone = DeviceProfile(
            totalRamMb = 8192,
            availableRamMb = 4800,
            cpuCores = 8,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 35,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "Adreno (TM) 740"
        )

        val plan = PotatoOptimizer.buildPlan(flagshipPhone, ModLoader.FABRIC, preferShaders = true)

        assertEquals(PerformanceTier.HIGH, plan.tier)
        assertEquals(RendererBackend.MOBILE_GLUES, plan.recommendedRenderer)
        assertEquals(100, plan.resolutionScalePercent)
        assertEquals(false, plan.enableReducedLauncherAnimations)
    }
}
