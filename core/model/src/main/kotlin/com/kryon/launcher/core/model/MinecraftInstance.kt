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
     * PVP Mode (first-class, per profile): enables the combat control scheme —
     * hold attack/place + tap anywhere = snap aim + act on the spot, the
     * left-side controls preset, and the PVP HUD. Off by default: regular
     * profiles keep the untouched Bedrock-parity controls.
     */
    val pvpMode: Boolean = false,
    /** The hold+tap smart-aim engine itself; can be disabled while PVP Mode stays on. */
    val pvpSmartAim: Boolean = true,
    /** Apply the PVP controls preset (actions on the left, bigger attack/place) for this profile. */
    val pvpControlsPreset: Boolean = true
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
