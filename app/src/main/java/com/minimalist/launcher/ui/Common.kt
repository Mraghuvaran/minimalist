package com.minimalist.launcher.ui

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember as rememberState

@Composable
fun rememberTimeMillis(intervalMs: Long = 15_000L): Long {
    var now by rememberState { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(intervalMs) {
        while (true) {
            delay(intervalMs)
            now = System.currentTimeMillis()
        }
    }
    return now
}

fun greetingForHour(hour: Int): String {
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..22 -> "Good evening"
        else -> "Good night"
    }
}

fun timeBlockForHour(hour: Int): String {
    return when (hour) {
        in 5..8 -> "MORNING RITUAL"
        in 9..11 -> "DEEP WORK"
        in 12..13 -> "MIDDAY PAUSE"
        in 14..16 -> "AFTERNOON FLOW"
        in 17..20 -> "EVENING WIND-DOWN"
        else -> "NIGHT QUIET"
    }
}

fun setTorchMode(context: Context, on: Boolean): Boolean {
    return try {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
        val id = cm.cameraIdList.firstOrNull { camId ->
            try {
                cm.getCameraCharacteristics(camId)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } catch (_: Exception) {
                false
            } catch (_: Error) {
                false
            }
        } ?: return false
        cm.setTorchMode(id, on)
        true
    } catch (_: Exception) {
        false
    } catch (_: Error) {
        false
    }
}

fun readBatteryPct(context: Context): Int {
    return try {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return -1
        bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    } catch (_: Exception) {
        -1
    } catch (_: Error) {
        -1
    }
}

fun sectionLetter(name: String): Char {
    val first = name.trim().firstOrNull()?.uppercaseChar() ?: '#'
    return if (first in 'A'..'Z') first else '#'
}

fun openUsageAccessSettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    } catch (_: Exception) {
    } catch (_: Error) {
    }
}

fun openAppInfo(context: Context, packageName: String) {
    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    } catch (_: Error) {
    }
}

fun uninstallApp(context: Context, packageName: String) {
    try {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    } catch (_: Error) {
    }
}

fun openDefaultLauncherSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_HOME_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    } catch (_: Error) {
    }
}

fun openClockApp(context: Context) {
    try {
        val intent = Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_DESK_DOCK)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    } catch (_: Error) {
    }
}

fun openCalendarApp(context: Context) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = android.net.Uri.parse("content://com.android.calendar/time")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    } catch (_: Error) {
    }
}

fun expandNotificationShade(context: Context) {
    try {
        @Suppress("WrongConstant")
        val sbservice = context.getSystemService("statusbar")
        val statusbarManager = Class.forName("android.app.StatusBarManager")
        val expands = statusbarManager.getMethod("expandNotificationsPanel")
        expands.invoke(sbservice)
    } catch (_: Exception) {
    } catch (_: Error) {
    }
}

fun expandQuickSettings(context: Context) {
    try {
        @Suppress("WrongConstant")
        val sbservice = context.getSystemService("statusbar")
        val statusbarManager = Class.forName("android.app.StatusBarManager")
        // Stock split-shade behaviour: right side opens quick settings.
        // Fall back to notifications on ROMs without the settings panel API.
        val method = try {
            statusbarManager.getMethod("expandSettingsPanel")
        } catch (_: Exception) {
            statusbarManager.getMethod("expandNotificationsPanel")
        } catch (_: Error) {
            statusbarManager.getMethod("expandNotificationsPanel")
        }
        method.invoke(sbservice)
    } catch (_: Exception) {
    } catch (_: Error) {
    }
}

@Composable
fun minimalSwitchColors() = SwitchDefaults.colors(
    checkedTrackColor = contrastColors().primary,
    checkedThumbColor = Color.Black,
    checkedBorderColor = Color.Transparent,
    uncheckedTrackColor = Color(0xFF1E1E1E),
    uncheckedThumbColor = contrastColors().secondary,
    uncheckedBorderColor = Color.Transparent
)

/**
 * Explicit multi-choice setting (e.g. grid density). All options are visible at
 * once rather than cycling behind a single button, because "how many icons fit"
 * is a visual choice: you want to see the options side by side. Selected option
 * is filled and reads as primary; the rest are quiet outlines. Every segment is
 * at least 48dp tall so it stays tappable.
 */
@Composable
fun SettingsSegmentedRow(
    title: String,
    subtitle: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp)
    ) {
        Text(
            title,
            color = contrastColors().primary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Light,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = AppFontFamily, lineHeight = 22.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            subtitle,
            color = contrastColors().secondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Light,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppFontFamily, lineHeight = 18.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEachIndexed { index, label ->
                val isSelected = index == selected
                OutlinedButton(
                    onClick = { onSelect(index) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) contrastColors().primary else Hairline
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isSelected) {
                            contrastColors().primary.copy(alpha = 0.14f)
                        } else {
                            Color.Transparent
                        },
                        contentColor = if (isSelected) {
                            contrastColors().primary
                        } else {
                            contrastColors().secondary
                        }
                    ),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    Text(
                        label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Light,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = contrastColors().primary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Light,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = AppFontFamily, lineHeight = 22.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                color = contrastColors().secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Light,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppFontFamily, lineHeight = 18.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = minimalSwitchColors()
        )
    }
}

@Composable
fun SettingsActionButton(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Text(
            label,
            color = contrastColors().primary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Light,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = AppFontFamily, lineHeight = 22.sp),
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Start,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun HourRow(label: String, hour: Int, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "$label  " + remember(hour) { "%02d:00".format(hour) },
            color = contrastColors().secondary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Light,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = AppFontFamily, lineHeight = 20.sp)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { onChange((hour + 23) % 24) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("−", color = contrastColors().primary, fontSize = 20.sp)
            }
            TextButton(
                onClick = { onChange((hour + 1) % 24) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("+", color = contrastColors().primary, fontSize = 20.sp)
            }
        }
    }
}
