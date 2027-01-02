package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.GpuVendor
import com.kryon.launcher.core.model.PerformanceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HighPerformancePolicyTest {

    private fun device(
        ramMb: Int = 12288,
        cores: Int = 8,
        renderer: String = "Adreno (TM) 830",
        gles: Int = 32,
        lowRamDevice: Boolean = false,
        is64Bit: Boolean = true,
        api: Int = 34
    ) = DeviceProfile(
        totalRamMb = ramMb,
        availableRamMb = ramMb / 2,
        cpuCores = cores,
        is64Bit = is64Bit,
        androidApiLevel = api,
        gpuVendor = GpuVendor.ADRENO,
        gpuRendererName = renderer,
        gpuGlRendererName = renderer,
        gpuGlEsVersion = gles,
        isLowRamDevice = lowRamDevice
    )

    @Test
    fun `confirmed flagship hardware skips the High warning`() {
        assertFalse(HighPerformancePolicy.shouldShowHighWarning(device()))
    }

    @Test
    fun `high ram performance GPU also skips the warning`() {
        val strongGpu = device(renderer = "Adreno (TM) 750")
        assertFalse(HighPerformancePolicy.shouldShowHighWarning(strongGpu))
    }

    @Test
    fun `flagship GPU without a completed GL probe gets the benefit of the doubt`() {
        assertFalse(HighPerformancePolicy.shouldShowHighWarning(device(gles = 0)))
    }

    @Test
    fun `SoC-only flagship hint can skip the warning without a GL probe`() {
        val socOnly = device(gles = 0).copy(
            gpuRendererName = "Snapdragon 8 Gen 2",
            gpuGlRendererName = ""
        )
        assertFalse(HighPerformancePolicy.shouldShowHighWarning(socOnly))
    }

    @Test
    fun `weak or unknown hardware keeps the warning`() {
        assertTrue(HighPerformancePolicy.shouldShowHighWarning(device(renderer = "Adreno (TM) 610", gles = 31)))
        assertTrue(HighPerformancePolicy.shouldShowHighWarning(device(renderer = "unknown", gles = 0)))
        assertTrue(HighPerformancePolicy.shouldShowHighWarning(null))
    }

    @Test
    fun `insufficient memory cores or GLES keeps the warning`() {
        assertTrue(HighPerformancePolicy.shouldShowHighWarning(device(ramMb = 3072)))
        assertTrue(HighPerformancePolicy.shouldShowHighWarning(device(cores = 4)))
        assertTrue(HighPerformancePolicy.shouldShowHighWarning(device(gles = 31)))
    }

    @Test
    fun `Android Go 32 bit and old Android keep the warning`() {
        assertTrue(HighPerformancePolicy.shouldShowHighWarning(device(lowRamDevice = true)))
        assertTrue(HighPerformancePolicy.shouldShowHighWarning(device(is64Bit = false)))
        assertTrue(HighPerformancePolicy.shouldShowHighWarning(device(api = 28)))
    }

    @Test
    fun `capable GPU is not rejected by a separate RAM-only cutoff`() {
        assertFalse(HighPerformancePolicy.shouldShowHighWarning(device(ramMb = 6144)))
    }

    @Test
    fun `automatic shader profile uses capability instead of RAM alone`() {
        assertEquals(
            PerformanceTier.HIGH,
            PotatoOptimizer.buildPlan(device(), preferShaders = true).tier
        )
        val highRamWeakGpu = device(renderer = "Adreno (TM) 610", gles = 31)
        assertEquals(
            PerformanceTier.BALANCED,
            PotatoOptimizer.buildPlan(highRamWeakGpu, preferShaders = true).tier
        )
    }
}
