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
    fun `every phone gets the 30 percent floor scale`() {
        // 1.3.18: the preset is the launcher floor on every device class. On a
        // 720p landscape panel 30% is also the GUI-1 rung whose 480 units sit in
        // the comfort window, so max speed gets the largest inventory instead of
        // the smallest (the old 35/40% preset forced GUI 1 at 560-640 units).
        assertEquals(30, SpeedPreset.maxSpeed(totalRamMb = 2048).scalePercent)
        assertEquals(30, SpeedPreset.maxSpeed(totalRamMb = 2500).scalePercent)
        assertEquals(30, SpeedPreset.maxSpeed(totalRamMb = 3072).scalePercent)
        assertEquals(30, SpeedPreset.maxSpeed(totalRamMb = 0).scalePercent)
        // Chunks are always the engine minimum: Minecraft rejects anything below 2.
        assertEquals(2, SpeedPreset.maxSpeed(totalRamMb = 2048).renderDistance)
        assertEquals(2, SpeedPreset.maxSpeed(totalRamMb = 8192).renderDistance)
    }

    @Test
    fun `a profile is at max speed only when it is at or below both numbers`() {
        assertTrue(SpeedPreset.isAlreadyMaxSpeed(30, 2, totalRamMb = 2048))
        assertTrue(SpeedPreset.isAlreadyMaxSpeed(30, 2, totalRamMb = 3072))
        assertFalse(SpeedPreset.isAlreadyMaxSpeed(31, 2, totalRamMb = 2048))
        assertFalse(SpeedPreset.isAlreadyMaxSpeed(35, 2, totalRamMb = 2048))
        assertFalse(SpeedPreset.isAlreadyMaxSpeed(30, 3, totalRamMb = 2048))
        assertFalse(SpeedPreset.isAlreadyMaxSpeed(40, 2, totalRamMb = 3072))
    }

    @Test
    fun `relative scale reports the pixel cut without inventing a claim`() {
        val values = SpeedPreset.maxSpeed(totalRamMb = 4096)
        assertEquals(0.375f, values.relativeScale(80), 0.001f)
        // An unknown previous scale cannot produce a ratio, and must not divide by zero.
        assertEquals(1f, values.relativeScale(0), 0.001f)
    }

    @Test
    fun `sharp raises scale toward the window and trims distance to 3`() {
        // The CPU-bound trade: pixels up (sharper image), chunks down (the
        // CPU wall gets smaller). From a 30% potato profile that lands 55%/3.
        assertEquals(55, SpeedPreset.sharp(30).scalePercent)
        assertEquals(60, SpeedPreset.sharp(45).scalePercent)
        assertEquals(70, SpeedPreset.sharp(55).scalePercent)
        assertEquals(70, SpeedPreset.sharp(65).scalePercent)
        assertEquals(3, SpeedPreset.sharp(30).renderDistance)
        assertEquals(3, SpeedPreset.sharp(90).renderDistance)
    }

    @Test
    fun `sharp never lowers a scale the player already chose`() {
        assertEquals(70, SpeedPreset.sharp(70).scalePercent)
        assertEquals(100, SpeedPreset.sharp(100).scalePercent)
    }

    @Test
    fun `a profile is sharp only when scale is up and distance is down`() {
        assertTrue(SpeedPreset.isAlreadySharp(55, 3))
        assertTrue(SpeedPreset.isAlreadySharp(70, 2))
        assertFalse(SpeedPreset.isAlreadySharp(45, 3))
        assertFalse(SpeedPreset.isAlreadySharp(60, 4))
    }
}
