package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.AtomicFileWriter
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.PerformanceTier
import java.io.File

/**
 * The visual-detail half of a profile's launch settings.
 *
 * Detail keys are re-asserted on every launch. Writing them once (when FPS Boost mods were
 * installed) meant any later rewrite of `options.txt` — the in-game video screen, a mod
 * update with its own defaults, a restored backup — left the profile on Fancy graphics with
 * full mipmaps and entity shadows while the launcher still reported a reduced render scale.
 *
 * This object owns the detail keys only. Render distance, simulation distance, GUI scale and
 * frame pacing stay with the launch path, so two writers never fight over one key.
 */
object VideoDetailProfile {

    enum class Quality(val id: String, val label: String, val blurb: String) {
        PERFORMANCE(
            id = "performance",
            label = "Performance",
            blurb = "Fast graphics, no smooth lighting or clouds, minimal particles. The setting that keeps 1-2 GB GPUs near the panel rate."
        ),
        BALANCED(
            id = "balanced",
            label = "Balanced",
            blurb = "Fancy graphics and fast clouds, no entity shadows. Reads almost like vanilla at a fraction of the fill cost."
        ),
        QUALITY(
            id = "quality",
            label = "Quality",
            blurb = "Vanilla defaults: fancy graphics, smooth lighting, full clouds, entity shadows, full mipmaps."
        );

        companion object {
            fun fromId(id: String?): Quality? = entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }
        }
    }

    /** `graphicsMode` / `fancyGraphics` became separate options here; see the tuner. */
    private const val SPLIT_GRAPHICS_SINCE = "1.21.11"

    /** `syncChunkWrites` arrived in 1.14. */
    private const val SYNC_CHUNK_WRITES_SINCE = "1.14"

    /** `prioritizeChunkUpdates` arrived in 1.16.2. */
    private const val CHUNK_PRIORITY_SINCE = "1.16.2"

    /** `particles` uses 0..2 in every version this launcher supports. */
    private const val PARTICLES_ALL = "0"
    private const val PARTICLES_DECREASED = "1"
    private const val PARTICLES_MINIMAL = "2"

    /**
     * Which detail level a profile actually gets.
     *
     * `"auto"` follows the plan's tier: a Potato/Low phone is CPU- and fill-bound, so its
     * default is Performance; a device that planned as High keeps vanilla detail. An explicit
     * choice always wins — including an explicit "quality" on a weak phone, because the player
     * may simply prefer looks over frames.
     */
    fun resolve(setting: String?, tier: PerformanceTier?): Quality {
        Quality.fromId(setting)?.let { return it }
        return when (tier) {
            PerformanceTier.POTATO, PerformanceTier.LOW, null -> Quality.PERFORMANCE
            PerformanceTier.BALANCED -> Quality.BALANCED
            PerformanceTier.HIGH -> Quality.QUALITY
        }
    }

    /**
     * The `options.txt` keys for [quality], version-gated.
     *
     * Mipmaps are deliberately *not* dropped to zero on Performance: they reduce texture
     * sampling cost and aliasing at distance, so keeping 2 is both faster and better looking
     * than 0 on a small-VRAM phone. They only go to 0 when the device reports less than 3 GB,
     * where the extra texture memory is the bigger problem.
     */
    fun keysFor(
        quality: Quality,
        minecraftVersion: String,
        deviceTotalRamMb: Int? = null,
        /** Concrete profile tier, when the caller is applying an automatic tier plan. */
        tier: PerformanceTier? = null
    ): Map<String, String> {
        val parsed = MinecraftVersion.parseOrNull(minecraftVersion)
        val modern = parsed?.usesModernVideoOptions ?: true
        val supportsSyncChunkWrites = MinecraftVersion.isAtLeast(minecraftVersion, SYNC_CHUNK_WRITES_SINCE)
        val supportsChunkPriority = MinecraftVersion.isAtLeast(minecraftVersion, CHUNK_PRIORITY_SINCE)
        val lowVram = deviceTotalRamMb != null && deviceTotalRamMb < 3000

        fun graphics(fancy: Boolean): Pair<String, String> =
            if (modern) "graphicsMode" to (if (fancy) "1" else "0")
            else "fancyGraphics" to fancy.toString()

        fun smoothLighting(on: Boolean): Pair<String, String> =
            if (modern) "ao" to on.toString() else "ao" to (if (on) "2" else "0")

        return buildMap {
            when (quality) {
                Quality.PERFORMANCE -> {
                    put(graphics(false).first, graphics(false).second)
                    put(smoothLighting(false).first, smoothLighting(false).second)
                    put("renderClouds", "false")
                    put("particles", PARTICLES_MINIMAL)
                    put("entityShadows", "false")
                    put("mipmapLevels", if (lowVram) "0" else "2")
                    // View-bobbing and full-strength screen/FOV effects are per-frame
                    // camera/overlay work with zero gameplay value on a phone; the
                    // creation-time tuner already wrote them, but nothing re-asserted
                    // them after an in-game options rewrite (1.3.18).
                    put("bobView", "false")
                    if (modern) {
                        // Keep the tier tuner and this final detail pass consistent.
                        // LOW uses the slightly farther entity scaling; Potato keeps
                        // its cheaper near-entity setting and a little biome blending.
                        put("entityDistanceScaling", if (tier == PerformanceTier.LOW) "0.6" else "0.4")
                        put("biomeBlendRadius", if (tier == PerformanceTier.POTATO || tier == PerformanceTier.BALANCED) "1" else "0")
                        put("screenEffectScale", "0.0")
                        put("fovEffectScale", "0.0")
                        put("glintStrength", "0.0")
                    }
                    put("attackIndicator", "0")
                    if (supportsSyncChunkWrites) put("syncChunkWrites", "false")
                }
                Quality.BALANCED -> {
                    put(graphics(true).first, graphics(true).second)
                    put(smoothLighting(true).first, smoothLighting(true).second)
                    put("renderClouds", "fast")
                    put("particles", PARTICLES_DECREASED)
                    put("entityShadows", "false")
                    put("mipmapLevels", if (lowVram) "2" else "3")
                    if (modern) {
                        put("entityDistanceScaling", "0.6")
                        put("biomeBlendRadius", "1")
                    }
                    put("attackIndicator", "0")
                    if (supportsSyncChunkWrites) put("syncChunkWrites", "false")
                }
                Quality.QUALITY -> {
                    put(graphics(true).first, graphics(true).second)
                    put(smoothLighting(true).first, smoothLighting(true).second)
                    put("renderClouds", "true")
                    put("particles", PARTICLES_ALL)
                    put("entityShadows", "true")
                    // Match PotatoOptimizer's High-tier mid-range guard. Without
                    // this, the final detail pass silently raised <6 GB phones back
                    // to 4x mipmaps after the tuner had chosen 3x for frame rate.
                    put("mipmapLevels", if (deviceTotalRamMb != null && deviceTotalRamMb < 6000) "3" else "4")
                    if (modern) {
                        put("entityDistanceScaling", "1.0")
                        put("biomeBlendRadius", "2")
                    }
                    if (supportsSyncChunkWrites) put("syncChunkWrites", "false")
                }
            }
            // Threaded chunk updates (0) on the frame-first qualities: chunk
            // section rebuilds then build on worker threads instead of
            // pre-empting the render loop while exploring (the classic
            // walk-and-stutter). Same meshes, built off the frame path — a
            // scheduling choice, not a detail cut. Re-asserted every launch
            // like the other detail keys, because the creation-time tuner
            // value is lost the moment the in-game video screen rewrites
            // options.txt. QUALITY keeps the player's own setting.
            if (supportsChunkPriority && quality != Quality.QUALITY) {
                put("prioritizeChunkUpdates", "0")
            }
            if (modern && MinecraftVersion.isAtLeast(minecraftVersion, SPLIT_GRAPHICS_SINCE)) {
                val fast = quality == Quality.PERFORMANCE
                put("graphicsPreset", "\"custom\"")
                put("cutoutLeaves", (!fast).toString())
                put("weatherRadius", if (fast) "5" else "10")
                put("vignette", (!fast).toString())
                put("improvedTransparency", "false")
                if (fast) put("cloudRange", "32")
            }
        }
    }

    /**
     * Writes [quality] into the profile's `options.txt`.
     *
     * Idempotent by construction: the file is only rewritten when a value actually differs,
     * so a launch with nothing to change costs one read and no disk write (and cannot fight
     * the game's own save on exit).
     *
     * @return true when the file was changed.
     */
    fun apply(
        instanceDir: File,
        quality: Quality,
        minecraftVersion: String,
        deviceTotalRamMb: Int? = null,
        tier: PerformanceTier? = null
    ): Boolean {
        val file = File(instanceDir, "options.txt")
        val existingLines = if (file.isFile) {
            runCatching { file.readLines() }.getOrElse { return false }
        } else {
            emptyList()
        }
        val wanted = keysFor(quality, minecraftVersion, deviceTotalRamMb, tier)

        val current = linkedMapOf<String, String>()
        existingLines.forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) current[line.substring(0, idx)] = line.substring(idx + 1)
        }
        val changed = wanted.any { (key, value) -> current[key] != value }
        if (!changed) return false

        // Same convention as the tuner: one rolling backup, never a pile of them.
        runCatching { file.copyTo(File(instanceDir, "options.txt.bak"), overwrite = true) }
        existingLines.forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) current[line.substring(0, idx)] = line.substring(idx + 1)
        }
        current.putAll(wanted)
        val serialized = current.entries.joinToString("\n") { (k, v) -> "$k:$v" } + "\n"
        return runCatching {
            AtomicFileWriter.writeText(file, serialized)
            true
        }.getOrDefault(false)
    }
}
