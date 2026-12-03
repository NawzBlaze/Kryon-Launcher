package com.kryon.launcher.core.performance

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.GpuVendor

/**
 * Fast, zero-EGL hardware profiler (< 1 ms) safe to run without stalling UI or creating GL contexts.
 */
object DeviceProfiler {

    fun inspect(context: Context): DeviceProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(512)
        val availableRamMb = (memInfo.availMem / (1024L * 1024L)).toInt().coerceAtLeast(256)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val is64Bit = Process.is64Bit()
        val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: if (is64Bit) "arm64-v8a" else "armeabi-v7a"

        val socHint = buildString {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                append(Build.SOC_MODEL).append(' ')
                append(Build.SOC_MANUFACTURER).append(' ')
            }
            append(Build.HARDWARE).append(' ').append(Build.BOARD)
        }.trim()

        val gpuVendor = detectGpuVendor(socHint)
        val deviceName = listOfNotNull(
            Build.MANUFACTURER?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() },
            Build.MODEL?.takeIf { it.isNotBlank() }
        ).joinToString(" ").ifBlank { "Android Device" }

        val gles = queryGlesVersion(context)

        return DeviceProfile(
            deviceName = deviceName,
            totalRamMb = totalRamMb,
            availableRamMb = availableRamMb,
            cpuCores = cpuCores,
            is64Bit = is64Bit,
            primaryAbi = primaryAbi,
            androidApiLevel = Build.VERSION.SDK_INT,
            gpuVendor = gpuVendor,
            gpuRendererName = socHint.ifBlank { primaryAbi },
            glesVersion = gles.first,
            glesMajor = gles.second,
            glesMinor = gles.third
        )
    }

    /**
     * Reads the OpenGL ES version the device advertises, without creating an EGL context.
     *
     * [ActivityManager.deviceConfigurationInfo.reqGlEsVersion] encodes the version as
     * `major << 16 | minor`, which is the documented way to do this off the GL thread. A GL
     * context is deliberately never created here: the profiler runs during ViewModel bootstrap.
     *
     * Returns (label, major, minor), or ("", 0, 0) when the value is unavailable. Callers must
     * treat 0 as "unknown", never as "supports the latest ES".
     */
    internal fun queryGlesVersion(context: Context): Triple<String, Int, Int> {
        val encoded = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.deviceConfigurationInfo.reqGlEsVersion
        }.getOrDefault(0)
        if (encoded <= 0) return Triple("", 0, 0)
        val major = encoded shr 16
        val minor = encoded and 0xffff
        return Triple("$major.$minor", major, minor)
    }

    internal fun detectGpuVendor(hint: String): GpuVendor {
        val normalized = hint.lowercase()
        return when {
            "qcom" in normalized || "qualcomm" in normalized || "adreno" in normalized || "sm" in normalized -> GpuVendor.ADRENO
            "mt" in normalized || "exynos" in normalized || "mali" in normalized || "kirin" in normalized || "unisoc" in normalized -> GpuVendor.MALI
            "powervr" in normalized || "ge8" in normalized || "img" in normalized -> GpuVendor.POWERVR
            "xclipse" in normalized || "s5e99" in normalized -> GpuVendor.XCLIPSE
            else -> GpuVendor.UNKNOWN
        }
    }
}
