package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ShaderMobileTunerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /**
     * A minimal but real shaderpack: declares the options the tuner may
     * touch, with allowed sets the scanner must respect. Before the
     * scanner-based tuner, tests used a nonexistent fast.zip and asserted
     * values the pack never declared.
     */
    private fun writeFastZip(instanceDir: File) {
        val dir = File(instanceDir, "shaderpacks").apply { mkdirs() }
        java.util.zip.ZipOutputStream(File(dir, "fast.zip").outputStream()).use { out ->
            out.putNextEntry(java.util.zip.ZipEntry("shaders/shaders.properties"))
            out.write("profile.LOW = !BLOOM !DOF\nscreen = <profile>\n".toByteArray())
            out.closeEntry()
            out.putNextEntry(java.util.zip.ZipEntry("shaders/world0/pass1.fsh"))
            out.write(
                (
                    "#define shadowMapResolution 1024 // [128 256 384 512 1024] Shadow map size\n" +
                    "#define shadowDistance 64.0 // [8.0 16.0 24.0 48.0 64.0] Shadow distance\n" +
                    "#define CLOUDS 1 // [0 1] Clouds\n" +
                    "// #define BLOOM\n" +
                    "#define DOF\n"
                    ).toByteArray()
            )
            out.closeEntry()
        }
    }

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
        assertTrue("render distance holds at 6 with active shaders",
            options.contains("renderDistance:6"))
        assertTrue("simulation distance trails the view distance with active shaders",
            options.contains("simulationDistance:5"))
        assertTrue("entity distance shrinks but keeps the world alive",
            options.contains("entityDistanceScaling:0.8"))
        assertTrue("chunk rebuilds must not pre-empt frames on 1.21.1",
            options.contains("prioritizeChunkUpdates:0"))
    }

    @Test
    fun `launcher managed render distance is not replaced by the shader RAM preset`() {
        val dir = tempFolder.newFolder("managed-shader-distance")
        File(File(dir, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(dir, "options.txt").writeText("renderDistance:4\nsimulationDistance:8\n")

        ShaderMobileTuner.tuneForExtremePerformance(
            dir,
            cpuCores = 4,
            minecraftVersion = "1.21.1",
            totalRamMb = 3000,
            renderDistance = 4
        )

        val options = File(dir, "options.txt").readText()
        assertTrue(options.contains("renderDistance:4"))
        assertTrue(options.contains("simulationDistance:3"))
        assertFalse(options.contains("renderDistance:5"))
    }

    @Test
    fun `revert only deletes option files this launcher wrote`() {
        val dir = tempFolder.newFolder("revert-instance")
        val packs = File(dir, "shaderpacks").apply { mkdirs() }
        val ours = File(packs, "complementary.zip.txt")
            .apply { writeText("# Kryon Mobile Extreme-FPS Shader Profile\nSHADOW_RES=384\n") }
        val players = File(packs, "bsl.zip.txt").apply { writeText("SHADOW_RES=2048\n") }

        assertEquals(1, ShaderMobileTuner.revertKryonShaderOverrides(dir))
        assertFalse("our generated file must be gone", ours.exists())
        assertTrue("a player-edited file must survive", players.exists())
        assertEquals("second pass is a no-op", 0, ShaderMobileTuner.revertKryonShaderOverrides(dir))
    }

    @Test
    fun `1_17 and older never receive 1_18-only options`() {
        val dir = tempFolder.newFolder("old-shaders")
        File(File(dir, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(dir, "options.txt")
            .writeText("renderDistance:16\nsimulationDistance:8\nentityDistanceScaling:1.0\n")
        writeFastZip(dir)

        ShaderMobileTuner.tuneForExtremePerformance(dir, cpuCores = 4, minecraftVersion = "1.17.1")

        val options = File(dir, "options.txt").readText()
        assertTrue("view distance still applies", options.contains("renderDistance:6"))
        assertFalse(
            "simulationDistance does not exist before 1.18",
            options.contains("simulationDistance:5")
        )
        assertFalse(
            "entityDistanceScaling does not exist before 1.18",
            options.contains("entityDistanceScaling:0.8")
        )

        // 1.18+ keeps both, so the tuning is not lost on modern versions.
        val modern = tempFolder.newFolder("modern-shaders")
        File(File(modern, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(modern, "options.txt")
            .writeText("renderDistance:16\nsimulationDistance:8\nentityDistanceScaling:1.0\n")
        writeFastZip(modern)
        ShaderMobileTuner.tuneForExtremePerformance(modern, cpuCores = 4, minecraftVersion = "1.20.1")
        val modernOptions = File(modern, "options.txt").readText()
        assertTrue(modernOptions.contains("simulationDistance:5"))
        assertTrue(modernOptions.contains("entityDistanceScaling:0.8"))
    }

    @Test
    fun `chunk priority key is skipped before 1_16_2`() {
        val dir = tempFolder.newFolder("old-instance")
        File(File(dir, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(dir, "options.txt").writeText("renderDistance:16\n")

        ShaderMobileTuner.tuneForExtremePerformance(dir, cpuCores = 4, minecraftVersion = "1.16.1")

        val options = File(dir, "options.txt").readText()
        assertTrue(options.contains("renderDistance:6"))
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

    @Test
    fun `sodium tuner merges into an existing performance object instead of overwriting`() {
        // A real Sodium defaults file: performance object present, our flags
        // absent, plus player quality choices. The tuner must add the mobile
        // keys inside the existing object and preserve everything else —
        // overwriting the whole file used to silently reset quality settings.
        val dir = tempFolder.newFolder("sodium-merge")
        File(File(dir, "config").apply { mkdirs() }, "sodium-options.json").writeText(
            """
            {
              "quality": { "leaves_quality": "FAST", "weather_quality": "FANCY" },
              "performance": { "chunk_builder_threads": 8 }
            }
            """.trimIndent()
        )
        ShaderMobileTuner.tuneForExtremePerformance(dir, cpuCores = 8)
        val json = File(dir, "config/sodium-options.json").readText()
        assertTrue(json.contains("\"leaves_quality\": \"FAST\""))
        assertTrue(json.contains("\"weather_quality\": \"FANCY\""))
        assertTrue(json.contains("\"chunk_builder_threads\": 3"))
        assertFalse(json.contains("\"chunk_builder_threads\": 8"))
        assertTrue(json.contains("\"always_defer_chunk_updates\": true"))
        assertTrue(json.contains("\"cpu_render_ahead_limit\": 3"))
    }

    @Test
    fun `mid-range devices get the stepped-down shadow profile between low and high`() {
        // 4.2-6 GB phones: shadow-pass geometry is still the top shader cost, so
        // shadows step down one level (3-chunk / 2048px / 96-block request) while
        // the rest keeps the mobile profile — peak shader FPS without the low-end
        // quality cut. The fixture pack only declares up to 1024 px / 64 blocks,
        // and capValue never writes a value the pack did not advertise.
        val dir = tempFolder.newFolder("mid-shaders")
        File(File(dir, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(dir, "options.txt").writeText("renderDistance:16\nsimulationDistance:8\n")
        writeFastZip(dir)

        ShaderMobileTuner.tuneForExtremePerformance(
            dir, cpuCores = 6, minecraftVersion = "1.21.1", totalRamMb = 5000
        )

        val options = File(dir, "options.txt").readText()
        assertTrue("6-chunk view distance with shaders on mid-range",
            options.contains("renderDistance:6"))
        assertFalse("mid-range must not take the low-end fast-graphics cut",
            options.contains("graphicsMode:0"))
        val iris = File(dir, "config/iris.properties").readText()
        assertTrue("shadow pass capped at3 chunks on mid-range",
            iris.contains("maxShadowRenderDistance=3"))
        val pack = File(dir, "shaderpacks/fast.zip.txt").readText()
        assertTrue("1024px shadow maps on mid-range", pack.contains("shadowMapResolution=1024"))
        assertTrue("64-block shadow distance on mid-range", pack.contains("shadowDistance=64.0"))
    }

    @Test
    fun `low-end devices get the aggressive shader profile and upgrades refresh ours`() {
        val dir = tempFolder.newFolder("lowend-shaders")
        File(File(dir, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(dir, "options.txt").writeText("renderDistance:16\nsimulationDistance:8\n")
        writeFastZip(dir)

        ShaderMobileTuner.tuneForExtremePerformance(
            dir, cpuCores = 4, minecraftVersion = "1.21.1", totalRamMb = 3000
        )

        val options = File(dir, "options.txt").readText()
        assertTrue("5-chunk view distance with shaders on low-end",
            options.contains("renderDistance:5"))
        assertTrue("simulation distance trails the 5-chunk view distance on low-end",
            options.contains("simulationDistance:4"))
        assertTrue("fast vanilla graphics through the shader",
            options.contains("graphicsMode:0"))
        val iris = File(dir, "config/iris.properties").readText()
        assertTrue("shadow pass capped at 2 chunks on low-end",
            iris.contains("maxShadowRenderDistance=2"))
        val pack = File(dir, "shaderpacks/fast.zip.txt").readText()
        assertTrue(pack.contains("Kryon Mobile Extreme-FPS Shader Profile"))
        // Retuned 2026-12: 1024 px at 64 blocks reads as real shadows, whereas the
        // old 256 px / 16 blocks made them vanish a few blocks away. The frame cost
        // was moved onto the effects that actually benchmark as expensive
        // (volumetrics, SSR, PCSS, TAA) — see docs/SHADER_OPTIMIZATION.md.
        assertTrue("1024px shadow maps on low-end", pack.contains("shadowMapResolution=1024"))
        assertTrue("64-block shadow distance on low-end", pack.contains("shadowDistance=64.0"))

        // A previously written default profile (512/48, same marker) must be
        // refreshed to the stronger low-end values on the next tune.
        val upgraded = tempFolder.newFolder("upgrade-to-lowend")
        File(File(upgraded, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(upgraded, "options.txt").writeText("renderDistance:4\n")
        writeFastZip(upgraded)
        File(File(upgraded, "shaderpacks").apply { mkdirs() }, "fast.zip.txt")
            .writeText(
                "# Kryon Mobile Extreme-FPS Shader Profile\nshadowMapResolution=512\n" +
                    "shadowDistance=48.0\n"
            )
        ShaderMobileTuner.tuneForExtremePerformance(
            upgraded, cpuCores = 4, minecraftVersion = "1.21.1", totalRamMb = 3000
        )
        val upgradedPack = File(upgraded, "shaderpacks/fast.zip.txt").readText()
        assertTrue("our own profile is refreshed to low-end values",
            upgradedPack.contains("shadowMapResolution=1024") && upgradedPack.contains("shadowDistance=64.0"))

        // High-end devices keep the default mobile profile (4 chunks / 512 / 48).
        val highEnd = tempFolder.newFolder("highend-shaders")
        File(File(highEnd, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(highEnd, "options.txt").writeText("renderDistance:16\n")
        writeFastZip(highEnd)
        ShaderMobileTuner.tuneForExtremePerformance(
            highEnd, cpuCores = 8, minecraftVersion = "1.21.1", totalRamMb = 8000
        )
        assertTrue(File(highEnd, "options.txt").readText().contains("renderDistance:6"))
        assertTrue(
            File(highEnd, "config/iris.properties").readText()
                .contains("maxShadowRenderDistance=4")
        )
        val highPack = File(highEnd, "shaderpacks/fast.zip.txt").readText()
        assertFalse("high-end leaves shadow caps at the pack default",
            highPack.contains("shadowMapResolution="))
        assertTrue("expensive extras still disabled on high-end", highPack.contains("BLOOM=false"))
    }

    @Test
    fun `2_6GB and below get the ultra-low shader profile so low-end plus shaders is playable`() {
        // Field report: low-end + shaders sat at 1-2 FPS with the regular low-end
        // profile — world budget and shadow passes must drop one level further.
        val dir = tempFolder.newFolder("ultra-low-shaders")
        File(File(dir, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(dir, "options.txt").writeText("renderDistance:16\nsimulationDistance:8\n")
        writeFastZip(dir)

        ShaderMobileTuner.tuneForExtremePerformance(
            dir, cpuCores = 4, minecraftVersion = "1.21.1", totalRamMb = 2000
        )

        val options = File(dir, "options.txt").readText()
        assertTrue("4-chunk view distance with shaders on ultra-low",
            options.contains("renderDistance:4"))
        assertTrue("simulation distance keeps the 3-chunk floor on ultra-low",
            options.contains("simulationDistance:3"))
        val iris = File(dir, "config/iris.properties").readText()
        assertTrue("shadow pass capped at 1 chunk on ultra-low",
            iris.contains("maxShadowRenderDistance=1"))
        val pack = File(dir, "shaderpacks/fast.zip.txt").readText()
        assertTrue(pack.contains("shadowMapResolution=1024"))
        assertTrue("48-block shadows even on the weakest profile", pack.contains("shadowDistance=48.0"))

        // A previously written low-end profile (256/16, same marker) upgrades to ultra-low.
        val upgraded = tempFolder.newFolder("upgrade-to-ultra-low")
        File(File(upgraded, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        File(upgraded, "options.txt").writeText("renderDistance:3\n")
        writeFastZip(upgraded)
        File(File(upgraded, "shaderpacks").apply { mkdirs() }, "fast.zip.txt")
            .writeText(
                "# Kryon Mobile Extreme-FPS Shader Profile\nshadowMapResolution=256\n" +
                    "shadowDistance=16.0\n"
            )
        ShaderMobileTuner.tuneForExtremePerformance(
            upgraded, cpuCores = 4, minecraftVersion = "1.21.1", totalRamMb = 2000
        )
        val upgradedPack = File(upgraded, "shaderpacks/fast.zip.txt").readText()
        assertTrue("our own profile is refreshed to ultra-low values",
            upgradedPack.contains("shadowMapResolution=1024") && upgradedPack.contains("shadowDistance=48.0"))
        assertTrue(File(upgraded, "options.txt").readText().contains("renderDistance:4"))
    }

    // --- OptiFine profiles (optionsshaders.txt) -----------------------------
    // Before this, only Iris-owned shader state was recognised, so a sideloaded
    // OptiFine profile ran the shader pass with none of the shader-session guards.

    private fun optifineInstance(pack: String): File {
        val dir = tempFolder.newFolder("of-" + pack.replace(Regex("[^A-Za-z0-9]"), "_"))
        File(dir, "optionsshaders.txt").writeText("shaderPack=$pack\noldLighting=false\n")
        return dir
    }

    @Test
    fun `optifine shader pack counts as an active shader session`() {
        val dir = optifineInstance("ComplementaryShaders_v4.7.zip")
        assertTrue(ShaderMobileTuner.hasActiveShaderPack(dir))
        assertEquals("ComplementaryShaders_v4.7.zip", ShaderMobileTuner.optifineActiveShaderPack(dir))
    }

    @Test
    fun `optifine with shaders off is not a shader session`() {
        assertFalse(ShaderMobileTuner.hasActiveShaderPack(optifineInstance("OFF")))
        assertFalse(ShaderMobileTuner.hasActiveShaderPack(optifineInstance("(internal)")))
    }

    @Test
    fun `iris properties stay authoritative when present`() {
        val dir = tempFolder.newFolder("iris-off-of-on")
        File(dir, "config").mkdirs()
        File(dir, "config/iris.properties").writeText("shaderPack=Complementary.zip\nenableShaders=false\n")
        File(dir, "optionsshaders.txt").writeText("shaderPack=Complementary.zip\n")
        // Iris says off: the leftover OptiFine file must not resurrect the session.
        assertFalse(ShaderMobileTuner.hasActiveShaderPack(dir))
    }

    @Test
    fun `activeShaderPack names the pack both loaders would use`() {
        // The performance report says which pack a session ran: "shaders cost me 40 FPS" is
        // only actionable with the name attached.
        val iris = tempFolder.newFolder("pack-iris")
        File(iris, "config").mkdirs()
        File(iris, "config/iris.properties").writeText("shaderPack=BSL_v8.2.zip\nenableShaders=true\n")
        assertEquals("BSL_v8.2.zip", ShaderMobileTuner.activeShaderPack(iris))

        // Iris authoritative and off: no name, even with an OptiFine leftover.
        File(iris, "config/iris.properties").writeText("shaderPack=BSL_v8.2.zip\nenableShaders=false\n")
        File(iris, "optionsshaders.txt").writeText("shaderPack=Complementary.zip\n")
        assertNull(ShaderMobileTuner.activeShaderPack(iris))

        // OptiFine-only profiles still report their pack.
        assertEquals("ComplementaryShaders_v4.7.zip", ShaderMobileTuner.activeShaderPack(optifineInstance("ComplementaryShaders_v4.7.zip")))
        // And a profile with no shader files at all reports nothing.
        assertNull(ShaderMobileTuner.activeShaderPack(tempFolder.newFolder("pack-none")))
    }

    @Test
    fun `optifine tuning never invents an iris config`() {
        val dir = optifineInstance("BSL_v8.2.zip")
        File(dir, "shaderpacks").mkdirs()
        File(dir, "shaderpacks/BSL_v8.2.zip").mkdirs()
        // The options patch only edits an options.txt the game already wrote.
        File(dir, "options.txt").writeText("renderDistance:12\ngraphicsMode:fancy\n")
        // 08 = 6 GB phone: a mid-range shader session.
        ShaderMobileTuner.tuneForExtremePerformance(dir, cpuCores = 8, totalRamMb = 6000)
        assertFalse(
            "config/iris.properties must not be written for an OptiFine-only profile",
            File(dir, "config/iris.properties").exists()
        )
        // The pack-independent part still applies: the world budget is clamped.
        val options = File(dir, "options.txt").readText()
        assertTrue(options.contains("renderDistance:"))
        assertTrue(options.lines().first { it.startsWith("renderDistance:") }.substringAfter(':').trim().toInt() <= 6)
    }

    @Test
    fun `the GPU class picks the shader profile, not the phone's RAM`() {
        // A 6 GB phone with an Adreno 610: RAM says "mid", the GPU says otherwise.
        // maxShadowRenderDistance is the tuner's own cheap/expensive dial
        // (1 ultra-low, 2 low-end, 3 mid, 4 high-end).
        fun shadowCap(gpuClass: GpuClass?, packClass: ShaderSafety.RuntimeClass?): String {
            val dir = tempFolder.newFolder("gpu-${gpuClass}-${packClass}")
            File(File(dir, "config").apply { mkdirs() }, "iris.properties")
                .writeText("enableShaders=true\nshaderPack=fast.zip\n")
            writeFastZip(dir)
            ShaderMobileTuner.tuneForExtremePerformance(
                dir,
                cpuCores = 8,
                minecraftVersion = "1.21.1",
                totalRamMb = 6000,
                gpuClass = gpuClass,
                packClass = packClass
            )
            return File(dir, "config/iris.properties").readLines()
                .first { it.startsWith("maxShadowRenderDistance=") }
                .substringAfter('=')
        }

        assertEquals("a weak GPU gets the cheapest profile whatever the RAM", "2", shadowCap(GpuClass.WEAK, null))
        assertEquals("a path-traced pack on a mid GPU gets the cheap profile", "2",
            shadowCap(GpuClass.MID, ShaderSafety.RuntimeClass.PATH_TRACED))
        assertEquals("a normal pack on the same mid GPU keeps the mid profile", "3",
            shadowCap(GpuClass.MID, ShaderSafety.RuntimeClass.DEFERRED))
        assertEquals("without a classification the old RAM-only behaviour stands", "3",
            shadowCap(null, null))
    }

    @Test
    fun `launch retune is idempotent and revert preserves player options`() {
        val dir = tempFolder.newFolder("retune-merge")
        File(File(dir, "config").apply { mkdirs() }, "iris.properties")
            .writeText("enableShaders=true\nshaderPack=fast.zip\n")
        writeFastZip(dir)
        val packOptions = File(dir, "shaderpacks/fast.zip.txt")
        packOptions.writeText("CUSTOM_OPTION=keep\nshadowMapResolution=4096\n")

        fun retune() = ShaderMobileTuner.tuneForExtremePerformance(
            dir,
            cpuCores = 4,
            minecraftVersion = "1.21.1",
            totalRamMb = 3000
        )

        retune()
        val first = packOptions.readText()
        assertTrue(first.contains("CUSTOM_OPTION=keep"))
        assertTrue(first.contains("shadowMapResolution=1024"))
        assertFalse(first.contains("shadowMapResolution=4096"))
        assertFalse(first.contains("option.PROFILE"))
        assertFalse(File(dir, "shaderpacks/fast.txt").exists())

        retune()
        assertEquals("a repeated launch must not rewrite or duplicate options", first, packOptions.readText())

        assertEquals(1, ShaderMobileTuner.revertKryonShaderOverrides(dir))
        val reverted = packOptions.readText()
        assertTrue(reverted.contains("CUSTOM_OPTION=keep"))
        assertFalse(reverted.contains("shadowMapResolution="))
        assertFalse(reverted.contains("Kryon Mobile Extreme-FPS Shader Profile"))
        assertEquals(0, ShaderMobileTuner.revertKryonShaderOverrides(dir))
    }
}
