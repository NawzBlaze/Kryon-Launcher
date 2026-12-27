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
        // Android (Go edition) certification is a stronger potato signal than the RAM number:
        // Go hardware ships trimmed system services and survives with less free memory.
        val isLowRamDevice = activityManager.isLowRamDevice

        val socHint = buildString {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                append(Build.SOC_MODEL).append(' ')
                append(Build.SOC_MANUFACTURER).append(' ')
            }
            append(Build.HARDWARE).append(' ').append(Build.BOARD)
        }.trim()

        // P2 GPU probe: prefer the real GL strings when a fresh probe cache
        // exists (and schedule the one-shot background probe otherwise). The
        // SoC hint stays the primary signal for ENTRY_SOC_TOKENS — the probe
        // only ADDS vendor/renderer truth on top of it.
        val probe = GpuProbe.obtain(context)
        val combinedHint = if (probe != null) {
            "$socHint ${probe.vendor} ${probe.renderer}"
        } else {
            socHint
        }

        // Fastest refresh the panel offers at its current resolution: the
        // FPS pacing target. Fall back to the current mode, then 60.
        val refreshRateHz = runCatching {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display
            } else {
                @Suppress("DEPRECATION") (context.getSystemService(Context.WINDOW_SERVICE) as? android.view.WindowManager)?.defaultDisplay
            }
            val current = display?.mode
            // Same-resolution modes first (they need no pixel-path change), then every
            // mode the panel lists: many phones run 60 Hz at the native resolution and
            // 120 Hz at a slightly smaller one, and filtering to the current resolution
            // alone reported 60 on a 120 Hz screen. Reporting the *panel's* peak is what
            // the frame cap is built on, so the largest number wins.
            val modes = display?.supportedModes?.toList().orEmpty()
            val sameRes = modes
                .filter { it.physicalWidth == current?.physicalWidth && it.physicalHeight == current?.physicalHeight }
                .maxOfOrNull { it.refreshRate }
            val anyMode = modes.maxOfOrNull { it.refreshRate }
            listOfNotNull(sameRes, anyMode, current?.refreshRate, 60f)
                .max()
                .toInt()
                .coerceIn(30, 240)
        }.getOrDefault(60)

        val gpuVendor = detectGpuVendor(combinedHint)
        val deviceName = listOfNotNull(
            Build.MANUFACTURER?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() },
            Build.MODEL?.takeIf { it.isNotBlank() }
        ).joinToString(" ").ifBlank { "Android Device" }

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
            gpuGlRendererName = probe?.renderer.orEmpty(),
            gpuGlEsVersion = probe?.let { it.esMajor * 10 + it.esMinor } ?: 0,
            isLowRamDevice = isLowRamDevice,
            refreshRateHz = refreshRateHz
        )
    }

    // Qualcomm reference boards: "msm8953", "sdm660", "sm6150", "sm8150"... The bare "sm"
    // substring used previously matches far too many unrelated board strings, so it is replaced
    // with a word-boundary-anchored pattern for the sm4xx-sm9xx Snapdragon families.
    private val SNAPDRAGON_BOARD = Regex("\\bsm[4-9]\\d{2}")

    internal fun detectGpuVendor(hint: String): GpuVendor {
        val normalized = hint.lowercase()
        return when {
            // Samsung Xclipse first: its SoC ids ("s5e9925") also carry Exynos tokens below.
            "xclipse" in normalized || "s5e99" in normalized -> GpuVendor.XCLIPSE
            "adreno" in normalized || "qcom" in normalized || "qualcomm" in normalized ||
                "snapdragon" in normalized || "msm" in normalized || "sdm" in normalized ||
                SNAPDRAGON_BOARD.containsMatchIn(normalized) -> GpuVendor.ADRENO
            "powervr" in normalized || "ge8" in normalized || "img" in normalized || "rogue" in normalized -> GpuVendor.POWERVR
            "mali" in normalized || "exynos" in normalized || "universal" in normalized || "kirin" in normalized ||
                "mediatek" in normalized || "mt6" in normalized || "mt8" in normalized ||
                "unisoc" in normalized || "ums" in normalized || "spreadtrum" in normalized ||
                // Google Tensor SoCs use Mali-G710/G720 GPUs; their board ids are
                // "gs101"-style, which no other pattern here matches.
                "tensor" in normalized || Regex("\\bgs\\d{3}").containsMatchIn(normalized) -> GpuVendor.MALI
            else -> GpuVendor.UNKNOWN
        }
    }
}
