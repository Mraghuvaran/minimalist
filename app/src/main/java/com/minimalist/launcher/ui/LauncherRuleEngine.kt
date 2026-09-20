package com.minimalist.launcher.ui

import androidx.compose.runtime.Immutable

@Immutable
data class ModesState(val bedtimeActive: Boolean = false, val workActive: Boolean = false)

object LauncherRuleEngine {
    /** True when [hour] falls in [start]..[end], correctly wrapping past midnight. */
    fun isQuietHour(hour: Int, start: Int, end: Int): Boolean =
        if (start == end) false
        else if (start < end) hour in start until end
        else hour >= start || hour < end

    fun hourOfDay(millis: Long): Int =
        java.util.Calendar.getInstance().apply { timeInMillis = millis }
            .get(java.util.Calendar.HOUR_OF_DAY)

    fun isVisibleInLauncher(
        app: DisplayApp,
        showHidden: Boolean,
        bedtimeActive: Boolean,
        workActive: Boolean,
        workHide: Set<String>
    ): Boolean = (showHidden || !app.isHidden) &&
        (!bedtimeActive || app.isFavorite) &&
        (!workActive || app.info.packageName !in workHide)

    fun filterSuggestions(
        apps: List<DisplayApp>,
        enabled: Boolean,
        bedtimeActive: Boolean,
        workActive: Boolean,
        workHide: Set<String>
    ): List<DisplayApp> = if (!enabled) emptyList() else apps
        .filter { isVisibleInLauncher(it, false, bedtimeActive, workActive, workHide) }
        .distinctBy { it.info.packageName }.take(4).sortedBy { it.lowerDisplay }
}

internal fun visibleInLauncher(
    app: DisplayApp,
    showHidden: Boolean,
    bedtimeActive: Boolean,
    workActive: Boolean,
    workHide: Set<String>
): Boolean = LauncherRuleEngine.isVisibleInLauncher(app, showHidden, bedtimeActive, workActive, workHide)

internal fun visibleSuggestions(
    apps: List<DisplayApp>,
    enabled: Boolean,
    bedtimeActive: Boolean,
    workActive: Boolean,
    workHide: Set<String>
): List<DisplayApp> = LauncherRuleEngine.filterSuggestions(apps, enabled, bedtimeActive, workActive, workHide)

fun isQuietHour(hour: Int, start: Int, end: Int): Boolean = LauncherRuleEngine.isQuietHour(hour, start, end)
