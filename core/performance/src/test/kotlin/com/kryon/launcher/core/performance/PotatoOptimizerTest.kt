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
    fun `8GB Adreno device selects High and MobileGlues for Fabric`() {
        val flagshipPhone = DeviceProfile(
            deviceName = "Pixel Pro",
            totalRamMb = 8192,
            availableRamMb = 4800,
            cpuCores = 8,
            is64Bit = true,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 35,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "qcom sm8550"
        )

        val plan = PotatoOptimizer.buildPlan(flagshipPhone, ModLoader.FABRIC, preferShaders = true)

        assertEquals(PerformanceTier.HIGH, plan.tier)
        assertEquals(RendererBackend.MOBILE_GLUES, plan.recommendedRenderer)
        assertEquals(100, plan.resolutionScalePercent)
        assertEquals(120, plan.targetFpsCap)
        assertEquals(false, plan.enableReducedLauncherAnimations)
    }
}
