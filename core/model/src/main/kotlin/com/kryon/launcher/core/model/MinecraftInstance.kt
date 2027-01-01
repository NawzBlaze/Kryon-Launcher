package com.kryon.launcher.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ModLoader(val displayName: String, val modrinthSlug: String) {
    VANILLA("Vanilla", "minecraft"),
    FABRIC("Fabric", "fabric")
}

@Serializable
enum class ResourceKind(val folderName: String, val displayName: String) {
    MOD("mods", "Mod"),
    SHADER("shaderpacks", "Shader"),
    RESOURCE_PACK("resourcepacks", "Resource Pack"),
    // Phase 2: search-only kind — a modpack never installs INTO a profile's
    // resource folder; it becomes its own profile (folderName only exists so
    // createInstance's mkdirs loop stays exhaustive).
    MODPACK("modpacks", "Modpack")
}

@Serializable
data class InstalledResource(
    val fileName: String,
    val title: String,
    val kind: ResourceKind,
    val version: String = "",
    val modrinthProjectId: String? = null,
    val enabled: Boolean = true
)

@Serializable
data class InstanceSettings(
    val maxMemoryMb: Int = 1024,
    val renderer: RendererBackend = RendererBackend.AUTO,
    val resolutionScalePercent: Int = 75,
    /**
     * Stored frame-rate preference. The historical 60/120/260 values are legacy
     * no-numeric-cap sentinels; normalize them to a null tuner override at the
     * launch boundary. Lower explicit values remain honored.
     */
    val targetFpsCap: Int = 260,
    val renderDistance: Int = 6,
    val customJvmArgs: String = "",
    val potatoBoostApplied: Boolean = false,
    /**
     * P0-C 7.1: FPS boost mods (Sodium, Lithium, FerriteCore, ModernFix, Krypton…)
     * auto-install on the first Fabric launch by default. The opt-out toggle flips
     * this to false; instances saved before the field existed keep the default (on).
     */
    val potatoBoostAutoInstall: Boolean = true,
    /**
     * Minecraft GUI scale controlling inventory/menu size: 0 = let Kryon pick the size
     * that matches the panel (see [compactInterface]), 1-4 = fixed scale. Essential on
     * tablets and tall phones where the default inventory is too small or too large.
     */
    val guiScale: Int = 0,
    /**
     * Only meaningful while [guiScale] is 0 (auto).
     *
     * false (default): the interface is never drawn smaller than it would be on the full
     * panel. Minecraft clamps its GUI scale to the window it is given, and Kryon renders
     * into a reduced surface, so on a 720x1600 phone a 60 % profile could only manage
     * GUI 1 over a 432-unit-wide interface — a fifth smaller than the panel's own 360
     * units, the reported "inventory is tiny in potato mode". Kryon therefore picks the
     * render scale that keeps the interface at panel size, which on that phone is 50 %
     * (fewer pixels than the profile asked for, so it is not an FPS cost).
     *
     * true: normally keep the profile's render scale exactly and accept the smaller
     * interface — the "max FPS" choice. On weak tiers the Potato GUI reference can
     * make one corrective surface adjustment when Compact would make menus smaller
     * than Potato; Settings shows that effective launch scale when it happens.
     */
    val compactInterface: Boolean = false,
    /**
     * Pre-launch: set allowCommands=1 in this profile's worlds so the quick
     * menu's game-mode switcher works (level.dat is only read at world load).
     * Java Edition has no achievements lockout for cheats; set false to opt out.
     */
    val enableCheatsOnLaunch: Boolean = true,
    /**
     * Dynamic resolution scaling: while on, the surface may step down from this profile's
     * scale in heavy scenes and back up when the scene calms, never above the slider value.
     *
     * The launch path currently pins this off: each step resized the render surface and
     * Minecraft derives its GUI scale from that surface, so inventories and menus changed
     * size mid-session. The field is kept for profiles that were saved with it on.
     */
    val dynamicResolution: Boolean = true,
    /**
     * SimpleFPEWrapper (SFPEW) for the MobileGlues renderer: wraps
     * libmobileglues.so and traps floating-point exceptions that crash
     * older game versions (<= 1.16.5) on some GPUs. Opt-in, off by default
     * (it costs a little performance on modern versions, as Zalith warns).
     * Only affects launches whose effective renderer is MobileGlues.
     */
    val useSfpew: Boolean = false,
    /**
     * Frame-rate ceiling and pacing, chosen per profile:
     *  - `"peak"` (default) renders ahead of the panel with vsync off;
     *  - `"sync"` caps at the panel rate with vsync on — coolest, tear-free;
     *  - `"uncapped"` writes the engine ceiling (`maxFps:260`, vsync off).
     *
     * Applied at every launch, so a change takes effect on the next start without touching
     * the rest of options.txt. Peak restores the 1.0.7/1.0.15 high-FPS behavior.
     */
    val framePacing: String = "peak",
    /**
     * How much visual detail the launcher writes into `options.txt` on every launch:
     * `"auto"` (follow the device tier), `"performance"`, `"balanced"` or `"quality"`.
     *
     * Detail is re-asserted on every launch rather than applied once, because any later
     * rewrite of options.txt (in-game settings, a mod update with its own defaults, a
     * restored backup) would otherwise leave the profile on Fancy with full mipmaps while it
     * still reported a reduced scale: reduced pixels at full per-frame cost.
     */
    val graphicsQuality: String = "auto",
    /**
     * Internal (mod-side) render scale percent for the Render Scale mod:
     * 0 = off (launcher surface scaling, the historical behaviour). When
     * 30..90 and the mod is present and enabled, the 3D view renders at
     * this fraction inside a full-size surface while GUI stays at native
     * panel sharpness. Written into the mod's own config at launch by
     * RenderScaleMobileProfile; the launcher surface then plans at 100%.
     */
    val internalRenderScalePercent: Int = 0,
    /**
     * Asks the system for sustained-performance mode (API 31+): steadier
     * clocks late in a session instead of peak-then-throttle. Off by
     * default — some HALs ignore it entirely (the log line in GameActivity
     * is how support is detected), and it must never be enabled on a guess.
     */
    val sustainedPerformanceMode: Boolean = false
) {
    /**
     * Kryon 1.0 wave 2 — clamp every range-bound setting to the values the
     * engine actually accepts, so a hand-edited `kryon.json` (or a future
     * UI bug) cannot persist a 400% render scale, a 0-chunk render distance
     * or a heap that would LMK-kill the device. Applied on every save;
     * idempotent for already-valid settings.
     */
    fun sanitized(): InstanceSettings = copy(
        maxMemoryMb = maxMemoryMb.coerceIn(384, 3584),
        resolutionScalePercent = resolutionScalePercent.coerceIn(30, 100),
        targetFpsCap = targetFpsCap.coerceIn(30, 260),
        renderDistance = renderDistance.coerceIn(2, 32),
        guiScale = guiScale.coerceIn(0, 4),
        graphicsQuality = graphicsQuality.trim().lowercase()
            .takeIf { it in GRAPHICS_QUALITY_VALUES } ?: "auto",
        internalRenderScalePercent = if (internalRenderScalePercent == 0) 0
            else internalRenderScalePercent.coerceIn(30, 90)
    )

    companion object {
        /** Accepted values of [graphicsQuality]; anything else falls back to `"auto"`. */
        val GRAPHICS_QUALITY_VALUES = setOf("auto", "performance", "balanced", "quality")
    }
}

@Serializable
data class MinecraftInstance(
    val id: String,
    val name: String,
    val minecraftVersion: String,
    val modLoader: ModLoader,
    /**
     * The loader version the player (or an imported pack) asked for, e.g. `0.16.5`.
     *
     * Recorded, not yet enforced: the launch path still resolves the loader itself, so a
     * profile carrying a pinned version runs whatever that resolution picks. Kept because a
     * modpack's `fabric-loader` pin is the version its mods were tested against — dropping
     * the number on import would throw away the only record of it. See open work in
     * docs/archive/AUDIT_2026-12.md.
     */
    val loaderVersion: String = "",
    val lastPlayedEpochMs: Long = 0L,
    val settings: InstanceSettings = InstanceSettings()
)
