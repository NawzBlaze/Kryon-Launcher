package com.kryon.launcher.core.model

/**
 * Read-time clamping for persisted HUD settings.
 *
 * The slider range changed in HOTFIX-1 (100 -> 60..115%) but old layouts can still carry
 * values from the previous range. Clamping on READ (and writing back once) guarantees no
 * control ever inherits a 124% size or a near-invisible opacity just because it was saved
 * by an older build.
 */
object HudLayoutClamp {
    const val MIN_SCALE = 0.60f
    const val MAX_SCALE = 1.15f
    const val MIN_OPACITY = 0.10f
    const val MAX_OPACITY = 1.0f
    const val MIN_SLOT_SCALE = 0.50f
    const val MAX_SLOT_SCALE = 1.60f

    fun slot(slot: HudButtonSlot): HudButtonSlot {
        val clamped = slot.copy(
            opacity = slot.opacity.coerceIn(MIN_OPACITY, MAX_OPACITY),
            scale = slot.scale.coerceIn(MIN_SLOT_SCALE, MAX_SLOT_SCALE)
        )
        return clamped
    }

    /** Returns the clamped config and whether anything actually changed. */
    fun clamp(config: ControlLayoutConfig): Pair<ControlLayoutConfig, Boolean> {
        val clamped = config.copy(
            buttonScale = config.buttonScale.coerceIn(MIN_SCALE, MAX_SCALE),
            opacity = config.opacity.coerceIn(MIN_OPACITY, MAX_OPACITY),
            buttonSlots = config.buttonSlots.mapValues { (_, slot) -> slot(slot) }
        )
        return clamped to (clamped != config)
    }
}
