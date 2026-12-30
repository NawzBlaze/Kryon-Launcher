package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.KryonVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Reads the public "latest release" of Kryon from the GitHub API and turns it
 * into an [AvailableUpdate]. This is the ONLY network surface of the update
 * feature; everything user-visible (prompt timing, snooze, skip) is decided
 * by [UpdatePolicy] from this result.
 *
 * Failure contract: every entry point fails soft. Offline, a GitHub rate
 * limit, a moved endpoint, a malformed payload — all return null/false and
 * the launcher simply stays on the installed version. An update check must
 * never be able to break the launcher it is checking on.
 */
class LatestReleaseFetcher(
    private val httpClient: OkHttpClient = defaultClient()
) {

    /**
     * Fetches the latest published (non-draft, non-prerelease) release, or
     * null when there is nothing installable to offer / the check failed.
     */
    suspend fun fetchLatest(): AvailableUpdate? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(LATEST_RELEASE_URL)
                // GitHub rejects API calls without a User-Agent; the launcher
                // already ships one for exactly identification purposes.
                .header("User-Agent", KryonVersion.USER_AGENT)
                .header("Accept", "application/vnd.github+json")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body?.string() ?: return@withContext null
                GithubReleaseJsonParser.parse(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Downloads [AvailableUpdate.apkUrl] into [destFile], reporting progress
     * as a 0f..1f fraction (or a negative value while the total size is
     * unknown). The destination is written under its final name only via a
     * `.part` sibling: a cancelled or failed download deletes the partial
     * file, so the updates cache never holds a half-written APK that could
     * later be mistaken for a complete one.
     */
    suspend fun downloadApk(
        update: AvailableUpdate,
        destFile: File,
        onProgress: (Float) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val partFile = File(destFile.parentFile, destFile.name + ".part")
        destFile.parentFile?.mkdirs()
        var success = false
        try {
            val request = Request.Builder()
                .url(update.apkUrl)
                .header("User-Agent", KryonVersion.USER_AGENT)
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext false
                val body = response.body ?: return@withContext false
                val total = body.contentLength()
                var downloaded = 0L
                body.byteStream().use { input ->
                    partFile.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(
                                if (total > 0L) downloaded.toFloat() / total.toFloat()
                                else -1f
                            )
                        }
                    }
                }
            }
            if (partFile.renameTo(destFile)) {
                success = true
            } else {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
                success = true
            }
            success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        } finally {
            if (!success) runCatching { partFile.delete() }
        }
    }

    /** Small text bodies (the `.sha256` asset). Null on any failure. */
    suspend fun downloadText(url: String): String? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", KryonVersion.USER_AGENT)
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.string()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        const val REPOSITORY = "NawzBlaze/Kryon-Launcher"
        const val LATEST_RELEASE_URL = "https://api.github.com/repos/$REPOSITORY/releases/latest"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        /** Lowercase hex SHA-256 of [file], for verifying a downloaded APK. */
        fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        /** Parse the release workflow's `hash  filename` checksum asset. */
        fun parseSha256(text: String?): String? {
            val candidate = text?.trim()?.split(Regex("[ \t]+"))?.firstOrNull()
                ?.lowercase() ?: return null
            return candidate.takeIf { value ->
                value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }
            }
        }
    }
}

/**
 * Turns a GitHub release payload into an [AvailableUpdate]. Pure and
 * synchronous so it is unit-testable against a captured payload shape.
 *
 * The installable asset is matched by the release workflow's own naming
 * (`KryonLauncher-v<version>.apk`), never by guessing a URL: if a future
 * workflow renames the artifact, the update prompt quietly stops offering
 * downloads instead of handing the player a wrong file.
 */
object GithubReleaseJsonParser {

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(payload: String): AvailableUpdate? {
        val root = runCatching {
            json.parseToJsonElement(payload) as? kotlinx.serialization.json.JsonObject
        }.getOrNull() ?: return null
        if (root["draft"]?.toString() == "true" || root["prerelease"]?.toString() == "true") {
            return null
        }
        val tag = runCatching {
            root["tag_name"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val versionName = UpdatePolicy.normalize(tag)
        if (versionName.isBlank()) return null

        val assets = root["assets"] as? JsonArray ?: return null
        // The workflow names both assets from the tag. Requiring that exact
        // pair prevents a release with several APKs from offering the wrong one.
        val expectedApkName = "KryonLauncher-$tag.apk"
        var apkUrl: String? = null
        var shaUrl: String? = null
        for (asset in assets) {
            val obj = runCatching { asset.jsonObject }.getOrNull() ?: continue
            val name = runCatching {
                obj["name"]?.jsonPrimitive?.contentOrNull
            }.getOrNull() ?: continue
            val url = runCatching {
                obj["browser_download_url"]?.jsonPrimitive?.contentOrNull
            }.getOrNull() ?: continue
            when (name) {
                expectedApkName -> apkUrl = url
                "$expectedApkName.sha256" -> shaUrl = url
            }
        }
        val apkDownloadUrl = apkUrl ?: return null
        // Checksums are part of the install contract, not an optional extra.
        val checksumUrl = shaUrl ?: return null

        return AvailableUpdate(
            versionName = versionName,
            tag = tag,
            apkUrl = apkDownloadUrl,
            apkAssetName = expectedApkName,
            sha256Url = checksumUrl,
            releaseUrl = runCatching {
                root["html_url"]?.jsonPrimitive?.contentOrNull
            }.getOrNull().orEmpty(),
            notes = runCatching {
                root["body"]?.jsonPrimitive?.contentOrNull
            }.getOrNull().orEmpty()
        )
    }
}
