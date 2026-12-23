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
     * Minecraft GUI scale controlling inventory/menu size: 0 = keep Minecraft's own
     * (auto) choice, 1-4 = fixed scale. Essential on tablets and tall phones where
     * the default inventory is too small or too large.
     */
    val guiScale: Int = 0,
    /**
     * Pre-launch: set allowCommands=1 in this profile's worlds so the quick
     * menu's game-mode switcher works (level.dat is only read at world load).
     * Java Edition has no achievements lockout for cheats; set false to opt out.
     */
    val enableCheatsOnLaunch: Boolean = true,
    /**
     * P1 Dynamic Resolution Scaling (field brief): while on, the game surface
     * may step DOWN from this profile's resolution scale in heavy scenes to
     * hold the frame budget, and step back up when the scene calms — never
     * above the slider value. The launcher only enables it on the Potato/Low
     * tiers and while no shader pack is active (both enforced at launch).
     * Defaults on; instances saved before the field existed keep the default.
     */
    val dynamicResolution: Boolean = true,
    /**
     * SFPEW relaxed context (MobileGlues launches): emits `SFPEW_RELAXED_CONTEXT=1` so
     * the SimpleFPEWrapper layer creates its EGL context without the strict attribute
     * checks that some vendor drivers reject outright. Zalith exposes the same switch;
     * Kryon defaults it ON because the strict path fails on exactly the low-end driver
     * pair Kryon targets, and the relaxed context only skips validation the desktop GL
     * stack never guaranteed on mobile anyway. Only read on MobileGlues launches.
     */
    val sfpewRelaxedContext: Boolean = true,
    /**
     * Potato Boost auto-run at first launch (P0-C 7.5): on Potato/Low tiers the launcher
     * silently retries the optimization-mod install in the background once per instance
     * (marker file `potato_boost/latest.json`) — the install-time pipeline is the main
     * path, this is the catch-up for profiles that slipped past it. Skipped on metered
     * networks; failures are logged, never fatal. Opt-out toggle; default on, and
     * instances saved before the field existed keep the default.
     */
    val potatoBoostAutoRun: Boolean = true
)

@Serializable
data class MinecraftInstance(
    val id: String,
    val name: String,
    val minecraftVersion: String,
    val modLoader: ModLoader,
    val loaderVersion: String = "",
    val iconName: String = "kryon",
    val lastPlayedEpochMs: Long = 0L,
    val settings: InstanceSettings = InstanceSettings()
)
