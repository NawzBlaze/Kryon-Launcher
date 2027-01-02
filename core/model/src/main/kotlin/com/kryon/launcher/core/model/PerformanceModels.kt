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

/**
 * Performance tier selected for the device.
 *
 * [displayName] appears in instance cards, the tier picker and the top-bar subtitle;
 * [summary] is the helper text under it. Both are user-facing English, while the enum name
 * remains the stable persistence identifier.
 */
@Serializable
enum class PerformanceTier(val displayName: String, val summary: String) {
    POTATO("Potato", "Experimental maximum-throughput mode with significant quality loss; Low or Balanced is safer for most phones"),
    LOW("Low", "Reduced render scale; smooth on budget phones"),
    BALANCED("Balanced", "Standard graphics and memory; recommended for most phones"),
    HIGH("High graphics", "High graphics and memory; best on flagship phones, not an FPS guarantee")
}

/**
 * User-facing label for a profile's frame-rate cap. The legacy uncapped sentinel is 260;
 * it must not be presented as a promise of high FPS, especially on budget phones.
 */
fun performanceFpsCapLabel(targetFpsCap: Int): String =
    if (targetFpsCap >= 260) "No FPS cap" else "≤$targetFpsCap FPS"

@Serializable
enum class RendererBackend(val id: String, val displayName: String, val description: String) {
    AUTO("auto", "Auto (Smart Detect)", "Picks the fastest & safest renderer for your phone"),
    GL4ES("gl4es", "GL4ES (Potato Friendly)", "Lowest overhead OpenGL wrapper for weak GPUs & older MC"),
    MOBILE_GLUES("mobileglues", "MobileGlues (Sodium / Shaders)", "Modern OpenGL on GLES 3.2; best for Sodium & Iris shaders"),
    NG_GL4ES(
        "nggl4es",
        "NG-GL4ES (Mali / Modern MC)",
        "GL 3.1 reported over the GPU's native GLES 3.1 — built for Mali GPUs & current Minecraft"
    ),
    ZINK(
        "zink",
        "Kopper Zink (Vulkan)",
        "Desktop GL over Vulkan (Mesa) — fastest on Vulkan phones; experimental, pick manually"
    )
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
    val isLowRamDevice: Boolean = false,
    /**
     * P2 GPU probe: real GL_RENDERER from an offscreen EGL pbuffer context
     * (empty until the first successful probe). Kept separate from
     * [gpuRendererName] on purpose — that field holds the SoC hint the
     * entry-level matcher (ENTRY_SOC_TOKENS) is built on, and swapping it for
     * a GL string would strand the T6xx/Atoll-class tokens again.
     */
    val gpuGlRendererName: String = "",
    /**
     * GLES level from the probe as major*10+minor (32 = GLES 3.2); 0 = no
     * probe yet. Renderer routing uses it to keep MobileGlues (needs GLES
     * 3.1+) off stacks that cannot host it.
     */
    val gpuGlEsVersion: Int = 0,
    /**
     * Fastest refresh rate the panel offers at its current resolution
     * (60/90/120/144 Hz). Match display caps `maxFps` to this rate; Peak
     * uses it as the base for its render-ahead target.
     */
    val refreshRateHz: Int = 60
)

@Serializable
data class OptimizationPlan(
    val tier: PerformanceTier,
    val suggestedMcVersion: String,
    val recommendedMaxMemoryMb: Int,
    val recommendedRenderer: RendererBackend,
    val resolutionScalePercent: Int,
    /** Stored frame preference; 260 is the legacy no-numeric-cap sentinel. */
    val targetFpsCap: Int,
    val enableReducedLauncherAnimations: Boolean,
    val jvmArgs: List<String>,
    val tips: List<String>,
    /**
     * Lowest DRS floor for this device, from [SocTuningDatabase]; null keeps
     * the legacy rule (min(50, ceiling-10)). Weak GPUs get a deeper floor so
     * DRS has room below the classic 50% when terrain blows the budget.
     */
    val drsFloorPercent: Int? = null
)

/**
 * Theme presets selectable from Settings.
 *
 * The enum [name] is the persistence key (stored in SharedPreferences); the [displayName]
 * and [description] are UI-only and can be freely edited without a migration.
 *
 * Phase 4 copy cleanup:
 * - CATPPUCCIN_MOCHA retains its persistence key but now presents Kryon's own signature
 *   botanical palette. Existing saved preferences remain compatible.
 * - CATPPUCCIN_LATTE displayName changed from "Daylight Crisp" to "Catppuccin Latte".
 * - AMOLED_POTATO displayName changed from "AMOLED Potato Black" to "AMOLED Black" —
 *   the word "Potato" in a theme name was confusing (it is a performance tier, not a
 *   visual style) and the doubled "Black" was redundant.
 * - ROSE_PINE and FLUENT_DARK display names already matched their enum; unchanged.
 * - All descriptions rewritten as single, professional sentences.
 */
@Serializable
enum class ThemePreset(val displayName: String, val description: String, val isLight: Boolean = false) {
    // Order = the order the theme picker lists them, so the default comes first.
    AMOLED_POTATO(
        "AMOLED Black",
        "Pure black surfaces for OLED screens: true pixels-off black, emerald accents, best battery life"
    ),
    CATPPUCCIN_MOCHA("Kryon Signature", "Deep botanical neutrals with sage and warm amber accents"),
    ROSE_PINE("Rosé Pine", "Minimalist dark rose and pine palette"),
    FLUENT_DARK("Fluent Dark", "Neutral dark palette inspired by Microsoft Fluent"),
    CATPPUCCIN_LATTE("Catppuccin Latte", "Clean light palette for bright environments", isLight = true)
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
data class HudButtonSlot(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    // Matches the layout default so a slot the player never touched is as visible
    // as the rest of the HUD (0.78 vanished on bright terrain).
    val opacity: Float = 0.85f,
    /** Per-button size multiplier (1.0 = default), independent of the global [ControlLayoutConfig.buttonScale]. */
    val scale: Float = 1.0f,
    /** When false an optional button is hidden from the HUD (still selectable in Customize HUD). */
    val visible: Boolean = true
)

@Serializable
data class ControlLayoutConfig(
    val useJoystick: Boolean = true,
    val buttonScale: Float = 1.0f,
    // 0.85, not 0.78: on a bright world (desert, snow, nether lava) a 78% glass
    // button disappears into the scene, and a control the player cannot see is a
    // control they cannot find in a fight. Still translucent enough to see through.
    val opacity: Float = 0.85f,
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
    val profileName: String = "Default",
    /** Deprecated: kept for JSON backwards compatibility; native hotbar touch is always used. */
    val showHotbarWidget: Boolean = false,
    /**
     * One-time migration marker (v0.7.24): set while the retired PVP controls
     * preset was applied, so ControlLayoutStore.load can revert leftHanded and
     * the attack/place scales exactly once; the revert clears it. The legacy
     * `showPvpHud` key is no longer a field — old files drop it on decode.
     */
    val pvpPresetApplied: Boolean = false,
    /** When true, the in-game HUD shows a live FPS chip fed by the native frame counter. */
    val showFps: Boolean = false,
    /** GLFW key code fired by the extra "Key" HUD button (default 86 = V, Simple Voice Chat). */
    val customKeyCode: Int = 86,
    /** User-adjustable scale for the in-game soft keyboard (0.70..1.35). */
    val keyboardScale: Float = 1.0f,
    /** Shows clear micro-labels (ATK, USE, JMP, SNK, etc.) on HUD action buttons. */
    val showButtonLabels: Boolean = true,
    /**
     * When true, dragging in Customize HUD mode snaps positions to an 8 px grid.
     *
     * On by default: hand-dragged controls land a few pixels apart and the cluster
     * looks sloppy. Snapping makes a hand-built layout look placed instead of
     * dropped, and the 8 px grid is small enough to still nudge freely.
     */
    val snapToGrid: Boolean = true,
    /** Per-button individual position, size and opacity (0.10..1.0) for Customize HUD mode. */
    val buttonSlots: Map<String, HudButtonSlot> = emptyMap(),
    /**
     * Extra keyboard keys on the HUD: one button per key a mod needs, plus anything
     * the player added by hand (see [ExtraKeyBinding] and [ModKeyCatalog]).
     *
     * Empty for a vanilla profile: a phone that runs no mods never grows a keyboard.
     */
    val extraKeys: List<ExtraKeyBinding> = emptyList()
) {
    /** The HUD key button that presses [glfwKey], if one exists. */
    fun extraKeyFor(glfwKey: Int): ExtraKeyBinding? = extraKeys.firstOrNull { it.glfwKey == glfwKey }

    fun slotFor(id: String): HudButtonSlot = buttonSlots[id] ?: HudButtonSlot(
        opacity = opacity,
        // Offhand is a primary touch action, not a quick-menu-only shortcut. Voice
        // remains optional because it depends on an installed voice-chat mod.
        visible = id != "voice"
    )

    /**
     * One-tap layouts for Customize HUD → Presets.
     *
     * Every preset starts from the current layout and changes only the knobs it is
     * about, so a player who already dragged their buttons around keeps those
     * positions when they pick a size preset — the alternative (wholesale replace)
     * silently threw away their work, which is why the old "Minimal" pill felt
     * destructive.
     */
    enum class Preset(val label: String, val description: String) {
        COMPACT("Compact", "Smaller, quieter buttons — maximum view of the world"),
        STANDARD("Standard", "Balanced size and contrast for most phones"),
        LARGE("Large", "Bigger buttons for large hands, small screens or gloves"),
        LEFT_HANDED("Left-handed", "Movement on the right, actions on the left")
    }

    fun withPreset(preset: Preset): ControlLayoutConfig = when (preset) {
        Preset.COMPACT -> copy(
            buttonScale = 0.86f,
            opacity = 0.72f,
            showButtonLabels = false
        )
        Preset.STANDARD -> copy(
            buttonScale = 1.0f,
            opacity = 0.85f,
            showButtonLabels = true
        )
        Preset.LARGE -> copy(
            buttonScale = 1.18f,
            opacity = 0.92f,
            showButtonLabels = true
        )
        Preset.LEFT_HANDED -> copy(
            leftHanded = true,
            buttonScale = 1.0f,
            opacity = 0.85f,
            showButtonLabels = true
        )
    }
}
