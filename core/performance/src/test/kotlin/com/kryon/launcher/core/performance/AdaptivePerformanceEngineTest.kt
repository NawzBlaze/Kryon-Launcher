package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.GpuVendor
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptivePerformanceEngineTest {

    private fun plan(tier: PerformanceTier, scale: Int) = OptimizationPlan(
        tier = tier,
        suggestedMcVersion = "1.21.1",
        recommendedMaxMemoryMb = 2048,
        recommendedRenderer = RendererBackend.MOBILE_GLUES,
        resolutionScalePercent = scale,
        targetFpsCap = 260,
        enableReducedLauncherAnimations = false,
        jvmArgs = emptyList(),
        tips = emptyList()
    )

    private val flagship = DeviceProfile(
        totalRamMb = 12288, availableRamMb = 6000, cpuCores = 8, is64Bit = true,
        androidApiLevel = 34, gpuVendor = GpuVendor.ADRENO,
        gpuRendererName = "SM8650", gpuGlRendererName = "Adreno (TM) 830", gpuGlEsVersion = 32
    )

    private val potato = DeviceProfile(
        totalRamMb = 2048, availableRamMb = 900, cpuCores = 4, is64Bit = true,
        androidApiLevel = 29, gpuVendor = GpuVendor.ADRENO,
        gpuRendererName = "SM4250", gpuGlRendererName = "Adreno (TM) 610", gpuGlEsVersion = 31
    )

    @Test
    fun `flagship starts at the pinned 100 percent`() {
        val profile = AdaptivePerformanceEngine.profile(flagship, plan(PerformanceTier.HIGH, 100))
        assertEquals(100, profile.initialScalePercent)
        assertEquals(GpuClass.FLAGSHIP, profile.gpuClass)
        assertEquals(260, profile.fpsTarget)
        assertTrue(profile.deviceScore > 80)
    }

    @Test
    fun `weak GPU caps a too-optimistic plan scale`() {
        val profile = AdaptivePerformanceEngine.profile(potato, plan(PerformanceTier.BALANCED, 65))
        assertEquals(55, profile.initialScalePercent)
        assertTrue(profile.minScalePercent in 35..50)
        assertTrue(profile.minScalePercent < profile.initialScalePercent)
    }

    @Test
    fun `soc tuning cap holds a mid-range SoC below its GPU ceiling`() {
        // Adreno 642L classifies MID (cap 70) and the SoC prior also caps at 70;
        // a 100% plan must still start at 70, never above either ceiling.
        val tuning = SocTuningDatabase.lookup("Qualcomm Snapdragon 680", "Adreno (TM) 642L")
        assertNotNull(tuning)
        val device = DeviceProfile(
            totalRamMb = 6144, availableRamMb = 3000, cpuCores = 8, is64Bit = true,
            androidApiLevel = 33, gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "Qualcomm Snapdragon 680", gpuGlRendererName = "Adreno (TM) 642L",
            gpuGlEsVersion = 32
        )
        val profile = AdaptivePerformanceEngine.profile(
            device, plan(PerformanceTier.HIGH, 100), socTuning = tuning
        )
        assertEquals(70, profile.initialScalePercent)
        assertTrue(profile.description.contains("Snapdragon 680"))
    }

    @Test
    fun `thermal state caps the initial scale further`() {
        val profile = AdaptivePerformanceEngine.profile(
            flagship, plan(PerformanceTier.HIGH, 100), ThermalState.HEAVY
        )
        assertEquals(55, profile.initialScalePercent)
        assertEquals(45, profile.fpsTarget)
        assertEquals(10_000L, profile.startupGraceMs) // HIGH base grace, HEAVY is below SEVERE
    }

    @Test
    fun `thermal trim lowers render distance but never below 2`() {
        val profile = AdaptivePerformanceEngine.profile(
            potato, plan(PerformanceTier.POTATO, 55), ThermalState.EMERGENCY
        )
        assertEquals(2, profile.renderDistance)
    }

    @Test
    fun `quality ladder never cuts textures mipmaps or shaders`() {
        val ladder = AdaptivePerformanceEngine.DEFAULT_QUALITY_LADDER
        assertEquals(QualityCut.RESOLUTION_SCALE, ladder.first())
        assertTrue(QualityCut.entries.none { it.name.contains("TEXTURE") || it.name.contains("SHADER") })
        assertEquals(QualityCut.RESOLUTION_SCALE, AdaptivePerformanceEngine.nextCut())
        assertEquals(
            QualityCut.RENDER_DISTANCE,
            AdaptivePerformanceEngine.nextCut(alreadyApplied = setOf(QualityCut.RESOLUTION_SCALE))
        )
        assertNull(
            AdaptivePerformanceEngine.nextCut(alreadyApplied = ladder.toSet())
        )
    }

    @Test
    fun `DRS disabled when already at the floor`() {
        val profile = AdaptivePerformanceEngine.profile(
            potato, plan(PerformanceTier.POTATO, 40)
        )
        assertFalse(profile.enableDynamicResolution)
    }

    @Test
    fun `device score is bounded and flagship outscores potato`() {
        val hi = AdaptivePerformanceEngine.deviceScore(flagship)
        val lo = AdaptivePerformanceEngine.deviceScore(potato)
        assertTrue(hi in 0..100 && lo in 0..100)
        assertTrue(hi > lo + 40)
    }
}
