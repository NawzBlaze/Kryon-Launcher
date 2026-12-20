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
    RESOURCE_PACK("resourcepacks", "Resource Pack")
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

/**
 * Server engine for a profile's local server. VANILLA is the official Mojang
 * jar (default — behaviour unchanged). PAPER is the PaperMC jar, which is what
 * the plugin system (crossplay, version bridge, …) needs.
 */
@Serializable
enum class ServerEngine { VANILLA, PAPER }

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
     * Custom server name (MOTD) the owner gives this profile's server — what
     * friends see in Multiplayer. Blank = "Kryon • <profile>". Saved at any
     * time; applied on the next server start.
     */
    val serverMotd: String = "",
    /**
     * Server engine: VANILLA (official Mojang jar, default) or PAPER (needed
     * for plugins). Applied at the next server start — the jar resolver picks
     * the matching download.
     */
    val serverEngine: ServerEngine = ServerEngine.VANILLA,
    /**
     * Crossplay (Paper only): Geyser + Floodgate let Bedrock players —
     * phones and consoles — join this server. Applied at the next start;
     * turning it off removes the two plugin jars.
     */
    val serverCrossplay: Boolean = false,
    /**
     * Version bridge (Paper only): ViaVersion + ViaBackwards let older AND
     * newer Minecraft clients join a server of this version. Applied at the
     * next start; turning it off removes the two plugin jar.
     */
    val serverVersionBridge: Boolean = false,
    /**
     * Profile whose world backs this server (world picker at start). Null =
     * legacy behaviour: the active profile's latest singleplayer world.
     * Set together with [serverWorldName]; id-only means "fresh world".
     */
    val serverWorldInstanceId: String? = null,
    /**
     * World folder name under `<serverWorldInstanceId>/saves/`. Null with an
     * id = start a fresh world. Null id = legacy latest-world copy.
     */
    val serverWorldName: String? = null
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
