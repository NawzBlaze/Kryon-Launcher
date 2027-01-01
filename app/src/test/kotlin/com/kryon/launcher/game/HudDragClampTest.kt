package com.kryon.launcher.game

import org.junit.Assert.assertEquals
import org.junit.Test

class HudDragClampTest {

    @Test
    fun `panel stays inside the measured bounds`() {
        assertEquals(20f, clampPanelPosition(20f, 100f, 300f), 0f)
        assertEquals(0f, clampPanelPosition(-40f, 100f, 300f), 0f)
        assertEquals(200f, clampPanelPosition(250f, 100f, 300f), 0f)
    }

    @Test
    fun `oversized panel cannot drift off the near edge`() {
        assertEquals(0f, clampPanelPosition(80f, 400f, 300f), 0f)
    }

    @Test
    fun `unmeasured geometry is left for the next layout pass`() {
        assertEquals(12f, clampPanelPosition(12f, 0f, 300f), 0f)
        assertEquals(12f, clampPanelPosition(12f, 100f, 0f), 0f)
    }

    @Test
    fun `absolute positions do not accumulate drag error`() {
        // Each event is a position, not another delta against a stale origin.
        assertEquals(40f, clampPanelPosition(40f, 100f, 300f), 0f)
        assertEquals(40f, clampPanelPosition(40f, 100f, 300f), 0f)
        assertEquals(200f, clampPanelPosition(400f, 100f, 300f), 0f)
    }
}
