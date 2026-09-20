package com.minimalist.launcher.focus

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.service.notification.Condition
import com.minimalist.launcher.MainActivity

/** Own rule only, on every supported OS (29+). Never saves/restores the global interruption filter. */
class FocusDnd(context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val conditionId = Uri.parse("condition://${context.packageName}/focus-session")
    private val configuration = ComponentName(context, MainActivity::class.java)
    private val rules = FocusDndRules(object : FocusDndRules.Backend {
        override fun hasAccess() = manager.isNotificationPolicyAccessGranted
        override fun ownedRules(): List<String> = manager.automaticZenRules
            .filterValues { it.conditionId == conditionId && it.configurationActivity == configuration }
            .keys.toList()

        override fun create(): String? = manager.addAutomaticZenRule(AutomaticZenRule(
            "Minimalist focus", null, configuration, conditionId, null,
            NotificationManager.INTERRUPTION_FILTER_PRIORITY, true
        ))

        override fun setActive(id: String, active: Boolean) {
            manager.setAutomaticZenRuleState(id, Condition(conditionId, "Focus session",
                if (active) Condition.STATE_TRUE else Condition.STATE_FALSE))
        }

        override fun remove(id: String) = manager.removeAutomaticZenRule(id)
    })

    fun hasAccess(): Boolean = manager.isNotificationPolicyAccessGranted
    fun enable(): Boolean = rules.enable()

    /** Removing our contribution leaves manual DND and all other rules untouched. */
    fun release() = rules.release()
}
