package com.kryon.launcher.core.runtime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldJoinDetectorTest {

    @Test
    fun `single-player world load counts as a join`() {
        assertTrue(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: Preparing spawn area: 42%"))
        assertTrue(WorldJoinDetector.isWorldJoin("[Server thread/INFO]: Time elapsed: 1234 ms"))
        assertTrue(
            WorldJoinDetector.isWorldJoin("[Render thread/INFO]: Loaded 2458 advancements")
        )
    }

    @Test
    fun `multiplayer join counts as a join`() {
        assertTrue(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: Changing to world minecraft:overworld"))
        assertTrue(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: Joined the game"))
    }

    @Test
    fun `boot and resource-reload lines do not count`() {
        // These print on the title screen, before any world exists — matching them is
        // how the HUD ended up floating over the main menu.
        assertFalse(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: Loaded 812 recipes"))
        assertFalse(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: Loaded 341 languages"))
        assertFalse(WorldJoinDetector.isWorldJoin("[main/INFO]: Loading Minecraft 1.21.1 with Fabric Loader"))
        assertFalse(WorldJoinDetector.isWorldJoin("[main/INFO]: [iris] Shaderpack loaded: bsl.zip"))
        assertFalse(WorldJoinDetector.isWorldJoin(""))
        assertFalse(WorldJoinDetector.isWorldJoin("    "))
    }

    @Test
    fun `the word advancements in a mod name is not a join`() {
        assertFalse(
            WorldJoinDetector.isWorldJoin("[main/INFO]: Loading BetterAdvancements 1.0.4")
        )
        // …but the real advancement sync line still is.
        assertTrue(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: loaded 120 advancements"))
    }

    @Test
    fun `a saved log tail is scanned as a whole`() {
        val tail = """
            [Render thread/INFO]: Loaded 812 recipes
            [Render thread/INFO]: Connecting to 127.0.0.1, 25565
            [Render thread/INFO]: Time elapsed: 980 ms
        """.trimIndent()
        assertTrue(WorldJoinDetector.containsWorldJoin(tail))
        assertFalse(WorldJoinDetector.containsWorldJoin("[Render thread/INFO]: Loaded 812 recipes"))
    }

    @Test
    fun `matching is case-insensitive without lowercasing the line`() {
        // Minecraft's own casing is mixed; the detector must not depend on it.
        assertTrue(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: PREPARING SPAWN AREA: 42%"))
        assertTrue(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: Joined The Game"))
        // ...and the exclusion list still wins in any casing.
        assertFalse(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: Loaded 812 RECIPES"))
        assertFalse(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: Loaded 341 Languages"))
    }

    @Test
    fun `the join signals survive a Turkish locale`() {
        // `lowercase()` under tr-TR turns "I" into "ı", so an implementation that lowercases
        // the line first stops matching its own uppercase needles. Matching case-insensitively
        // is locale-independent; this pins that down.
        val minecraftLocale = java.util.Locale("tr", "TR")
        val previous = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(minecraftLocale)
            assertTrue(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: TIME ELAPSED: 1234 ms"))
            assertTrue(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: JOINED THE GAME"))
            assertTrue(WorldJoinDetector.isWorldJoin("[Render thread/INFO]: Loaded 2458 ADVANCEMENTS"))
        } finally {
            java.util.Locale.setDefault(previous)
        }
    }

    @Test
    fun `advancements still need a count in front of them`() {
        assertTrue(WorldJoinDetector.isWorldJoin("Loaded 2458 advancements"))
        assertFalse(WorldJoinDetector.isWorldJoin("SomeAdvancementsLib registered advancements"))
    }
}
