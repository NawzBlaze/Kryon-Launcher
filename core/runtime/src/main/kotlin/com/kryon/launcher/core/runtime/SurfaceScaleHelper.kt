package com.kryon.launcher.core.runtime

import kotlin.math.roundToInt

data class ScaledSurfaceSize(
    val physicalWidth: Int,
    val physicalHeight: Int,
    val gameWidth: Int,
    val gameHeight: Int
)

object SurfaceScaleHelper {

    /**
     * Smallest buffer either sizing path will produce. Was 480×270: on a small
     * panel (854×480 landscape) that floor is 56 % of the width, so a deliberate
     * 30 % scale silently ran at 56 % — more than triple the pixels asked for —
     * on exactly the phones the low scales exist for. 256×144 is small enough
     * to never override any panel Kryon targets (30 % of 800 px is already
     * 240 px) while keeping the buffer a plausible GL viewport.
     */
    const val MIN_GAME_WIDTH = 256
    const val MIN_GAME_HEIGHT = 144

    fun computeScaledSize(
        physicalWidth: Int,
        physicalHeight: Int,
        scalePercent: Int
    ): ScaledSurfaceSize {
        val safePhysW = physicalWidth.coerceAtLeast(1)
        val safePhysH = physicalHeight.coerceAtLeast(1)
        val scale = scalePercent.coerceIn(25, 100) / 100f
        val minW = minOf(MIN_GAME_WIDTH, safePhysW)
        val minH = minOf(MIN_GAME_HEIGHT, safePhysH)
        val gameW = (safePhysW * scale).roundToInt().coerceIn(minW, safePhysW)
        val gameH = (safePhysH * scale).roundToInt().coerceIn(minH, safePhysH)
        return ScaledSurfaceSize(
            physicalWidth = safePhysW,
            physicalHeight = safePhysH,
            gameWidth = gameW,
            gameHeight = gameH
        )
    }

    /**
     * Kryon 1.0 — aspect-exact scaled size.
     *
     * [computeScaledSize] rounds width and height independently, which can
     * drift the buffer aspect by a pixel on odd display sizes (e.g. 2400×1080
     * at 55% → 1320×594 is exact, but 1919×1079 can land on a ratio the
     * game then stretches to fill the view). This variant derives the
     * height from the scaled width, so the buffer always matches the
     * physical panel's aspect within one pixel. Same floors/ceiling as
     * [computeScaledSize]; used on every dynamic-resolution resize so a
     * DRS step never subtly stretches the world.
     */
    fun computeScaledSizePreserveAspect(
        physicalWidth: Int,
        physicalHeight: Int,
        scalePercent: Int
    ): ScaledSurfaceSize {
        val safePhysW = physicalWidth.coerceAtLeast(1)
        val safePhysH = physicalHeight.coerceAtLeast(1)
        val scale = scalePercent.coerceIn(25, 100) / 100f
        val minW = minOf(MIN_GAME_WIDTH, safePhysW)
        val minH = minOf(MIN_GAME_HEIGHT, safePhysH)
        val gameW = (safePhysW * scale).roundToInt().coerceIn(minW, safePhysW)
        // Height from width: aspect preserved by construction.
        val gameH = (gameW.toFloat() * safePhysH / safePhysW).roundToInt()
            .coerceIn(minH, safePhysH)
        return ScaledSurfaceSize(
            physicalWidth = safePhysW,
            physicalHeight = safePhysH,
            gameWidth = gameW,
            gameHeight = gameH
        )
    }

    fun viewToGameCoords(
        viewX: Float,
        viewY: Float,
        viewWidth: Float,
        viewHeight: Float,
        gameWidth: Int,
        gameHeight: Int
    ): Pair<Float, Float> {
        if (viewWidth <= 0f || viewHeight <= 0f || gameWidth <= 0 || gameHeight <= 0) {
            return 0f to 0f
        }
        val gx = ((viewX / viewWidth) * gameWidth).coerceIn(0f, gameWidth.toFloat())
        val gy = ((viewY / viewHeight) * gameHeight).coerceIn(0f, gameHeight.toFloat())
        return gx to gy
    }
}
