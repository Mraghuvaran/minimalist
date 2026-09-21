package com.minimalist.launcher.ui

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * One place for all touch feedback. Callers pass [LocalView.current] and the
 * user's toggle; everything is best-effort (never throws, never blocks).
 *
 * On API 29+ (our minSdk) we use the system's predefined vibration effects —
 * the same crisp ticks/clicks first-party apps use — and fall back to
 * [View.performHapticFeedback] on anything odd. Effects ride the haptic
 * channel ([AudioAttributes.USAGE_ASSISTANCE_SONIFICATION]) so they feel
 * right even when media is loud.
 *
 * Conventions:
 * - tap: launching apps, dialog options, keyboard-enter actions.
 * - longPress: opening the app-actions dialog.
 * - confirm: PIN accepted, focus started, settings saved.
 * - reject: PIN wrong, disabled/blocked action.
 */
object Haptics {

    private val hapticAudioAttrs: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    fun tap(view: View?, enabled: Boolean) =
        perform(view, enabled, VibrationEffect.EFFECT_TICK, HapticFeedbackConstants.VIRTUAL_KEY)

    fun longPress(view: View?, enabled: Boolean) =
        perform(view, enabled, VibrationEffect.EFFECT_HEAVY_CLICK, HapticFeedbackConstants.LONG_PRESS)

    fun confirm(view: View?, enabled: Boolean) =
        perform(
            view, enabled,
            VibrationEffect.EFFECT_DOUBLE_CLICK, HapticFeedbackConstants.CONFIRM
        )

    fun reject(view: View?, enabled: Boolean) =
        perform(
            view, enabled,
            VibrationEffect.EFFECT_HEAVY_CLICK, HapticFeedbackConstants.REJECT
        )

    fun tick(view: View?, enabled: Boolean) =
        perform(view, enabled, VibrationEffect.EFFECT_TICK, HapticFeedbackConstants.CLOCK_TICK)

    private fun perform(view: View?, enabled: Boolean, predefined: Int, fallbackConstant: Int) {
        if (!enabled || view == null) return
        if (vibratePredefined(view.context, predefined)) return
        try {
            view.performHapticFeedback(fallbackConstant)
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    /** @return true if a predefined effect played. */
    private fun vibratePredefined(context: Context, predefined: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        try {
            val vibrator = systemVibrator(context) ?: return false
            try {
                if (!vibrator.hasVibrator()) return false
            } catch (_: Exception) {
                return false
            } catch (_: Error) {
                return false
            }
            val effect = try {
                VibrationEffect.createPredefined(predefined)
            } catch (_: Exception) {
                return false
            } catch (_: Error) {
                return false
            }
            try {
                vibrator.vibrate(effect, hapticAudioAttrs)
                return true
            } catch (_: Exception) {
                return false
            } catch (_: Error) {
                return false
            }
        } catch (_: Exception) {
            return false
        } catch (_: Error) {
            return false
        }
    }

    private fun systemVibrator(context: Context): Vibrator? {
        try {
            val appContext = try {
                context.applicationContext
            } catch (_: Exception) {
                null
            } catch (_: Error) {
                null
            } ?: return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)
                        as? VibratorManager
                    val default = manager?.defaultVibrator
                    if (default != null) return default
                } catch (_: Exception) {
                } catch (_: Error) {
                }
            }
            @Suppress("DEPRECATION")
            return appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } catch (_: Exception) {
            return null
        } catch (_: Error) {
            return null
        }
    }
}
