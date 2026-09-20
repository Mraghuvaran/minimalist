package com.minimalist.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LauncherRepository(private val context: Context) {

    suspend fun loadApps(): List<AppInfo> = withContext(Dispatchers.IO) {
        try {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    mainIntent,
                    PackageManager.ResolveInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
            uniquePackageApps(resolveInfos.mapNotNull { info ->
                try {
                    val activityInfo = info.activityInfo ?: return@mapNotNull null
                    val label = try {
                        info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
                    } catch (_: Exception) {
                        null
                    } catch (_: Error) {
                        null
                    } ?: activityInfo.packageName
                    val updateTime = try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            pm.getPackageInfo(
                                activityInfo.packageName,
                                PackageManager.PackageInfoFlags.of(0L)
                            ).lastUpdateTime
                        } else {
                            @Suppress("DEPRECATION")
                            pm.getPackageInfo(activityInfo.packageName, 0).lastUpdateTime
                        }
                    } catch (_: Exception) {
                        0L
                    } catch (_: Error) {
                        0L
                    }
                    AppInfo(
                        packageName = activityInfo.packageName,
                        className = activityInfo.name,
                        originalName = label,
                        updateTime = updateTime
                    )
                } catch (_: Exception) {
                    // One malformed entry must not wipe the whole drawer.
                    null
                } catch (_: Error) {
                    null
                }
            })
        } catch (e: Exception) {
            Log.e("MinimalistLauncher", "loadApps failed: ${e.message}")
            emptyList()
        } catch (e: Error) {
            Log.e("MinimalistLauncher", "loadApps failed: ${e.message}")
            emptyList()
        }
    }

    fun launchApp(packageName: String): Boolean {
        return try {
            val intent = try {
                context.packageManager.getLaunchIntentForPackage(packageName)
            } catch (_: Error) {
                null
            } ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e("MinimalistLauncher", "launchApp failed for $packageName: ${e.message}")
            false
        } catch (e: Error) {
            Log.e("MinimalistLauncher", "launchApp failed for $packageName: ${e.message}")
            false
        }
    }

    data class AppShortcut(
        val id: String,
        val label: String,
        val packageName: String
    )

    fun getShortcuts(packageName: String): List<AppShortcut> {
        return try {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? android.content.pm.LauncherApps
                ?: return emptyList()
            val query = android.content.pm.LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(
                    android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            }
            val shortcuts = launcherApps.getShortcuts(query, android.os.Process.myUserHandle()) ?: emptyList()
            shortcuts.take(4).map { info ->
                val label = info.shortLabel?.toString() ?: info.longLabel?.toString() ?: info.id
                AppShortcut(
                    id = info.id,
                    label = label,
                    packageName = packageName
                )
            }
        } catch (e: Exception) {
            emptyList()
        } catch (e: Error) {
            emptyList()
        }
    }

    fun launchShortcut(packageName: String, shortcutId: String): Boolean {
        return try {
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? android.content.pm.LauncherApps
                ?: return false
            launcherApps.startShortcut(packageName, shortcutId, null, null, android.os.Process.myUserHandle())
            true
        } catch (e: Exception) {
            Log.e("MinimalistLauncher", "launchShortcut failed: ${e.message}")
            false
        } catch (e: Error) {
            Log.e("MinimalistLauncher", "launchShortcut failed: ${e.message}")
            false
        }
    }
}
