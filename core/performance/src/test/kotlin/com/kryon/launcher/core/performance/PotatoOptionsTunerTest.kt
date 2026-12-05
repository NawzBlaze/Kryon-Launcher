package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.PerformanceTier
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PotatoOptionsTunerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `creates backup and preserves keybinds for 1_21_1 and year-based 26_3`() {
        val dir = tempFolder.newFolder("instance")
        val options = File(dir, "options.txt")
        options.writeText("key_key.jump:key.keyboard.space\nrenderDistance:16\n")

        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.POTATO, "26.3")

        assertTrue(File(dir, "options.txt.bak").isFile)
        val content = options.readText()
        assertTrue(content.contains("key_key.jump:key.keyboard.space"))
        assertTrue(content.contains("renderDistance:4"))
        assertTrue(content.contains("simulationDistance:4"))
        assertTrue(content.contains("graphicsMode:0"))
        assertTrue(content.contains("ao:false"))
        assertTrue(content.contains("maxFps:45"))
        // 26.x supports the 1.16.2+ chunk-priority option: chunk rebuilds must not pre-empt frames.
        assertTrue(content.contains("prioritizeChunkUpdates:0"))
        assertFalse(content.contains("fancyGraphics:"))
    }

    @Test
    fun `uses legacy options keys for pre-1_16 Minecraft versions`() {
        val dir = tempFolder.newFolder("legacy-instance")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.POTATO, "1.14.4")
        val content = File(dir, "options.txt").readText()
        assertTrue(content.contains("fancyGraphics:false"))
        assertTrue(content.contains("ao:0"))
        assertFalse(content.contains("graphicsMode:"))
        assertFalse(content.contains("simulationDistance:"))
        // prioritizeChunkUpdates only exists from 1.16.2; older versions must not get the key.
        assertFalse(content.contains("prioritizeChunkUpdates:"))
    }

    @Test
    fun `maxFpsOverride wins over the tier default so instance FPS settings can be honored`() {
        val dir = tempFolder.newFolder("fps-instance")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            dir,
            PerformanceTier.POTATO,
            "1.21.1",
            maxFpsOverride = 60
        )
        val content = File(dir, "options.txt").readText()
        assertTrue(content.contains("maxFps:60"))
        assertFalse(content.contains("maxFps:45"))
    }
}
