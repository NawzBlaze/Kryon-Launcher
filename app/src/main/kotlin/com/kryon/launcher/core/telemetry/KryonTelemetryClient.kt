package com.kryon.launcher.core.telemetry

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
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
    private const val PREFS_NAME = "kryon_prefs"
    private const val USAGE_TELEMETRY_KEY = "usage_telemetry_enabled"

    private val lock = Any()
    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "kryon-telemetry").apply { isDaemon = true }
    }

    @Volatile
    private var cachedInstallId: String? = null

    @Volatile
    private var playingTicker: ScheduledFuture<*>? = null

    @Volatile
    private var sessionStartElapsedMs: Long = 0L

    fun isUsageTelemetryEnabled(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(USAGE_TELEMETRY_KEY, true)

    fun setUsageTelemetryEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(USAGE_TELEMETRY_KEY, enabled)
            .apply()
    }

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
                Unit
            }
        }
    }

    fun sendPerformanceSnapshotAsync(
        context: Context,
        performance: JSONObject,
        minecraftVersion: String = "",
        loader: String = "",
        renderer: String = ""
    ) {
        val appContext = context.applicationContext
        runCatching {
            scheduler.execute {
                sendPerformanceSnapshot(
                    context = appContext,
                    performance = performance,
                    minecraftVersion = minecraftVersion,
                    loader = loader,
                    renderer = renderer
                )
                Unit
            }
        }
    }

    /** Send on the caller's thread and report whether the server acknowledged the snapshot. */
    fun sendPerformanceSnapshot(
        context: Context,
        performance: JSONObject,
        minecraftVersion: String = "",
        loader: String = "",
        renderer: String = ""
    ): Boolean = postTelemetry(
        context = context.applicationContext,
        event = "performance",
        playing = false,
        minecraftVersion = minecraftVersion,
        loader = loader,
        renderer = renderer,
        performance = performance,
        timeoutMs = 5000
    )

    fun startPlayingHeartbeat(
        context: Context,
        minecraftVersion: String = "",
        loader: String = "",
        renderer: String = ""
    ) {
        val appContext = context.applicationContext
        synchronized(lock) {
            playingTicker?.cancel(false)
            sessionStartElapsedMs = SystemClock.elapsedRealtime()
            playingTicker = scheduler.scheduleAtFixedRate(
                {
                    val elapsedSec = ((SystemClock.elapsedRealtime() - sessionStartElapsedMs) / 1000L)
                        .toInt()
                        .coerceAtLeast(0)
                    postTelemetry(
                        context = appContext,
                        event = "playing",
                        playing = true,
                        minecraftVersion = minecraftVersion,
                        loader = loader,
                        renderer = renderer,
                        sessionSeconds = elapsedSec,
                        timeoutMs = 4000
                    )
                    Unit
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
        val finalElapsedSec: Int
        synchronized(lock) {
            playingTicker?.cancel(false)
            playingTicker = null
            finalElapsedSec = if (sessionStartElapsedMs > 0L) {
                ((SystemClock.elapsedRealtime() - sessionStartElapsedMs) / 1000L)
                    .toInt()
                    .coerceAtLeast(0)
            } else 0
            sessionStartElapsedMs = 0L
        }
        val task = runCatching {
            scheduler.submit {
                postTelemetry(
                    context = appContext,
                    event = "exit",
                    playing = false,
                    minecraftVersion = "",
                    loader = "",
                    renderer = "",
                    sessionSeconds = finalElapsedSec,
                    timeoutMs = 1200
                )
                Unit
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
        performance: JSONObject? = null,
        sessionSeconds: Int = 0,
        timeoutMs: Int
    ): Boolean {
        if (event != "performance" && !isUsageTelemetryEnabled(context)) return false
        return runCatching {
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
                if (event != "performance") {
                    put("playing", playing)
                }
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
                if (performance != null) {
                    put("performance", performance)
                }
                if (sessionSeconds > 0) {
                    put("sessionSeconds", sessionSeconds)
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
            val responseCode = try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
                conn.responseCode
            } finally {
                conn.disconnect()
            }
            responseCode in 200..299
        }.getOrDefault(false)
    }
}
