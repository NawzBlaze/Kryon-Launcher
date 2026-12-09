package com.kryon.launcher.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View

/**
 * Thin Android wrapper around vibration so every HUD control feels the same.
 * Kept in :app because it needs a View; the decision logic lives in the callers.
 */
object HudHaptics {

    /**
     * @param intensity 0..1 (already the user's configured strength)
     * @param longPulse true for a distinct, slightly longer pulse (e.g. crouch lock)
     */
    fun perform(view: View, intensity: Float, longPulse: Boolean = false) {
        val clamped = intensity.coerceIn(0f, 1f)
        if (clamped <= 0f) return
        val vibrator = view.context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (!vibrator.hasVibrator()) return

        val durationMs = if (longPulse) 45L else (10L + 14L * clamped).toLong()
        val amplitude = (255 * clamped).toInt().coerceIn(1, 255)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(durationMs)
        }
    }
}
