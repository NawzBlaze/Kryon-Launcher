package com.kryon.launcher.core.performance

import android.content.Context
import android.opengl.EGL14
import android.opengl.GLES20
import android.os.Build
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.regex.Pattern

/**
 * P2 — the GPU truth source (field brief backlog item).
 *
 * DeviceProfile's GPU signal so far is a SoC-string HINT (SOC_MODEL +
 * HARDWARE + BOARD): good enough for the curated entry-token matcher, but it
 * cannot answer the question renderer routing actually cares about — *which
 * GLES level can this stack really host?* This probe reads the real answer
 * once per device fingerprint:
 *
 *  - background thread only (never the UI thread);
 *  - one-shot offscreen EGL pbuffer context (1×1), read
 *    GL_VENDOR / GL_RENDERER / GL_VERSION, tear everything down;
 *  - soft2-second deadline — a driver that hangs here must never hang the
 *    launcher, the probe simply gives up and the SoC-hint path keeps working;
 *  - result cached in <filesDir>/gpu_probe.json with the device fingerprint;
 *    an OTA (fingerprint change) invalidates it and arms a re-probe.
 *
 * Failure is always silent-and-safe: no cache → DeviceProfile fields stay at
 * their defaults (gpuGlEsVersion = 0) → the P2 renderer gate stays inactive.
 */
object GpuProbe {

    data class Result(
        val vendor: String,
        val renderer: String,
        val glVersion: String,
        val esMajor: Int,
        val esMinor: Int,
        val timestampMs: Long,
        val fingerprint: String
    )

    private const val FILE_NAME = "gpu_probe.json"
    private const val PROBE_DEADLINE_MS = 2_000L
    private val probeArmed = AtomicBoolean(false)

    /**
     * Returns the fresh cached probe (fingerprint match) or null, and arms a
     * one-shot background re-probe when the cache is missing or stale.
     * Synchronous part is a small-file read (<1 ms) — safe on any thread.
     */
    fun obtain(context: Context): Result? {
        val appContext = context.applicationContext
        val cached = readCache(appContext)
        if (cached != null && cached.fingerprint == Build.FINGERPRINT) {
            return cached
        }
        if (probeArmed.compareAndSet(false, true)) {
            Thread({
                runCatching { probeAndStore(appContext) }
                    .onFailure { android.util.Log.d("KryonGpuProbe", "probe failed: ${it.message}") }
            }, "KryonGpuProbe").apply { isDaemon = true }.start()
        }
        return null
    }

    fun readCache(context: Context): Result? = runCatching {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) null else fromJson(file.readText())
    }.getOrNull()

    private fun probeAndStore(context: Context) {
        val startedAt = android.os.SystemClock.elapsedRealtime()
        var display: android.opengl.EGLDisplay? = null
        var surface: android.opengl.EGLSurface? = null
        var eglContext: android.opengl.EGLContext? = null
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == null || display == EGL14.EGL_NO_DISPLAY) return
            val versions = IntArray(2)
            if (!EGL14.eglInitialize(display, versions, 0, versions, 1)) return
            if (android.os.SystemClock.elapsedRealtime() - startedAt > PROBE_DEADLINE_MS) return

            val configAttribs = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0)) return
            if (numConfigs[0] <= 0 || configs[0] == null) return

            val pbufferAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], pbufferAttribs, 0)
            if (surface == null || surface == EGL14.EGL_NO_SURFACE) return

            // ES3 context where possible (that is the level MobileGlues needs
            // to prove); ES2 fallback still tells us the device's floor.
            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            if (eglContext == null || eglContext == EGL14.EGL_NO_CONTEXT) {
                val es2 = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
                eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, es2, 0)
            }
            if (eglContext == null || eglContext == EGL14.EGL_NO_CONTEXT) return
            if (!EGL14.eglMakeCurrent(display, surface, surface, eglContext)) return
            if (android.os.SystemClock.elapsedRealtime() - startedAt > PROBE_DEADLINE_MS) return

            val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty()
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
            val glVersion = GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
            if (renderer.isBlank()) return
            val (esMajor, esMinor) = parseEsVersion(glVersion) ?: return

            val result = Result(
                vendor = vendor,
                renderer = renderer,
                glVersion = glVersion,
                esMajor = esMajor,
                esMinor = esMinor,
                timestampMs = System.currentTimeMillis(),
                fingerprint = Build.FINGERPRINT
            )
            runCatching {
                val file = File(context.filesDir, FILE_NAME)
                file.writeText(toJson(result))
            }
        } finally {
            // Best-effort teardown; every step is individually guarded so a
            // half-initialized driver cannot turn cleanup into a crash.
            // Locals first: smart casts on captured vars inside the lambda
            // are not allowed for vars mutated earlier in the function.
            val d = display
            val c = eglContext
            val sf = surface
            runCatching {
                if (d != null && d != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(
                        d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
                    )
                    if (c != null && c != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(d, c)
                    if (sf != null && sf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(d, sf)
                    EGL14.eglReleaseThread()
                    EGL14.eglTerminate(d)
                }
            }
        }
    }

    /** "OpenGL ES 3.2 V@612" -> (3, 2); also matches the legacy "ES-CM 1.1" form. */
    internal fun parseEsVersion(glVersion: String): Pair<Int, Int>? {
        val m = Pattern.compile("OpenGL ES(?:-CM|-CL)? (\\d+)\\.(\\d+)").matcher(glVersion)
        if (!m.find()) return null
        val major = m.group(1).toIntOrNull() ?: return null
        val minor = m.group(2).toIntOrNull() ?: return null
        return major to minor
    }

    internal fun toJson(r: Result): String = buildString {
        append('{')
        append("\"vendor\":\"").append(escape(r.vendor)).append("\",")
        append("\"renderer\":\"").append(escape(r.renderer)).append("\",")
        append("\"glVersion\":\"").append(escape(r.glVersion)).append("\",")
        append("\"esMajor\":").append(r.esMajor).append(',')
        append("\"esMinor\":").append(r.esMinor).append(',')
        append("\"timestampMs\":").append(r.timestampMs).append(',')
        append("\"fingerprint\":\"").append(escape(r.fingerprint)).append('"')
        append('}')
    }

    internal fun fromJson(raw: String): Result? {
        val vendor = jsonString(raw, "vendor") ?: return null
        val renderer = jsonString(raw, "renderer") ?: return null
        val glVersion = jsonString(raw, "glVersion") ?: return null
        val esMajor = jsonInt(raw, "esMajor") ?: return null
        val esMinor = jsonInt(raw, "esMinor") ?: return null
        val timestampMs = jsonLong(raw, "timestampMs") ?: 0L
        val fingerprint = jsonString(raw, "fingerprint") ?: return null
        if (renderer.isBlank()) return null
        return Result(vendor, renderer, glVersion, esMajor, esMinor, timestampMs, fingerprint)
    }

    private fun jsonString(raw: String, key: String): String? {
        val m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(raw)
        if (!m.find()) return null
        return unescape(m.group(1))
    }

    private fun jsonInt(raw: String, key: String): Int? = jsonLong(raw, key)?.toInt()

    private fun jsonLong(raw: String, key: String): Long? {
        val m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*(-?\\d+)").matcher(raw)
        return if (m.find()) m.group(1).toLongOrNull() else null
    }

    internal fun escape(value: String): String = buildString(value.length) {
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
        }
    }

    private fun unescape(value: String): String = buildString(value.length) {
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '"' -> { append('"'); i += 2 }
                    '\\' -> { append('\\'); i += 2 }
                    'n' -> { append('\n'); i += 2 }
                    'r' -> { append('\r'); i += 2 }
                    't' -> { append('\t'); i += 2 }
                    'u' -> {
                        if (i + 5 < value.length + 1 && i + 6 <= value.length) {
                            val hex = value.substring(i + 2, i + 6)
                            hex.toIntOrNull(16)?.let { append(it.toChar()) }
                            i += 6
                        } else { append(c); i++ }
                    }
                    else -> { append(c); i++ }
                }
            } else {
                append(c); i++
            }
        }
    }
}
