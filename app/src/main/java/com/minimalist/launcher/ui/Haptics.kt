package com.minimalist.launcher.ui

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * One place for all touch feedback. Callers pass [LocalView.current] and the
 * user's toggle; everything is best-effort (never throws, never blocks).
 *
 * Conventions:
 * - tap: launching apps, dialog options, keyboard-enter actions.
 * - longPress: opening the app-actions dialog.
 * - confirm: PIN accepted, focus started, settings saved.
 * - reject: PIN wrong, disabled/blocked action.
 */
object Haptics {

    fun tap(view: View?, enabled: Boolean) =
        perform(view, enabled, HapticFeedbackConstants.VIRTUAL_KEY)

    fun longPress(view: View?, enabled: Boolean) =
        perform(view, enabled, HapticFeedbackConstants.LONG_PRESS)

    fun confirm(view: View?, enabled: Boolean) =
        perform(view, enabled, HapticFeedbackConstants.CONFIRM)

    fun reject(view: View?, enabled: Boolean) =
        perform(view, enabled, HapticFeedbackConstants.REJECT)

    fun tick(view: View?, enabled: Boolean) =
        perform(view, enabled, HapticFeedbackConstants.CLOCK_TICK)

    private fun perform(view: View?, enabled: Boolean, constant: Int) {
        if (!enabled || view == null) return
        try {
            view.performHapticFeedback(constant)
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }
}
