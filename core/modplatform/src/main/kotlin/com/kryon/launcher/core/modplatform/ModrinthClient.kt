package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ModDependency
import com.kryon.launcher.core.model.ModFileArtifact
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ModProject
import com.kryon.launcher.core.model.ModSearchQuery
import com.kryon.launcher.core.model.ModVersion
import com.kryon.launcher.core.model.ResourceKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Serializable
private data class ModrinthSearchResponse(
    val hits: List<ModrinthHit> = emptyList()
)

@Serializable
private data class ModrinthHit(
    @SerialName("project_id") val projectId: String,
    val slug: String,
    val title: String,
    val description: String = "",
    @SerialName("icon_url") val iconUrl: String? = null,
    val downloads: Long = 0L,
    val author: String = "",
    @SerialName("project_type") val projectType: String = "mod",
    val categories: List<String> = emptyList()
)

@Serializable
private data class ModrinthVersionDto(
    val id: String,
    @SerialName("project_id") val projectId: String,
    val name: String,
    @SerialName("version_number") val versionNumber: String,
    @SerialName("game_versions") val gameVersions: List<String> = emptyList(),
    val loaders: List<String> = emptyList(),
    val files: List<ModrinthFileDto> = emptyList(),
    val dependencies: List<ModrinthDependencyDto> = emptyList()
)

@Serializable
private data class ModrinthFileDto(
    val url: String,
    val filename: String,
    val size: Long = 0L,
    val primary: Boolean = false,
    val hashes: Map<String, String> = emptyMap()
)

@Serializable
private data class ModrinthDependencyDto(
    @SerialName("project_id") val projectId: String? = null,
    @SerialName("version_id") val versionId: String? = null,
    @SerialName("dependency_type") val dependencyType: String = "optional"
)

class ModrinthClient(
    private val httpClient: OkHttpClient = defaultClient()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun search(query: ModSearchQuery): Result<List<ModProject>> = withContext(Dispatchers.IO) {
        runCatching {
            val facetsJson = buildFacetsJson(query)
            val urlBuilder = "$BASE_URL/search".toHttpUrl().newBuilder()
                .addQueryParameter("limit", query.limit.coerceIn(1, 50).toString())
                .addQueryParameter("offset", query.offset.coerceAtLeast(0).toString())
                .addQueryParameter("index", "downloads")
                .addQueryParameter("facets", facetsJson)

            if (query.query.isNotBlank()) {
                urlBuilder.addQueryParameter("query", query.query.trim())
            }

            val request = Request.Builder()
                .url(urlBuilder.build())
                .header("User-Agent", USER_AGENT)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Modrinth search failed (${response.code}): ${body.take(200)}")
                }
                val parsed = json.decodeFromString<ModrinthSearchResponse>(body)
                parsed.hits.map { hit ->
                    ModProject(
                        projectId = hit.projectId,
                        slug = hit.slug,
                        title = hit.title,
                        description = hit.description,
                        iconUrl = hit.iconUrl,
                        downloads = hit.downloads,
                        author = hit.author,
                        resourceKind = mapProjectType(hit.projectType),
                        categories = hit.categories
                    )
                }
            }
        }
    }

    suspend fun getCompatibleVersions(
        projectIdOrSlug: String,
        minecraftVersion: String?,
        modLoader: ModLoader?,
        resourceKind: ResourceKind
    ): Result<List<ModVersion>> = withContext(Dispatchers.IO) {
        runCatching {
            val urlBuilder = "$BASE_URL/project/$projectIdOrSlug/version".toHttpUrl().newBuilder()
            if (!minecraftVersion.isNullOrBlank()) {
                urlBuilder.addQueryParameter("game_versions", json.encodeToString(listOf(minecraftVersion)))
            }
            if (resourceKind == ResourceKind.MOD && modLoader != null && modLoader != ModLoader.VANILLA) {
                urlBuilder.addQueryParameter("loaders", json.encodeToString(listOf(modLoader.modrinthSlug)))
            }

            val request = Request.Builder()
                .url(urlBuilder.build())
                .header("User-Agent", USER_AGENT)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Modrinth version lookup failed (${response.code}): ${body.take(200)}")
                }
                val dtos = json.decodeFromString<List<ModrinthVersionDto>>(body)
                dtos.map { dto ->
                    ModVersion(
                        id = dto.id,
                        projectId = dto.projectId,
                        name = dto.name,
                        versionNumber = dto.versionNumber,
                        gameVersions = dto.gameVersions,
                        loaders = dto.loaders,
                        files = dto.files.map { f ->
                            ModFileArtifact(
                                url = f.url,
                                fileName = f.filename,
                                sizeBytes = f.size,
                                sha1 = f.hashes["sha1"],
                                primary = f.primary
                            )
                        },
                        dependencies = dto.dependencies.map { d ->
                            ModDependency(
                                projectId = d.projectId,
                                versionId = d.versionId,
                                dependencyType = d.dependencyType
                            )
                        }
                    )
                }
            }
        }
    }

    suspend fun downloadArtifact(
        artifact: ModFileArtifact,
        destinationDir: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            destinationDir.mkdirs()
            val targetFile = File(destinationDir, artifact.fileName)
            val tempFile = File(destinationDir, "${artifact.fileName}.tmp")

            val request = Request.Builder()
                .url(artifact.url)
                .header("User-Agent", USER_AGENT)
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Download failed (${response.code}) for ${artifact.fileName}")
                }
                val stream = response.body?.byteStream() ?: error("Empty download body")
                tempFile.outputStream().use { out ->
                    stream.copyTo(out)
                }
            }

            if (!artifact.sha1.isNullOrBlank()) {
                val actualSha1 = sha1Hex(tempFile)
                if (!actualSha1.equals(artifact.sha1, ignoreCase = true)) {
                    tempFile.delete()
                    error("Checksum mismatch for ${artifact.fileName}")
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            targetFile
        }
    }

    internal fun buildFacetsJson(query: ModSearchQuery): String {
        val facets = mutableListOf<List<String>>()
        val projectType = when (query.resourceKind) {
            ResourceKind.MOD -> "mod"
            ResourceKind.SHADER -> "shader"
            ResourceKind.RESOURCE_PACK -> "resourcepack"
            ResourceKind.MODPACK -> "modpack"
        }
        facets.add(listOf("project_type:$projectType"))

        val mcVersion = query.minecraftVersion
        if (!mcVersion.isNullOrBlank()) {
            facets.add(listOf("versions:$mcVersion"))
        }
        val loader = query.modLoader
        if (query.resourceKind == ResourceKind.MOD &&
            loader != null &&
            loader != ModLoader.VANILLA
        ) {
            facets.add(listOf("categories:${loader.modrinthSlug}"))
        }
        return json.encodeToString(facets)
    }

    private fun mapProjectType(type: String): ResourceKind = when (type) {
        "shader" -> ResourceKind.SHADER
        "resourcepack" -> ResourceKind.RESOURCE_PACK
        "modpack" -> ResourceKind.MODPACK
        else -> ResourceKind.MOD
    }

    private fun sha1Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            var read = input.read(buffer)
            while (read > 0) {
                digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val BASE_URL = "https://api.modrinth.com/v2"
        private const val USER_AGENT = "KryonLauncher/0.1.0 (https://github.com/KryonLauncher)"

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
