package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchViabilityTest {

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
