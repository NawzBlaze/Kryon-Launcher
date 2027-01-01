package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameStabilityTest {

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
    fun `the cap is the panel rate, at every common refresh rate`() {
        // Field report 2026-12: "agar display 120 Hz support karta hai to 120 tak aana
        // chahiye". 60 Hz → 60, 90 → 90, 120 → 120, 144 → 144.
        assertEquals(60, FrameStability.recommendCap(60))
        assertEquals(90, FrameStability.recommendCap(90))
        assertEquals(120, FrameStability.recommendCap(120))
        assertEquals(144, FrameStability.recommendCap(144))
        // 30 Hz panels are the floor; the engine ceiling is the answer when no panel
        // rate is known at all (old configs, pre-probe launches).
        assertEquals(30, FrameStability.recommendCap(30))
        assertEquals(FrameStability.MAX_CAP, FrameStability.recommendCap(0))
        assertEquals(FrameStability.MAX_CAP, FrameStability.recommendCap(-1))
    }

    @Test
    fun `peak restores render ahead and explicit lower caps remain honored`() {
        // The 1.0.7/1.0.15 default: null means no numeric override, so use 2x
        // the panel bounded by the engine ceiling.
        assertEquals(120, FrameStability.capFor(60, null))
        assertEquals(180, FrameStability.capFor(90, null))
        assertEquals(240, FrameStability.capFor(120, null))
        assertEquals(FrameStability.MAX_CAP, FrameStability.capFor(144, null))
        // A profile's own lower ceiling is honoured (a 45 FPS battery profile).
        assertEquals(45, FrameStability.capFor(120, 45))
        // Legacy values cannot become a new hard cap through a direct caller either.
        assertEquals(120, FrameStability.capFor(60, 60))
        assertEquals(240, FrameStability.capFor(120, 120))
        // A numeric engine ceiling is an explicit tuner override, not a hidden panel clamp.
        assertEquals(FrameStability.MAX_CAP, FrameStability.capFor(60, FrameStability.MAX_CAP))
        // An unknown panel with no choice still resolves to the engine ceiling.
        assertEquals(FrameStability.MAX_CAP, FrameStability.capFor(0, null))
    }

    @Test
    fun `stored legacy defaults use the pacing default instead of a hard cap`() {
        assertNull(FrameStability.storedCapFor(60))
        assertNull(FrameStability.storedCapFor(120))
        assertNull(FrameStability.storedCapFor(FrameStability.MAX_CAP))
        assertEquals(45, FrameStability.storedCapFor(45))
        // A normal stored profile restores Peak's 2x panel target on a 60 Hz phone.
        assertEquals(
            120,
            FrameStability.capFor(60, FrameStability.storedCapFor(FrameStability.MAX_CAP))
        )
        assertEquals(
            120,
            FrameStability.capFor(60, FrameStability.storedCapFor(60))
        )
    }

    @Test
    fun `match display stays panel capped and uncapped uses the engine ceiling`() {
        assertEquals(60, FrameStability.capFor(60, null, pacing = "sync"))
        assertEquals(90, FrameStability.capFor(90, null, pacing = "sync"))
        assertEquals(45, FrameStability.capFor(120, 45, pacing = "sync"))
        assertEquals(
            FrameStability.MAX_CAP,
            FrameStability.capFor(60, null, uncapped = true)
        )
        assertEquals(
            FrameStability.MAX_CAP,
            FrameStability.capFor(90, 45, pacing = "uncapped")
        )
    }

    @Test
    fun `the panel target is the largest rate any source reported`() {
        // Probe said 60 (taken before the window asked for a fast mode), the session
        // measured 120: the session is the truth and must not be throttled.
        assertEquals(120, FrameStability.panelTarget(60, 120))
        assertEquals(120, FrameStability.panelTarget(120, 60))
        assertEquals(90, FrameStability.panelTarget(0, 90, 60))
        // Nothing usable reported → 0 means "unknown panel", handled by recommendCap.
        assertEquals(0, FrameStability.panelTarget(0, 0))
        assertEquals(0, FrameStability.panelTarget())
        // Absurd reports are clamped, never trusted past a phone panel.
        assertEquals(240, FrameStability.panelTarget(60, 1000))
    }

    @Test
    fun `peak pacing stays peak even where the panel cannot be held`() {
        // Weak hardware keeps PEAK (render ahead, vsync off): collapsing to
        // DISPLAY_SYNC enabled vsync, whose missed-swap quantization halved
        // exactly these devices (20 ms frames presenting at 30 FPS).
        assertEquals("peak", FrameStability.effectivePacing("peak", 90, 45, weakDevice = true))
        assertEquals("peak", FrameStability.effectivePacing("peak", 120, 120, weakDevice = false))
        assertEquals("peak", FrameStability.effectivePacing("peak", 60, 45, weakDevice = false))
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

    @Test
    fun `latest session never falls back to an older benchmark`() {
        val oldBenchmark = LatestBenchmarkSnapshot(
            recordedAtMillis = 1_000,
            averageFps = 18.0,
            minimumFps = 4,
            p1LowFps = 4,
            p95Fps = 25,
            stutterSeconds = 10,
            durationSeconds = 60,
            samples = listOf(18, 18)
        )
        val newSession = SessionPerformance(
            sustainedFps = 31,
            drsHitFloor = false,
            panelHz = 60,
            measuredAtMs = 2_000,
            averageFps = 35,
            worstFps = 19,
            sampleCount = 2,
            durationSeconds = 2
        )
        val selected = FrameStability.latestSession(newSession, oldBenchmark)
        assertEquals(LatestSession.Record(newSession), selected)
        assertEquals(35.0, (selected as LatestSession.Record).averageFps, 0.001)

        val newerBenchmark = oldBenchmark.copy(recordedAtMillis = 3_000, averageFps = 42.0)
        assertEquals(
            LatestSession.Benchmark(newerBenchmark),
            FrameStability.latestSession(newSession, newerBenchmark)
        )
        assertEquals(null, FrameStability.latestSession(null, null))
    }

    @Test
    fun `the session record carries the statistics the report needs`() {
        val text = FrameStability.formatRecord(
            sustainedFps = 96,
            drsHitFloor = false,
            panelHz = 120,
            atMs = 1_700_000_000_000L,
            averageFps = 104,
            worstFps = 41,
            sampleCount = 240,
            durationSeconds = 240,
            renderer = "mobileglues",
            scalePercent = 55,
            minecraftVersion = "1.21.1"
        )
        val parsed = FrameStability.parseRecord(text)!!
        assertEquals(104, parsed.averageFps)
        assertEquals(41, parsed.worstFps)
        assertEquals(240, parsed.sampleCount)
        assertEquals(240, parsed.durationSeconds)
        assertEquals("mobileglues", parsed.renderer)
        assertEquals(55, parsed.scalePercent)
        assertEquals("1.21.1", parsed.minecraftVersion)

        // A record written before these fields existed still parses — the launcher must not
        // forget a session just because it was measured by an older build.
        val legacy = FrameStability.parseRecord("sustained=43;drsFloor=1;panel=90;at=5")!!
        assertEquals(43, legacy.sustainedFps)
        assertEquals(0, legacy.sampleCount)
        assertEquals(0, legacy.averageFps)
        assertEquals("", legacy.renderer)
        assertEquals(0, legacy.scalePercent)
        assertEquals("", legacy.minecraftVersion)
        // The display model can still use the sustained value from this legacy record
        // instead of turning a valid old session into a misleading zero-FPS report.
        assertEquals(43.0, LatestSession.Record(legacy).averageFps, 0.001)

        // No statistics line when there is nothing to say: a zero sample count must not
        // produce `avg=0;n=0`, which would read as "measured zero FPS".
        val bare = FrameStability.formatRecord(43, false, 90, 5L)
        assertFalse(bare.contains("avg="))
        assertFalse(bare.contains("n="))
    }
}
