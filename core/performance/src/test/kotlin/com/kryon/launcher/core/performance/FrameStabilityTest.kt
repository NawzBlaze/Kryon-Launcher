package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameStabilityTest {

    @Test
    fun `aligned caps are the panel rate and its whole divisors`() {
        assertEquals(listOf(60, 30), FrameStability.alignedCaps(60))
        assertEquals(listOf(90, 45, 30), FrameStability.alignedCaps(90))
        // 120 / 3 = 40 and 120 / 4 = 30 both land on vsync; 45 does not.
        assertEquals(listOf(120, 60, 40, 30), FrameStability.alignedCaps(120))
        // A non-divisor (45 fps on a 60 Hz panel) must never be offered.
        assertFalse(FrameStability.alignedCaps(60).contains(45))
    }

    @Test
    fun `sustained rate is a low percentile, not the mean`() {
        // 60, 60, 60, 30, 12 → the mean (44) describes nothing anyone felt.
        // With five samples p20 *is* the worst one, which is the conservative
        // answer: a cap must not be chosen from an optimistic tail.
        assertEquals(12, FrameStability.sustainedFps(listOf(60, 60, 60, 30, 12)))
        // A real session writes ~60 samples; a fifth of them at 30 or below.
        val session = List(48) { 60 } + List(12) { 30 }
        assertEquals(30, FrameStability.sustainedFps(session))
        // A flat session reports itself.
        assertEquals(60, FrameStability.sustainedFps(List(20) { 60 }))
        // Stalls (0/1) are not performance data.
        assertEquals(60, FrameStability.sustainedFps(listOf(1, 0, 60, 60, 1, 60)))
        assertEquals(0, FrameStability.sustainedFps(emptyList()))
        assertEquals(0, FrameStability.sustainedFps(listOf(0, 1, 0)))
    }

    @Test
    fun `a device that held the panel rate is capped at the panel rate`() {
        // The old default paced 2x the panel (180 on a 90 Hz A14). Frames nobody
        // can see still cost heat, so the answer is the panel rate itself.
        assertEquals(90, FrameStability.recommendCap(panelHz = 90, sustainedFps = 88, drsHitFloor = false))
        assertEquals(60, FrameStability.recommendCap(panelHz = 60, sustainedFps = 60, drsHitFloor = false))
    }

    @Test
    fun `an unmeasured panel keeps the engine ceiling`() {
        assertEquals(FrameStability.MAX_CAP, FrameStability.recommendCap(panelHz = 0, sustainedFps = 0, drsHitFloor = false))
        // Unknown measurement on a known panel: aim for the panel rate.
        assertEquals(60, FrameStability.recommendCap(panelHz = 60, sustainedFps = 0, drsHitFloor = true))
    }

    @Test
    fun `resolution range left means keep the panel rate`() {
        assertEquals(
            90,
            FrameStability.recommendCap(panelHz = 90, sustainedFps = 55, drsHitFloor = false)
        )
    }

    @Test
    fun `drs exhausted and short of the panel rate drops to a holdable cadence`() {
        // A14-class: 90 Hz panel, measured 40, resolution already at its floor.
        // 40 is under 85% of 90, so the highest aligned cap it holds is 30.
        assertEquals(30, FrameStability.recommendCap(panelHz = 90, sustainedFps = 40, drsHitFloor = true))
        // Half the panel is a legal cadence and a device measured there gets it.
        assertEquals(45, FrameStability.recommendCap(panelHz = 90, sustainedFps = 45, drsHitFloor = true))
        // 60 Hz panel: 45 is not a divisor of 60, so 50 FPS settles on 30 rather
        // than a cadence that alternates 16.7/33.3 ms forever.
        assertEquals(30, FrameStability.recommendCap(panelHz = 60, sustainedFps = 50, drsHitFloor = true))
        // 120 Hz panel measuring 70 → 60 (the next divisor down).
        assertEquals(60, FrameStability.recommendCap(panelHz = 120, sustainedFps = 70, drsHitFloor = true))
    }

    @Test
    fun `a device one drop short of the panel rate keeps the panel rate`() {
        // 80 on a 90 Hz panel is 89% of it: halving that would throw away frames the
        // device demonstrably shows.
        assertEquals(90, FrameStability.recommendCap(panelHz = 90, sustainedFps = 80, drsHitFloor = true))
        assertEquals(120, FrameStability.recommendCap(panelHz = 120, sustainedFps = 105, drsHitFloor = true))
        // Just under the band flips it.
        assertEquals(60, FrameStability.recommendCap(panelHz = 120, sustainedFps = 100, drsHitFloor = true))
    }

    @Test
    fun `peak pacing collapses to display sync where it cannot be held`() {
        // Weak hardware: PEAK is indistinguishable from unlimited.
        assertEquals("sync", FrameStability.effectivePacing("peak", 90, 45, weakDevice = true))
        // Strong hardware that measured the panel rate keeps the low-latency mode.
        assertEquals("peak", FrameStability.effectivePacing("peak", 120, 120, weakDevice = false))
        // A device that fell short keeps peak only if the player asked and it is strong.
        assertEquals("sync", FrameStability.effectivePacing("peak", 60, 45, weakDevice = false))
        // An explicit player choice is never rewritten.
        assertEquals("sync", FrameStability.effectivePacing("sync", 90, 40, weakDevice = true))
    }

    @Test
    fun `session record round-trips and rejects junk`() {
        val text = FrameStability.formatRecord(sustainedFps = 43, drsHitFloor = true, panelHz = 90, atMs = 1_700_000_000_000L)
        val parsed = FrameStability.parseRecord(text)!!
        assertEquals(43, parsed.sustainedFps)
        assertTrue(parsed.drsHitFloor)
        assertEquals(90, parsed.panelHz)
        assertEquals(1_700_000_000_000L, parsed.measuredAtMs)

        assertNull(FrameStability.parseRecord(null))
        assertNull(FrameStability.parseRecord(""))
        assertNull(FrameStability.parseRecord("garbage"))
        assertNull(FrameStability.parseRecord("sustained=abc;panel=90"))
        // Out-of-range values are clamped, never trusted blindly.
        val clamped = FrameStability.parseRecord("sustained=9999;drsFloor=0;panel=90;at=1")!!
        assertEquals(FrameStability.MAX_CAP, clamped.sustainedFps)
    }
}
