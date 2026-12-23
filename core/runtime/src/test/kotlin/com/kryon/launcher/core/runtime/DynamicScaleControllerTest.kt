package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicScaleControllerTest {

    @Test
    fun `slow frames step down one 5 percent step after two consecutive evaluations`() {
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
    fun `never steps below the 50 percent floor`() {
        val c = DynamicScaleController(ceilingPercent = 75, minPercent = 50)
        c.resumeAt(50)
        repeat(10) { assertNull(c.onSample(60.0)) }
        assertEquals(50, c.currentPercent)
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
    fun `shader sessions get a working range below the classic 50 floor`() {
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
    fun `step cooldown prevents resize storms on devices below the 60fps budget`() {
        // Field: a 30 FPS phone (33 ms/frame) is PERMANENTLY above the 16.6 ms
        // down-threshold — without a cooldown it fired setFixedSize every ~2 s
        // (a ~13-step resize storm in 30 s) and the Galaxy A14 surface died
        // mid-storm: black screen with the FPS chip still counting.
        val c = DynamicScaleController(ceilingPercent = 75, minStepIntervalMs = 10_000L)
        assertNull(c.onSample(30.0, nowMs = 0L))          // streak 1
        assertEquals(70, c.onSample(30.0, nowMs = 1_000L)) // fires; lastStep=1000
        // Permanently-slow evals: the next step must wait out the cooldown.
        assertNull(c.onSample(30.0, nowMs = 2_000L))
        assertNull(c.onSample(30.0, nowMs = 5_000L))
        assertEquals(70, c.currentPercent)
        // Interval elapsed (11000-1000 = 10000): exactly one step applies.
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
    fun `permanently slow device freezes after three applied steps instead of storming resizes`() {
        // Galaxy A14 failure mode: a device whose EMA sits above 25 ms (~<40 FPS) steps
        // down and down forever — the resize storm that killed the surface mid-session.
        // After 3 APPLIED down-steps above the freeze threshold the controller freezes
        // for the rest of the session, capping the storm at three resizes.
        val c = DynamicScaleController(ceilingPercent = 75)
        assertNull(c.onSample(30.0))           // seeds the EMA, streak 1
        assertEquals(70, c.onSample(30.0))     // applied slow step 1
        assertNull(c.onSample(30.0))           // the eval streak restarts after every applied step
        assertEquals(65, c.onSample(30.0))     // applied slow step 2
        assertNull(c.onSample(30.0))
        assertEquals(60, c.onSample(30.0))    // applied slow step 3 — freeze trips
        assertTrue(c.isFrozen)
        assertEquals(60, c.currentPercent)
        // Frozen: slow evaluations never resize again…
        repeat(50) { assertNull(c.onSample(30.0)) }
        assertEquals(60, c.currentPercent)
        // …and even fast frames cannot lift the scale — the freeze is for the whole
        // session, so a calm minute cannot restart the storm either.
        repeat(60) { assertNull(c.onSample(8.0)) }
        assertEquals(60, c.currentPercent)
        assertTrue(c.isFrozen)
    }

    @Test
    fun `merely slow devices under the 25 ms freeze threshold never freeze`() {
        // 20 ms (~50 FPS) is over the 17.5 ms down-step threshold but under the 25 ms
        // permanently-slow line: DRS must keep working to the floor, not freeze.
        val c = DynamicScaleController(ceilingPercent = 75)
        repeat(200) { c.onSample(20.0) }
        assertFalse(c.isFrozen)
        assertEquals(c.minPercent, c.currentPercent)
    }

    @Test
    fun `cooldown-held steps do not count towards the freeze only applied ones do`() {
        // Production shape (10 s cooldown): only steps that actually APPLY count towards
        // the freeze — evaluations the cooldown merely holds do not, and the eval streak
        // restarts after every applied step, so each resize needs its own streak.
        val c = DynamicScaleController(ceilingPercent = 75, minStepIntervalMs = 10_000L)
        assertNull(c.onSample(30.0, nowMs = 0L))            // streak 1
        assertEquals(70, c.onSample(30.0, nowMs = 1_000L))  // applied 1
        assertNull(c.onSample(30.0, nowMs = 2_000L))        // streak restarts
        assertNull(c.onSample(30.0, nowMs = 3_000L))        // streak 2, held by cooldown — NOT applied
        assertFalse(c.isFrozen)
        assertEquals(65, c.onSample(30.0, nowMs = 11_000L)) // streak 3, cooldown elapsed → applied 2
        assertNull(c.onSample(30.0, nowMs = 21_000L))        // streak restarts
        assertEquals(60, c.onSample(30.0, nowMs = 31_000L)) // applied 3 → frozen
        assertTrue(c.isFrozen)
    }

    @Test
    fun `one hitch cannot drag the ema past the down-step decision`() {
        val c = DynamicScaleController(ceilingPercent = 75)
        // A run of solid fast frames first.
        repeat(10) { assertNull(c.onSample(10.0)) }
        // One isolated 200 ms hitch: EMA moves ~1/30 of the way → stays < 16.6.
        assertNull(c.onSample(200.0))
        // Back to fast: no step was taken and the up-streak resumes cleanly.
        repeat(3) { assertNull(c.onSample(10.0)) }
        assertEquals(75, c.currentPercent)
        assertFalse(c.currentPercent > 75)
    }
}
