package com.kryon.launcher.core.performance

/**
 * The one dial that buys the most frames on a genuinely weak phone.
 *
 * Field ask 2026-12: *"Realme C1 jaise potato mobiles mein bhi 60 FPS mein chale"*. A
 * Snapdragon 450 / 2 GB class device is not going to hold 60 FPS at a normal view distance
 * through a GL translation layer — but the frame rate on that class is dominated by exactly
 * two numbers, and both are the player's to change:
 *
 *  - **render scale** (the pixels the GPU fills), and
 *  - **render distance** (the chunks it draws and the CPU builds).
 *
 * At 50% scale a 720p panel already renders 360p; 30% renders 480×216 — the lowest
 * surface the launcher allows, and (1.3.18) the one whose GUI-1 window also lands
 * on the 420-unit comfort target, so max-speed mode gets the *largest* inventory
 * as a side effect. 2 chunks is a fraction of the geometry of 4. Together those
 * are the difference between a slideshow and something that moves, and they cost
 * nothing but view.
 *
 * This object owns the numbers so the preset in Settings, the diagnosis nudge and the tests
 * all agree — and so they can be changed in one place after a device report.
 *
 * Deliberately *not* here: the FPS cap. The cap stays the panel rate (or the player's own
 * choice); this preset reduces the work, never the ceiling, so it can't hide headroom.
 */
object SpeedPreset {

    /** Scale for a device with room to spare (3 GB+): the launcher floor (1.3.18). */
    const val SCALE_PERCENT = 30

    /** Scale for a 2 GB device: also the floor — there is nothing cheaper that still hosts GUI 1. */
    const val SCALE_PERCENT_TINY_RAM = 30

    /** Chunks. Minecraft rejects anything below 2. */
    const val RENDER_DISTANCE = 2

    /** What the preset writes. */
    data class Values(val scalePercent: Int, val renderDistance: Int) {
        /** How much smaller the rendered frame is than the profile's previous one. */
        fun relativeScale(previousPercent: Int): Float =
            if (previousPercent <= 0) 1f else scalePercent.toFloat() / previousPercent
    }

    /**
     * The preset for this device.
     *
     * @param totalRamMb device RAM when known; a 2 GB phone gets the flattest scale that
     *   still renders a recognisable world.
     */
    fun maxSpeed(totalRamMb: Int = 0): Values {
        val scale = if (totalRamMb in 1..2500) SCALE_PERCENT_TINY_RAM else SCALE_PERCENT
        return Values(scalePercent = scale.coerceIn(MIN_SCALE, 100), renderDistance = RENDER_DISTANCE)
    }

    /** Whether a profile is already at (or below) the preset — the UI then has nothing to offer. */
    fun isAlreadyMaxSpeed(scalePercent: Int, renderDistance: Int, totalRamMb: Int = 0): Boolean {
        val target = maxSpeed(totalRamMb)
        return scalePercent <= target.scalePercent && renderDistance <= target.renderDistance
    }

    /** Sharp preset: render distance for the CPU-bound trade. */
    const val SHARP_RENDER_DISTANCE = 3

    /** Sharp never offers a scale below this — the point is pixels UP. */
    const val SHARP_MIN_SCALE = 55

    /** ...and never above this — past here fill-rate becomes the wall again. */
    const val SHARP_MAX_SCALE = 70

    /**
     * The "sharp" trade for CPU-bound phones (1.3.21): the opposite lever
     * from [maxSpeed]. Where the CPU is the wall (chunk meshing through a GL
     * translator), pixels are comparatively cheap and chunks are expensive —
     * so the preset *raises* render scale for a sharper image and pays for
     * it with render distance 3. A scale already at or above
     * [SHARP_MAX_SCALE] is kept as-is: lowering the player's own scale is
     * never this preset's job, and the ladder (BottleneckClassifier) makes
     * the same trade automatically once it has measured evidence.
     */
    fun sharp(currentScalePercent: Int): Values {
        val target = if (currentScalePercent >= SHARP_MAX_SCALE) {
            currentScalePercent
        } else {
            (currentScalePercent + 15).coerceAtLeast(SHARP_MIN_SCALE)
                .coerceAtMost(SHARP_MAX_SCALE)
        }
        return Values(
            scalePercent = target.coerceIn(MIN_SCALE, 100),
            renderDistance = SHARP_RENDER_DISTANCE
        )
    }

    /** Whether a profile already has the sharp trade (scale up, distance down). */
    fun isAlreadySharp(scalePercent: Int, renderDistance: Int): Boolean =
        scalePercent >= SHARP_MIN_SCALE && renderDistance <= SHARP_RENDER_DISTANCE

    // The launcher-wide scale floor (1.3.18 unified it at 30: storage clamp,
    // slider, GUI plan, ladder). This private floor sat at 35 and silently
    // clamped both preset constants back to 35% — docs said 30%, the preset
    // shipped 35% (caught by CI after #154, fixed in its follow-up).
    private const val MIN_SCALE = 30
}
