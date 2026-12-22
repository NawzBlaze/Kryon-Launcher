package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.MinecraftVersion
import java.io.File

/**
 * Extreme mobile FPS tuner for Iris Shaders, Sodium, and ModernFix.
 * - Tunes `iris.properties` (`maxShadowRenderDistance=4`, or 2 on ≤4.2 GB devices)
 *   to cut shadow-pass geometry by ~80%.
 * - Tunes active shaderpack `.txt` overrides (512px shadows / 48-block shadow
 *   distance — 256px / 16 blocks on low-end; disables heavy volumetric clouds,
 *   bloom, DOF, motion blur, parallax, and TAA) so mobile GPUs like Adreno 610 /
 *   Mali hit smooth playable FPS while keeping dynamic lighting & water.
 * - Tunes `sodium-options.json` and `modernfix-mixins.properties` for maximum FPS & faster boot.
 */
object ShaderMobileTuner {

    /** Marker written into every pack `.txt` we generate (used to tell ours from user edits). */
    private const val PROFILE_MARKER = "# Kryon Mobile Extreme-FPS Shader Profile"

    /**
     * @param totalRamMb device RAM; ≤2600 enables the ultra-low profile, ≤4200 the
     *   aggressive low-end profile (RD3, 2-chunk shadows, 256px shadow maps, fast
     *   vanilla graphics), ≤6000 the mid-range profile (3-chunk shadows, 384px
     *   shadow maps) — peak shader FPS on mid phones without the low-end quality cut.
     */
    fun tuneForExtremePerformance(
        instanceDir: File,
        cpuCores: Int,
        minecraftVersion: String? = null,
        totalRamMb: Int? = null
    ) {
        // Field report: shaders on 2-4 GB phones sat at 5-7 FPS. Every shader-pass
        // pixel and chunk has to be cut on those devices.
        // ≤2.6 GB = ultra-low: a mid/low-end SoC with shaders was hitting 1-2 FPS with
        // the regular low-end profile, so world budget and shadow passes drop again.
        // 4.2-6 GB = mid: shadow-pass geometry is still the top cost, so shadows step
        // down one level while everything else keeps the default mobile profile.
        val lowEnd = totalRamMb != null && totalRamMb <= 4200
        val ultraLow = totalRamMb != null && totalRamMb <= 2600
        val midRange = totalRamMb != null && totalRamMb <= 6000 && !lowEnd
        val configDir = File(instanceDir, "config").apply { mkdirs() }
        tuneModernFix(configDir)
        tuneSodium(configDir, cpuCores)
        val shaderpacksDir = File(instanceDir, "shaderpacks")
        val activePack = readActiveShaderPack(configDir)
        if (!activePack.isNullOrBlank()) {
            tuneIris(configDir, activePack, lowEnd, ultraLow, midRange)
            tuneOptionsForActiveShaders(instanceDir, minecraftVersion, lowEnd, ultraLow)
        }
        // Tune every installed shaderpack (.zip or folder) so switching packs in-game
        // also gets smooth mobile FPS automatically.
        tuneAllShaderPacks(shaderpacksDir, activePack, lowEnd, ultraLow, midRange)
    }

    private fun tuneOptionsForActiveShaders(
        instanceDir: File,
        minecraftVersion: String?,
        lowEnd: Boolean,
        ultraLow: Boolean
    ) {
        val optionsFile = File(instanceDir, "options.txt")
        if (!optionsFile.isFile) return
        runCatching {
            val lines = optionsFile.readLines().toMutableList()
            val overrides = mutableMapOf(
                "renderDistance" to when {
                    ultraLow -> "2"
                    lowEnd -> "3"
                    else -> "4"
                },
                // 5 is the lowest the game accepts; anything smaller runs as 12.
                "simulationDistance" to PotatoMinecraftOptionsTuner.MIN_SIMULATION_DISTANCE.toString(),
                "entityDistanceScaling" to "0.5",
                "particles" to "2",
                "entityShadows" to "false"
            )
            if (lowEnd) {
                // Vanilla graphics barely show through a shader pack, and fast
                // leaves/water skip the translucent mesh pass — free frames on
                // 2-4 GB devices where the shader itself is already the bottleneck.
                overrides["graphicsMode"] = "0"
                overrides["fancyGraphics"] = "false"
                if (minecraftVersion != null &&
                    MinecraftVersion.isAtLeast(
                        minecraftVersion,
                        PotatoMinecraftOptionsTuner.SPLIT_GRAPHICS_SINCE
                    )
                ) {
                    overrides["cutoutLeaves"] = "false"
                    overrides["weatherRadius"] = "5"
                    overrides["improvedTransparency"] = "false"
                }
            }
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

    private fun tuneIris(
        configDir: File,
        activePack: String,
        lowEnd: Boolean,
        ultraLow: Boolean,
        midRange: Boolean
    ) {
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
        // Cap shadow render distance (1 ultra-low / 2 low-end / 3 mid / 4 high-end):
        // the extra shadow pass is the single most expensive thing a shader does
        // on mobile.
        props["maxShadowRenderDistance"] = when {
            ultraLow -> "1"
            lowEnd -> "2"
            midRange -> "3"
            else -> "4"
        }
        runCatching {
            irisProps.writeText(props.entries.joinToString("\n") { "${it.key}=${it.value}" } + "\n")
        }
    }

    private fun tuneAllShaderPacks(
        shaderpacksDir: File,
        activePack: String?,
        lowEnd: Boolean,
        ultraLow: Boolean,
        midRange: Boolean
    ) {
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
        packs.forEach { pack ->
            // Self-heal first: a wrapper-folder zip (shaders/ not at root) is
            // listed by Iris but loads nothing — repack it before tuning so
            // packs installed before this fix start applying too.
            if (pack.endsWith(".zip", ignoreCase = true)) {
                ShaderPackNormalizer.normalizeIfNested(File(shaderpacksDir, pack))
            }
            tuneShaderPack(shaderpacksDir, pack, lowEnd, ultraLow, midRange)
        }
    }

    private fun tuneShaderPack(
        shaderpacksDir: File,
        packName: String,
        lowEnd: Boolean,
        ultraLow: Boolean,
        midRange: Boolean
    ) {
        shaderpacksDir.mkdirs()
        val settingsFile = File(shaderpacksDir, "$packName.txt")
        if (settingsFile.isFile) {
            val existing = runCatching { settingsFile.readText() }.getOrDefault("")
            // Keep a user-edited pack config, but always refresh OUR profile so a
            // stronger low-end profile replaces a previously written default one.
            if (PROFILE_MARKER !in existing) return
        }
        // Shadow-map texels / shadow-pass geometry per device class:128px/8-block
        // ultra-low, 256px/16-block low-end, 384px/24-block mid-range (peak shader
        // FPS on4.2-6 GB phones without the full low-end quality cut), default
        // 512px/48-block above that.
        val shadowRes = when {
            ultraLow -> 128
            lowEnd -> 256
            midRange -> 384
            else -> 512
        }
        val shadowDist = when {
            ultraLow -> 8.0
            lowEnd -> 16.0
            midRange -> 24.0
            else -> 48.0
        }
        val fastMobileOverrides = """
            $PROFILE_MARKER
            profile=LOW
            SHADOW_QUALITY=0
            SHADOW_FILTER=false
            shadowMapResolution=$shadowRes
            SHADOW_RES=$shadowRes
            shadowDistance=$shadowDist
            SHADOW_DIST=$shadowDist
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
