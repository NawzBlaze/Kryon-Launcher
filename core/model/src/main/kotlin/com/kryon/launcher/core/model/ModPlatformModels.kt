package com.kryon.launcher.core.model

import kotlinx.serialization.Serializable

@Serializable
data class ModSearchQuery(
    val query: String = "",
    val resourceKind: ResourceKind = ResourceKind.MOD,
    val minecraftVersion: String? = null,
    val modLoader: ModLoader? = null,
    val limit: Int = 20,
    val offset: Int = 0
)

@Serializable
data class ModProject(
    val projectId: String,
    val slug: String,
    val title: String,
    val description: String,
    val iconUrl: String? = null,
    val downloads: Long = 0L,
    val author: String = "",
    val resourceKind: ResourceKind = ResourceKind.MOD,
    val categories: List<String> = emptyList()
)

@Serializable
data class ModFileArtifact(
    val url: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha1: String? = null,
    val primary: Boolean = true
)

@Serializable
data class ModDependency(
    val projectId: String?,
    val versionId: String?,
    val dependencyType: String // "required", "optional", "incompatible", "embedded"
)

@Serializable
data class ModVersion(
    val id: String,
    val projectId: String,
    val name: String,
    val versionNumber: String,
    val gameVersions: List<String>,
    val loaders: List<String>,
    val files: List<ModFileArtifact>,
    val dependencies: List<ModDependency> = emptyList()
)
