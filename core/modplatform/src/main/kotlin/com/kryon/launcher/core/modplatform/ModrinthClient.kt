package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ChecksumVerifier
import com.kryon.launcher.core.model.ModDependency
import com.kryon.launcher.core.model.ModFileArtifact
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ModProject
import com.kryon.launcher.core.model.ModSearchQuery
import com.kryon.launcher.core.model.ModVersion
import com.kryon.launcher.core.model.ResourceKind
import com.kryon.launcher.core.model.KryonVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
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
private data class ModrinthProjectDto(
    val id: String,
    val slug: String,
    val title: String,
    val description: String = "",
    @SerialName("project_type") val projectType: String = "mod"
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

data class InstalledModOutcome(
    val installed: List<InstalledModItem> = emptyList(),
    val skipped: List<Pair<String, String>> = emptyList(),
    val failed: List<Pair<String, String>> = emptyList()
)

data class InstalledModItem(
    val projectId: String,
    val slug: String,
    val title: String,
    val versionNumber: String,
    val fileName: String
)

interface ModrinthApi {
    suspend fun getProject(projectIdOrSlug: String): Result<ModProject>
    suspend fun getCompatibleVersions(
        projectIdOrSlug: String,
        minecraftVersion: String?,
        modLoader: ModLoader?,
        resourceKind: ResourceKind
    ): Result<List<ModVersion>>
    suspend fun downloadArtifact(artifact: ModFileArtifact, destinationDir: File): Result<File>
}

class ModrinthClient(
    private val httpClient: OkHttpClient = defaultClient()
) : ModrinthApi {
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

    override suspend fun getProject(projectIdOrSlug: String): Result<ModProject> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("$BASE_URL/project/$projectIdOrSlug")
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Modrinth project lookup failed (${response.code})")
                }
                val dto = json.decodeFromString<ModrinthProjectDto>(body)
                ModProject(
                    projectId = dto.id,
                    slug = dto.slug,
                    title = dto.title,
                    description = dto.description,
                    resourceKind = mapProjectType(dto.projectType)
                )
            }
        }
    }

    override suspend fun getCompatibleVersions(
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
                // Defense in depth: re-check compatibility client-side so a
                // stale/cached response can never install a wrong-version build.
                val mapped = dtos.map { dto ->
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
                ModVersionSelector.filterCompatible(mapped, minecraftVersion, modLoader)
            }
        }
    }

    override suspend fun downloadArtifact(
        artifact: ModFileArtifact,
        destinationDir: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeFileName = sanitizeFileName(artifact.fileName)
            destinationDir.mkdirs()
            val canonicalDest = destinationDir.canonicalFile
            val targetFile = File(canonicalDest, safeFileName).canonicalFile
            val destPrefix = canonicalDest.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
            if (!targetFile.path.startsWith(destPrefix)) {
                throw SecurityException("Unsafe artifact filename: ${artifact.fileName}")
            }

            val tempFile = File(canonicalDest, "$safeFileName.tmp")
            try {
                downloadToTemp(artifact, tempFile)
                val expectedSha1 = artifact.sha1
                if (!expectedSha1.isNullOrBlank() &&
                    !ChecksumVerifier.verifyFile(tempFile, expectedSha1, ChecksumVerifier.Algorithm.SHA1)
                ) {
                    error("Checksum mismatch for $safeFileName")
                }
                // A corrupt zip must fail HERE, with a readable reason — not
                // inside the game after the pack is enabled and rejected.
                if (safeFileName.endsWith(".zip", ignoreCase = true) ||
                    safeFileName.endsWith(".mrpack", ignoreCase = true)
                ) {
                    validateZip(tempFile)
                }
                com.kryon.launcher.core.model.AtomicFileWriter.moveReplacing(tempFile, targetFile)
                targetFile
            } finally {
                if (tempFile.exists()) tempFile.delete()
            }
        }
    }

    /**
     * Downloads [artifact] into [tempFile]: parallel byte-range chunks when
     * the CDN supports `Range` (the 1–5 minute single-stream downloads were
     * the field report), resuming a partial `.tmp` when one exists, and
     * falling back to one stream when ranges are refused. Large Modrinth
     * artifacts (shaderpacks, resource packs, modpacks) are exactly the
     * files single-streaming makes painful on mobile data.
     */
    private fun downloadToTemp(artifact: ModFileArtifact, tempFile: File) {
        val probeTotal = probeRangeSupport(artifact.url)
        if (probeTotal != null && probeTotal >= PARALLEL_MIN_BYTES) {
            downloadInParallel(artifact.url, tempFile, probeTotal)
        } else {
            downloadSingleStream(artifact, tempFile, knownTotal = probeTotal)
        }
    }

    /** Returns the total size when the server honours byte ranges, else null. */
    private fun probeRangeSupport(url: String): Long? = runCatching {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT)
            .header("Range", "bytes=0-0").build()
        httpClient.newCall(request).execute().use { response ->
            if (response.code != 206) return null
            if (!response.header("Accept-Ranges").equals("bytes", ignoreCase = true)) return null
            // Content-Range: bytes 0/0/<total>
            response.header("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull()
        }
    }.getOrNull()

    private fun downloadInParallel(url: String, tempFile: File, totalBytes: Long) {
        val ranges = DownloadChunks.plan(totalBytes, PARALLEL_CHUNKS)
        java.io.RandomAccessFile(tempFile, "rw").use { it.setLength(totalBytes) }
        runBlocking {
            ranges.map { (start, end) ->
                async(Dispatchers.IO) { downloadChunk(url, tempFile, start, end) }
            }.awaitAll()
        }
    }

    private fun downloadChunk(url: String, tempFile: File, start: Long, end: Long) {
        var lastError: Exception? = null
        repeat(3) {
            try {
                val request = Request.Builder().url(url).header("User-Agent", USER_AGENT)
                    .header("Range", "bytes=$start-$end").build()
                httpClient.newCall(request).execute().use { response ->
                    if (response.code != 206) error("Range request refused (${response.code})")
                    val body = response.body ?: error("Empty chunk body")
                    java.io.RandomAccessFile(tempFile, "rw").use { raf ->
                        raf.seek(start)
                        body.byteStream().use { stream ->
                            val buffer = ByteArray(64 * 1024)
                            var written = 0L
                            while (true) {
                                val read = stream.read(buffer)
                                if (read < 0) break
                                raf.write(buffer, 0, read)
                                written += read
                            }
                            check(written == end - start + 1) {
                                "Chunk $start-$end truncated: $written of ${end - start + 1} bytes"
                            }
                        }
                    }
                }
                return
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("Chunk $start-$end failed")
    }

    private fun downloadSingleStream(artifact: ModFileArtifact, tempFile: File, knownTotal: Long?) {
        val existing = if (tempFile.isFile) tempFile.length() else 0L
        val requestBuilder = Request.Builder().url(artifact.url).header("User-Agent", USER_AGENT)
        if (existing > 0L && knownTotal != null) {
            requestBuilder.header("Range", "bytes=$existing-")
        }
        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) error("Download failed (${response.code}) for ${artifact.fileName}")
            val body = response.body ?: error("Empty download body")
            // 206 = resume accepted, append; 200 = range ignored, restart clean.
            val append = response.code == 206 && existing > 0L
            val declaredSize = knownTotal ?: artifact.sizeBytes
            val sizeLimit = if (declaredSize > 0L) declaredSize + (1L shl 20) else 0L
            body.byteStream().use { stream ->
                java.io.FileOutputStream(tempFile, append).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var total = if (append) existing else 0L
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        total += read
                        if (sizeLimit > 0L && total > sizeLimit) {
                            error("Download for ${artifact.fileName} exceeded the expected size of $declaredSize bytes")
                        }
                        out.write(buffer, 0, read)
                    }
                }
            }
        }
    }

    private fun validateZip(file: File) {
        java.util.zip.ZipFile(file).use { zip ->
            val entries = zip.entries()
            var count = 0
            while (entries.hasMoreElements()) {
                entries.nextElement()
                count++
            }
            check(count > 0) { "Downloaded zip is empty: ${file.name}" }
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
        private const val USER_AGENT = KryonVersion.USER_AGENT
        private const val PARALLEL_MIN_BYTES = 8L * 1024 * 1024
        private const val PARALLEL_CHUNKS = 4

        fun sanitizeFileName(rawName: String): String {
            val clean = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
            if (clean.isEmpty() || clean == "." || clean == ".." || clean.contains("..")) {
                throw SecurityException("Invalid filename: '$rawName'")
            }
            return clean
        }

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()
    }
}

/**
 * Coordinates duplicate-safe, dependency-aware mod installation with honest installed/skipped/failed reporting.
 */
class ModInstallCoordinator(
    private val api: ModrinthApi
) {
    suspend fun installBatch(
        targets: List<Pair<String, String>>, // (slugOrId, displayName)
        minecraftVersion: String,
        modLoader: ModLoader,
        resourceKind: ResourceKind,
        destinationDir: File,
        existingByProjectOrSlug: Map<String, String>, // key (projectId or slug) -> installed fileName
        selectedVersionIds: Map<String, String> = emptyMap(), // projectId/slug -> exact Modrinth version ID
        maxDepth: Int = 4
    ): InstalledModOutcome {
        val installed = mutableListOf<InstalledModItem>()
        val skipped = mutableListOf<Pair<String, String>>()
        val failed = mutableListOf<Pair<String, String>>()

        val visited = mutableSetOf<String>()
        val activeProjectFiles = existingByProjectOrSlug.toMutableMap()

        suspend fun installRecursive(projectKey: String, label: String, depth: Int): Boolean {
            if (!visited.add(projectKey)) return true

            val versionsRes = api.getCompatibleVersions(
                projectIdOrSlug = projectKey,
                minecraftVersion = minecraftVersion,
                modLoader = modLoader,
                resourceKind = resourceKind
            )
            val versions = versionsRes.getOrElse { err ->
                failed.add(label to (err.message ?: "Lookup failed"))
                return false
            }

            // Belt-and-braces: never install a build the API returned for a different game version
            // or loader, even if the server ignored a filter. This prevents a silently broken mod.
            var compatible = versions.filter { v ->
                (v.gameVersions.isEmpty() || minecraftVersion in v.gameVersions) &&
                    (resourceKind != ResourceKind.MOD || modLoader == ModLoader.VANILLA ||
                        v.loaders.isEmpty() || modLoader.modrinthSlug in v.loaders)
            }
            // Shaders and resource packs are broadly compatible across minor MC versions; if strict
            // version filtering returned nothing (e.g. for 1.21.4 or 26.x), fall back to all releases
            // — but ONLY to releases that support this or an older game version. Picking the
            // newest unfiltered release installed packs built for newer Minecraft, whose
            // pack_format the game then rejects ("installed but doesn't work in game").
            if (compatible.isEmpty() && resourceKind != ResourceKind.MOD && selectedVersionIds[projectKey] == null) {
                val all = api.getCompatibleVersions(
                    projectIdOrSlug = projectKey,
                    minecraftVersion = null,
                    modLoader = null,
                    resourceKind = resourceKind
                ).getOrDefault(emptyList())
                compatible = ModVersionSelector.pickFallback(all, minecraftVersion)
            }
            val requestedVersionId = selectedVersionIds[projectKey]
            val chosen = if (requestedVersionId != null) {
                compatible.firstOrNull { it.id == requestedVersionId }
            } else {
                compatible.firstOrNull()
            }
            if (chosen == null) {
                if (requestedVersionId != null) {
                    failed.add(label to "Selected version is no longer compatible with Minecraft $minecraftVersion (" + modLoader.displayName + "). Refresh the version list and try again.")
                } else {
                    skipped.add(label to "No $minecraftVersion (" + modLoader.displayName + ") release")
                }
                return false
            }

            // Check incompatible dependencies against installed projects
            val conflict = chosen.dependencies.firstOrNull { dep ->
                dep.dependencyType == "incompatible" &&
                    dep.projectId != null &&
                    dep.projectId in activeProjectFiles
            }
            if (conflict != null) {
                skipped.add(label to "Conflicts with installed mod (${conflict.projectId})")
                return false
            }

            val artifact = chosen.files.firstOrNull { it.primary } ?: chosen.files.firstOrNull()
            if (artifact == null) {
                failed.add(label to "No downloadable file")
                return false
            }

            val existingFileName = activeProjectFiles[chosen.projectId]
                ?: activeProjectFiles[projectKey]
            val existingFile = existingFileName?.let { File(destinationDir, it) }
            val existingDisabled = existingFileName?.let { File(destinationDir, "$it.disabled") }

            // Resolve required dependencies for both fresh and already-installed targets. Do not
            // claim a mod is ready when dependency lookup/download failed or hit the depth limit.
            // If Modrinth specifies a required versionId (e.g. Iris requiring a specific Sodium
            // build), install that exact version even if another version is already present.
            val requiredDeps = chosen.dependencies
                .filter { it.dependencyType == "required" && it.projectId != null }
                .distinctBy { it.projectId }
            if (depth < maxDepth) {
                for (dep in requiredDeps) {
                    // `requiredDeps` is filtered on projectId != null, but a Modrinth
                    // payload can still omit it; skipping is right, crashing is not.
                    val depId = dep.projectId ?: continue
                    val depTitle = api.getProject(depId).getOrNull()?.title ?: depId
                    if (depId !in activeProjectFiles) {
                        installRecursive(depId, depTitle, depth + 1)
                    } else if (!dep.versionId.isNullOrBlank()) {
                        // Only install the exact pinned dependency version if no newer/existing
                        // file is already installed, or if the existing file is older.
                        val exactVersions = api.getCompatibleVersions(
                            projectIdOrSlug = depId,
                            minecraftVersion = minecraftVersion,
                            modLoader = modLoader,
                            resourceKind = resourceKind
                        ).getOrDefault(emptyList())
                        val exactVer = exactVersions.firstOrNull { it.id == dep.versionId }
                        val existingVerIdx = exactVersions.indexOfFirst { v ->
                            v.files.any { it.fileName == activeProjectFiles[depId] }
                        }
                        val exactVerIdx = exactVersions.indexOfFirst { it.id == dep.versionId }
                        // Modrinth returns newest first: smaller index = newer version.
                        // Never downgrade an already-installed newer dependency (e.g. Sodium 0.8.15
                        // required by Sodium Extra when Iris pins Sodium 0.8.13).
                        val shouldReplace = existingVerIdx == -1 || (exactVerIdx != -1 && exactVerIdx < existingVerIdx)
                        val exactArtifact = exactVer?.files?.firstOrNull { it.primary } ?: exactVer?.files?.firstOrNull()
                        if (shouldReplace && exactArtifact != null && activeProjectFiles[depId] != exactArtifact.fileName) {
                            val dlDep = api.downloadArtifact(exactArtifact, destinationDir)
                            if (dlDep.isSuccess) {
                                val oldName = activeProjectFiles[depId]
                                if (oldName != null && oldName != exactArtifact.fileName) {
                                    File(destinationDir, oldName).takeIf { it.isFile }?.delete()
                                    File(destinationDir, "$oldName.disabled").takeIf { it.isFile }?.delete()
                                }
                                activeProjectFiles[depId] = exactArtifact.fileName
                            }
                        }
                    }
                }
            }
            val unresolvedDependencies = requiredDeps.mapNotNull { it.projectId }.filterNot { it in activeProjectFiles }
            if (unresolvedDependencies.isNotEmpty()) {
                failed.add(
                    label to if (depth >= maxDepth) {
                        "Nested required dependency is deeper than the ${maxDepth}-level install limit: " +
                            unresolvedDependencies.joinToString()
                    } else {
                        "Required dependency could not be installed: ${unresolvedDependencies.joinToString()}"
                    }
                )
                return false
            }

            if (requestedVersionId == null &&
                existingFileName == artifact.fileName &&
                ((existingFile != null && existingFile.isFile) || (existingDisabled != null && existingDisabled.isFile))
            ) {
                // Existing installs still need dependency checks done above; record once, then stop.
                skipped.add(label to "Already installed (${artifact.fileName})")
                return true
            } else {
                val dlRes = api.downloadArtifact(artifact, destinationDir)
                if (dlRes.isFailure) {
                    failed.add(label to (dlRes.exceptionOrNull()?.message ?: "Download error"))
                    return false
                }
                val savedFile = dlRes.getOrThrow()

                // Remove stale version of the same mod to prevent duplicate JARs
                if (existingFile != null && existingFile.name != savedFile.name && existingFile.isFile) {
                    existingFile.delete()
                }
                // A selected version always replaces the previous disabled JAR too.
                // The UI layer restores the user's enabled/disabled state after tracking the new file.
                if (existingDisabled != null && existingDisabled.isFile) {
                    existingDisabled.delete()
                }

                val projSlug = api.getProject(chosen.projectId).getOrNull()?.slug ?: projectKey
                activeProjectFiles[chosen.projectId] = savedFile.name
                activeProjectFiles[projSlug] = savedFile.name
                activeProjectFiles[projectKey] = savedFile.name

                installed.add(
                    InstalledModItem(
                        projectId = chosen.projectId,
                        slug = projSlug,
                        title = label,
                        versionNumber = chosen.versionNumber,
                        fileName = savedFile.name
                    )
                )
            }
            return true
        }

        for ((slugOrId, title) in targets) {
            installRecursive(slugOrId, title, 0)
        }

        return InstalledModOutcome(
            installed = installed,
            skipped = skipped,
            failed = failed
        )
    }
}
