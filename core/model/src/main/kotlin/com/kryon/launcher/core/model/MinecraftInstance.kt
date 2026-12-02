package com.kryon.launcher.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ModLoader(val displayName: String, val modrinthSlug: String) {
    VANILLA("Vanilla", "minecraft"),
    FABRIC("Fabric", "fabric"),
    NEOFORGE("NeoForge", "neoforge"),
    FORGE("Forge", "forge"),
    QUILT("Quilt", "quilt")
}

@Serializable
enum class ResourceKind(val folderName: String, val displayName: String) {
    MOD("mods", "Mod"),
    SHADER("shaderpacks", "Shader"),
    RESOURCE_PACK("resourcepacks", "Resource Pack"),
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
    val customJvmArgs: String = "",
    val potatoBoostApplied: Boolean = false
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
