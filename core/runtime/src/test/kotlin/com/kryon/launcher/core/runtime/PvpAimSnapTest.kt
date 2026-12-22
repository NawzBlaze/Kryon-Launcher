package com.kryon.launcher.core.runtime

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.tan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PVP smart-aim math: the tap→counts conversion must match Minecraft's own
 * turn curve (1.2·(0.6s+0.2)³ deg/count) and the two era encodings of the
 * `fov` options.txt key — otherwise the crosshair lands next to the target.
 */
class PvpAimSnapTest {

    @Test
    fun `default sensitivity turns 0_15 degrees per count`() {
        assertEquals(0.15, PvpAimSnap.degreesPerCount(0.5f), 1e-9)
    }

    @Test
    fun `center tap needs no rotation`() {
        val (dx, dy) = PvpAimSnap.deltaCounts(400f, 200f, 800, 400, 70f, 0.5f, false)
        assertEquals(0f, dx, 1e-4f)
        assertEquals(0f, dy, 1e-4f)
    }

    @Test
    fun `right and down taps rotate right and down`() {
        val (dx, dy) = PvpAimSnap.deltaCounts(600f, 300f, 800, 400, 70f, 0.5f, false)
        assertTrue("dx should look right, was $dx", dx > 0f)
        assertTrue("dy should look down, was $dy", dy > 0f)
    }

    @Test
    fun `right edge tap matches the closed-form angle at default fov`() {
        // nx = 1 (right edge): θx = atan(tan(fovV/2) · aspect), counts = θx / 0.15.
        val (dx, _) = PvpAimSnap.deltaCounts(800f, 200f, 800, 400, 70f, 0.5f, false)
        val aspect = 2.0
        val expected = Math.toDegrees(atan(tan(Math.toRadians(35.0)) * aspect)) / 0.15
        assertEquals(expected.toFloat(), dx, 0.5f)
    }

    @Test
    fun `invertYMouse flips the pitch component only`() {
        val plain = PvpAimSnap.deltaCounts(600f, 300f, 800, 400, 70f, 0.5f, false)
        val inverted = PvpAimSnap.deltaCounts(600f, 300f, 800, 400, 70f, 0.5f, true)
        assertEquals(plain.first, inverted.first, 1e-4f)
        assertEquals(-plain.second, inverted.second, 1e-4f)
    }

    @Test
    fun `fov parse handles both options txt eras`() {
        assertEquals(70f, PvpAimSnap.parseFovDegrees(null), 0f)
        assertEquals(70f, PvpAimSnap.parseFovDegrees("0.0"), 0f) // normalized era default
        assertEquals(30f, PvpAimSnap.parseFovDegrees("-1"), 0f)
        assertEquals(110f, PvpAimSnap.parseFovDegrees("1"), 0f)
        assertEquals(90f, PvpAimSnap.parseFovDegrees("90"), 0f) // raw-degrees era
        assertEquals(70f, PvpAimSnap.parseFovDegrees("garbage"), 0f)
    }

    @Test
    fun `sensitivity parse defaults sanely`() {
        assertEquals(0.5f, PvpAimSnap.parseSensitivity(null), 0f)
        assertEquals(0.8f, PvpAimSnap.parseSensitivity("0.8"), 0f)
        assertEquals(0.5f, PvpAimSnap.parseSensitivity("nonsense"), 0f)
        assertEquals(0.5f, PvpAimSnap.parseSensitivity("99"), 0f) // hand-edited out-of-range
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
