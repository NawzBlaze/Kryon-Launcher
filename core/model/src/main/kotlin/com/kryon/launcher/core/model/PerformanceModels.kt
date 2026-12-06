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
    POTATO("Minimal", "Lower memory use and render scale; GL4ES with a 45 FPS ceiling"),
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

/**
 * Snapshot of the hardware the launcher is running on, taken once per process.
 *
 * Every field carries a safe default so callers can construct a conservative placeholder
 * (e.g. `DeviceProfile()`) before the real profile has been measured - that keeps UI state
 * initializable without a profiler round-trip and avoids compile breaks like the no-arg call
 * in KryonViewModel.
 */
@Serializable
data class DeviceProfile(
    val deviceName: String = "Android Device",
    val totalRamMb: Int = 2048,
    val availableRamMb: Int = 1024,
    val cpuCores: Int = 4,
    val is64Bit: Boolean = true,
    val primaryAbi: String = "arm64-v8a",
    val androidApiLevel: Int = 26,
    val gpuVendor: GpuVendor = GpuVendor.UNKNOWN,
    val gpuRendererName: String = "unknown",
    /**
     * `ActivityManager.isLowRamDevice`: true on Android (Go edition) certified hardware.
     * Total RAM alone is not a reliable signal - Go devices can report 2-3 GB while still
     * being potato-grade - so this flag forces the Minimal tier regardless of the RAM number.
     */
    val isLowRamDevice: Boolean = false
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

/**
 * How a toggleable action (sneak / sprint) responds to input.
 *
 * - [HOLD]: the action is active only while the button is pressed (classic PC behaviour).
 * - [TOGGLE]: each tap flips the state on/off (MCPE-style, easier on small screens).
 * - [DOUBLE_TAP_FORWARD]: only valid for sprint; double-tapping the forward joystick/trigger
 *   activates sprint, matching vanilla Minecraft's double-tap-W mechanic.
 */
@Serializable
enum class ToggleMode {
    HOLD,
    TOGGLE,
    DOUBLE_TAP_FORWARD
}

/**
 * Full user-configurable touch control layout, persisted to `controls_layout.json`.
 *
 * Phase 3 (MCPE-parity) additions over the original config:
 * - [lookSensitivity]: multiplier applied to raw drag deltas in grabbed camera mode.
 *   Before this field existed, the look handler used raw `dx * (gameW/viewW)` with no
 *   multiplier, so sensitivity was fixed at 1.0x and users could not tune it.
 * - [invertY]: flips the vertical look axis for inverted-flight players.
 * - [joystickDeadzone]: the fraction of the pad radius below which input is ignored.
 *   Previously hard-coded to 0.25f in BedrockJoystickPad.updateFromPos.
 * - [dynamicJoystick]: when true, the joystick origin follows the first touch point in
 *   the left half of the screen (MCPE "floating joystick" behaviour) instead of being
 *   fixed at the configured offset.
 * - [autoJump]: MCPE-style auto-jump when the player walks into a 1-block obstacle.
 *   Sent to the game via the `autoJump` options.txt key by PotatoMinecraftOptionsTuner.
 * - [sneakMode] / [sprintMode]: per-action HOLD vs TOGGLE vs DOUBLE_TAP_FORWARD.
 *   Before this, sneak and sprint were toggle-only with no alternative.
 * - [hotbarOffsetX]: horizontal hotbar offset (was only vertical, hotbarOffsetY).
 * - [profileName]: optional label for the saved layout (for the upcoming profile preset
 *   save/load feature; defaults to "Default" so existing configs upgrade cleanly).
 *
 * Every new field carries a safe default that matches the pre-Phase-3 behaviour, so the
 * `ControlLayoutStore.load` JSON decoder upgrades existing `controls_layout.json` files
 * transparently with no migration step.
 */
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
    val hotbarOffsetY: Float = 0f,
    // --- Phase 3 MCPE-parity fields (safe defaults match pre-Phase-3 behaviour) ---
    /** Multiplier for look-drag deltas in grabbed camera mode. 1.0 = raw delta. */
    val lookSensitivity: Float = 1.0f,
    /** When true, vertical look is inverted (pull down = look up). */
    val invertY: Boolean = false,
    /** Fraction of the joystick radius below which input is ignored (0.0 - 0.5). */
    val joystickDeadzone: Float = 0.25f,
    /** When true, the joystick origin follows the first touch in the left half (MCPE floating). */
    val dynamicJoystick: Boolean = false,
    /** MCPE-style auto-jump on 1-block obstacles (written to options.txt as autoJump:true). */
    val autoJump: Boolean = false,
    /** How the sneak button behaves: hold, toggle, or double-tap-forward (sprint only). */
    val sneakMode: ToggleMode = ToggleMode.TOGGLE,
    /** How the sprint button behaves: hold, toggle, or double-tap-forward. */
    val sprintMode: ToggleMode = ToggleMode.TOGGLE,
    /** Horizontal hotbar offset in pixels (was only vertical before Phase 3). */
    val hotbarOffsetX: Float = 0f,
    /** Optional label for the saved layout, used by the profile preset save/load feature. */
    val profileName: String = "Default"
)
