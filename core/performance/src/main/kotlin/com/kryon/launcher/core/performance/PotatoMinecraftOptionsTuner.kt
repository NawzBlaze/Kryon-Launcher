package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.AtomicFileWriter
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.PerformanceTier
import java.io.File

/**
 * Version-aware Minecraft `options.txt` auto-tuner.
 * Creates a backup before modifying, preserves existing keybinds and audio settings,
 * and emits only keys supported by the target Minecraft version (including year-based 26.x).
 */
object PotatoMinecraftOptionsTuner {

    /** "Prioritize Chunk Updates" was added in 1.16.2; older versions must not receive the key. */
    private const val CHUNK_PRIORITY_SINCE = "1.16.2"

    fun applyOptimalVideoOptions(
        instanceDir: File,
        tier: PerformanceTier,
        minecraftVersion: String = "1.21.1",
        /** Wins over the tier default so callers (e.g. instance FPS settings) can override it. */
        maxFpsOverride: Int? = null,
        /**
         * When true, writes `autoJump:true` to options.txt (MCPE-style auto-jump on 1-block
         * obstacles). When false, the key is left untouched so the user's existing setting is
         * preserved. The `autoJump` key exists in MC 1.11+.
         */
        autoJump: Boolean = false,
        /**
         * Total device RAM in MB. When known and below 6 GB, the HIGH preset is softened
         * (render distance 12 → 8, mipmaps 4 → 3): 100% scale + 12 chunks + 4× mipmaps is
         * GPU-bound to single-digit FPS on mid-range phones, which reads as "High profile
         * doesn't work". Big-memory devices keep the full preset.
         */
        deviceTotalRamMb: Int? = null
    ) {
        instanceDir.mkdirs()
        val optionsFile = File(instanceDir, "options.txt")
        val existing = linkedMapOf<String, String>()

        if (optionsFile.isFile) {
            val backupFile = File(instanceDir, "options.txt.bak")
            runCatching { optionsFile.copyTo(backupFile, overwrite = true) }

            optionsFile.readLines().forEach { line ->
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim()
                    val value = line.substring(idx + 1)
                    existing[key] = value
                }
            }
        }

        val parsed = MinecraftVersion.parseOrNull(minecraftVersion)
        val modern = parsed?.usesModernVideoOptions ?: true
        val simDist = parsed?.supportsSimulationDistance ?: true
        // Comparator-gated so year-based 26.x sorts above 1.16.2, and 1.16.1 correctly stays out.
        val chunkPriority = MinecraftVersion.isAtLeast(minecraftVersion, CHUNK_PRIORITY_SINCE)
        // autoJump was added in MC 1.11 (16w32a). Gate it so older versions don't get an unknown key.
        val supportsAutoJump = MinecraftVersion.isAtLeast(minecraftVersion, "1.11")

        val tuned = when (tier) {
            PerformanceTier.POTATO -> buildMap {
                put("renderDistance", "4")
                if (simDist) put("simulationDistance", "4")
                if (modern) put("graphicsMode", "0") else put("fancyGraphics", "false")
                put("ao", if (modern) "false" else "0")
                // Quality-first Potato: mipmaps (kills texture shimmer), fast clouds,
                // fuller particles and a hint of biome blending are the most visible
                // quality cuts when missing and cost almost no GPU. The real FPS
                // levers stay aggressive: fast graphics, no AO, no entity shadows,
                // render distance 4, 0.5x entities.
                if (modern) put("biomeBlendRadius", "1")
                put("renderClouds", "\"fast\"")
                put("particles", "1")
                put("entityShadows", "false")
                put("mipmapLevels", "2")
                if (modern) put("entityDistanceScaling", "0.5")
                put("enableVsync", "false")
                // 60 as a ceiling (was 45): the Potato Boost mods + 50% render scale leave
                // enough headroom on stronger budget SoCs for 60 FPS; weak GPUs simply run
                // below the cap. Ceiling, not a promise.
                put("maxFps", (maxFpsOverride ?: 60).toString())
                // 0 = "Blocked": chunk mesh rebuilds must not pre-empt the frame while
                // exploring - the biggest stutter source on 3-4 core CPUs.
                if (chunkPriority) put("prioritizeChunkUpdates", "0")
                put("bobView", "false")
                if (modern) {
                    put("screenEffectScale", "0.0")
                    put("fovEffectScale", "0.0")
                    put("glintStrength", "0.0")
                } else {
                    put("useVbo", "true")
                }
                // Cape rendering adds a draw call per player per frame; on 1-2 GB GPUs that
                // is visible overhead for zero gameplay benefit.
                put("showCape", "false")
                // The attack indicator is a small crosshair/hotbar animation that costs a few
                // draw calls per frame; disabling it is a free FPS win on potato GPUs.
                put("attackIndicator", "0")
                put("narrator", "0")
                put("tutorialStep", "none")
                put("pauseOnLostFocus", "true")
            }
            PerformanceTier.LOW -> buildMap {
                put("renderDistance", "4")
                if (simDist) put("simulationDistance", "4")
                if (modern) put("graphicsMode", "0") else put("fancyGraphics", "false")
                put("ao", if (modern) "false" else "0")
                if (modern) put("biomeBlendRadius", "0")
                put("renderClouds", "\"false\"")
                put("particles", "2")
                put("entityShadows", "false")
                put("mipmapLevels", "2")
                if (modern) put("entityDistanceScaling", "0.75")
                put("enableVsync", "false")
                put("maxFps", (maxFpsOverride ?: 60).toString())
                if (chunkPriority) put("prioritizeChunkUpdates", "0")
                put("bobView", "false")
                if (modern) {
                    put("screenEffectScale", "0.0")
                    put("fovEffectScale", "0.0")
                } else {
                    put("useVbo", "true")
                }
                put("attackIndicator", "0")
                put("narrator", "0")
                put("tutorialStep", "none")
                put("pauseOnLostFocus", "true")
            }
            PerformanceTier.BALANCED -> buildMap {
                // Quality-first Balanced: the FPS levers are render distance (5),
                // simulation distance (4), vsync off and chunk-priority — NOT flat
                // graphics. Fancy graphics, smooth lighting and mipmaps cost little on
                // mid-range GPUs while their absence is the most visible quality cut.
                // RD dropped 6 → 5 (the sanctioned first cut) after field reports of
                // lag on mid-end devices; entity distance 0.75 → 0.6 trims draw calls.
                put("renderDistance", "5")
                if (simDist) put("simulationDistance", "4")
                if (modern) put("graphicsMode", "1") else put("fancyGraphics", "true")
                put("ao", if (modern) "true" else "1")
                if (modern) put("biomeBlendRadius", "2")
                put("renderClouds", "\"fast\"")
                put("particles", "1")
                put("entityShadows", "true")
                put("mipmapLevels", "3")
                if (modern) put("entityDistanceScaling", "0.6")
                put("enableVsync", "false")
                put("maxFps", (maxFpsOverride ?: 60).toString())
                // Chunk rebuilds pre-empting frames is the #1 stutter source on 3-4 core CPUs
                // during exploration. Previously only Potato/Low had this; Balanced on a 4 GB
                // phone targeting 60 FPS needs it just as much — the CPU is the bottleneck,
                // not the GPU, and blocking chunk updates lets the render loop stay on schedule.
                if (chunkPriority) put("prioritizeChunkUpdates", "0")
                put("bobView", "false")
                put("attackIndicator", "0")
                put("narrator", "0")
                put("tutorialStep", "none")
                put("pauseOnLostFocus", "true")
            }
            PerformanceTier.HIGH -> buildMap {
                // Under 6 GB the full High preset is GPU-bound (12 chunks + 4× mipmaps at
                // 100% scale); soften to 8 chunks / 3 mipmaps so the profile stays playable.
                val midRange = deviceTotalRamMb != null && deviceTotalRamMb < 6000
                put("renderDistance", if (midRange) "8" else "12")
                if (simDist) put("simulationDistance", if (midRange) "6" else "8")
                if (modern) put("graphicsMode", "1") else put("fancyGraphics", "true")
                put("ao", if (modern) "true" else "2")
                if (modern) put("biomeBlendRadius", "2")
                put("particles", "0")
                put("entityShadows", "true")
                put("mipmapLevels", if (midRange) "3" else "4")
                put("enableVsync", "false")
                put("maxFps", (maxFpsOverride ?: 120).toString())
                put("narrator", "0")
                put("tutorialStep", "none")
                put("pauseOnLostFocus", "true")
            }
        }

        // autoJump is a user preference (MCPE-style), not a tier-based tuning. Only write it
        // when the caller explicitly requests it, and only for MC versions that support the key.
        if (autoJump && supportsAutoJump) {
            existing["autoJump"] = "true"
        }

        existing.putAll(tuned)
        val serialized = existing.entries.joinToString("\n") { (k, v) -> "$k:$v" } + "\n"
        AtomicFileWriter.writeText(optionsFile, serialized)
    }
}
