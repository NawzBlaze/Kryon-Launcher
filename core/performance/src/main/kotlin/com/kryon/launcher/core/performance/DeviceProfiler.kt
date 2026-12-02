package com.kryon.launcher.core.performance

import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Build
import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.GpuVendor

object DeviceProfiler {

    fun inspect(context: Context): DeviceProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(512)
        val availableRamMb = (memInfo.availMem / (1024L * 1024L)).toInt().coerceAtLeast(256)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        val rendererName = queryGlesRenderer().ifBlank { Build.HARDWARE ?: "Unknown GLES" }
        val gpuVendor = detectGpuVendor(rendererName)

        return DeviceProfile(
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            cpuCores = cpuCores,
            primaryAbi = primaryAbi,
            androidApiLevel = Build.VERSION.SDK_INT,
            gpuVendor = gpuVendor,
            gpuRendererName = rendererName
        )
    }

    internal fun detectGpuVendor(rendererName: String): GpuVendor {
        val normalized = rendererName.lowercase()
        return when {
            "adreno" in normalized || "qualcomm" in normalized -> GpuVendor.ADRENO
            "mali" in normalized || "arm" in normalized -> GpuVendor.MALI
            "powervr" in normalized || "imagination" in normalized -> GpuVendor.POWERVR
            "xclipse" in normalized || "amd" in normalized -> GpuVendor.XCLIPSE
            else -> GpuVendor.UNKNOWN
        }
    }

    private fun queryGlesRenderer(): String {
        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var context: EGLContext = EGL14.EGL_NO_CONTEXT
        var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        return try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return ""
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return ""

            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
                return ""
            }
            val config = configs[0] ?: return ""

            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            val surfaceAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(display, config, surfaceAttribs, 0)

            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return ""
            GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
        } catch (_: Throwable) {
            ""
        } finally {
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                EGL14.eglTerminate(display)
            }
        }
    }
}
