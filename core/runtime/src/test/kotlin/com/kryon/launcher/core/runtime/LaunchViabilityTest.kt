package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.GpuVendor
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.performance.PotatoOptimizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchViabilityTest {

    /**
     * The two halves of the memory story must agree: `PotatoOptimizer` decides which
     * version to *recommend* from the heap it plans, and this class decides whether
     * that launch is *allowed*. When they disagree the player is told to install a
     * version the launcher then refuses to start — the "it won't launch anything"
     * report from 2 GB phones, whose Potato plan is ~448-512 MB against 1.21.x's
     * ~1400 MB floor.
     *
     * This test is the tripwire: if either the recommendation ladder or
     * BLOCK_RATIO is retuned without the other, it fails.
     */
    @Test
    fun `the version Kryon recommends is never refused by its own memory verdict`() {
        val devices = listOf(
            // 2 GB, 32-bit — the v1.0.18 field-report class.
            DeviceProfile(
                deviceName = "2GB 32-bit", totalRamMb = 2048, availableRamMb = 800,
                cpuCores = 4, is64Bit = false, primaryAbi = "armeabi-v7a",
                androidApiLevel = 29, gpuVendor = GpuVendor.UNKNOWN, gpuRendererName = "mt6762"
            ),
            // 2 GB, 64-bit, Android Go.
            DeviceProfile(
                deviceName = "2GB Go", totalRamMb = 2048, availableRamMb = 900,
                cpuCores = 4, is64Bit = true, primaryAbi = "arm64-v8a",
                androidApiLevel = 29, gpuVendor = GpuVendor.MALI,
                gpuRendererName = "mali-g52", isLowRamDevice = true
            ),
            // 3 GB entry Unisoc (Vivo V2031 class).
            DeviceProfile(
                deviceName = "3GB T606", totalRamMb = 3072, availableRamMb = 1200,
                cpuCores = 8, is64Bit = true, primaryAbi = "arm64-v8a",
                androidApiLevel = 33, gpuVendor = GpuVendor.MALI, gpuRendererName = "ums9230 t606"
            ),
            // 4 GB mid-range, healthy free RAM.
            DeviceProfile(
                deviceName = "4GB", totalRamMb = 4096, availableRamMb = 2048,
                cpuCores = 8, is64Bit = true, primaryAbi = "arm64-v8a",
                androidApiLevel = 31, gpuVendor = GpuVendor.ADRENO, gpuRendererName = "Adreno 618"
            ),
            // 8 GB flagship.
            DeviceProfile(
                deviceName = "8GB flagship", totalRamMb = 8192, availableRamMb = 5000,
                cpuCores = 8, is64Bit = true, primaryAbi = "arm64-v8a",
                androidApiLevel = 34, gpuVendor = GpuVendor.ADRENO, gpuRendererName = "Adreno 740"
            )
        )
        devices.forEach { device ->
            // The auto-selected plan, plus every tier that is guaranteed to honour the
            // live free-RAM budget (HIGH deliberately does not, so a user who forces
            // it onto a starved phone still gets the honest veto).
            val plans = listOf(PotatoOptimizer.buildPlan(device, ModLoader.FABRIC)) +
                listOf(PerformanceTier.POTATO, PerformanceTier.LOW, PerformanceTier.BALANCED)
                    .map { PotatoOptimizer.buildPlanForTier(device, it, ModLoader.FABRIC) }
            plans.forEach { plan ->
                val verdict = LaunchViability.evaluate(
                    minecraftVersion = plan.suggestedMcVersion,
                    plannedHeapMb = plan.recommendedMaxMemoryMb,
                    is64Bit = device.is64Bit,
                    availableRamMb = device.availableRamMb,
                    totalRamMb = device.totalRamMb
                )
                assertFalse(
                    "${device.deviceName}/${plan.tier.name} recommends ${plan.suggestedMcVersion} " +
                        "with a ${plan.recommendedMaxMemoryMb} MB heap, and its own verdict then " +
                        "refuses it: ${verdict.message}",
                    verdict.blocked
                )
            }
        }
    }

    @Test
    fun `the v1_0_18 field report is refused with the real numbers`() {
        // 2.8 GB 32-bit phone, 835 MB free, planned heap 495 MB, Minecraft 26.4.1.
        val verdict = LaunchViability.evaluate(
            minecraftVersion = "26.4.1",
            plannedHeapMb = 495,
            is64Bit = false,
            availableRamMb = 835,
            totalRamMb = 2836
        )
        assertTrue("A 495 MB heap cannot run 26.4.1", verdict.blocked)
        // 495 MB planned, but the live free-RAM budget (835 MB − OS/renderer
        // headroom) leaves 476 MB — which is what the sentence must quote.
        assertEquals(476, verdict.effectiveHeapMb)
        assertTrue(verdict.requiredHeapMb >= 1400)
        assertTrue("Message must name the version", verdict.message.contains("26.4.1"))
        assertTrue("Message must name the heap: ${verdict.message}", verdict.message.contains("476 MB"))
        assertTrue("Message must explain the 32-bit limit", verdict.message.contains("32-bit"))
        // No supported version fits 495 MB (1.16.5 needs 640 MB), so the honest
        // advice is "close apps", not an older build that also cannot run.
        assertNull(verdict.lighterVersion)
        assertTrue(verdict.message.contains("Close other apps"))
    }

    @Test
    fun `a healthy 64-bit phone is not blocked`() {
        val verdict = LaunchViability.evaluate(
            minecraftVersion = "1.21.4",
            plannedHeapMb = 2048,
            is64Bit = true,
            availableRamMb = 4000,
            totalRamMb = 8192
        )
        assertFalse(verdict.blocked)
        assertNull(verdict.lighterVersion)
        assertEquals(2048, verdict.effectiveHeapMb)
    }

    @Test
    fun `a slightly small heap warns without blocking`() {
        // 1.21.4 wants ~1400 MB; 1000 MB is short but not hopeless.
        val verdict = LaunchViability.evaluate(
            minecraftVersion = "1.21.4",
            plannedHeapMb = 1000,
            is64Bit = true,
            availableRamMb = 1600,
            totalRamMb = 4096
        )
        assertFalse(verdict.blocked)
        assertTrue(verdict.tight)
        assertTrue(verdict.message.contains("keep other apps closed"))
    }

    @Test
    fun `32-bit ceiling caps the effective heap even when planning asks for more`() {
        val verdict = LaunchViability.evaluate(
            minecraftVersion = "1.16.5",
            plannedHeapMb = 2048,
            is64Bit = false,
            availableRamMb = 3000,
            totalRamMb = 4096
        )
        assertEquals(700, verdict.effectiveHeapMb)
    }

    @Test
    fun `lighter suggestions get cheaper as the heap shrinks`() {
        assertEquals("1.21.4", LaunchViability.lightestThatFits(1500))
        assertEquals("1.16.5", LaunchViability.lightestThatFits(700))
        assertNull("495 MB fits no supported version", LaunchViability.lightestThatFits(495))
    }
}
