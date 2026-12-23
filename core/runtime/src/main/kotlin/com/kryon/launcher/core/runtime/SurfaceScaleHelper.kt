package com.kryon.launcher.core.runtime

import kotlin.math.roundToInt

data class ScaledSurfaceSize(
    val physicalWidth: Int,
    val physicalHeight: Int,
    val gameWidth: Int,
    val gameHeight: Int
)

object SurfaceScaleHelper {

    fun computeScaledSize(
        physicalWidth: Int,
        physicalHeight: Int,
        scalePercent: Int
    ): ScaledSurfaceSize {
        val safePhysW = physicalWidth.coerceAtLeast(1)
        val safePhysH = physicalHeight.coerceAtLeast(1)
        // Floor 50 → 35 so the low-end shader profile (40% render scale) actually
        // reaches the surface; the manual slider still starts at 50.
        val scale = scalePercent.coerceIn(35, 100) / 100f
        // 480×270 (was 640×360): the old floor equals exactly 50% of a 720p
        // display, so it pinned any lower scale back up and silently cancelled
        // the low-end shader cut on the very phones it targets.
        val minW = minOf(480, safePhysW)
        val minH = minOf(270, safePhysH)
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
        val scale = scalePercent.coerceIn(35, 100) / 100f
        val minW = minOf(480, safePhysW)
        val minH = minOf(270, safePhysH)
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
