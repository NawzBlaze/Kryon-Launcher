package com.kryon.launcher.core.runtime

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.tan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PVP smart-aim math: the tap->counts conversion must match Minecraft's own
 * turn curve (1.2*(0.6s+0.2)^3 deg/count) and the two era encodings of the
 * `fov` options.txt key — otherwise the crosshair lands next to the target.
 * Assertions are Double-explicit: JUnit4 carries no float-delta overload and
 * Kotlin does not widen Float to Double implicitly.
 */
class PvpAimSnapTest {

    @Test
    fun `default sensitivity turns 0_15 degrees per count`() {
        assertEquals(0.15, PvpAimSnap.degreesPerCount(0.5f), 1e-9)
    }

    @Test
    fun `center tap needs no rotation`() {
        val (dx, dy) = PvpAimSnap.deltaCounts(400f, 200f, 800, 400, 70f, 0.5f, false)
        assertEquals(0.0, dx.toDouble(), 1e-4)
        assertEquals(0.0, dy.toDouble(), 1e-4)
    }

    @Test
    fun `right and down taps rotate right and down`() {
        val (dx, dy) = PvpAimSnap.deltaCounts(600f, 300f, 800, 400, 70f, 0.5f, false)
        assertTrue("dx should look right, was $dx", dx > 0f)
        assertTrue("dy should look down, was $dy", dy > 0f)
    }

    @Test
    fun `right edge tap matches the closed-form angle at default fov`() {
        // nx = 1 (right edge): theta_x = atan(tan(fovV/2) * aspect), counts = theta_x / 0.15.
        val (dx, _) = PvpAimSnap.deltaCounts(800f, 200f, 800, 400, 70f, 0.5f, false)
        val aspect = 2.0
        val expected = Math.toDegrees(atan(tan(Math.toRadians(35.0)) * aspect)) / 0.15
        assertEquals(expected, dx.toDouble(), 0.5)
    }

    @Test
    fun `invertYMouse flips the pitch component only`() {
        val plain = PvpAimSnap.deltaCounts(600f, 300f, 800, 400, 70f, 0.5f, false)
        val inverted = PvpAimSnap.deltaCounts(600f, 300f, 800, 400, 70f, 0.5f, true)
        assertEquals(plain.first.toDouble(), inverted.first.toDouble(), 1e-4)
        assertEquals((-plain.second).toDouble(), inverted.second.toDouble(), 1e-4)
    }

    @Test
    fun `fov parse handles both options txt eras`() {
        // Deltas absorb Float->Double widening (0.8f.toDouble() = 0.8000000119...).
        assertEquals(70.0, PvpAimSnap.parseFovDegrees(null).toDouble(), 1e-6)
        assertEquals(70.0, PvpAimSnap.parseFovDegrees("0.0").toDouble(), 1e-6) // normalized era default
        assertEquals(30.0, PvpAimSnap.parseFovDegrees("-1").toDouble(), 1e-6)
        assertEquals(110.0, PvpAimSnap.parseFovDegrees("1").toDouble(), 1e-6)
        assertEquals(90.0, PvpAimSnap.parseFovDegrees("90").toDouble(), 1e-6) // raw-degrees era
        assertEquals(70.0, PvpAimSnap.parseFovDegrees("garbage").toDouble(), 1e-6)
    }

    @Test
    fun `sensitivity parse defaults sanely`() {
        assertEquals(0.5, PvpAimSnap.parseSensitivity(null).toDouble(), 1e-6)
        assertEquals(0.8, PvpAimSnap.parseSensitivity("0.8").toDouble(), 1e-6)
        assertEquals(0.5, PvpAimSnap.parseSensitivity("nonsense").toDouble(), 1e-6)
        assertEquals(0.5, PvpAimSnap.parseSensitivity("99").toDouble(), 1e-6) // hand-edited out-of-range
    }

    @Test
    fun `degenerate sensitivity never divides by zero`() {
        val (dx, dy) = PvpAimSnap.deltaCounts(700f, 350f, 800, 400, 70f, -0.3333f, false)
        assertTrue(dx.isFinite())
        assertTrue(dy.isFinite())
        assertTrue(abs(dx) > 0f)
    }

    @Test
    fun `invert parse matches mc storage`() {
        assertTrue(PvpAimSnap.parseInvertY("true"))
        assertFalse(PvpAimSnap.parseInvertY("false"))
        assertFalse(PvpAimSnap.parseInvertY(null))
        assertFalse(PvpAimSnap.parseInvertY("TRUE-ish"))
    }
}
