package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.AtomicFileWriter
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.PerformanceTier
import java.io.File

/**
 * The visual-detail half of a profile's launch settings.
 *
 * Until now the only place these keys were written was [PotatoMinecraftOptionsTuner]'s
 * one-shot tier tuning, which ran when FPS Boost mods were installed and never again. A
 * profile whose `options.txt` was rewritten afterwards (the in-game video screen, a mod
 * update carrying its own defaults, a restored backup) went back to Fancy graphics, full
 * mipmaps, clouds and entity shadows — the launcher still showed "60% scale" while the game
 * paid 100% of the per-frame cost. On an Adreno 610 that is the difference between ~60 FPS
 * and the 30-50 FPS field reports.
 *
 * This object owns only the *detail* keys. Render distance, simulation distance, GUI scale
 * and frame pacing stay with the launch path, so the two can never fight over one key.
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
        deviceTotalRamMb: Int? = null
    ): Map<String, String> {
        val parsed = MinecraftVersion.parseOrNull(minecraftVersion)
        val modern = parsed?.usesModernVideoOptions ?: true
        val supportsSyncChunkWrites = MinecraftVersion.isAtLeast(minecraftVersion, SYNC_CHUNK_WRITES_SINCE)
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
                    if (modern) {
                        put("entityDistanceScaling", "0.4")
                        put("biomeBlendRadius", "0")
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
                    put("mipmapLevels", "4")
                    if (modern) {
                        put("entityDistanceScaling", "1.0")
                        put("biomeBlendRadius", "2")
                    }
                    if (supportsSyncChunkWrites) put("syncChunkWrites", "false")
                }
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
        deviceTotalRamMb: Int? = null
    ): Boolean {
        val file = File(instanceDir, "options.txt")
        val existingLines = if (file.isFile) {
            runCatching { file.readLines() }.getOrElse { return false }
        } else {
            emptyList()
        }
        val wanted = keysFor(quality, minecraftVersion, deviceTotalRamMb)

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
