package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.PerformanceTier
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PotatoOptionsTunerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `preserves existing keybinds while applying potato video settings`() {
        val dir = tempFolder.newFolder("instance")
        val options = File(dir, "options.txt")
        options.writeText("key_key.jump:key.keyboard.space\nrenderDistance:16\n")

        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.POTATO)

        val content = options.readText()
        assertTrue(content.contains("key_key.jump:key.keyboard.space"))
        assertTrue(content.contains("renderDistance:4"))
        assertTrue(content.contains("entityShadows:false"))
        assertTrue(content.contains("mipmapLevels:0"))
    }
}
