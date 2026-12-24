package com.kryon.launcher.core.installer

import com.kryon.launcher.core.model.KryonVersion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class AuthlibInjectorInstaller(
    private val runtimeDir: File,
    private val httpClient: OkHttpClient = defaultClient()
) {
    suspend fun ensureInstalled(): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            runtimeDir.mkdirs()
            val jarFile = File(runtimeDir, "authlib-injector.jar")
            if (jarFile.isFile && sha256Hex(jarFile).equals(EXPECTED_SHA256, ignoreCase = true)) {
                return@runCatching jarFile
            }

            val temp = File(runtimeDir, "authlib-injector.jar.tmp")
            var lastError: Throwable? = null
            try {
                for (url in DOWNLOAD_URLS) {
                    // Two attempts per source: a single transient reset must not burn the
                    // whole mirror chain on flaky mobile networks. SHA-256 is re-verified
                    // on every attempt, so retries can never accept a corrupt body.
                    repeat(2) { attemptIndex ->
                        val downloaded = runCatching {
                            val request = Request.Builder()
                                .url(url)
                                .header("User-Agent", KryonVersion.USER_AGENT)
                                .build()
                            httpClient.newCall(request).execute().use { response ->
                                if (!response.isSuccessful) {
                                    error("HTTP ${response.code} from $url (attempt ${attemptIndex + 1})")
                                }
                                val stream = response.body?.byteStream() ?: error("Empty response from $url")
                                temp.outputStream().use { out -> stream.copyTo(out) }
                            }
                            val actualSha256 = sha256Hex(temp)
                            if (!actualSha256.equals(EXPECTED_SHA256, ignoreCase = true)) {
                                error("SHA-256 mismatch for authlib-injector-$VERSION.jar (got $actualSha256)")
                            }
                        }
                        if (downloaded.isSuccess) {
                            if (jarFile.exists()) jarFile.delete()
                            if (!temp.renameTo(jarFile)) {
                                temp.copyTo(jarFile, overwrite = true)
                            }
                            return@runCatching jarFile
                        } else {
                            lastError = downloaded.exceptionOrNull()
                            if (temp.exists()) temp.delete()
                        }
                    }
                }
                throw lastError ?: IllegalStateException("Failed to download authlib-injector $VERSION")
            } finally {
                if (temp.exists()) temp.delete()
            }
        }
    }

    companion object {
        const val VERSION = "1.2.8"
        const val EXPECTED_SHA256 = "9c7f4343e6c82034958ffb48c14a2cb0c85928be7283103ce17da00c6d5a7b10"
        val DOWNLOAD_URLS = listOf(
            "https://github.com/yushijinhun/authlib-injector/releases/download/v$VERSION/authlib-injector-$VERSION.jar",
            "https://authlib-injector.yushi.moe/artifact/56/authlib-injector-$VERSION.jar"
        )

        fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
