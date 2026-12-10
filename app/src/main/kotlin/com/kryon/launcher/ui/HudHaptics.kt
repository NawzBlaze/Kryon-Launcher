package com.kryon.launcher.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View
import androidx.core.content.ContextCompat
import com.kryon.launcher.core.model.HapticPolicy
import com.kryon.launcher.core.model.HapticSink

/**
 * Android implementation of the HUD haptic policy.
 *
 * A SecurityException from VibratorManagerService (missing VIBRATE permission) must never
 * crash a button press, so the permission is checked explicitly AND every platform call is
 * wrapped in runCatching. The pure throttling/safety logic lives in [HapticPolicy].
 */
object HudHaptics {

    private var cachedPolicy: HapticPolicy? = null

    /**
     * @param key identifies the button so repeated presses are throttled per control.
     * @param intensity 0..1 (already the user's configured strength)
     * @param longPulse true for a distinct, slightly longer pulse (e.g. crouch lock)
     */
    fun perform(view: View, key: String, intensity: Float, longPulse: Boolean = false) {
        runCatching {
            if (ContextCompat.checkSelfPermission(view.context, Manifest.permission.VIBRATE) !=
                PackageManager.PERMISSION_GRANTED
            ) return
            val policy = cachedPolicy ?: HapticPolicy(object : HapticSink {
                override fun vibrate(durationMs: Long, amplitude: Int) {
                    val vibrator = view.context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                        ?: return
                    if (!vibrator.hasVibrator()) return
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
                        } else {
                            @Suppress("DEPRECATION")
                            vibrator.vibrate(durationMs)
                        }
                    }
                }
            }).also { cachedPolicy = it }
            policy.perform(key, intensity, longPulse)
        }
    }
}
