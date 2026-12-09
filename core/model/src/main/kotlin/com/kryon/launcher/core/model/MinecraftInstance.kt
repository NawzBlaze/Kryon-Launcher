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

@Serializable
data class InstanceSettings(
    val maxMemoryMb: Int = 1024,
    val renderer: RendererBackend = RendererBackend.AUTO,
    val resolutionScalePercent: Int = 75,
    val targetFpsCap: Int = 60,
    val renderDistance: Int = 6,
    val customJvmArgs: String = "",
    val potatoBoostApplied: Boolean = false,
    /**
     * Minecraft GUI scale controlling inventory/menu size: 0 = keep Minecraft's own
     * (auto) choice, 1-4 = fixed scale. Essential on tablets and tall phones where
     * the default inventory is too small or too large.
     */
    val guiScale: Int = 0,
    /**
     * When true the NEXT launch records the classes the game actually loads
     * (`-XX:DumpLoadedClassList`); the launch cache is dumped offline after exit.
     */
    val recordClassList: Boolean = false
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
