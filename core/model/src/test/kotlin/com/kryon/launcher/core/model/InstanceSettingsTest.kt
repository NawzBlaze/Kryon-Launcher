package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class InstanceSettingsTest {

    @Test
    fun `internal scaling defaults off and clamps into the offered band`() {
        // Off by default: existing profiles keep today's surface scaling.
        assertEquals(0, InstanceSettings().internalRenderScalePercent)
        assertEquals(0, InstanceSettings(internalRenderScalePercent = 0).sanitized().internalRenderScalePercent)
        // Anything nonzero is pulled into the band the mod handles well.
        assertEquals(30, InstanceSettings(internalRenderScalePercent = 20).sanitized().internalRenderScalePercent)
        assertEquals(55, InstanceSettings(internalRenderScalePercent = 55).sanitized().internalRenderScalePercent)
        assertEquals(90, InstanceSettings(internalRenderScalePercent = 140).sanitized().internalRenderScalePercent)
    }

    @Test
    fun `sustained performance defaults off and survives sanitizing`() {
        assertFalse(InstanceSettings().sustainedPerformanceMode)
        assertEquals(
            true,
            InstanceSettings(sustainedPerformanceMode = true).sanitized().sustainedPerformanceMode
        )
    }
}
