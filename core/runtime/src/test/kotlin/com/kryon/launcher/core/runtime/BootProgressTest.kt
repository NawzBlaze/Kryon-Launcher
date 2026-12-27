package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The boot screen's stage mapping. It reads English stage text produced by
 * `GameActivity`, so it is checked here rather than discovered broken on a phone.
 */
class BootProgressTest {

    @Test
    fun `the four stages are the ones the overlay draws`() {
        assertEquals(4, BootProgress.STAGE_COUNT)
        assertEquals("Preparing runtime", BootProgress.STAGE_TITLES[0])
        assertEquals("First frame", BootProgress.STAGE_TITLES[3])
        assertTrue(BootProgress.STAGE_TITLES.none { it.isBlank() })
    }

    @Test
    fun `every message GameActivity actually emits lands on the right step`() {
        // Copied verbatim from GameActivity's launchStage assignments. If a message is
        // reworded there and this test still passes, the bar has started lying.
        assertEquals(0, BootProgress.indexFor("Game activity setup"))
        assertEquals(1, BootProgress.indexFor("JVM boot started"))
        assertEquals(1, BootProgress.indexFor("Applying process environment"))
        assertEquals(1, BootProgress.indexFor("Checking Java launcher and loading JRE libraries"))
        assertEquals(1, BootProgress.indexFor("Installing JVM exit hook and selecting working directory"))
        assertEquals(2, BootProgress.indexFor("Calling VMLauncher.launchJVM / JLI_Launch"))
        assertEquals(2, BootProgress.indexFor("VMLauncher returned with code -1"))
        // The overlay swaps the boot screen for the game on the first drawn frame.
        assertEquals(3, BootProgress.indexFor("Minecraft rendered its first frame"))
        // Unknown or empty text must not blow up a screen the user is staring at.
        assertEquals(0, BootProgress.indexFor(""))
        assertEquals(0, BootProgress.indexFor("waiting for the engine"))
    }

    @Test
    fun `the first-frame marker wins over an earlier one in the same message`() {
        // A stage line can mention several things at once; the most advanced wins,
        // otherwise the bar jumps backwards at the moment the game actually starts.
        assertEquals(3, BootProgress.indexFor("Minecraft rendered its first frame"))
        assertEquals(2, BootProgress.indexFor("JVM ready, VMLauncher returned with code 0"))
    }

    @Test
    fun `progress rises with the stage and never claims completion early`() {
        val fractions = (0 until BootProgress.STAGE_COUNT).map { BootProgress.fractionFor(it) }
        assertEquals(fractions.sorted(), fractions)
        assertTrue("starts above zero", fractions.first() > 0f)
        assertTrue("never reads 100% before the game has drawn", fractions.last() < 1f)
        assertEquals(fractions.first(), BootProgress.fractionFor(-5))
        assertEquals(fractions.last(), BootProgress.fractionFor(99))
    }

    @Test
    fun `title lookup is total, so a bad index cannot crash the boot screen`() {
        BootProgress.STAGE_TITLES.forEachIndexed { index, title ->
            assertEquals(title, BootProgress.titleFor(index))
        }
        assertEquals("Preparing runtime", BootProgress.titleFor(-1))
        assertEquals("Preparing runtime", BootProgress.titleFor(42))
    }
}
