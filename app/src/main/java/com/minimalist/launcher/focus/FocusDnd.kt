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
    // Odd devices can lack the service entirely (rule 5): every use is null-safe.
    private val manager: NotificationManager? = try {
        context.getSystemService(NotificationManager::class.java)
    } catch (_: Exception) {
        null
    } catch (_: Error) {
        null
    }
    private val conditionId = Uri.parse("condition://${context.packageName}/focus-session")
    private val configuration = ComponentName(context, MainActivity::class.java)
    private val rules = FocusDndRules(object : FocusDndRules.Backend {
        override fun hasAccess() = manager?.isNotificationPolicyAccessGranted ?: false
        override fun ownedRules(): List<String> = try {
            manager?.automaticZenRules
                ?.filterValues { it.conditionId == conditionId && it.configurationActivity == configuration }
                ?.keys?.toList() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        } catch (_: Error) {
            emptyList()
        }

        override fun create(): String? = try {
            manager?.addAutomaticZenRule(AutomaticZenRule(
                "Minimalist focus", null, configuration, conditionId, null,
                NotificationManager.INTERRUPTION_FILTER_PRIORITY, true
            ))
        } catch (_: Exception) {
            null
        } catch (_: Error) {
            null
        }

        override fun setActive(id: String, active: Boolean) {
            try {
                manager?.setAutomaticZenRuleState(id, Condition(conditionId, "Focus session",
                    if (active) Condition.STATE_TRUE else Condition.STATE_FALSE))
            } catch (_: Exception) {
            } catch (_: Error) {
            }
        }

        override fun remove(id: String): Boolean = try {
            manager?.removeAutomaticZenRule(id) ?: false
        } catch (_: Exception) {
            false
        } catch (_: Error) {
            false
        }
    })

    fun hasAccess(): Boolean = try {
        manager?.isNotificationPolicyAccessGranted ?: false
    } catch (_: Exception) {
        false
    } catch (_: Error) {
        false
    }

    fun enable(): Boolean = rules.enable()

    /** Removing our contribution leaves manual DND and all other rules untouched. */
    fun release() = rules.release()
}
