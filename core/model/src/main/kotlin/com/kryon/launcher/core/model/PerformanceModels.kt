package com.kryon.launcher.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class GpuVendor(val displayName: String) {
    ADRENO("Qualcomm Adreno"),
    MALI("ARM Mali"),
    POWERVR("Imagination PowerVR"),
    XCLIPSE("Samsung Xclipse"),
    UNKNOWN("Mobile GPU")
}

@Serializable
enum class PerformanceTier(val displayName: String, val summary: String) {
    POTATO("Minimal", "Lower memory use and render scale; GL4ES with a 30 FPS ceiling"),
    LOW("Low", "Reduced render scale, SerialGC, and a 60 FPS ceiling"),
    BALANCED("Balanced", "Standard render scale, G1GC, and a 60 FPS ceiling"),
    HIGH("High", "Higher memory and graphics settings with MobileGlues; 120 FPS ceiling")
}

@Serializable
enum class RendererBackend(val id: String, val displayName: String, val description: String) {
    AUTO("auto", "Auto (Smart Detect)", "Picks the fastest & safest renderer for your phone"),
    GL4ES("gl4es", "GL4ES (Potato Friendly)", "Lowest overhead OpenGL wrapper for weak GPUs & older MC"),
    MOBILE_GLUES("mobileglues", "MobileGlues (Sodium / Shaders)", "Modern OpenGL on GLES 3.2; best for Sodium & Iris shaders")
}

@Serializable
data class DeviceProfile(
    val deviceName: String = "Android Device",
    val totalRamMb: Int,
    val availableRamMb: Int,
    val cpuCores: Int,
    val is64Bit: Boolean = true,
    val primaryAbi: String,
    val androidApiLevel: Int,
    val gpuVendor: GpuVendor,
    val gpuRendererName: String,
    /**
     * Highest OpenGL ES major.minor the device reports, e.g. "3.2". Empty when it could not be
     * determined without creating a GL context (the profiler is deliberately context-free).
     *
     * Renderer selection depends on this: MobileGlues needs host GLES 3.0+, GL4ES needs 2.0+.
     * An unknown value is treated as "assume the minimum we ship for", never as "supports 3.2".
     */
    val glesVersion: String = "",
    /** Parsed major version of [glesVersion], or 0 when unknown. */
    val glesMajor: Int = 0,
    /** Parsed minor version of [glesVersion], or 0 when unknown. */
    val glesMinor: Int = 0
)

@Serializable
data class OptimizationPlan(
    val tier: PerformanceTier,
    val suggestedMcVersion: String,
    val recommendedMaxMemoryMb: Int,
    val recommendedRenderer: RendererBackend,
    val resolutionScalePercent: Int,
    val targetFpsCap: Int,
    val enableReducedLauncherAnimations: Boolean,
    val jvmArgs: List<String>,
    val tips: List<String>
)

@Serializable
enum class ThemePreset(val displayName: String, val description: String, val isLight: Boolean = false) {
    CATPPUCCIN_MOCHA("Obsidian Violet", "Kryon signature dark gaming palette"),
    CATPPUCCIN_LATTE("Daylight Crisp", "Clean light palette for bright outdoors", isLight = true),
    ROSE_PINE("Rosé Pine", "Minimalist dark rose & pine palette"),
    FLUENT_DARK("Fluent Dark", "Clean neutral dark"),
    AMOLED_POTATO("AMOLED Potato Black", "Pure black + zero blur for max battery & speed")
}

@Serializable
data class ControlLayoutConfig(
    val useJoystick: Boolean = true,
    val buttonScale: Float = 1.0f,
    val opacity: Float = 0.78f,
    val leftHanded: Boolean = false,
    val joystickOffsetX: Float = 0f,
    val joystickOffsetY: Float = 0f,
    val actionsOffsetX: Float = 0f,
    val actionsOffsetY: Float = 0f,
    val hotbarOffsetY: Float = 0f
)
