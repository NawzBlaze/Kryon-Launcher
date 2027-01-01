package com.kryon.launcher.core.telemetry

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Lightweight, non-blocking install & live-playing telemetry client for Kryon Admin.
 * Uses an anonymous per-install UUID stored in filesDir so both the main process
 * and the :game process report under the same installId.
 */
object KryonTelemetryClient {
    private const val ENDPOINT = "https://kryonlauncher.pages.dev/api/telemetry"
    private const val TOKEN = "kryon-reports-2026"
    private const val INSTALL_ID_FILE = "kryon_install_id.txt"

    private val lock = Any()
    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "kryon-telemetry").apply { isDaemon = true }
    }

    @Volatile
    private var cachedInstallId: String? = null

    @Volatile
    private var playingTicker: ScheduledFuture<*>? = null

    fun getOrCreateInstallId(context: Context): String {
        cachedInstallId?.let { return it }
        synchronized(lock) {
            cachedInstallId?.let { return it }
            val file = File(context.applicationContext.filesDir, INSTALL_ID_FILE)
            val existing = runCatching {
                if (file.isFile) file.readText().trim() else ""
            }.getOrDefault("")
            if (existing.isNotEmpty()) {
                cachedInstallId = existing
                return existing
            }
            val created = UUID.randomUUID().toString()
            runCatching { file.writeText(created) }
            cachedInstallId = created
            return created
        }
    }

    fun sendHeartbeatAsync(
        context: Context,
        event: String = "heartbeat",
        playing: Boolean = false,
        minecraftVersion: String = "",
        loader: String = "",
        renderer: String = ""
    ) {
        val appContext = context.applicationContext
        runCatching {
            scheduler.execute {
                postTelemetry(appContext, event, playing, minecraftVersion, loader, renderer, timeoutMs = 4000)
            }
        }
    }

    fun startPlayingHeartbeat(
        context: Context,
        minecraftVersion: String = "",
        loader: String = "",
        renderer: String = ""
    ) {
        val appContext = context.applicationContext
        synchronized(lock) {
            playingTicker?.cancel(false)
            playingTicker = scheduler.scheduleAtFixedRate(
                {
                    postTelemetry(appContext, "playing", true, minecraftVersion, loader, renderer, timeoutMs = 4000)
                },
                0L,
                60L,
                TimeUnit.SECONDS
            )
        }
    }

    fun stopPlayingHeartbeat(
        context: Context,
        waitBriefly: Boolean = false
    ) {
        val appContext = context.applicationContext
        synchronized(lock) {
            playingTicker?.cancel(false)
            playingTicker = null
        }
        val task = runCatching {
            scheduler.submit {
                postTelemetry(appContext, "exit", false, "", "", "", timeoutMs = 1200)
            }
        }.getOrNull()
        if (waitBriefly && task != null) {
            runCatching { task.get(1500, TimeUnit.MILLISECONDS) }
        }
    }

    private fun postTelemetry(
        context: Context,
        event: String,
        playing: Boolean,
        minecraftVersion: String,
        loader: String,
        renderer: String,
        timeoutMs: Int
    ) {
        runCatching {
            val installId = getOrCreateInstallId(context)
            val appVersion = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
            }.getOrDefault("")
            val totalRamMb = runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val memInfo = ActivityManager.MemoryInfo()
                am.getMemoryInfo(memInfo)
                (memInfo.totalMem / (1024L * 1024L)).toInt()
            }.getOrDefault(0)

            val payload = JSONObject().apply {
                put("installId", installId)
                put("event", event)
                put("playing", playing)
                put("appVersion", appVersion)
                put("device", JSONObject().apply {
                    put("model", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                    put("android", Build.VERSION.RELEASE ?: "")
                    put("ramMb", totalRamMb)
                })
                if (minecraftVersion.isNotEmpty() || loader.isNotEmpty() || renderer.isNotEmpty()) {
                    put("instance", JSONObject().apply {
                        put("minecraftVersion", minecraftVersion)
                        put("loader", loader)
                        put("renderer", renderer)
                    })
                }
            }

            val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("X-Report-Token", TOKEN)
                doOutput = true
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
                conn.responseCode
            } finally {
                conn.disconnect()
            }
        }
    }
}
