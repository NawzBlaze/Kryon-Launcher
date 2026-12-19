package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.MinecraftVersion
import java.io.File

/**
 * Extreme mobile FPS tuner for Iris Shaders, Sodium, and ModernFix.
 * - Tunes `iris.properties` (`maxShadowRenderDistance=4`) to cut shadow-pass geometry by ~80%.
 * - Tunes active shaderpack `.txt` overrides (512px shadows, 48-block shadow distance, disables
 *   heavy volumetric clouds, bloom, DOF, motion blur, parallax, and TAA) so mobile GPUs like
 *   Adreno 610 / Mali hit smooth playable FPS while keeping dynamic lighting & water.
 * - Tunes `sodium-options.json` and `modernfix-mixins.properties` for maximum FPS & faster boot.
 */
object ShaderMobileTuner {

    fun tuneForExtremePerformance(instanceDir: File, cpuCores: Int, minecraftVersion: String? = null) {
        val configDir = File(instanceDir, "config").apply { mkdirs() }
        tuneModernFix(configDir)
        tuneSodium(configDir, cpuCores)
        val shaderpacksDir = File(instanceDir, "shaderpacks")
        val activePack = readActiveShaderPack(configDir)
        if (!activePack.isNullOrBlank()) {
            tuneIris(configDir, activePack)
            tuneOptionsForActiveShaders(instanceDir, minecraftVersion)
        }
        // Tune every installed shaderpack (.zip or folder) so switching packs in-game
        // also gets smooth mobile FPS automatically.
        tuneAllShaderPacks(shaderpacksDir, activePack)
    }

    private fun tuneOptionsForActiveShaders(instanceDir: File, minecraftVersion: String?) {
        val optionsFile = File(instanceDir, "options.txt")
        if (!optionsFile.isFile) return
        runCatching {
            val lines = optionsFile.readLines().toMutableList()
            val overrides = mutableMapOf(
                "renderDistance" to "4",
                "simulationDistance" to "4",
                "entityDistanceScaling" to "0.5",
                "particles" to "2",
                "entityShadows" to "false"
            )
            // Chunk mesh rebuilds pre-empting frames are the #1 exploration stutter
            // source — with shaders the CPU is even busier, so block them wherever
            // the key exists (1.16.2+; older versions must not receive unknown keys).
            if (minecraftVersion != null &&
                MinecraftVersion.isAtLeast(minecraftVersion, "1.16.2")
            ) {
                overrides["prioritizeChunkUpdates"] = "0"
            }
            val seen = mutableSetOf<String>()
            for (i in lines.indices) {
                val idx = lines[i].indexOf(':')
                if (idx > 0) {
                    val key = lines[i].substring(0, idx).trim()
                    overrides[key]?.let { v ->
                        lines[i] = "$key:$v"
                        seen.add(key)
                    }
                }
            }
            overrides.forEach { (k, v) -> if (k !in seen) lines.add("$k:$v") }
            optionsFile.writeText(lines.joinToString("\n") + "\n")
        }
    }

    fun hasActiveShaderPack(instanceDir: File): Boolean {
        val irisProps = File(instanceDir, "config/iris.properties")
        if (!irisProps.isFile) return false
        val lines = runCatching { irisProps.readLines() }.getOrDefault(emptyList())
        val enabled = lines.any { it.trim().equals("enableShaders=true", ignoreCase = true) }
        val pack = lines.firstOrNull { it.trim().startsWith("shaderPack=") }
            ?.substringAfter("=")?.trim()
        return enabled && !pack.isNullOrBlank() && !pack.equals("(internal)", ignoreCase = true)
    }

    private fun readActiveShaderPack(configDir: File): String? {
        val irisProps = File(configDir, "iris.properties")
        if (!irisProps.isFile) return null
        val lines = runCatching { irisProps.readLines() }.getOrDefault(emptyList())
        val enabled = lines.any { it.trim().equals("enableShaders=true", ignoreCase = true) }
        if (!enabled) return null
        return lines.firstOrNull { it.trim().startsWith("shaderPack=") }
            ?.substringAfter("=")?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("(internal)", ignoreCase = true) }
    }

    private fun tuneModernFix(configDir: File) {
        val file = File(configDir, "modernfix-mixins.properties")
        val props = linkedMapOf<String, String>()
        if (file.isFile) {
            runCatching {
                file.readLines().forEach { line ->
                    val t = line.trim()
                    if (t.isNotEmpty() && !t.startsWith("#") && '=' in t) {
                        val k = t.substringBefore('=').trim()
                        val v = t.substringAfter('=').trim()
                        props[k] = v
                    }
                }
            }
        }
        props["mixin.perf.dynamic_resources"] = "true"
        props["mixin.perf.faster_texture_stitching"] = "true"
        props["mixin.perf.blast_search_trees"] = "true"
        props["mixin.perf.reduce_blockstate_cache_rebuilds"] = "true"
        runCatching {
            file.writeText(props.entries.joinToString("\n") { "${it.key}=${it.value}" } + "\n")
        }
    }

    private fun tuneSodium(configDir: File, cpuCores: Int) {
        val file = File(configDir, "sodium-options.json")
        // Only skip a file that already carries our signature perf flag. Sodium
        // auto-generates a defaults file on first run and installs predating this
        // tuner both arrive WITHOUT it — those must be tuned or the shader stack
        // keeps Sodium's un-tuned defaults (the classic "shaders lag" report).
        // A regex covers Gson re-serializing with or without a space after ':'.
        if (file.isFile && file.readText()
                .contains(Regex("\"always_defer_chunk_updates\"\\s*:\\s*true"))
        ) {
            return
        }
        val builderThreads = (cpuCores / 2).coerceIn(2, 4)
        val json = """
            {
              "quality": {
                "weather_quality": "FAST",
                "leaves_quality": "FAST",
                "enable_vignette": false
              },
              "performance": {
                "chunk_builder_threads": $builderThreads,
                "always_defer_chunk_updates": true,
                "animate_only_visible_textures": true,
                "use_entity_culling": true,
                "use_fog_occlusion": true,
                "use_block_face_culling": true,
                "use_particle_culling": true
              }
            }
        """.trimIndent()
        runCatching { file.writeText(json + "\n") }
    }

    private fun tuneIris(configDir: File, activePack: String) {
        val irisProps = File(configDir, "iris.properties")
        val props = linkedMapOf<String, String>()
        if (irisProps.isFile) {
            runCatching {
                irisProps.readLines().forEach { line ->
                    val t = line.trim()
                    if (t.isNotEmpty() && !t.startsWith("#") && '=' in t) {
                        props[t.substringBefore('=').trim()] = t.substringAfter('=').trim()
                    }
                }
            }
        }
        props["shaderPack"] = activePack
        props["enableShaders"] = "true"
        // Cap shadow render distance to 4 chunks (massive mobile GPU speedup)
        props["maxShadowRenderDistance"] = "4"
        runCatching {
            irisProps.writeText(props.entries.joinToString("\n") { "${it.key}=${it.value}" } + "\n")
        }
    }

    private fun tuneAllShaderPacks(shaderpacksDir: File, activePack: String?) {
        shaderpacksDir.mkdirs()
        val packs = buildSet {
            if (!activePack.isNullOrBlank()) add(activePack)
            shaderpacksDir.listFiles()?.forEach { f ->
                val name = f.name
                if ((f.isFile && name.endsWith(".zip", ignoreCase = true)) || f.isDirectory) {
                    add(name)
                }
            }
        }
        packs.forEach { pack -> tuneShaderPack(shaderpacksDir, pack) }
    }

    private fun tuneShaderPack(shaderpacksDir: File, packName: String) {
        shaderpacksDir.mkdirs()
        val settingsFile = File(shaderpacksDir, "$packName.txt")
        if (settingsFile.isFile) return // Keep user's custom shaderpack settings if they edited them
        val fastMobileOverrides = """
            # Kryon Mobile Extreme-FPS Shader Profile
            profile=LOW
            SHADOW_QUALITY=0
            SHADOW_FILTER=false
            shadowMapResolution=512
            SHADOW_RES=512
            shadowDistance=48.0
            SHADOW_DIST=48.0
            CLOUDS=0
            CLOUD_QUALITY=0
            CLOUD_SHADOW=false
            VOLUMETRIC_LIGHT=false
            LIGHT_SHAFT=false
            LIGHT_SHAFT_QUALITY=0
            BLOOM=false
            BLOOM_QUALITY=0
            DOF=false
            MOTION_BLUR=false
            AO=false
            SSAO=false
            PARALLAX=false
            POM=false
            WATER_QUALITY=0
            WATER_PARALLAX=false
            WATER_REFRACTION=false
            REFLECTION=0
            TAA=false
            TAA_ENABLED=false
            FXAA=false
            FXAA_ENABLED=false
            OUTLINE=0
        """.trimIndent() + "\n"
        runCatching { settingsFile.writeText(fastMobileOverrides) }
    }
}
