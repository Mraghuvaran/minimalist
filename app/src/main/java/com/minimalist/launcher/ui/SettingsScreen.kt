package com.minimalist.launcher.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.minimalist.launcher.data.GridSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.content.Intent
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.minimalist.launcher.data.BackupEncryption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(viewModel: LauncherViewModel) {
    val context = LocalContext.current
    val view = LocalView.current
    val gridSize by viewModel.gridSize.collectAsState()
    val showHidden by viewModel.showHidden.collectAsState()
    val showIcons by viewModel.showIcons.collectAsState()
    val colorfulIcons by viewModel.colourfulIcons.collectAsState()
    val hiddenSet by viewModel.hiddenSet.collectAsState()
    val lockedSet by viewModel.lockedSet.collectAsState()
    val pinHash by viewModel.pinHash.collectAsState()
    val bedtimeEnabled by viewModel.bedtimeEnabled.collectAsState()
    val bedtimeStart by viewModel.bedtimeStart.collectAsState()
    val bedtimeEnd by viewModel.bedtimeEnd.collectAsState()
    val workEnabled by viewModel.workEnabled.collectAsState()
    val workStart by viewModel.workStart.collectAsState()
    val workEnd by viewModel.workEnd.collectAsState()
    val suggestionsEnabled by viewModel.suggestionsEnabled.collectAsState()
    val widgetId by viewModel.widgetId.collectAsState()
    val clock24h by viewModel.clock24h.collectAsState()
    val focusPresets by viewModel.focusPresets.collectAsState()
    val focusHistory by viewModel.focusHistory.collectAsState()
    val biometricEnabled by viewModel.biometricEnabled.collectAsState()
    val contrastLevel by viewModel.contrastLevel.collectAsState()
    val hapticsOn by viewModel.hapticsEnabled.collectAsState()
    val soundsOn by viewModel.soundsEnabled.collectAsState()
    val focusMusicOn by viewModel.focusMusic.collectAsState()

    // Changing credentials invalidates any in-progress PIN replacement.
    var showSetPin by remember(pinHash) { mutableStateOf(false) }
    val authentication = rememberPinAuthentication(viewModel)

    // P1: re-check usage access on every resume (was stuck after granting).
    // Rule 2: the AppOps query is binder IPC — it runs in effects, never in composition.
    var usageGranted by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { usageGranted = viewModel.hasUsageAccess() }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) usageGranted = viewModel.hasUsageAccess()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(suggestionsEnabled) { usageGranted = viewModel.hasUsageAccess() }

    val appWidgetManager = remember {
        context.getSystemService(Context.APPWIDGET_SERVICE) as? AppWidgetManager
    }

    // The allocated ID belongs to us, not to the result Intent (which may be null).
    var pendingWidgetId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(-1) }
    fun finishWidget(accepted: Boolean) {
        val id = pendingWidgetId
        pendingWidgetId = -1
        if (id < 0) return
        val info = try { appWidgetManager?.getAppWidgetInfo(id) } catch (_: Exception) { null } catch (_: Error) { null }
        if (accepted && info != null) {
            viewModel.setWidgetId(id)
            viewModel.startWidgetListening()
        } else {
            viewModel.releaseWidgetId(id)
        }
    }
    DisposableEffect(viewModel, context) {
        onDispose {
            // Keep the saved request across rotation, but release it when leaving Settings.
            if ((context as? Activity)?.isChangingConfigurations != true) {
                val id = pendingWidgetId
                pendingWidgetId = -1
                if (id >= 0) viewModel.releaseWidgetId(id)
            }
        }
    }
    // MainActivity relay (see MainActivity.launchForResult): the Activity Result
    // API's random 32-bit codes crash FragmentActivity ("lower 16 bits").
    val mainActivity = remember(context) {
        context.findFragmentActivity() as? com.minimalist.launcher.MainActivity
    }
    // If the Activity was recreated mid-pick, this result's callback died with it:
    // clear the saved pending ID so "Add home widget" cannot stay dead (and the
    // allocated widget slot is released below).
    LaunchedEffect(mainActivity) {
        val activity = mainActivity ?: return@LaunchedEffect
        activity.droppedRelayResults.collect { if (pendingWidgetId >= 0) finishWidget(false) }
    }
    fun launchConfig(intent: Intent) {
        if (mainActivity != null) {
            mainActivity.launchForResult(intent) { resultCode, data ->
                val returnedId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
                    ?: pendingWidgetId
                finishWidget(resultCode == Activity.RESULT_OK && returnedId == pendingWidgetId)
            }
        } else {
            finishWidget(false)
        }
    }
    fun launchPick(intent: Intent) {
        if (mainActivity != null) {
            mainActivity.launchForResult(intent) { resultCode, data ->
                val id = pendingWidgetId
                val returnedId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id) ?: id
                if (id >= 0 && resultCode == Activity.RESULT_OK && returnedId == id) {
                    val info = try { appWidgetManager?.getAppWidgetInfo(id) } catch (_: Exception) { null } catch (_: Error) { null }
                    val configure = info?.configure
                    if (configure != null) {
                        try {
                            launchConfig(
                                Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                                    .setComponent(configure)
                                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                            )
                        } catch (_: Exception) {
                            finishWidget(false)
                            Toast.makeText(context, "Could not configure widget", Toast.LENGTH_SHORT).show()
                        } catch (_: Error) {
                            finishWidget(false)
                            Toast.makeText(context, "Could not configure widget", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        finishWidget(info != null)
                    }
                } else {
                    finishWidget(false)
                }
            }
        } else {
            finishWidget(false)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            "SETTINGS",
            color = contrastColors().secondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp),
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            "Make it yours",
            color = contrastColors().primary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Thin,
            lineHeight = 32.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = Hairline)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Show hidden apps",
                    color = contrastColors().primary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Light,
                    lineHeight = 22.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${hiddenSet.size} hidden · ${lockedSet.size} locked",
                    color = contrastColors().secondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = showHidden,
                onCheckedChange = { checked ->
                    if (checked && hiddenSet.isNotEmpty() && !pinHash.isNullOrEmpty()) {
                        authentication.request("Enter PIN to reveal hidden apps") {
                            viewModel.setShowHidden(true)
                        }
                    } else {
                        viewModel.setShowHidden(checked)
                    }
                },
                colors = SwitchDefaults.colors(
                    checkedTrackColor = contrastColors().primary,
                    checkedThumbColor = Color.Black,
                    checkedBorderColor = Color.Transparent,
                    uncheckedTrackColor = Color(0xFF1E1E1E),
                    uncheckedThumbColor = contrastColors().secondary,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
        HorizontalDivider(color = Hairline)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "App icons",
                    color = contrastColors().primary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Light,
                    lineHeight = 22.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (colorfulIcons) "Small and full colour, stored on device"
                    else "Small and monochrome, stored on device",
                    color = contrastColors().secondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = showIcons,
                onCheckedChange = viewModel::setShowIcons,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = contrastColors().primary,
                    checkedThumbColor = Color.Black,
                    checkedBorderColor = Color.Transparent,
                    uncheckedTrackColor = Color(0xFF1E1E1E),
                    uncheckedThumbColor = contrastColors().secondary,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
        HorizontalDivider(color = Hairline)

        SettingsToggleRow(
            title = "Colourful icons",
            subtitle = if (colorfulIcons) "Original app colours" else "Desaturated monochrome",
            checked = colorfulIcons,
            onChecked = viewModel::setColourfulIcons
        )
        HorizontalDivider(color = Hairline)

        SettingsSegmentedRow(
            title = "Home grid size",
            subtitle = "${gridSize.columns} icons per row · ${gridSize.iconDp}dp icons",
            options = GridSize.entries.map { it.label },
            selected = GridSize.entries.indexOf(gridSize),
            onSelect = {
                Haptics.tap(view, hapticsOn)
                viewModel.setGridSize(GridSize.entries[it])
            }
        )
        HorizontalDivider(color = Hairline)

        SettingsToggleRow(
            title = "24-hour clock",
            subtitle = if (clock24h) "Showing 14:30" else "Showing 2:30",
            checked = clock24h,
            onChecked = viewModel::setClock24h
        )
        HorizontalDivider(color = Hairline)

        SettingsToggleRow(
            title = "Haptics",
            subtitle = if (hapticsOn) "Gentle taps as you move" else "Completely still",
            checked = hapticsOn,
            onChecked = viewModel::setHapticsEnabled
        )
        HorizontalDivider(color = Hairline)

        SettingsToggleRow(
            title = "Sounds",
            subtitle = if (soundsOn) "Soft pops and chimes" else "Silent",
            checked = soundsOn,
            onChecked = {
                viewModel.setSoundsEnabled(it)
                // Little preview so the toggle itself feels alive.
                if (it) UiSounds.pop(context, true)
            }
        )
        HorizontalDivider(color = Hairline)

        SettingsToggleRow(
            title = "Focus music",
            subtitle = if (focusMusicOn) "Soft ambient loop while the timer runs" else "Silent sessions — bell only",
            checked = focusMusicOn,
            onChecked = viewModel::setFocusMusic
        )
        HorizontalDivider(color = Hairline)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "AMOLED Contrast",
                    color = contrastColors().primary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Light,
                    lineHeight = 22.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    when (contrastLevel) {
                        1 -> "Balanced (80% soft monochrome)"
                        2 -> "Calm (65% E-ink style contrast)"
                        else -> "High (100% pure crisp white)"
                    },
                    color = contrastColors().secondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = {
                    val next = (contrastLevel + 1) % 3
                    viewModel.setContrastLevel(next)
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    when (contrastLevel) {
                        1 -> "BALANCED"
                        2 -> "CALM"
                        else -> "HIGH"
                    },
                    color = contrastColors().primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = AppFontFamily, letterSpacing = 1.sp)
                )
            }
        }
        HorizontalDivider(color = Hairline)

        SettingsToggleRow(
            title = "Bedtime",
            subtitle = "Favorites become essentials · " +
                remember(bedtimeStart, bedtimeEnd) {
                    "%02d:00–%02d:00".format(bedtimeStart, bedtimeEnd)
                },
            checked = bedtimeEnabled,
            onChecked = { viewModel.setBedtime(it, bedtimeStart, bedtimeEnd) }
        )
        if (bedtimeEnabled) {
            HourRow(label = "From", hour = bedtimeStart) {
                viewModel.setBedtime(true, it, bedtimeEnd)
            }
            HourRow(label = "To", hour = bedtimeEnd) {
                viewModel.setBedtime(true, bedtimeStart, it)
            }
        }
        HorizontalDivider(color = Hairline)

        SettingsToggleRow(
            title = "Work mode",
            subtitle = "Hides chosen apps · " +
                remember(workStart, workEnd) {
                    "%02d:00–%02d:00".format(workStart, workEnd)
                },
            checked = workEnabled,
            onChecked = { viewModel.setWork(it, workStart, workEnd) }
        )
        if (workEnabled) {
            HourRow(label = "From", hour = workStart) {
                viewModel.setWork(true, it, workEnd)
            }
            HourRow(label = "To", hour = workEnd) {
                viewModel.setWork(true, workStart, it)
            }
            Text(
                "Long-press an app → “Hide during work”.",
                color = contrastColors().tertiary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Light,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = AppFontFamily, lineHeight = 18.sp),
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }
        HorizontalDivider(color = Hairline)

        SettingsToggleRow(
            title = "Suggestions",
            subtitle = if (suggestionsEnabled && !usageGranted) {
                "Waiting for Usage Access"
            } else {
                "Top apps from the last 7 days"
            },
            checked = suggestionsEnabled,
            onChecked = { checked ->
                if (checked && !viewModel.hasUsageAccess()) {
                    openUsageAccessSettings(context)
                    viewModel.setSuggestionsEnabled(true)
                } else {
                    viewModel.setSuggestionsEnabled(checked)
                }
            }
        )
        if (suggestionsEnabled && !usageGranted) {
            SettingsActionButton("Open usage access") {
                openUsageAccessSettings(context)
            }
        }
        HorizontalDivider(color = Hairline)

        // P2: Focus presets editor
        Text(
            "Focus lengths (min)",
            color = contrastColors().primary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Light,
            modifier = Modifier.padding(top = 12.dp)
        )
        Text(
            "Tap − / + to tune. Last 7 days: ${last7DaysMinutes(focusHistory)} min.",
            color = contrastColors().secondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        for ((idx, preset) in focusPresets.withIndex()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Preset ${idx + 1}  ·  $preset min",
                    color = contrastColors().secondary,
                    fontSize = 14.sp
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            val next = focusPresets.toMutableList()
                            val candidate = (preset - 5).coerceAtLeast(1)
                            // Another preset may own this value; distinct() would
                            // silently drop a row, so leave it unchanged instead.
                            if (candidate !in next) next[idx] = candidate
                            viewModel.setFocusPresets(next)
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("−", color = contrastColors().primary, fontSize = 20.sp) }
                    TextButton(
                        onClick = {
                            val next = focusPresets.toMutableList()
                            val candidate = (preset + 5).coerceAtMost(180)
                            if (candidate !in next) next[idx] = candidate
                            viewModel.setFocusPresets(next)
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("+", color = contrastColors().primary, fontSize = 20.sp) }
                }
            }
        }
        SettingsActionButton("Reset focus presets") {
            viewModel.setFocusPresets(listOf(5, 15, 25, 50))
        }
        HorizontalDivider(color = Hairline)

        if (widgetId < 0) {
            SettingsActionButton("Add home widget") {
                if (pendingWidgetId >= 0) return@SettingsActionButton
                val newId = viewModel.allocateWidgetId()
                if (newId < 0) {
                    Toast.makeText(context, "No widget slot available", Toast.LENGTH_SHORT).show()
                } else {
                    pendingWidgetId = newId
                    try {
                        launchPick(
                            Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
                                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, newId)
                        )
                    } catch (_: Exception) {
                        finishWidget(false)
                        Toast.makeText(context, "No widgets on device", Toast.LENGTH_SHORT).show()
                    } catch (_: Error) {
                        finishWidget(false)
                        Toast.makeText(context, "No widgets on device", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        } else {
            SettingsActionButton("Remove home widget") {
                viewModel.clearWidgetId()
            }
        }
        HorizontalDivider(color = Hairline)

        BackupSettings(viewModel)
        HorizontalDivider(color = Hairline)

        TextButton(
            onClick = {
                if (viewModel.pinHash.value.isNullOrEmpty()) showSetPin = true
                else authentication.request("Enter current PIN to change PIN") { showSetPin = true }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Text(
                text = if (pinHash.isNullOrEmpty()) "Set app-lock PIN" else "Change app-lock PIN",
                color = contrastColors().primary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Light,
                lineHeight = 22.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!pinHash.isNullOrEmpty()) {
            // Rule 2: biometric/binder query loads in an effect, not composition.
            var hasHardware by remember(context) { mutableStateOf(false) }
            LaunchedEffect(context) { hasHardware = BiometricAuthHelper.isBiometricAvailable(context) }
            if (hasHardware) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Biometric unlock",
                            color = contrastColors().primary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Light,
                            lineHeight = 22.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Use fingerprint or face recognition before PIN",
                            color = contrastColors().secondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Switch(
                        checked = biometricEnabled,
                        onCheckedChange = { viewModel.setBiometricEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = contrastColors().primary,
                            checkedThumbColor = Color.Black,
                            checkedBorderColor = Color.Transparent,
                            uncheckedTrackColor = Color(0xFF1E1E1E),
                            uncheckedThumbColor = contrastColors().secondary,
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
            }
            SettingsActionButton("Remove app-lock PIN") {
                authentication.request("Enter current PIN to remove PIN") { viewModel.clearPin() }
            }
        }
        HorizontalDivider(color = Hairline)

        TextButton(
            onClick = { openDefaultLauncherSettings(context) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Text(
                text = "Set as default launcher",
                color = contrastColors().primary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Light,
                lineHeight = 22.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        HorizontalDivider(color = Hairline)

        Spacer(modifier = Modifier.height(32.dp))

        Text(
            "Double-tap home for torch · shake for a new quote · bedtime keeps favorites",
            color = contrastColors().tertiary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Light,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            maxLines = 3
        )
        Spacer(modifier = Modifier.height(12.dp))

        TextButton(
            onClick = {
                viewModel.setShowHidden(false)
                viewModel.openScreen(LauncherScreen.HOME)
            },
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
                .heightIn(min = 48.dp)
        ) {
            Text(
                "DONE",
                color = contrastColors().primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp)
            )
        }
    }

    if (showSetPin) {
        SetPinDialog(
            onDismiss = { showSetPin = false },
            onConfirm = { pin ->
                if (viewModel.pinHash.value == pinHash) viewModel.setPin(pin)
                showSetPin = false
            }
        )
    }

}

/** Keeps backup secrets out of saved state and independent of app-lock PIN management. */
@Composable
private fun BackupSettings(viewModel: LauncherViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authentication = rememberPinAuthentication(viewModel)
    var includePin by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var showExportPassword by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<String?>(null) }
    var encryptedImport by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val available = !busy && pendingExport == null && pendingImport == null && !showExportPassword && authentication.pending == null

    val mainBackupActivity = remember(context) {
        context.findFragmentActivity() as? com.minimalist.launcher.MainActivity
    }
    fun handleExportResult(uri: android.net.Uri?) {
        val envelope = pendingExport
        pendingExport = null
        if (uri != null && envelope != null) {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        // Mode must be "w": some SAF providers reject "wt" and the
                        // export silently fails on those devices.
                        context.contentResolver.openOutputStream(uri, "w")?.use {
                            it.write(envelope.toByteArray(Charsets.UTF_8))
                        } ?: throw IllegalStateException("No output stream")
                    }
                    message = "Encrypted backup saved. Keep your passphrase safe."
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    message = "Export failed. The destination may contain an incomplete file; retry or delete it."
                } finally {
                    busy = false
                }
            }
        } else if (uri != null) {
            message = "Export expired. Please start again."
        }
    }
    fun handleImportResult(uri: android.net.Uri?) {
        busy = false
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    val text = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use(BackupEncryption::readBounded)
                            ?: throw IllegalStateException("No input stream")
                    }
                    encryptedImport = BackupEncryption.isEncrypted(text)
                    pendingImport = text
                    message = null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: BackupEncryption.BackupException) {
                    message = e.message
                } catch (_: Exception) {
                    message = "Could not read backup. Nothing was restored."
                } finally {
                    busy = false
                }
            }
        }
    }
    // MainActivity relay (see MainActivity.launchForResult): the Activity Result
    // API's random 32-bit codes crash FragmentActivity ("lower 16 bits").
    fun launchExportPicker() {
        val activity = mainBackupActivity
        if (activity == null) {
            pendingExport = null
            message = "Export is unavailable on this device."
            return
        }
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_TITLE, "minimalist-backup.encrypted")
            }
            activity.launchForResult(intent) { resultCode, data ->
                handleExportResult(if (resultCode == Activity.RESULT_OK) data?.data else null)
            }
        } catch (_: Exception) {
            pendingExport = null
            message = "No document picker is available."
        } catch (_: Error) {
            pendingExport = null
            message = "No document picker is available."
        }
    }
    fun launchImportPicker() {
        val activity = mainBackupActivity
        if (activity == null) {
            busy = false
            message = "Import is unavailable on this device."
            return
        }
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/octet-stream", "application/json", "text/plain"))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.launchForResult(intent) { resultCode, data ->
                handleImportResult(if (resultCode == Activity.RESULT_OK) data?.data else null)
            }
        } catch (_: Exception) {
            busy = false
            message = "No document picker is available."
        } catch (_: Error) {
            busy = false
            message = "No document picker is available."
        }
    }

    fun restore(text: String, password: CharArray? = null) {
        pendingImport = null
        busy = true
        scope.launch {
            try {
                // Authentication must finish successfully before the only mutating call below.
                val json = if (password != null) withContext(Dispatchers.Default) {
                    BackupEncryption.decrypt(text, password)
                } else text
                if (!viewModel.pinHash.value.isNullOrEmpty()) {
                    authentication.request("Enter current PIN to restore backup") {
                        busy = true
                        scope.launch {
                            try {
                                message = if (viewModel.importBackupJson(json)) "Backup restored." else "Invalid backup. Nothing was restored."
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                message = "Import failed. Please check the backup file and try again."
                            } finally {
                                busy = false
                            }
                        }
                    }
                } else {
                    message = if (viewModel.importBackupJson(json)) "Backup restored." else "Invalid backup. Nothing was restored."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupEncryption.BackupException) {
                message = e.message
            } catch (_: Exception) {
                message = "Import failed. Please check the backup file and try again."
            } finally {
                password?.fill('\u0000')
                busy = false
            }
        }.invokeOnCompletion { password?.fill('\u0000') }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Include PIN in backup", color = contrastColors().primary, fontSize = 16.sp, fontWeight = FontWeight.Light)
            Text("Optional. All exports are passphrase-encrypted.", color = contrastColors().secondary, fontSize = 13.sp)
        }
        Switch(checked = includePin, onCheckedChange = { includePin = it }, enabled = available, colors = minimalSwitchColors())
    }
    Text("Keep your passphrase safe: it cannot be recovered. Maximum file size: 2 MiB.", color = contrastColors().secondary, fontSize = 13.sp)
    TextButton(
        onClick = { message = null; showExportPassword = true },
        enabled = available,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) { Text("Export encrypted backup", modifier = Modifier.fillMaxWidth(), color = if (available) contrastColors().primary else contrastColors().tertiary) }
    TextButton(
        onClick = {
            message = null
            busy = true
            try {
                launchImportPicker()
            } catch (_: Exception) {
                busy = false
                message = "No document picker is available."
            }
        },
        enabled = available,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) { Text("Import backup", modifier = Modifier.fillMaxWidth(), color = if (available) contrastColors().primary else contrastColors().tertiary) }
    if (busy) Text("Processing backup…", color = contrastColors().secondary, fontSize = 13.sp)
    message?.let { Text(it, color = contrastColors().primary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp)) }

    if (showExportPassword) {
        BackupPassphraseDialog(
            exporting = true,
            onDismiss = { showExportPassword = false },
            onConfirm = { password ->
                showExportPassword = false
                busy = true
                val exportPin = includePin
                scope.launch {
                    try {
                        val json = viewModel.exportBackupJson(includePin = exportPin)
                        val envelope = withContext(Dispatchers.Default) { BackupEncryption.encrypt(json, password) }
                        // Only ciphertext is retained while the external picker is open.
                        password.fill('\u0000')
                        pendingExport = envelope
                        launchExportPicker()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: BackupEncryption.BackupException) {
                        pendingExport = null
                        message = e.message
                    } catch (_: Exception) {
                        pendingExport = null
                        message = "Could not encrypt or start export. Nothing was saved."
                    } finally {
                        password.fill('\u0000')
                        busy = false
                    }
                }.invokeOnCompletion { password.fill('\u0000') }
            }
        )
    }
    pendingImport?.let { text ->
        if (encryptedImport) {
            BackupPassphraseDialog(
                exporting = false,
                onDismiss = { pendingImport = null },
                onConfirm = { restore(text, it) }
            )
        } else {
            AlertDialog(
                onDismissRequest = { pendingImport = null },
                containerColor = DialogSurface,
                title = { Text("Import legacy plaintext backup?", color = contrastColors().primary) },
                text = { Text("This file is not encrypted or authenticated. Only restore a file you trust. Restoring replaces your current settings.", color = contrastColors().secondary) },
                confirmButton = { TextButton(onClick = { restore(text) }) { Text("Import plaintext", color = contrastColors().primary) } },
                dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Cancel", color = contrastColors().secondary) } }
            )
        }
    }
}

@Composable
private fun BackupPassphraseDialog(exporting: Boolean, onDismiss: () -> Unit, onConfirm: (CharArray) -> Unit) {
    // Never rememberSaveable: passwords must not enter a Bundle, preferences or logs.
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    fun dismiss() {
        password = ""
        confirmation = ""
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = ::dismiss,
        containerColor = DialogSurface,
        title = { Text(if (exporting) "Encrypt backup" else "Decrypt and restore backup", color = contrastColors().primary) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    if (exporting) "Choose a unique passphrase of at least 12 characters. It cannot be recovered."
                    else "Enter the backup passphrase. Restoring replaces your current settings.",
                    color = contrastColors().secondary
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { if (it.length <= BackupEncryption.MAX_PASSWORD_LENGTH) { password = it; error = null } },
                    label = { Text("Passphrase") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    colors = dialogFieldColors()
                )
                if (exporting) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { if (it.length <= BackupEncryption.MAX_PASSWORD_LENGTH) { confirmation = it; error = null } },
                        label = { Text("Confirm passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        colors = dialogFieldColors()
                    )
                }
                error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    password.length < BackupEncryption.MIN_PASSWORD_LENGTH -> error = "Use at least 12 characters."
                    exporting && password != confirmation -> error = "Passphrases do not match."
                    else -> {
                        val secret = password.toCharArray()
                        password = ""
                        confirmation = ""
                        onConfirm(secret)
                    }
                }
            }) { Text(if (exporting) "Encrypt and save" else "Decrypt and restore", color = contrastColors().primary) }
        },
        dismissButton = { TextButton(onClick = ::dismiss) { Text("Cancel", color = contrastColors().secondary) } }
    )
}

private fun last7DaysMinutes(history: Map<String, Int>): Int {
    return try {
        val today = java.time.LocalDate.now()
        (0 until 7).sumOf { back ->
            history[today.minusDays(back.toLong()).toString()] ?: 0
        }
    } catch (_: Exception) {
        history.values.sum()
    }
}
