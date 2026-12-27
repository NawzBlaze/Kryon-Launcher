package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicScaleControllerTest {

    @Test
    fun `slow frames step down one5 percent step after two consecutive evaluations`() {
        val c = DynamicScaleController(ceilingPercent = 75)
        // First slow sample only seeds the EMA and starts the streak.
        assertNull(c.onSample(30.0))
        // EMA is now 30 (> 16.6) and the streak reaches 2 → down one step.
        assertEquals(70, c.onSample(30.0))
        assertEquals(70, c.currentPercent)
    }

    @Test
    fun `fast frames restore one step only after four consecutive evaluations`() {
        val c = DynamicScaleController(ceilingPercent = 75)
        c.resumeAt(60)
        // Three fast evaluations: streak builds but no step yet.
        repeat(3) { assertNull(c.onSample(10.0)) }
        // Fourth consecutive fast evaluation → one step back up.
        assertEquals(65, c.onSample(10.0))
        // Never above the user's pinned ceiling, no matter how fast.
        repeat(40) { c.onSample(8.0) }
        assertEquals(75, c.currentPercent)
    }

    @Test
    fun `comfortable-band frame times never move the scale`() {
        // The EMA seeds inside the 13–16.6 ms band and stays there: no streak
        // may advance, so the scale must hold for as long as the scene sits
        // comfortably inside the budget.
        val c = DynamicScaleController(ceilingPercent = 75)
        assertNull(c.onSample(15.0))
        repeat(50) { assertNull(c.onSample(15.5)) }
        assertEquals(75, c.currentPercent)
    }

    @Test
    fun `a steady 60 FPS keeps the full scale`() {
        val c = DynamicScaleController(ceilingPercent = 75)
        repeat(60) { assertNull(c.onSample(1000.0 / 60)) }
        assertEquals(75, c.currentPercent)
    }

    @Test
    fun `60 Hz panel gives resolution back when frames sit at the panel rate`() {
        // Regression: fast thresholds BELOW the panel-rate floor (16.7 ms)
        // can never trigger while maxFps paces to 60 Hz, so DRS only ever
        // stepped down. The fast band is 1.05x target (17.5 ms) — an EMA
        // at the panel rate counts as recoverable and the scale climbs.
        val c = DynamicScaleController(ceilingPercent = 75, targetFrameMs = 1000.0 / 60)
        c.resumeAt(60)
        repeat(3) { assertNull(c.onSample(16.7)) }
        assertEquals(65, c.onSample(16.7))
    }

    @Test
    fun `60 Hz panel does not step down at a steady panel rate`() {
        // 16.7 ms is exactly the 60 Hz budget: slow threshold is 20.8 ms,
        // fast is 17.5 ms — the panel-rate EMA sits in the neutral band.
        val c = DynamicScaleController(ceilingPercent = 75, targetFrameMs = 1000.0 / 60)
        repeat(30) { assertNull(c.onSample(1000.0 / 60)) }
        assertEquals(75, c.currentPercent)
    }

    @Test
    fun `120 Hz panel steps down only when clearly below its budget`() {
        // 12 ms on a 120 Hz panel (8.3 ms budget) is over the slow
        // threshold (10.4 ms): a genuinely heavy scene borrows resolution.
        // (A fixed 17.5 ms rule would have called this comfortable.)
        val c = DynamicScaleController(ceilingPercent = 100, targetFrameMs = 1000.0 / 120)
        assertNull(c.onSample(12.0))
        assertEquals(95, c.onSample(12.0))
    }

    @Test
    fun `120 Hz panel climbs back at a steady panel rate`() {
        // The panel-rate EMA (8.33 ms) is inside the fast band (8.75 ms),
        // so DRS recovers instead of staying pinned at the floor.
        val c = DynamicScaleController(ceilingPercent = 100, targetFrameMs = 1000.0 / 120)
        c.resumeAt(50)
        repeat(3) { assertNull(c.onSample(1000.0 / 120)) }
        assertEquals(55, c.onSample(1000.0 / 120))
    }

    @Test
    fun `never steps below the50 percent floor`() {
        val c = DynamicScaleController(ceilingPercent = 75, minPercent = 50)
        c.resumeAt(50)
        repeat(10) { assertNull(c.onSample(60.0)) }
        assertEquals(50, c.currentPercent)
        // From the ceiling, a catastrophic scene lands at floor+step first,
        // then a double-step finishes to the floor — never past it.
        val hot = DynamicScaleController(ceilingPercent = 75, minPercent = 50)
        assertNull(hot.onSample(60.0))
        assertEquals(55, hot.onSample(60.0))
        assertNull(hot.onSample(60.0))
        assertEquals(50, hot.onSample(60.0))
        repeat(6) { assertNull(hot.onSample(60.0)) }
        assertEquals(50, hot.currentPercent)
    }

    @Test
    fun `ceiling is a hard quality guard even when the caller misbehaves`() {
        val c = DynamicScaleController(ceilingPercent = 65, minPercent = 50)
        assertEquals(65, c.currentPercent)
        // resumeAt can never lift the scale above the pinned slider value.
        assertEquals(65, c.resumeAt(90))
        assertEquals(65, c.currentPercent)
        // ...and the floor still binds from below.
        assertEquals(50, c.resumeAt(10))
    }

    @Test
    fun `shader sessions get a working range below the classic50 floor`() {
        // The shader render-scale cap can pin the ceiling at 40% — a fixed 50
        // floor would sit above the ceiling and freeze the controller. The
        // adaptive floor becomes ceiling-10 (30 here) so DRS still has a range
        // while never exceeding the cap.
        val c = DynamicScaleController(ceilingPercent = 40)
        assertEquals(30, c.minPercent)
        assertEquals(40, c.currentPercent)
        // Slow frames step down to the floor…
        assertNull(c.onSample(30.0))
        assertEquals(35, c.onSample(30.0))
        repeat(6) { c.onSample(40.0) }
        assertEquals(30, c.currentPercent)
        // …and the cap is still a hard ceiling on the way back up. The EMA
        // has to travel from ~40 ms down through the band to under 13 ms first
        // (alpha=1/30 ≈ 59 samples) before the up-streak even starts — give it
        // room, then verify the ceiling holds.
        repeat(120) { c.onSample(8.0) }
        assertEquals(40, c.currentPercent)
    }

    @Test
    fun `step cooldown prevents resize storms on devices below the60fps budget`() {
        // Field: a 30 FPS phone (33 ms/frame) is PERMANENTLY above the16.6 ms
        // down-threshold — without a cooldown it fired setFixedSize every ~2 s
        // (a ~13-step resize storm in30 s) and the Galaxy A14 surface died
        // mid-storm: black screen with the FPS chip still counting.
        val c = DynamicScaleController(ceilingPercent = 75, minStepIntervalMs = 10_000L)
        assertNull(c.onSample(30.0, nowMs = 0L))          // streak1
        assertEquals(70, c.onSample(30.0, nowMs = 1_000L)) // fires; lastStep=1000
        // Permanently-slow evals: the next step must wait out the cooldown.
        assertNull(c.onSample(30.0, nowMs = 2_000L))
        assertNull(c.onSample(30.0, nowMs = 5_000L))
        assertEquals(70, c.currentPercent)
        // Interval elapsed (11000-1000 =10000): exactly one step applies.
        assertEquals(65, c.onSample(30.0, nowMs = 11_000L))
    }

    @Test
    fun `loading stalls and garbage samples are ignored`() {
        val c = DynamicScaleController(ceilingPercent = 75)
        // Pause-menu / world-load stall: > 500 ms is not rendering load.
        assertNull(c.onSample(5000.0))
        assertNull(c.onSample(-1.0))
        assertNull(c.onSample(0.0))
        // The EMA never saw them: a normal slow sample still needs the full
        // two-evaluation streak from a clean slate.
        assertNull(c.onSample(30.0))
        assertEquals(70, c.onSample(30.0))
    }

    @Test
    fun `heavy frames double-step instead of inching down`() {
        // 50 ms on a 60 Hz panel is > 2x the slow threshold (20.8 ms) but
        // below the catastrophic band: one proven down-step travels 10%.
        val c = DynamicScaleController(ceilingPercent = 75, targetFrameMs = 1000.0 / 60)
        assertNull(c.onSample(50.0))
        assertEquals(65, c.onSample(50.0))
    }

    @Test
    fun `catastrophic frames drop straight to one step above the floor`() {
        // 15 FPS on a 60 Hz panel (66 ms) is > 3x slow: the scale must
        // reach the floor's neighbourhood in one step, not inch there.
        val c = DynamicScaleController(ceilingPercent = 75, targetFrameMs = 1000.0 / 60)
        assertNull(c.onSample(100.0))
        assertEquals(55, c.onSample(100.0))
        assertEquals(55, c.currentPercent)
    }

    @Test
    fun `normal slow frames still step one at a time`() {
        // 25 ms is over the slow threshold but under the 2x band: single step.
        val c = DynamicScaleController(ceilingPercent = 75, targetFrameMs = 1000.0 / 60)
        assertNull(c.onSample(25.0))
        assertEquals(70, c.onSample(25.0))
    }

    @Test
    fun `routine dips stop at the quality guard instead of grinding to the deep floor`() {
        // Ceiling 100 with a routine floor of 80: a long run of mildly-slow
        // frames (single 5% steps) must stop at 80 and keep the picture
        // sharp; the deep 50% floor is reserved for proven heavy scenes.
        val c = DynamicScaleController(
            ceilingPercent = 100,
            minPercent = 50,
            routineFloorPercent = 80,
            targetFrameMs = 1000.0 / 60
        )
        repeat(40) { c.onSample(25.0) }
        assertEquals(80, c.currentPercent)
    }

    @Test
    fun `a heavy scene may spend the deep floor past the quality guard`() {
        // The same controller under > 2x slow frames double-steps through the
        // routine floor: FPS wins when the scene is genuinely too heavy.
        val c = DynamicScaleController(
            ceilingPercent = 100,
            minPercent = 50,
            routineFloorPercent = 80,
            targetFrameMs = 1000.0 / 60
        )
        assertNull(c.onSample(50.0))
        assertEquals(90, c.onSample(50.0))
        repeat(6) { c.onSample(50.0) }
        assertTrue("heavy scene should pass the 80% guard, was ${c.currentPercent}", c.currentPercent < 80)
    }

    @Test
    fun `one hitch cannot drag the ema past the down-step decision`() {
        val c = DynamicScaleController(ceilingPercent = 75)
        // A run of solid fast frames first.
        repeat(10) { assertNull(c.onSample(10.0)) }
        // One isolated200 ms hitch: EMA moves ~1/30 of the way → stays < 16.6.
        assertNull(c.onSample(200.0))
        // Back to fast: no step was taken and the up-streak resumes cleanly.
        repeat(3) { assertNull(c.onSample(10.0)) }
        assertEquals(75, c.currentPercent)
        assertFalse(c.currentPercent > 75)
    }

    // ---- flap guard -------------------------------------------------------

    /**
     * Feed [slowFrames] slow samples then [fastFrames] fast ones, with a step
     * cooldown of 0 so every evaluation is free to step.
     */
    private fun flap(c: DynamicScaleController, slowFrames: Int, fastFrames: Int, now: Long): Long {
        var t = now
        repeat(slowFrames) { c.onSample(30.0, t); t += 100 }
        repeat(fastFrames) { c.onSample(10.0, t); t += 100 }
        return t
    }

    @Test
    fun `a device that straddles two steps is pinned instead of breathing`() {
        // 3 flaps: down, up, down, up, down, up. The third up-step is refused.
        // emaAlpha = 1 makes every sample land immediately, so the guard decides the
        // outcome instead of the EMA's 30-sample ramp.
        val c = DynamicScaleController(ceilingPercent = 60, minPercent = 30, flapGuardLimit = 2, emaAlpha = 1f)
        var t = 0L
        t = flap(c, 2, 4, t)   // flap 1 (down, then up)
        assertFalse(c.isPinned)
        t = flap(c, 2, 4, t)   // flap 2
        t = flap(c, 2, 4, t)   // flap 3 -> pin
        assertTrue("expected a pin after two tolerated flaps", c.isPinned)
        val pinnedAt = c.currentPercent
        // Once pinned the scale may still fall, but never climbs back.
        repeat(4) { c.onSample(10.0, t); t += 100 }
        assertEquals(pinnedAt, c.currentPercent)
    }

    @Test
    fun `a steady session is never pinned`() {
        // emaAlpha = 1 makes every sample land immediately, so the guard decides the
        // outcome instead of the EMA's 30-sample ramp.
        val c = DynamicScaleController(ceilingPercent = 60, minPercent = 30, flapGuardLimit = 2, emaAlpha = 1f)
        repeat(20) { c.onSample(16.0, it * 100L) }
        assertFalse(c.isPinned)
        assertEquals(60, c.currentPercent)
    }

    @Test
    fun `a guard limit of zero keeps the legacy behaviour`() {
        val c = DynamicScaleController(ceilingPercent = 60, minPercent = 30, flapGuardLimit = 0, emaAlpha = 1f)
        var t = 0L
        repeat(6) { t = flap(c, 2, 4, t) }
        assertFalse(c.isPinned)
    }

}
