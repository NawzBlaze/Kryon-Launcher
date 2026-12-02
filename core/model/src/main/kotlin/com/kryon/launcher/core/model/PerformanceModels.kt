package com.kryon.launcher.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class GpuVendor(val displayName: String) {
    ADRENO("Qualcomm Adreno"),
    MALI("ARM Mali"),
    POWERVR("Imagination PowerVR"),
    XCLIPSE("Samsung Xclipse"),
    UNKNOWN("Generic OpenGL ES")
}

@Serializable
enum class PerformanceTier(val displayName: String, val summary: String) {
    POTATO("Potato Mode", "Ultra-light settings for 2–3 GB RAM or older GPUs"),
    BALANCED("Balanced", "Smooth 60 FPS target for 4–6 GB RAM devices"),
    HIGH("High / Shaders", "High RAM & Vulkan/MobileGlues shader-ready profile")
}

@Serializable
enum class RendererBackend(val id: String, val displayName: String, val description: String) {
    AUTO("auto", "Auto (Smart Detect)", "Kryon picks the fastest & safest renderer for your GPU"),
    GL4ES("gl4es", "GL4ES (Potato Friendly)", "Lowest overhead OpenGL 2.1/3.x wrapper for weak GPUs & older MC"),
    MOBILE_GLUES("mobileglues", "MobileGlues (Sodium / Iris)", "Modern OpenGL on GLES 3.2; best for Sodium & Iris shaders"),
    ZINK_TURNIP("zink_turnip", "Zink + Turnip (Adreno Vulkan)", "Hardware Vulkan translation for Snapdragon Adreno GPUs"),
    ANGLE("angle", "ANGLE", "Vulkan-backed GLES translation for compatible drivers")
}

@Serializable
data class DeviceProfile(
    val totalRamMb: Int,
    val availableRamMb: Int,
    val cpuCores: Int,
    val primaryAbi: String,
    val androidApiLevel: Int,
    val gpuVendor: GpuVendor,
    val gpuRendererName: String
)

@Serializable
data class OptimizationPlan(
    val tier: PerformanceTier,
    val recommendedMaxMemoryMb: Int,
    val recommendedRenderer: RendererBackend,
    val resolutionScalePercent: Int,
    val enableReducedLauncherAnimations: Boolean,
    val jvmArgs: List<String>,
    val tips: List<String>
)

@Serializable
enum class ThemePreset(val displayName: String, val description: String) {
    CATPPUCCIN_MOCHA("Catppuccin Mocha", "Freesm signature warm dark palette"),
    CATPPUCCIN_LATTE("Catppuccin Latte", "Crisp, cozy light palette"),
    ROSE_PINE("Rosé Pine", "Soho minimalist dark rose & pine palette"),
    FLUENT_DARK("Fluent Dark", "Clean Windows-style neutral dark"),
    AMOLED_POTATO("AMOLED Potato Black", "Pure black + zero blur for max battery & speed")
}
