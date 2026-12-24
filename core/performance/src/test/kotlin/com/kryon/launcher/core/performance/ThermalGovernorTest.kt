package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ThermalGovernorTest {

    @Test
    fun `status ints map to states`() {
        assertEquals(ThermalState.NOMINAL, ThermalGovernor.stateFromStatus(0))
        assertEquals(ThermalState.LIGHT, ThermalGovernor.stateFromStatus(1))
        assertEquals(ThermalState.MODERATE, ThermalGovernor.stateFromStatus(2))
        assertEquals(ThermalState.HEAVY, ThermalGovernor.stateFromStatus(3))
        assertEquals(ThermalState.SEVERE, ThermalGovernor.stateFromStatus(4))
        assertEquals(ThermalState.EMERGENCY, ThermalGovernor.stateFromStatus(5))
        assertEquals(ThermalState.EMERGENCY, ThermalGovernor.stateFromStatus(99))
    }

    @Test
    fun `nominal budget has no scale cap`() {
        assertNull(ThermalGovernor.budget(ThermalState.NOMINAL).scaleCapPercent)
        assertEquals(260, ThermalGovernor.budget(ThermalState.NOMINAL).fpsTarget)
    }

    @Test
    fun `caps tighten monotonically with heat`() {
        val states = ThermalState.entries
        val caps = states.map { ThermalGovernor.budget(it).scaleCapPercent ?: 100 }
        assertEquals(caps.sortedDescending(), caps)
        assertEquals(100, caps.first())
        assertEquals(40, caps.last())
    }

    @Test
    fun `heating applies immediately`() {
        val tracker = ThermalTracker()
        assertEquals(ThermalState.HEAVY, tracker.observe(3).state)
    }

    @Test
    fun `cooling requires consecutive cooler readings and steps down one level`() {
        val tracker = ThermalTracker(coolerReadingsRequired = 3)
        tracker.observe(4) // SEVERE instantly
        assertEquals(ThermalState.SEVERE, tracker.observe(0).state)
        assertEquals(ThermalState.SEVERE, tracker.observe(0).state)
        assertEquals(ThermalState.HEAVY, tracker.observe(0).state) // one step only
        assertEquals(ThermalState.HEAVY, tracker.observe(0).state)
        assertEquals(ThermalState.HEAVY, tracker.observe(0).state)
        assertEquals(ThermalState.MODERATE, tracker.observe(0).state)
    }

    @Test
    fun `a hot reading resets the cooling streak`() {
        val tracker = ThermalTracker(coolerReadingsRequired = 2)
        tracker.observe(3)
        tracker.observe(0)
        assertEquals(ThermalState.HEAVY, tracker.observe(3).state)
        assertEquals(ThermalState.HEAVY, tracker.observe(0).state)
        assertEquals(ThermalState.MODERATE, tracker.observe(0).state)
    }
}
