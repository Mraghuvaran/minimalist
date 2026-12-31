package com.minimalist.launcher.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import com.minimalist.launcher.focus.FocusDnd
import com.minimalist.launcher.focus.FocusPhase
import com.minimalist.launcher.focus.FocusService
import com.minimalist.launcher.focus.FocusStore
import com.minimalist.launcher.focus.FocusTimer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun FocusScreen(viewModel: LauncherViewModel) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val store = remember { FocusStore.get(context) }
    val dnd = remember { FocusDnd(context.applicationContext) }
    val stored by remember { store.timer }.collectAsState(initial = null)
    val dndEnabled by remember { store.dndEnabled }.collectAsState(initial = false)
    val serviceError by FocusService.error.collectAsState()
    val presets by viewModel.focusPresets.collectAsState()
    val history by viewModel.focusHistory.collectAsState()
    var selectedMinutes by rememberSaveable { mutableStateOf(25) }
    var now by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    // Rule 2: NotificationManager binder query — starts false and is filled by
    // the resumed-lifecycle effect below instead of querying during composition.
    var hasDndAccess by remember { mutableStateOf(false) }
    var notificationsEnabled by remember { mutableStateOf(true) }
    var uiError by remember { mutableStateOf<String?>(null) }
    var pendingStart by rememberSaveable { mutableStateOf(false) }
    val focusView = LocalView.current
    val hapticsOn by viewModel.hapticsEnabled.collectAsState()
    val soundsOn by viewModel.soundsEnabled.collectAsState()
    // Celebrate each completed session once, even across recompositions.
    var celebratedSession by rememberSaveable { mutableStateOf("") }

    fun areNotificationsEnabled(): Boolean = try {
        context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: true
    } catch (_: Exception) {
        true
    } catch (_: Error) {
        true
    }

    fun sendStart() {
        val timer = stored ?: return
        val action = if (timer.phase == FocusPhase.PAUSED) FocusService.RESUME else FocusService.START
        FocusService.send(context, action, selectedMinutes, timer.sessionId)
    }
    // MainActivity owns small request codes (see its relay): the Activity Result
    // API's random 32-bit codes crash on FragmentActivity.
    fun requestNotificationsPermission() {
        try {
            val activity = context.findFragmentActivity() as? com.minimalist.launcher.MainActivity
            if (activity == null) {
                pendingStart = false
                uiError = "Notifications prompt is unavailable on this device."
                return
            }
            activity.requestAppPermission(Manifest.permission.POST_NOTIFICATIONS) { _ ->
                notificationsEnabled = areNotificationsEnabled()
                if (pendingStart) {
                    scope.launch {
                        lifecycle.withResumed {
                            pendingStart = false
                            sendStart()
                        }
                    }
                }
            }
        } catch (_: Exception) {
            pendingStart = false
            uiError = "Notifications prompt is unavailable on this device."
        } catch (_: Error) {
            pendingStart = false
            uiError = "Notifications prompt is unavailable on this device."
        }
    }

    LaunchedEffect(lifecycle) {
        // Composition can survive while the activity is backgrounded. Only a resumed UI
        // should request foreground-service startup, and hidden UI needs no display ticker.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            hasDndAccess = dnd.hasAccess()
            notificationsEnabled = areNotificationsEnabled()
            FocusService.send(context, FocusService.SYNC)
            while (true) { now = SystemClock.elapsedRealtime(); delay(250) }
        }
    }
    LaunchedEffect(presets) {
        if (selectedMinutes !in presets && presets.isNotEmpty()) selectedMinutes = presets.first()
    }
    // Rotation during the notifications prompt recreates the Activity, so the
    // permission callback is dropped (see MainActivity.droppedRelayResults).
    // Reset pendingStart or the START button stays disabled forever.
    LaunchedEffect(Unit) {
        val activity = context.findFragmentActivity() as? com.minimalist.launcher.MainActivity
            ?: return@LaunchedEffect
        activity.droppedRelayResults.collect {
            if (pendingStart) {
                pendingStart = false
                notificationsEnabled = areNotificationsEnabled()
            }
        }
    }

    val timer = stored ?: FocusTimer()
    val running = timer.phase == FocusPhase.RUNNING
    val paused = timer.phase == FocusPhase.PAUSED
    val finished = timer.phase == FocusPhase.COMPLETED
    LaunchedEffect(finished, timer.sessionId) {
        if (finished && timer.sessionId.isNotBlank() && celebratedSession != timer.sessionId) {
            celebratedSession = timer.sessionId
            // The chime itself comes from FocusService (it fires even with this
            // screen closed); here we only add the haptic so open UI celebrates too.
            Haptics.confirm(focusView, hapticsOn)
        }
    }
    val totalMs = if (timer.active || finished) timer.totalMs else selectedMinutes * 60_000L
    val remainingMs = when {
        running -> (timer.deadlineElapsedMs - now).coerceIn(0, totalMs)
        paused -> timer.remainingMs
        finished -> 0L
        else -> totalMs
    }
    val seconds = (remainingMs + 999) / 1000
    val todayMins = history[LocalDate.now().toString()] ?: 0
    val expired = running && remainingMs == 0L
    LaunchedEffect(expired) {
        // The service only writes on command or deadline completion. If the process died
        // before its deadline, the persisted RUNNING state must be settled by a restart.
        if (expired) FocusService.send(context, FocusService.SYNC)
    }

    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().displayCutoutPadding()
            .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Text("FOCUS", color = contrastColors().secondary, fontSize = 11.sp, fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp))
        Text("%02d:%02d".format(seconds / 60, seconds % 60), color = contrastColors().primary,
            fontSize = 64.sp, fontWeight = FontWeight.Thin,
            style = MaterialTheme.typography.displayLarge.copy(fontFamily = AppFontFamily, letterSpacing = (-0.5).sp, fontFeatureSettings = "tnum"),
            modifier = Modifier.semantics { contentDescription = "${seconds / 60} minutes ${seconds % 60} seconds remaining" })
        Text(when {
            stored == null -> "Loading timer…"
            finished -> "Done — breathe."
            running -> "Stay with one thing. You can leave this screen."
            paused -> "Paused. Resume when you’re ready."
            timer.phase == FocusPhase.INTERRUPTED -> "Interrupted by a restart. Start a new session."
            timer.phase == FocusPhase.CANCELED -> "Session canceled. No minutes added."
            else -> "A little space for what matters."
        }, color = contrastColors().secondary, fontSize = 14.sp)
        if (todayMins > 0) Text("$todayMins min focused today", color = contrastColors().secondary, fontSize = 13.sp)
        Box(Modifier.fillMaxWidth().height(2.dp).background(Hairline)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((1f - remainingMs.toFloat() / totalMs).coerceIn(0f, 1f)).background(contrastColors().primary))
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { preset ->
                TextButton(onClick = { selectedMinutes = preset }, enabled = !timer.active,
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "$preset minute focus preset" }) {
                    Text("$preset", color = if (totalMs == preset * 60_000L) contrastColors().primary else contrastColors().secondary,
                        fontSize = 18.sp)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Do not disturb", color = contrastColors().primary, fontSize = 16.sp)
                Text("Priority interruptions only while running. Alarms and allowed contacts follow system settings.",
                    color = contrastColors().secondary, fontSize = 13.sp)
            }
            Switch(checked = dndEnabled, enabled = hasDndAccess || dndEnabled,
                colors = minimalSwitchColors(), modifier = Modifier.semantics { contentDescription = "Do not disturb during focus" },
                onCheckedChange = { enabled ->
                    scope.launch {
                        try {
                            store.setDnd(enabled)
                            FocusService.send(context, FocusService.SYNC)
                        } catch (_: Exception) { uiError = "Could not save the DND preference." }
                    }
                })
        }
        if (!hasDndAccess) {
            TextButton(onClick = {
                // Plain startActivity: the RESUMED refresh below re-reads access on
                // return, so no result contract is needed.
                try { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                catch (_: Exception) { uiError = "DND settings are unavailable on this device." }
                catch (_: Error) { uiError = "DND settings are unavailable on this device." }
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("GRANT DND ACCESS", color = contrastColors().primary) }
        }
        if (!notificationsEnabled) Text("Notifications are off. The timer still runs; enable notifications in system settings for background controls and completion alerts.",
            color = contrastColors().secondary, fontSize = 13.sp)
        (uiError ?: serviceError)?.let { Text(it, color = contrastColors().primary, fontSize = 13.sp) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(enabled = stored != null && !pendingStart, onClick = {
                Haptics.confirm(focusView, hapticsOn)
                UiSounds.pop(context, soundsOn)
                if (running) FocusService.send(context, FocusService.PAUSE, sessionId = timer.sessionId)
                else if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    pendingStart = true
                    requestNotificationsPermission()
                } else sendStart()
            }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (running) "PAUSE" else if (paused) "RESUME" else "START", color = contrastColors().primary)
            }
            TextButton(enabled = timer.active, onClick = {
                FocusService.send(context, FocusService.CANCEL, sessionId = timer.sessionId)
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("CANCEL", color = contrastColors().secondary) }
            TextButton(onClick = { viewModel.openScreen(LauncherScreen.HOME) },
                modifier = Modifier.heightIn(min = 48.dp)) { Text("DONE", color = contrastColors().secondary) }
        }
        Text("Pause releases focus DND. Reboot interrupts a session; force-stop or battery restrictions may delay completion until Focus is reopened.",
            color = contrastColors().secondary, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
    }
}
