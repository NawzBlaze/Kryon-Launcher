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
        val scale = scalePercent.coerceIn(50, 100) / 100f
        val minW = minOf(640, safePhysW)
        val minH = minOf(360, safePhysH)
        val gameW = (safePhysW * scale).roundToInt().coerceIn(minW, safePhysW)
        val gameH = (safePhysH * scale).roundToInt().coerceIn(minH, safePhysH)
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
