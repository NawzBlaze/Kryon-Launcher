package com.kryon.launcher.core.installer

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class VersionManifestV2(
    val latest: LatestVersions = LatestVersions(),
    val versions: List<VersionSummary> = emptyList()
)

@Serializable
data class LatestVersions(
    val release: String = "",
    val snapshot: String = ""
)

@Serializable
data class VersionSummary(
    val id: String,
    val type: String,
    val url: String,
    val sha1: String = ""
)

@Serializable
data class MojangVersionDetails(
    val id: String,
    val mainClass: String,
    val assets: String = "",
    val assetIndex: MojangAssetIndexInfo? = null,
    val downloads: MojangDownloads = MojangDownloads(),
    val javaVersion: MojangJavaVersion? = null,
    val libraries: List<MojangLibrary> = emptyList()
)

@Serializable
data class MojangJavaVersion(
    val component: String = "java-runtime-delta",
    val majorVersion: Int = 21
)

@Serializable
data class MojangAssetIndexInfo(
    val id: String,
    val sha1: String,
    val size: Long = 0L,
    val url: String
)

@Serializable
data class MojangDownloads(
    val client: MojangArtifact? = null
)

@Serializable
data class MojangArtifact(
    val path: String = "",
    val sha1: String = "",
    val size: Long = 0L,
    val url: String
)

@Serializable
data class MojangLibraryDownloads(
    val artifact: MojangArtifact? = null
)

@Serializable
data class MojangRuleOs(
    val name: String? = null
)

@Serializable
data class MojangRule(
    val action: String,
    val os: MojangRuleOs? = null
)

@Serializable
data class MojangLibrary(
    val name: String,
    val downloads: MojangLibraryDownloads? = null,
    val url: String? = null,
    val rules: List<MojangRule> = emptyList(),
    val natives: Map<String, String> = emptyMap()
)

@Serializable
data class MojangAssetIndex(
    val objects: Map<String, MojangAssetObject> = emptyMap()
)

@Serializable
data class MojangAssetObject(
    val hash: String,
    val size: Long = 0L
)

@Serializable
data class FabricLoaderMeta(
    val loader: FabricLoaderEntry
)

@Serializable
data class FabricLoaderEntry(
    val version: String,
    val stable: Boolean = true
)

@Serializable
data class FabricProfileJson(
    val id: String,
    val mainClass: String,
    val libraries: List<FabricLibrary> = emptyList()
)

@Serializable
data class FabricLibrary(
    val name: String,
    val url: String = "https://maven.fabricmc.net/",
    /**
     * Per-library SHA-1 checksums published by Fabric Meta. When present, this is passed
     * to MojangInstaller.downloadWithSha1 so corrupt or tampered Fabric jars are rejected
     * instead of silently installed. Older Fabric Meta responses omit this field; in that
     * case the SHA-1 is empty and downloadWithSha1 skips verification (preserving prior
     * behaviour rather than failing the install).
     */
    val checksums: FabricChecksums? = null
)

@Serializable
data class FabricChecksums(
    val sha1: String = "",
    @SerialName("sha-512")
    val sha512: String = ""
)

data class InstallProgress(
    val stage: String,
    val completed: Int,
    val total: Int
)

data class PreparedGameFiles(
    val minecraftVersion: String,
    val mainClass: String,
    val requiredJavaMajor: Int,
    val assetIndexId: String,
    val assetsDirPath: String,
    val clientJarPath: String,
    val classpathJars: List<String>,
    val jnaVersion: String? = null
)
