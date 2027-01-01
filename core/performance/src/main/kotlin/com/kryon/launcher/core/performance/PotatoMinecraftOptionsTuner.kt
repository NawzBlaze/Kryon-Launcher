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

    /** Lowest `maxFps` the game accepts without behaving like a stall. */
    private const val MIN_FPS = 30

    /** Vanilla's unlimited sentinel; it is not a numeric 260 FPS ceiling. */
    private const val MAX_FPS_CEILING = 260

    /** "Prioritize Chunk Updates" was added in 1.16.2; older versions must not receive the key. */
    private const val CHUNK_PRIORITY_SINCE = "1.16.2"

    /** Fast/Fancy became separate options here; the game ignores `graphicsMode` once it has saved the file. */
    const val SPLIT_GRAPHICS_SINCE = "1.21.11"

    /** `syncChunkWrites` (async chunk saving) was added in 1.14. */
    private const val SYNC_CHUNK_WRITES_SINCE = "1.14"

    /** 26.2 tries Vulkan before OpenGL; 26.1 is used so that its snapshots are covered too. */
    private const val GRAPHICS_BACKEND_SINCE = "26.1"

    /**
     * Lowest `simulationDistance` Minecraft accepts. A smaller value in options.txt is
     * not clamped by the game: it is rejected and the game's default of 12 is used,
     * which ticks far more chunks than the value that was asked for.
     */
    /**
     * Floor for `simulationDistance`. 3 keeps mob spawning and redstone in the
     * player's immediate surroundings while staying cheap; anything below the
     * render distance is invisible work (see [simulationDistanceFor]).
     */
    const val MIN_SIMULATION_DISTANCE = 3

    /**
     * Render distance each tier is tuned for. Profiles must also store it in their
     * settings, because the launcher rewrites options.txt from those on every launch.
     */
    fun renderDistanceFor(tier: PerformanceTier, deviceTotalRamMb: Int?): Int = when (tier) {
        // Potato is the render-throughput tier: RD3 draws 49 chunks instead of
        // Balanced's 81, while keeping the simulation floor at 3. RD2 would make
        // simulationDistanceFor return 3 anyway, generating/ticking a ring the
        // player cannot see; that invisible work works against the FPS goal.
        // Keep this playable minimum even when a high-RAM device is manually
        // assigned Potato instead of silently reverting to the heavier RD4.
        PerformanceTier.POTATO -> 3
        // LOW (1.3.18): RD3, was RD4. Field report (Vivo V2031 class, ~20 FPS on
        // Low): at RD4 the translated renderer builds and draws 81 chunks through
        // a GL wrapper on a 1.6–1.8 GHz entry CPU — chunk meshing, not fill rate,
        // is the wall, and render scale cannot buy it back. RD3 draws 49 chunks
        // (−40 % geometry and mesh work) while the 48-block view stays ahead of
        // sprint speed at the fog the Performance detail profile ships. Players
        // who want RD4 can still raise the slider; the retune only lowers the
        // stored default once (see KryonViewModel legacy retune v3).
        PerformanceTier.LOW -> 3
        PerformanceTier.BALANCED -> 4
        PerformanceTier.HIGH ->
            if (deviceTotalRamMb != null && deviceTotalRamMb < 6000) 8 else 12
    }

    /** Simulation distance that goes with a view distance: never below what the game accepts. */
    /**
     * Simulation distance for a given render distance.
     *
     * Was `coerceIn(5, 8)`, which on every low tier produced a simulation
     * radius *larger* than the rendered one (RD 4 → sim 5). The integrated
     * server then generated, lit and ticked a ring of chunks nobody could
     * see — on a 1.6 GHz entry chip that is the single most expensive thing
     * happening during the first minutes of a fresh world, which is exactly
     * the "20 FPS for a few minutes, then 60-100" warm-up pattern reported
     * from the field. Capped at the render distance: no visible change (those
     * chunks were never drawn), a large cut in world-entry CPU work.
     */
    fun simulationDistanceFor(renderDistance: Int): Int =
        renderDistance.coerceIn(MIN_SIMULATION_DISTANCE, 8)

    /**
     * Value to write for `preferredGraphicsBackend`, or null to leave the file alone.
     * The game's default tries Vulkan first, which skips the renderer chosen for the
     * profile; a backend the player picked in-game is kept.
     */
    fun graphicsBackendOverride(minecraftVersion: String, current: String?): String? {
        if (!MinecraftVersion.isAtLeast(minecraftVersion, GRAPHICS_BACKEND_SINCE)) return null
        val choice = current?.trim()?.trim('"')
        return if (choice.isNullOrEmpty() || choice == "default") "\"opengl\"" else null
    }

    /**
     * How `maxFps` is paced — the player's choice, on every profile.
     *
     * [PEAK] (default) restores the 1.0.7/1.0.15 render-ahead behavior: with no numeric
     * override it targets 2× the panel (120 on a 60 Hz phone, 240 on a 120 Hz phone),
     * bounded by vanilla's unlimited sentinel, and leaves VSync off. A 60 Hz panel still
     * presents at most 60 distinct frames; the higher render rate provides headroom.
     *
     * [DISPLAY_SYNC] caps at the panel rate with vsync on: coolest and most
     * power-efficient, no tearing.
     *
     * [UNCAPPED] writes the engine's own ceiling (`maxFps:260`, vsync off).
     */
    enum class FramePacing(val id: String, val label: String) {
        PEAK("peak", "Peak FPS (render ahead, vsync off)"),
        DISPLAY_SYNC("sync", "Match display (panel rate, vsync on)"),
        UNCAPPED("uncapped", "Uncapped (as fast as the device can)");

        companion object {
            fun fromId(id: String?): FramePacing =
                entries.firstOrNull { it.id == id?.trim()?.lowercase() } ?: PEAK
        }
    }

    /**
     * Resolve the pacing a launch will actually use.
     *
     * Potato is the render-throughput tier: its historical Peak default must not
     * become a 120 FPS cap on a 60 Hz panel. With no explicit numeric cap, launch
     * Potato through the unlimited sentinel instead. Match display and an explicit
     * lower cap remain user choices and are never overwritten.
     */
    fun effectiveFramePacing(
        tier: PerformanceTier?,
        requested: FramePacing,
        maxFpsOverride: Int?
    ): FramePacing =
        if (tier == PerformanceTier.POTATO &&
            requested == FramePacing.PEAK &&
            maxFpsOverride == null
        ) {
            FramePacing.UNCAPPED
        } else {
            requested
        }

    /**
     * `maxFps` for this session. PEAK renders ahead of the panel unless the caller
     * supplies an explicit numeric override; DISPLAY_SYNC stays at the panel rate;
     * UNCAPPED writes vanilla's unlimited sentinel.
     */
    fun maxFpsFor(pacing: FramePacing, refreshRateHz: Int?, maxFpsOverride: Int?): Int {
        if (pacing == FramePacing.UNCAPPED) return MAX_FPS_CEILING
        val refresh = refreshRateHz?.coerceAtMost(240)?.takeIf { it >= MIN_FPS }
        val override = maxFpsOverride?.coerceIn(MIN_FPS, MAX_FPS_CEILING)
        val target = when (pacing) {
            FramePacing.DISPLAY_SYNC -> minOf(
                refresh ?: MAX_FPS_CEILING,
                override ?: MAX_FPS_CEILING
            )
            FramePacing.PEAK -> override
                ?: refresh?.let { minOf(MAX_FPS_CEILING, maxOf(120, it * 2)) }
                ?: MAX_FPS_CEILING
            FramePacing.UNCAPPED -> MAX_FPS_CEILING
        }
        return target.coerceIn(MIN_FPS, MAX_FPS_CEILING)
    }

    /**
     * Launch-time frame-pacing patch: rewrites ONLY `maxFps` and
     * `enableVsync` in an existing options.txt, leaving every other line —
     * including the player's own in-game tweaks — byte-identical.
     *
     * Why a separate pass: [applyOptimalVideoOptions] runs when a profile is
     * created, so a profile made before this feature keeps `maxFps 60`
     * forever. Patching at launch means the pacing mode always wins on the
     * next start, and switching between PEAK and DISPLAY_SYNC needs no
     * settings rewrite.
     */
    fun applyFramePacing(
        instanceDir: File,
        pacingId: String?,
        refreshRateHz: Int?,
        maxFpsOverride: Int? = null
    ): Boolean {
        val optionsFile = File(instanceDir, "options.txt")
        if (!optionsFile.isFile) return false
        val pacing = FramePacing.fromId(pacingId)
        val target = maxFpsFor(pacing, refreshRateHz, maxFpsOverride)
        val lines = runCatching { optionsFile.readLines() }.getOrNull() ?: return false
        var sawFps = false
        var sawVsync = false
        val rewritten = lines.map { line ->
            when {
                line.startsWith("maxFps:") -> {
                    sawFps = true
                    if (line.substringAfter(':').trim() == target.toString()) line
                    else "maxFps:$target"
                }
                line.startsWith("enableVsync:") -> {
                    sawVsync = true
                    // DISPLAY_SYNC wants vsync on (tear-free, coolest); PEAK leaves it
                    // off so the compositor latches the newest frame instead of the
                    // engine waiting on the previous one — that is the latency win.
                    val wanted = if (pacing == FramePacing.DISPLAY_SYNC) "true" else "false"
                    if (line.substringAfter(':').trim() == wanted) line else "enableVsync:$wanted"
                }
                else -> line
            }
        }.toMutableList()
        if (!sawFps) rewritten.add("maxFps:$target")
        if (!sawVsync) rewritten.add(if (pacing == FramePacing.DISPLAY_SYNC) "enableVsync:true" else "enableVsync:false")
        if (rewritten == lines) return false
        return runCatching {
            optionsFile.copyTo(File(instanceDir, "options.txt.bak"), overwrite = true)
            optionsFile.writeText(rewritten.joinToString("\n") + "\n")
        }.isSuccess
    }

    fun applyOptimalVideoOptions(
        instanceDir: File,
        tier: PerformanceTier,
        minecraftVersion: String = "1.21.1",
        /** Wins over the tier default so callers (e.g. instance FPS settings) can override it. */
        maxFpsOverride: Int? = null,
        /**
         * Panel refresh rate (Hz) used by the selected pacing mode. Peak renders
         * ahead of it, Match display caps to it, and Uncapped ignores it in favor
         * of vanilla's unlimited sentinel. Null means the panel rate is unknown.
         */
        refreshRateHz: Int? = null,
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
        deviceTotalRamMb: Int? = null,
        /**
         * Frame pacing mode. PEAK (default) restores the high-FPS render-ahead
         * behavior; DISPLAY_SYNC caps at the refresh rate for coolest running.
         */
        framePacing: FramePacing = FramePacing.PEAK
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
        // syncChunkWrites arrived in 1.14; 1.13 (the oldest version this launcher runs)
        // would only receive a key its Options class drops again on the next save.
        val supportsSyncChunkWrites = MinecraftVersion.isAtLeast(minecraftVersion, SYNC_CHUNK_WRITES_SINCE)

        // Quality-first (2026-12-20 field ask: "quality mein kam se kam
        // compromises"): mipmaps cost almost no GPU — they REDUCE texture
        // aliasing and sampling cost at distance — so devices with room to
        // spare get the vanilla default (4). Small-RAM devices keep the lean
        // value (VRAM headroom matters more there).
        val mipmapLevels = if ((deviceTotalRamMb ?: 0) >= 4000) "4" else "2"
        // Resolve the tier policy before writing either value. In particular, a
        // Potato profile created with the legacy Peak default must not be capped
        // to 2x the panel: its purpose is render throughput, not panel pacing.
        val effectivePacing = effectiveFramePacing(tier, framePacing, maxFpsOverride)
        val pacedMaxFps = maxFpsFor(effectivePacing, refreshRateHz, maxFpsOverride)
        val pacedVsync = if (effectivePacing == FramePacing.DISPLAY_SYNC) "true" else "false"
        val renderDistance = renderDistanceFor(tier, deviceTotalRamMb)

        val tuned = when (tier) {
            PerformanceTier.POTATO -> buildMap {
                put("renderDistance", renderDistance.toString())
                if (simDist) put("simulationDistance", simulationDistanceFor(renderDistance).toString())
                if (modern) put("graphicsMode", "0") else put("fancyGraphics", "false")
                put("ao", if (modern) "false" else "0")
                // FPS-first Potato (remaster): clouds off and minimal particles
                // are real fill/state-change cost on entry GPUs, and the field
                // report is 15 FPS in a tree field — quality trims that cost
                // nothing are kept (mipmaps, biome blend), the ones that cost
                // frames are cut. The real levers stay aggressive: fast
                // graphics, no AO, no entity shadows, render distance 4.
                if (modern) put("biomeBlendRadius", "1")
                put("renderClouds", "false")
                put("particles", "2")
                put("entityShadows", "false")
                put("mipmapLevels", mipmapLevels)
                if (modern) put("entityDistanceScaling", "0.4")
                put("enableVsync", pacedVsync)
                // Apply the selected pacing mode (see pacedMaxFps/pacedVsync).
                // Weak GPUs simply run below the ceiling.
                put("maxFps", pacedMaxFps.toString())
                // 0 = Threaded (wiki: chunk sections build in parallel, non-blocking —
                // the smoothest frame pacing;2 = Fully Blocking would pre-empt frames).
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
                // Chunk writes are the disk half of terrain generation. Async
                // writes keep the first minutes of a fresh world from hitching
                // on storage (the warm-up stall), at no visual cost.
                if (supportsSyncChunkWrites) put("syncChunkWrites", "false")
            }
            PerformanceTier.LOW -> buildMap {
                put("renderDistance", renderDistance.toString())
                if (simDist) put("simulationDistance", simulationDistanceFor(renderDistance).toString())
                if (modern) put("graphicsMode", "0") else put("fancyGraphics", "false")
                put("ao", if (modern) "false" else "0")
                if (modern) put("biomeBlendRadius", "0")
                put("renderClouds", "false")
                put("particles", "2")
                put("entityShadows", "false")
                put("mipmapLevels", mipmapLevels)
                if (modern) put("entityDistanceScaling", "0.6")
                put("enableVsync", pacedVsync)
                put("maxFps", pacedMaxFps.toString())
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
                if (supportsSyncChunkWrites) put("syncChunkWrites", "false")
            }
            PerformanceTier.BALANCED -> buildMap {
                // Balanced after field report (2026-12-20): a V2031-class phone held
                // ~26 FPS unstable at RD5 + fancy + full mipmaps while Zalith's much
                // lighter defaults hit 60-100 on the same silicon. The sanctioned cut
                // order applies — render distance first (5 → 4), then the cheap visual
                // trims (mipmaps 3 → 2, entity shadows off, biome blend 2 → 1).
                // Fancy graphics, smooth lighting and clouds stay ON: quality floor.
                put("renderDistance", renderDistance.toString())
                if (simDist) put("simulationDistance", simulationDistanceFor(renderDistance).toString())
                if (modern) put("graphicsMode", "1") else put("fancyGraphics", "true")
                put("ao", if (modern) "true" else "1")
                if (modern) put("biomeBlendRadius", "1")
                put("renderClouds", "fast")
                put("particles", "1")
                put("entityShadows", "false")
                put("mipmapLevels", mipmapLevels)
                if (modern) put("entityDistanceScaling", "0.6")
                put("enableVsync", pacedVsync)
                put("maxFps", pacedMaxFps.toString())
                // Chunk rebuilds pre-empting frames is the #1 stutter source on 3-4 core CPUs
                // during exploration. Previously only Potato/Low had this; Balanced on a 4 GB
                // phone targeting 60 FPS needs it just as much — the CPU is the bottleneck,
                // not the GPU, and blocking chunk updates lets the render loop stay on schedule.
                // Value 0 = Threaded (wiki: non-blocking parallel chunk builds).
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
                put("renderDistance", renderDistance.toString())
                if (simDist) put("simulationDistance", if (midRange) "6" else "8")
                // Same #1 stutter fix as the lower tiers (field report: chunk mesh
                // rebuilds pre-empting the render loop during exploration). Threaded
                // (0) is a SCHEDULING choice — identical meshes, built on spare
                // cores instead of blocking the frame — not a quality trim; on the
                // <6 GB RD8 profile the CPU is the bottleneck exactly here.
                if (chunkPriority) put("prioritizeChunkUpdates", "0")
                if (modern) put("graphicsMode", "1") else put("fancyGraphics", "true")
                put("ao", if (modern) "true" else "2")
                if (modern) put("biomeBlendRadius", "2")
                put("particles", "0")
                put("entityShadows", "true")
                put("mipmapLevels", if (midRange) "3" else "4")
                put("enableVsync", pacedVsync)
                put("maxFps", pacedMaxFps.toString())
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
        if (MinecraftVersion.isAtLeast(minecraftVersion, SPLIT_GRAPHICS_SINCE)) {
            existing.putAll(splitGraphicsOptions(tier))
        }
        val serialized = existing.entries.joinToString("\n") { (k, v) -> "$k:$v" } + "\n"
        AtomicFileWriter.writeText(optionsFile, serialized)
    }

    /** What vanilla's Fast (Potato, Low) and Fancy graphics presets set for the split options. */
    private fun splitGraphicsOptions(tier: PerformanceTier): Map<String, String> {
        val fast = tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW
        return buildMap {
            put("graphicsPreset", "\"custom\"")
            put("cutoutLeaves", (!fast).toString())
            put("weatherRadius", if (fast) "5" else "10")
            put("vignette", (!fast).toString())
            put("improvedTransparency", "false")
            // Clouds default to 128 chunks out; HIGH keeps that.
            if (tier == PerformanceTier.POTATO) put("cloudRange", "32")
            if (tier == PerformanceTier.BALANCED) put("cloudRange", "64")
        }
    }
}
