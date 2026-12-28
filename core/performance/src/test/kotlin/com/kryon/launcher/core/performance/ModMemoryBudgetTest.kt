package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModMemoryBudgetTest {

    private fun mods(count: Int, vararg extra: String): List<String> =
        (1..count).map { "mod-$it.jar" } + extra.toList()

    @Test
    fun `a vanilla-sized mod list does not move the heap`() {
        assertEquals(0, ModMemoryBudget.requiredHeapMb(emptyList()))
        assertEquals(0, ModMemoryBudget.requiredHeapMb(mods(4)))
        assertTrue(ModMemoryBudget.requiredHeapMb(mods(5)) > 0)
    }

    @Test
    fun `disabled jars never count toward the heap`() {
        // A heavy content mod the player disabled (.jar.disabled) does not
        // load, so it must not trigger the modded floor or the heavy charge.
        val disabledHeavy = mods(4, "Cobblemon-fabric.jar.disabled", "create-fabric.jar.DISABLED")
        assertEquals(0, ModMemoryBudget.requiredHeapMb(disabledHeavy))
        // Four active mods + two disabled ones is still below the threshold;
        // enabling one disabled mod crosses it.
        assertEquals(
            ModMemoryBudget.MIN_MODDED_MB,
            ModMemoryBudget.requiredHeapMb(mods(5, "Cobblemon-fabric.jar.disabled"))
        )
    }

    @Test
    fun `any modded profile gets at least the modded floor`() {
        // 6 mods used to compute to 48 MB, which is nothing; the floor is what makes
        // the budget useful.
        assertEquals(ModMemoryBudget.MIN_MODDED_MB, ModMemoryBudget.requiredHeapMb(mods(6)))
        // A very large pack outgrows the floor through the per-mod and per-heavy charges.
        val huge = ModMemoryBudget.requiredHeapMb(
            mods(160, "Cobblemon-fabric-1.6.1.jar", "create-fabric.jar")
        )
        assertTrue("160 mods + 2 content mods should want more than the floor", huge > ModMemoryBudget.MIN_MODDED_MB)
    }

    @Test
    fun `the plan heap is only ever raised, never lowered`() {
        // A vanilla profile keeps the tier's heap untouched.
        assertEquals(1024, ModMemoryBudget.heapFor(1024, mods(2), deviceCeilingMb = 2048))
        // A modded profile is lifted to the modded floor, never lowered below the plan.
        val raised = ModMemoryBudget.heapFor(1024, mods(40, "cobblemon.jar"), deviceCeilingMb = 2048)
        assertEquals("a modded profile is lifted to the modded floor", 1536, raised)
    }

    @Test
    fun `the device ceiling always wins`() {
        // A phone that can only back 1200 MB never gets a 4 GB heap just because the
        // player installed 200 mods — that would be an immediate process kill.
        val heap = ModMemoryBudget.heapFor(1024, mods(200, "cobblemon.jar"), deviceCeilingMb = 1200)
        assertEquals(1200, heap)
        assertTrue(ModMemoryBudget.exceedsDevice(1200, mods(200, "cobblemon.jar")))
        assertFalse(ModMemoryBudget.exceedsDevice(3584, mods(20)))
    }
}
