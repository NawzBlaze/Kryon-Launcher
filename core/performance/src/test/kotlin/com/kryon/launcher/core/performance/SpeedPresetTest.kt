package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The "make it move on a potato" preset. The numbers matter less than their consistency:
 * Settings, the diagnosis nudge and the tests all read them from here.
 */
class SpeedPresetTest {

    @Test
    fun `a 2 GB phone gets the flattest scale, everything else gets 40 percent`() {
        assertEquals(35, SpeedPreset.maxSpeed(totalRamMb = 2048).scalePercent)
        assertEquals(35, SpeedPreset.maxSpeed(totalRamMb = 2500).scalePercent)
        assertEquals(40, SpeedPreset.maxSpeed(totalRamMb = 3072).scalePercent)
        assertEquals(40, SpeedPreset.maxSpeed(totalRamMb = 0).scalePercent)
        // Chunks are always the engine minimum: Minecraft rejects anything below 2.
        assertEquals(2, SpeedPreset.maxSpeed(totalRamMb = 2048).renderDistance)
        assertEquals(2, SpeedPreset.maxSpeed(totalRamMb = 8192).renderDistance)
    }

    @Test
    fun `a profile is at max speed only when it is at or below both numbers`() {
        assertTrue(SpeedPreset.isAlreadyMaxSpeed(35, 2, totalRamMb = 2048))
        assertTrue(SpeedPreset.isAlreadyMaxSpeed(30, 2, totalRamMb = 2048))
        assertFalse(SpeedPreset.isAlreadyMaxSpeed(36, 2, totalRamMb = 2048))
        assertFalse(SpeedPreset.isAlreadyMaxSpeed(35, 3, totalRamMb = 2048))
        // 40% is the preset for a 3 GB device, so it is already there; 45% is not.
        assertTrue(SpeedPreset.isAlreadyMaxSpeed(40, 2, totalRamMb = 3072))
        assertFalse(SpeedPreset.isAlreadyMaxSpeed(45, 2, totalRamMb = 3072))
    }

    @Test
    fun `relative scale reports the pixel cut without inventing a claim`() {
        val values = SpeedPreset.maxSpeed(totalRamMb = 4096)
        assertEquals(0.5f, values.relativeScale(80), 0.001f)
        // An unknown previous scale cannot produce a ratio, and must not divide by zero.
        assertEquals(1f, values.relativeScale(0), 0.001f)
    }
}
