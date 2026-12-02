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
    POTATO("Potato Mode", "2 GB / 32-bit safe: 30 FPS cap, 50% scale, GL4ES"),
    LOW("Low-End", "3 GB RAM: 60 FPS target, 75% scale, SerialGC"),
    BALANCED("Balanced", "4–6 GB RAM: 60 FPS target, 100% scale, MobileGlues"),
    HIGH("High / Shaders", "8 GB+ RAM: 120 FPS / Shader-ready MobileGlues")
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
    val gpuRendererName: String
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
