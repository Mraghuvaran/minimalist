package com.minimalist.launcher.data

data class AppInfo(
    val packageName: String,
    val className: String,
    val originalName: String,
    val updateTime: Long = 0L
)

/** All persisted preferences and launch actions are package-scoped, as are Compose keys. */
internal fun uniquePackageApps(apps: List<AppInfo>): List<AppInfo> = apps
    .sortedWith(compareBy<AppInfo> { it.packageName }.thenBy { it.className })
    .distinctBy { it.packageName }
    .sortedBy { it.originalName.lowercase(java.util.Locale.ROOT) }
