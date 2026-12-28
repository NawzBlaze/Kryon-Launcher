package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.MinecraftVersion
import java.io.File

/**
 * Extreme mobile FPS tuner for Iris Shaders, Sodium, and ModernFix.
 * - Tunes `iris.properties` (`maxShadowRenderDistance=4`, or 2 on ≤4.2 GB devices)
 *   to cut shadow-pass geometry by ~80%.
 * - Tunes active shaderpack `.txt` overrides: a 1024 px shadow map at 64 blocks
 *   (2048 / 96 on mid-range) instead of the old 128-256 px / 8-16 blocks, which
 *   made shadows vanish a few blocks away. The frames come out of the effects
 *   that benchmark as the real cost — volumetric light and clouds, SSR beyond
 *   water, PCSS-filtered shadows, TAA, DOF, motion blur, parallax — so the pack
 *   keeps its lighting, water and colour grading.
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
        totalRamMb: Int? = null,
        /**
         * FPS-first shader session: the profile's render scale is low enough
         * that the player has already chosen frames over fidelity, so the
         * cheapest shader profile applies regardless of how much RAM the phone
         * has. A 6 GB phone still cannot afford a full shadow pass on a
         * mid-range GPU — RAM is not the limit, the GPU is.
         */
        forceLowest: Boolean = false,
        /**
         * The device's measured GPU class, when known.
         *
         * RAM used to be the only input, and RAM is the wrong one: a 6 GB phone with
         * an Adreno 610 was handed the MID_END shader profile because it had memory,
         * while the GPU that actually pays for the shadow pass could not afford it.
         * When the class is supplied, a WEAK/LEGACY GPU gets the cheapest profile
         * regardless of RAM. Null keeps the old RAM-only behaviour for callers (and
         * tests) that do not have a classification.
         */
        gpuClass: GpuClass? = null,
        /**
         * [ShaderSafety.classifyPack] of the active pack.
         *
         * Path-traced and voxel-GI packs are only ever signed off as "runs at the
         * lowest profile" in [ShaderSafety.verdict]; this makes that true by putting
         * them on the cheap profile even on a mid-range GPU with plenty of RAM.
         */
        packClass: ShaderSafety.RuntimeClass? = null
    ) {
        // Field report: shaders on 2-4 GB phones sat at 5-7 FPS. Every shader-pass
        // pixel and chunk has to be cut on those devices.
        // ≤2.6 GB = ultra-low: a mid/low-end SoC with shaders was hitting 1-2 FPS with
        // the regular low-end profile, so world budget and shadow passes drop again.
        // 4.2-6 GB = mid: shadow-pass geometry is still the top cost, so shadows step
        // down one level while everything else keeps the default mobile profile.
        val weakGpu = gpuClass == GpuClass.LEGACY || gpuClass == GpuClass.WEAK
        val heavyPack = packClass == ShaderSafety.RuntimeClass.PATH_TRACED ||
            packClass == ShaderSafety.RuntimeClass.VOXEL_GI
        val lowEnd = forceLowest || weakGpu || (totalRamMb != null && totalRamMb <= 4200) ||
            (heavyPack && gpuClass != null && gpuClass != GpuClass.STRONG)
        val ultraLow = forceLowest || (totalRamMb != null && totalRamMb <= 2600)
        val midRange = totalRamMb != null && totalRamMb <= 6000 && !lowEnd
        val configDir = File(instanceDir, "config").apply { mkdirs() }
        tuneModernFix(configDir)
        tuneSodium(configDir, cpuCores)
        val shaderpacksDir = File(instanceDir, "shaderpacks")
        val activePack = readActiveShaderPack(configDir)
        if (!activePack.isNullOrBlank()) {
            // Iris-specific keys only belong in a profile that actually runs Iris.
            // An OptiFine profile reports its pack through optionsshaders.txt, and
            // writing config/iris.properties there would both invent a config for a
            // mod that is not installed and make the next launch believe Iris owns
            // the shader state.
            if (irisShadersEnabled(configDir)) {
                tuneIris(configDir, activePack, lowEnd, ultraLow, midRange)
            }
            tuneOptionsForActiveShaders(instanceDir, minecraftVersion, lowEnd, ultraLow)
        }
        // Tune every installed shaderpack (.zip or folder) so switching packs in-game
        // also gets smooth mobile FPS automatically.
        tuneAllShaderPacks(shaderpacksDir, activePack, lowEnd, ultraLow, midRange)
        if (!activePack.isNullOrBlank()) {
            // The single biggest lever under a shader pack is the pack's own
            // quality profile: its "Very Low"/"Potato" presets keep the colour
            // grading, water and lighting while dropping the volumetric work and
            // long shadows that cost most of the frame. Runs last so the option
            // file it edits is the one the cap pass above produced.
            runCatching {
                ShaderPackProfileTuner.apply(
                    instanceDir,
                    activePack,
                    if (lowEnd || ultraLow) {
                        ShaderPackProfileTuner.LOW_END
                    } else {
                        ShaderPackProfileTuner.MID_END
                    }
                )
                // Profile picks the preset; this trims the expensive shadow
                // numbers that preset may still carry (long shadow distance,
                // 4K shadow maps) down to what the device can actually pay for.
                // One-directional: a pack already using cheaper values keeps them.
                ShaderPackProfileTuner.capCostlyOptions(
                    instanceDir,
                    activePack,
                    lowEnd || ultraLow
                )
            }
        }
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
            // Research (2026-12): under a shader pack the *profile* and the
            // shadow pass dominate cost; render distance is the lever that
            // destroys the view. 2-3 chunks looked like a dead world on the
            // field unit, so the distance stays playable and the pack's own
            // lowest profile does the work instead.
            val viewDistance = when {
                ultraLow -> 4
                lowEnd -> 5
                else -> 6
            }
            // simulationDistance and entityDistanceScaling both arrived in 1.18;
            // 1.13-1.17 must not receive keys their Options class never had.
            val supportsEntityDistance = minecraftVersion == null ||
                MinecraftVersion.isAtLeast(minecraftVersion, "1.18")
            val overrides = mutableMapOf(
                "renderDistance" to viewDistance.toString(),
                // Sim distance trails the view distance by one (a shader session
                // must not tick chunks it cannot draw) and never goes below the
                // shared 3-chunk floor from the tier tuner. The key itself only
                // exists from 1.18 on.
                *if (supportsEntityDistance) arrayOf(
                    "simulationDistance" to maxOf(
                        PotatoMinecraftOptionsTuner.MIN_SIMULATION_DISTANCE,
                        minOf(viewDistance, viewDistance - 1)
                    ).toString()
                ) else emptyArray(),
                // entityDistanceScaling only exists from 1.18 on; older versions
                // must not receive a key their Options class has never heard of.
                *if (supportsEntityDistance) arrayOf(
                    "entityDistanceScaling" to when {
                        ultraLow -> "0.5"
                        lowEnd -> "0.6"
                        else -> "0.8"
                    }
                ) else emptyArray(),
                "particles" to "2",
                "entityShadows" to "false"
            )
            if (ultraLow) {
                // Only the cheapest tier gives up clouds: they are a whole extra
                // translucent pass, but losing them is exactly the kind of visual
                // cut the mid profile is supposed to avoid.
                overrides["renderClouds"] = "false"
            }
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

    /**
     * Deletes ONLY the pack option files this launcher wrote (they carry
     * [PROFILE_MARKER]); a file the player edited or the pack shipped is left
     * exactly as it is. Used by the crash-safe launch: if a launch died before
     * the first frame, the retry must not repeat our shader tuning until the
     * session has proven it can render.
     *
     * @return how many of our files were removed.
     */
    fun revertKryonShaderOverrides(instanceDir: File): Int {
        val dir = File(instanceDir, "shaderpacks")
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".txt", ignoreCase = true) }
            ?: return 0
        var removed = 0
        files.forEach { file ->
            val text = runCatching { file.readText() }.getOrNull() ?: return@forEach
            if (PROFILE_MARKER !in text) return@forEach
            if (runCatching { file.delete() }.getOrDefault(false)) removed++
        }
        return removed
    }

    fun hasActiveShaderPack(instanceDir: File): Boolean {
        val irisProps = File(instanceDir, "config/iris.properties")
        if (irisProps.isFile) {
            val lines = runCatching { irisProps.readLines() }.getOrDefault(emptyList())
            val enabled = lines.any { it.trim().equals("enableShaders=true", ignoreCase = true) }
            val pack = lines.firstOrNull { it.trim().startsWith("shaderPack=") }
                ?.substringAfter("=")?.trim()
            val active = enabled && !pack.isNullOrBlank() && !pack.equals("(internal)", ignoreCase = true)
            // Iris is authoritative when it is installed: an iris.properties that
            // says "off" means off, even if a leftover OptiFine file says otherwise.
            return active
        }
        // OptiFine-loaded profiles keep the same information in optionsshaders.txt.
        // Without this fallback a sideloaded OptiFine profile ran the shader pass
        // with none of the shader-session guards (6-chunk ceiling, shadow caps).
        return optifineActiveShaderPack(instanceDir) != null
    }

    /**
     * Name of the shader pack this profile will load, or null when shaders are off.
     *
     * Carrier for the performance report: "shaders drop me to 30" is only actionable if
     * the report says *which* pack. Iris is asked first (it owns the setting when it is
     * installed), OptiFine's file is the fallback — the same precedence
     * [hasActiveShaderPack] applies.
     */
    fun activeShaderPack(instanceDir: File): String? {
        val irisProps = File(instanceDir, "config/iris.properties")
        if (irisProps.isFile) {
            val lines = runCatching { irisProps.readLines() }.getOrDefault(emptyList())
            if (!lines.any { it.trim().equals("enableShaders=true", ignoreCase = true) }) return null
            return lines.firstOrNull { it.trim().startsWith("shaderPack=") }
                ?.substringAfter("=")?.trim()
                ?.takeIf { it.isNotBlank() && !it.equals("(internal)", ignoreCase = true) }
        }
        return optifineActiveShaderPack(instanceDir)
    }

    /** Pack file name from an OptiFine `optionsshaders.txt`, or null when shaders are off. */
    fun optifineActiveShaderPack(instanceDir: File): String? {
        val file = File(instanceDir, "optionsshaders.txt")
        if (!file.isFile) return null
        val lines = runCatching { file.readLines() }.getOrDefault(emptyList())
        return lines.firstOrNull { it.trim().startsWith("shaderPack=") }
            ?.substringAfter("=")?.trim()
            ?.takeIf { value ->
                val off = setOf("off", "none", "internal", "(internal)")
                value.isNotBlank() && value.lowercase() !in off
            }
    }

    /** True when `config/iris.properties` itself says shaders are on with a pack. */
    private fun irisShadersEnabled(configDir: File): Boolean {
        val irisProps = File(configDir, "iris.properties")
        if (!irisProps.isFile) return false
        val lines = runCatching { irisProps.readLines() }.getOrDefault(emptyList())
        if (!lines.any { it.trim().equals("enableShaders=true", ignoreCase = true) }) return false
        return lines.firstOrNull { it.trim().startsWith("shaderPack=") }
            ?.substringAfter("=")?.trim()
            ?.let { it.isNotBlank() && !it.equals("(internal)", ignoreCase = true) } == true
    }

    private fun readActiveShaderPack(configDir: File): String? {
        val irisProps = File(configDir, "iris.properties")
        if (irisProps.isFile) {
            val lines = runCatching { irisProps.readLines() }.getOrDefault(emptyList())
            val enabled = lines.any { it.trim().equals("enableShaders=true", ignoreCase = true) }
            if (!enabled) return null
            return lines.firstOrNull { it.trim().startsWith("shaderPack=") }
                ?.substringAfter("=")?.trim()
                ?.takeIf { it.isNotBlank() && !it.equals("(internal)", ignoreCase = true) }
        }
        // OptiFine profiles: same pack, different file (see hasActiveShaderPack).
        return configDir.parentFile?.let { optifineActiveShaderPack(it) }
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
        // One source of truth for the mobile thread profile: SodiumMobileProfile
        // owns the researched values (chunk threads by core count, render-ahead
        // limit, culling flags) and the launch path re-applies it, so the
        // shader path must not disagree — nor clobber the player's other
        // Sodium settings. An auto-generated defaults file (performance object
        // present, our flags absent) is merged in place, preserving every
        // quality key Sodium/the player wrote; only a file with no
        // performance object at all (never initialized by Sodium) is seeded.
        if (file.isFile) {
            val existing = runCatching { file.readText() }.getOrNull()
            if (existing != null) {
                // Already carrying our signature flag: the launch path's
                // SodiumMobileProfile pass still re-asserts the thread keys,
                // and anything else in this file is the player's — leave it.
                if (existing.contains(Regex("\"always_defer_chunk_updates\"\\s*:\\s*true"))) {
                    return
                }
                val merged = SodiumMobileProfile.merge(existing, cpuCores)
                if (merged != null) {
                    runCatching { file.writeText(merged) }
                    return
                }
                if (existing.contains("\"performance\"")) {
                    // A performance object we could not merge safely (already
                    // tuned, or malformed) stays byte-identical — corrupting
                    // Sodium's config costs more FPS than the defaults do.
                    return
                }
            }
        }
        val json = SodiumMobileProfile.seedJson(SodiumMobileProfile.chunkBuilderThreads(cpuCores))
        runCatching { file.writeText(json) }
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
        val zip = File(shaderpacksDir, packName).takeIf { it.isFile && it.name.endsWith(".zip", ignoreCase = true) }
        val folder = File(shaderpacksDir, packName).takeIf { it.isDirectory }
        if (zip == null && folder == null) return
        val options = when {
            zip != null -> ShaderOptionScanner.scanZip(zip)
            folder != null -> ShaderOptionScanner.scanFolder(folder)
            else -> return
        }
        if (options.isEmpty()) return // No discoverable options: leave the pack at its own defaults.
        val profiles = if (zip != null) {
            ShaderOptionScanner.profilesInZip(zip)
        } else {
            ShaderOptionScanner.profilesInFolder(folder ?: return)
        }

        // Only keys this pack actually defines, matched case-insensitively
        // against the heavy-feature catalogue. A value is written ONLY when it
        // comes from the pack's own declared allowed set — the blind profile
        // this replaced broke most packs with undeclared/invalid values.
        fun defFor(vararg names: String): ShaderOptionScanner.OptionDef? =
            names.firstNotNullOfOrNull { wanted ->
                options[wanted] ?: options.entries.firstOrNull { it.key.equals(wanted, ignoreCase = true) }?.value
            }
        fun cheapest(vararg names: String): Pair<String, String>? =
            defFor(*names)?.let { def -> ShaderOptionScanner.cheapestValue(def)?.let { def.name to it } }

        val lines = mutableListOf(PROFILE_MARKER)
        // Shadow-pass geometry is the dominant mobile cost: cap it on
        // low/mid devices, leave the pack default on high-end ones.
        if (lowEnd || midRange) {
            // Shadow-map budget, retuned 2026-12 against what the shadow pass
            // actually costs (see docs/SHADER_OPTIMIZATION.md).
            //
            // The old numbers (128 px / 8 blocks on the weakest profile) cut the
            // *visible* thing instead of the expensive one: shadows vanished a few
            // blocks from the player and what remained was blocky mush, which is
            // the "shaders look broken" complaint. A 1024 px map at 64 blocks is
            // sharper per block than 2048 at 128, covers everything a player sees
            // while walking, and its geometry cost is a quarter of the 128-block
            // pass. The frame money comes from the effects below instead —
            // volumetric light, SSR, PCSS-filtered shadows and TAA — which is
            // where the benchmarks put the real cost.
            val resCap = when {
                ultraLow -> 1024.0
                lowEnd -> 1024.0
                else -> 2048.0
            }
            val distCap = when {
                ultraLow -> 48.0
                lowEnd -> 64.0
                else -> 96.0
            }
            defFor("shadowMapResolution", "SHADOW_RES", "shadowResolution", "shadow_map_resolution")
                ?.let { capValue(it, resCap) }?.let { lines += "$it" }
            defFor("shadowDistance", "SHADOW_DIST", "shadow_dist", "SHADOW_DISTANCE")
                ?.let { capValue(it, distCap) }?.let { lines += "$it" }
            cheapest("SHADOW_QUALITY")?.let { lines += "${it.first}=${it.second}" }
            cheapest("SHADOW_FILTER")?.let { lines += "${it.first}=${it.second}" }
        }
        // Expensive post-processing and weather effects: off everywhere on
        // mobile when the pack exposes a switch for them.
        listOf(
            "CLOUDS" to arrayOf("CLOUDS", "cloudQuality", "CLOUD_QUALITY"),
            "CLOUD_SHADOW" to arrayOf("CLOUD_SHADOW"),
            "VOLUMETRIC_LIGHT" to arrayOf("VOLUMETRIC_LIGHT", "VOLUMETRIC"),
            "LIGHT_SHAFT" to arrayOf("LIGHT_SHAFT", "LIGHT_SHAFT_QUALITY"),
            "BLOOM" to arrayOf("BLOOM", "BLOOM_QUALITY"),
            "DOF" to arrayOf("DOF"),
            "MOTION_BLUR" to arrayOf("MOTION_BLUR"),
            "SSAO" to arrayOf("SSAO"),
            "AO" to arrayOf("AO"),
            "PARALLAX" to arrayOf("PARALLAX"),
            "POM" to arrayOf("POM"),
            "WATER_QUALITY" to arrayOf("WATER_QUALITY"),
            "WATER_PARALLAX" to arrayOf("WATER_PARALLAX"),
            "WATER_REFRACTION" to arrayOf("WATER_REFRACTION"),
            "REFLECTION" to arrayOf("REFLECTION"),
            "TAA" to arrayOf("TAA", "TAA_ENABLED"),
            "FXAA" to arrayOf("FXAA", "FXAA_ENABLED"),
            "OUTLINE" to arrayOf("OUTLINE")
        ).forEach { (_, names) ->
            cheapest(*names)?.let { lines += "${it.first}=${it.second}" }
        }
        // A LOW profile only when the pack actually declares one — writing
        // `profile=LOW` for packs without a LOW profile invalidated their .txt.
        val profileName = listOf("LOW", "Low", "low").firstOrNull { it in profiles }
        if (profileName != null) lines += "profile=$profileName"
        runCatching { settingsFile.writeText(lines.joinToString("\n") + "\n") }
    }

    /** Largest allowed numeric value at or below [cap]; smallest allowed when all exceed it. */
    private fun capValue(def: ShaderOptionScanner.OptionDef, cap: Double): String? {
        if (def.isBoolean || def.allowedValues.isEmpty()) return null
        val numeric = def.allowedValues.filter { it.toDoubleOrNull() != null }
        if (numeric.isEmpty()) return ShaderOptionScanner.cheapestValue(def)?.let { "${def.name}=$it" }
        val within = numeric.filter { it.toDouble() <= cap }
        val chosen = if (within.isNotEmpty()) within.maxByOrNull { it.toDouble() } else numeric.minByOrNull { it.toDouble() }
        return chosen?.let { "${def.name}=$it" }
    }
}
