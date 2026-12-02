package com.kryon.launcher.core.installer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

class AuthlibInjectorInstaller(
    private val runtimeDir: File,
    private val httpClient: OkHttpClient = defaultClient()
) {
    suspend fun ensureInstalled(): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            runtimeDir.mkdirs()
            val jarFile = File(runtimeDir, "authlib-injector.jar")
            if (jarFile.exists() && jarFile.length() > 100_000L) {
                return@runCatching jarFile
            }
            val temp = File(runtimeDir, "authlib-injector.jar.tmp")
            val request = Request.Builder()
                .url(DOWNLOAD_URL)
                .header("User-Agent", "KryonLauncher/0.1.0")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("Failed to download authlib-injector (HTTP ${response.code})")
                val stream = response.body?.byteStream() ?: error("Empty authlib-injector response")
                temp.outputStream().use { out -> stream.copyTo(out) }
            }
            if (jarFile.exists()) jarFile.delete()
            if (!temp.renameTo(jarFile)) {
                temp.copyTo(jarFile, overwrite = true)
                temp.delete()
            }
            jarFile
        }
    }

    companion object {
        const val DOWNLOAD_URL =
            "https://github.com/yushijinhun/authlib-injector/releases/latest/download/authlib-injector.jar"

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
