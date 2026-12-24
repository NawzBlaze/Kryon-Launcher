package com.kryon.launcher.core.skins

import com.kryon.launcher.core.model.AtomicFileWriter
import com.kryon.launcher.core.model.SkinModel
import com.kryon.launcher.core.model.SkinProfile
import com.kryon.launcher.core.model.KryonVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

@Serializable
private data class ElyTextureMetadata(
    val url: String? = null
)

@Serializable
private data class ElySkinResponse(
    val SKIN: ElyTextureMetadata? = null
)

class SkinRepository(
    private val skinsDir: File,
    private val httpClient: OkHttpClient = defaultClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private val catalogFile: File
        get() = File(skinsDir, "skins.json")

    fun loadSkins(): List<SkinProfile> {
        if (!catalogFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<SkinProfile>>(catalogFile.readText())
        }.getOrElse {
            // Never silently discard a corrupt catalog: keep a copy for recovery.
            runCatching {
                catalogFile.copyTo(File(skinsDir, "skins.json.corrupt_${System.currentTimeMillis()}"), overwrite = true)
            }
            emptyList()
        }
    }

    fun saveSkins(skins: List<SkinProfile>) {
        skinsDir.mkdirs()
        AtomicFileWriter.writeText(catalogFile, json.encodeToString(skins), fsync = true)
    }

    fun importLocalPng(name: String, bytes: ByteArray, model: SkinModel): Result<SkinProfile> {
        val dimensions = SkinValidator.parsePngDimensions(bytes)
            ?: return Result.failure(IllegalArgumentException("File is not a valid PNG image."))
        if (!dimensions.isValidMinecraftSkin) {
            return Result.failure(
                IllegalArgumentException("Skin must be 64x64 or 64x32 PNG (got ${dimensions.width}x${dimensions.height}).")
            )
        }

        skinsDir.mkdirs()
        val id = UUID.randomUUID().toString()
        val targetFile = File(skinsDir, "$id.png")
        targetFile.writeBytes(bytes)

        val profile = SkinProfile(
            id = id,
            name = name.trim().ifEmpty { "Custom Skin" },
            model = model,
            localFilePath = targetFile.absolutePath,
            isActive = true
        )
        upsertAndSelect(profile)
        return Result.success(profile)
    }

    suspend fun fetchOnlineSkin(username: String, model: SkinModel = SkinModel.CLASSIC): Result<SkinProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanUser = username.trim()
                require(cleanUser.isNotEmpty()) { "Username cannot be empty." }

                val candidateUrls = listOf(
                    "https://mc-heads.net/skin/$cleanUser",
                    "https://minotar.net/skin/$cleanUser",
                    "https://skinsystem.ely.by/skins/$cleanUser.png"
                )
                var pngBytes: ByteArray? = null
                for (url in candidateUrls) {
                    val downloaded = runCatching { downloadBytes(url) }.getOrNull()
                    if (downloaded != null && SkinValidator.parsePngDimensions(downloaded)?.isValidMinecraftSkin == true) {
                        pngBytes = downloaded
                        break
                    }
                }
                val validBytes = pngBytes ?: error("Could not find a valid Minecraft skin for '$cleanUser'.")

                skinsDir.mkdirs()
                val id = UUID.randomUUID().toString()
                val safeFileName = sanitizeFileName("web_$cleanUser")
                val localFile = File(skinsDir, "$safeFileName.png")
                localFile.writeBytes(validBytes)

                val profile = SkinProfile(
                    id = id,
                    name = cleanUser,
                    model = model,
                    localFilePath = localFile.absolutePath,
                    remoteUrl = "https://mc-heads.net/skin/$cleanUser",
                    isActive = true
                )
                upsertAndSelect(profile)
                profile
            }
        }

    suspend fun fetchFromElyBy(username: String): Result<SkinProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUser = username.trim()
            require(cleanUser.isNotEmpty()) { "Username cannot be empty." }

            val textureUrl = resolveElyBySkinUrl(cleanUser)
            val pngBytes = downloadBytes(textureUrl)
            val dimensions = SkinValidator.parsePngDimensions(pngBytes)
                ?: error("Downloaded Ely.by skin is not a valid PNG.")
            require(dimensions.isValidMinecraftSkin) {
                "Unexpected skin size ${dimensions.width}x${dimensions.height}."
            }

            skinsDir.mkdirs()
            val id = UUID.randomUUID().toString()
            val safeFileName = sanitizeFileName("ely_$cleanUser")
            val localFile = File(skinsDir, "$safeFileName.png")
            localFile.writeBytes(pngBytes)

            val profile = SkinProfile(
                id = id,
                name = "$cleanUser (Ely.by)",
                model = SkinModel.CLASSIC,
                localFilePath = localFile.absolutePath,
                remoteUrl = textureUrl,
                elyByUsername = cleanUser,
                isActive = true
            )
            upsertAndSelect(profile)
            profile
        }
    }

    fun setActiveSkin(skinId: String): List<SkinProfile> {
        val updated = loadSkins().map { it.copy(isActive = it.id == skinId) }
        saveSkins(updated)
        return updated
    }

    fun deleteSkin(skinId: String): List<SkinProfile> {
        val all = loadSkins()
        all.find { it.id == skinId }?.localFilePath?.let { path ->
            runCatching { File(path).delete() }
        }
        val remaining = all.filterNot { it.id == skinId }
        val normalized = if (remaining.isNotEmpty() && remaining.none { it.isActive }) {
            remaining.mapIndexed { idx, s -> s.copy(isActive = idx == 0) }
        } else remaining
        saveSkins(normalized)
        return normalized
    }

    private fun resolveElyBySkinUrl(username: String): String {
        val metadataUrl = "https://skinsystem.ely.by/textures/$username"
        val request = Request.Builder()
            .url(metadataUrl)
            .header("User-Agent", USER_AGENT)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                val body = response.body?.string().orEmpty()
                val parsed = runCatching { json.decodeFromString<ElySkinResponse>(body) }.getOrNull()
                val url = parsed?.SKIN?.url
                if (!url.isNullOrBlank()) return url
            }
        }
        return "https://skinsystem.ely.by/skins/$username.png"
    }

    private fun downloadBytes(url: String): ByteArray {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("Could not fetch skin (HTTP ${response.code}).")
            }
            return response.body?.bytes() ?: error("Empty skin response.")
        }
    }

    private fun upsertAndSelect(profile: SkinProfile) {
        val updated = loadSkins().map { it.copy(isActive = false) } + profile
        saveSkins(updated)
    }

    companion object {
        private const val USER_AGENT = KryonVersion.USER_AGENT

        /**
         * Sanitises [raw] into a filesystem-safe filename stem (no path separators, no parent
         * references, no shell metacharacters). Usernames from mc-heads.net / Ely.by are
         * user-controlled and could otherwise contain `/`, `..`, or other characters that
         * would write outside [skinsDir]. The stem is combined with a fixed extension by
         * the caller, so dots are preserved.
         */
        fun sanitizeFileName(raw: String): String {
            // Trim first so whitespace-only input falls through to the "skin" fallback
            // (otherwise it survives replacement as "___" and never hits ifEmpty).
            // Collapse remaining multi-dot runs after the edge trim so parent-reference
            // sequences left mid-string (".._.._windows") cannot survive either.
            return raw.trim()
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .trim('.')
                .replace(Regex("\\.{2,}"), "_")
                .ifEmpty { "skin" }
        }

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
