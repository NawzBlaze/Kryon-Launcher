package com.kryon.launcher.core.performance

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ShaderMobileTunerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `hasActiveShaderPack requires enableShaders and a real pack name`() {
        val dir = tempFolder.newFolder("no-config")
        assertFalse(ShaderMobileTuner.hasActiveShaderPack(dir))

        val iris = File(File(dir, "config").apply { mkdirs() }, "iris.properties")

        iris.writeText("enableShaders=true\nshaderPack=bsl.zip\n")
        assertTrue(ShaderMobileTuner.hasActiveShaderPack(dir))

        iris.writeText("enableShaders=false\nshaderPack=bsl.zip\n")
        assertFalse(ShaderMobileTuner.hasActiveShaderPack(dir))

        iris.writeText("enableShaders=true\nshaderPack=(internal)\n")
        assertFalse(ShaderMobileTuner.hasActiveShaderPack(dir))
    }

    @Test
    fun `active shaders clamp render distance and add chunk priority on 1_21_1`() {
        val dir = tempFolder.newFolder("shader-instance")
        File(File(dir, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(dir, "options.txt")
            .writeText("renderDistance:16\nsimulationDistance:8\nentityDistanceScaling:1.0\n")

        ShaderMobileTuner.tuneForExtremePerformance(dir, cpuCores = 4, minecraftVersion = "1.21.1")

        val options = File(dir, "options.txt").readText()
        assertTrue("render distance must drop to 4 with active shaders",
            options.contains("renderDistance:4"))
        assertTrue("simulation distance must drop to 4 with active shaders",
            options.contains("simulationDistance:4"))
        assertTrue("entity distance must be halved with active shaders",
            options.contains("entityDistanceScaling:0.5"))
        assertTrue("chunk rebuilds must not pre-empt frames on 1.21.1",
            options.contains("prioritizeChunkUpdates:0"))
    }

    @Test
    fun `chunk priority key is skipped before 1_16_2`() {
        val dir = tempFolder.newFolder("old-instance")
        File(File(dir, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(dir, "options.txt").writeText("renderDistance:16\n")

        ShaderMobileTuner.tuneForExtremePerformance(dir, cpuCores = 4, minecraftVersion = "1.16.1")

        val options = File(dir, "options.txt").readText()
        assertTrue(options.contains("renderDistance:4"))
        assertFalse("1.16.1 must not receive the unknown prioritizeChunkUpdates key",
            options.contains("prioritizeChunkUpdates:"))
    }

    @Test
    fun `sodium defaults are tuned but a file we already tuned is preserved`() {
        // No file yet -> written with our perf profile.
        val fresh = tempFolder.newFolder("sodium-fresh")
        ShaderMobileTuner.tuneForExtremePerformance(fresh, cpuCores = 4)
        assertTrue(
            File(fresh, "config/sodium-options.json").readText()
                .contains("always_defer_chunk_updates")
        )

        // Auto-generated defaults (no signature flag) -> overwritten with tuned profile.
        val defaults = tempFolder.newFolder("sodium-defaults")
        File(File(defaults, "config").apply { mkdirs() }, "sodium-options.json")
            .writeText("{\n  \"quality\": {}\n}\n")
        ShaderMobileTuner.tuneForExtremePerformance(defaults, cpuCores = 4)
        assertTrue(
            File(defaults, "config/sodium-options.json").readText()
                .contains("always_defer_chunk_updates")
        )

        // Our tuned file (signature flag present) -> left alone, user edits survive.
        val tuned = tempFolder.newFolder("sodium-tuned")
        File(File(tuned, "config").apply { mkdirs() }, "sodium-options.json")
            .writeText("{\n  \"always_defer_chunk_updates\": true,\n  \"custom_marker\": 1\n}\n")
        ShaderMobileTuner.tuneForExtremePerformance(tuned, cpuCores = 4)
        val tunedJson = File(tuned, "config/sodium-options.json").readText()
        assertTrue("a file carrying our signature must not be overwritten",
            tunedJson.contains("custom_marker"))
        assertFalse(tunedJson.contains("chunk_builder_threads"))
    }
}
