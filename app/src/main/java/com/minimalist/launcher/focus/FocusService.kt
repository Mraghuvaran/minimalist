package com.minimalist.launcher.focus

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.minimalist.launcher.MainActivity
import com.minimalist.launcher.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** Single consumer serializes commands, deadline completion, and durable history claims. */
class FocusService : Service() {
    // Keep Android service lifecycle calls and command processing on the same dispatcher.
    // DataStore performs its disk work off-main internally.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private data class Command(val action: String?, val minutes: Int, val sessionId: String?, val startId: Int)
    private val commands = Channel<Command>(Channel.UNLIMITED)
    private lateinit var store: FocusStore
    private lateinit var dnd: FocusDnd
    private lateinit var notifications: NotificationManager
    private var timer = FocusTimer()

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "service created")
        store = FocusStore.get(this)
        dnd = FocusDnd(this)
        // Rule 5: the service lookup can return null on odd ROMs — a lateinit
        // NPE here would crash-loop the service before the timer even starts.
        val notificationManager = try {
            getSystemService(NotificationManager::class.java)
        } catch (_: Exception) {
            null
        } catch (_: Error) {
            null
        }
        if (notificationManager == null) {
            Log.e(TAG, "NotificationManager unavailable")
            error.value = "Android blocked notifications, so the focus timer cannot run."
            stopSelf()
            return
        }
        notifications = notificationManager
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Focus timer", NotificationManager.IMPORTANCE_LOW))
        notifications.createNotificationChannel(NotificationChannel(DONE_CHANNEL, "Focus completed", NotificationManager.IMPORTANCE_DEFAULT))
        scope.launch {
            try {
                timer = store.read()
                var processedStartId = 0
                while (true) {
                    val command = if (timer.phase == FocusPhase.RUNNING) {
                        withTimeoutOrNull(500) { commands.receive() }
                    } else commands.receive()
                    if (command != null) {
                        processedStartId = command.startId
                        if (command.action == SYNC) error.value = null
                    }
                    val before = timer
                    timer = timer.tick(SystemClock.elapsedRealtime(), System.currentTimeMillis(), bootCount(this@FocusService))
                    // A late pause/cancel must first settle a session whose deadline already passed.
                    settleCompletion()
                    if (command != null) handle(command)
                    if (timer != before) store.write(timer)
                    if (timer.phase == FocusPhase.RUNNING) {
                        if (command != null) {
                            updateDnd()
                            // A queued pause may have removed a later command's early promotion.
                            promote()
                            Log.d(TAG, "loop: action=${command.action} phase=${timer.phase}")
                            updateMusic()
                        }
                    } else {
                        releaseDnd()
                        pauseMusic()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        if (timer.phase == FocusPhase.PAUSED) notifications.notify(NOTIFICATION_ID, notification())
                        // A newer onStartCommand prevents an older command from stopping its service.
                        stopSelfResult(processedStartId)
                        // Keep consuming until onDestroy: a new start can arrive after stopSelfResult.
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Focus timer failed", e)
                error.value = "Focus timer could not save its state. Reopen Focus to recover."
                releaseDnd()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } catch (e: Error) {
                // An Error must not kill the consumer loop silently either: DND
                // would stay latched with the rule never released.
                Log.e(TAG, "Focus timer failed", e)
                error.value = "Focus timer could not save its state. Reopen Focus to recover."
                releaseDnd()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun promote(message: String? = null) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification(message), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else startForeground(NOTIFICATION_ID, notification(message))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "onStartCommand action=${intent?.action} startId=$startId")
        // Every foreground-service start needs promotion, including a resume delivered after
        // PAUSE removed foreground state but before the old service was destroyed.
        try {
            promote("Preparing focus timer")
        } catch (e: RuntimeException) {
            Log.w(TAG, "Foreground promotion rejected", e)
            error.value = "Android could not start the timer. Try again with Focus open."
            stopSelf(startId)
            return START_NOT_STICKY
        }
        commands.trySend(Command(intent?.action, intent?.getIntExtra(EXTRA_MINUTES, 25) ?: 25,
            intent?.getStringExtra(EXTRA_SESSION), startId))
        return START_STICKY
    }

    private suspend fun handle(command: Command) {
        // PendingIntents from a previous session must never operate on its replacement.
        if (command.sessionId != null && command.sessionId != timer.sessionId) return
        when (command.action) {
            START -> if (!timer.active) {
                error.value = null
                releaseDnd()
                notifications.cancel(COMPLETION_ID)
                timer = FocusTimer.start(UUID.randomUUID().toString(), command.minutes,
                    SystemClock.elapsedRealtime(), bootCount(this))
            }
            PAUSE -> timer = timer.pause(SystemClock.elapsedRealtime(), System.currentTimeMillis(), bootCount(this))
            RESUME -> timer = timer.resume(SystemClock.elapsedRealtime(), bootCount(this))
            CANCEL -> timer = timer.cancel()
        }
        settleCompletion()
    }

    private suspend fun settleCompletion() {
        val claimed = timer.claimHistory() ?: return
        // Persist completion first, then atomically credit history with its session marker.
        // Death before either write retries safely; death after credit cannot double-count.
        store.write(timer)
        releaseDnd()
        // Silence the ambient loop so the completion bell lands on its own.
        pauseMusic()
        // The completion chime lives here (not the UI) so it plays even when the
        // Focus screen isn't open. The screen itself only adds the haptic.
        try {
            val soundsOn = try {
                com.minimalist.launcher.data.LauncherPrefs(this).soundsEnabled.first()
            } catch (_: Exception) { true } catch (_: Error) { true }
            com.minimalist.launcher.ui.UiSounds.chime(this, soundsOn)
        } catch (_: Exception) {
        } catch (_: Error) {
        }
        val date = Instant.ofEpochMilli(timer.completionWallMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        store.recordCompletion(timer, date)
        store.write(claimed)
        timer = claimed
        notifications.notify(COMPLETION_ID, NotificationCompat.Builder(this, DONE_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Focus complete")
            .setContentText("${timer.totalMs / 60_000} minutes focused. Take a breath.")
            .setContentIntent(openApp()).setAutoCancel(true).build())
    }

    private suspend fun updateDnd() {
        try {
            if (store.dndEnabled.first()) {
                if (!dnd.enable()) error.value = "DND access is off. Your focus timer is still running."
            } else releaseDnd()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "DND unavailable", e)
            error.value = "Could not enable DND. Your focus timer is still running."
        } catch (e: Error) {
            Log.w(TAG, "DND unavailable", e)
            error.value = "Could not enable DND. Your focus timer is still running."
        }
    }

    private fun releaseDnd() {
        try {
            dnd.release()
        } catch (e: Exception) {
            Log.w(TAG, "Could not remove focus DND rule", e)
            error.value = "Check system DND settings: the focus rule could not be removed."
        } catch (e: Error) {
            Log.w(TAG, "Could not remove focus DND rule", e)
            error.value = "Check system DND settings: the focus rule could not be removed."
        }
    }

    // --- Focus ambience (soft looping meditation track while the timer runs) ---

    private var music: MediaPlayer? = null
    private var musicWanted = false
    private var hasAudioFocus = false
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private val musicAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        try {
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    hasAudioFocus = false
                    musicWanted = false
                    pauseMusic()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    hasAudioFocus = false
                    pauseMusic()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                    music?.setVolume(0.25f, 0.25f)
                AudioManager.AUDIOFOCUS_GAIN -> {
                    music?.setVolume(MUSIC_VOLUME, MUSIC_VOLUME)
                    if (musicWanted && timer.phase == FocusPhase.RUNNING) startMusic()
                }
            }
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    /** @return true when playback is allowed (enabled + focus granted). */
    private suspend fun updateMusic() {
        try {
            val enabled = try {
                com.minimalist.launcher.data.LauncherPrefs(this).focusMusic.first()
            } catch (_: Exception) {
                true
            } catch (_: Error) {
                true // flow default is on
            }
            musicWanted = enabled
            if (!enabled || timer.phase != FocusPhase.RUNNING) {
                Log.d(TAG, "music off: enabled=$enabled phase=${timer.phase}")
                pauseMusic()
                return
            }
            startMusic()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Focus music unavailable", e)
        } catch (e: Error) {
            Log.w(TAG, "Focus music unavailable", e)
        }
    }

    private fun startMusic() {
        try {
            val am = audioManager
                ?: (try {
                    getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                } catch (_: Exception) {
                    null
                } catch (_: Error) {
                    null
                })?.also { audioManager = it }
                ?: return
            if (!hasAudioFocus) {
                if (focusRequest == null) {
                    focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(musicAttrs)
                        .setOnAudioFocusChangeListener(focusListener, Handler(Looper.getMainLooper()))
                        .setWillPauseWhenDucked(false)
                        .build()
                }
                val granted = try {
                    am.requestAudioFocus(focusRequest!!)
                } catch (_: Exception) {
                    AudioManager.AUDIOFOCUS_REQUEST_FAILED
                } catch (_: Error) {
                    AudioManager.AUDIOFOCUS_REQUEST_FAILED
                }
                if (granted != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                    Log.w(TAG, "focus music: audio focus denied ($granted)")
                    return
                }
                hasAudioFocus = true
            }
            val mp = music ?: try {
                MediaPlayer.create(this, R.raw.focus_ambient)?.also { created ->
                    created.isLooping = true
                    created.setVolume(MUSIC_VOLUME, MUSIC_VOLUME)
                    created.setOnErrorListener { _, _, _ ->
                        music = null
                        true
                    }
                    music = created
                }
            } catch (_: Exception) {
                null
            } catch (_: Error) {
                null
            } ?: run {
                Log.w(TAG, "focus music: MediaPlayer.create returned null")
                return
            }
            if (!mp.isPlaying) {
                mp.setVolume(MUSIC_VOLUME, MUSIC_VOLUME)
                mp.start()
                Log.d(TAG, "focus ambient playing")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Focus music start failed", e)
        } catch (e: Error) {
            Log.w(TAG, "Focus music start failed", e)
        }
    }

    private fun pauseMusic() {
        try {
            music?.let { if (it.isPlaying) it.pause() }
        } catch (_: Exception) {
        } catch (_: Error) {
        }
        // Transient/permanent loss handlers already dropped it; abandoning twice is safe.
        abandonAudioFocus()
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        hasAudioFocus = false
        try {
            val am = audioManager ?: return
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    private fun releaseMusic() {
        musicWanted = false
        abandonAudioFocus()
        try {
            music?.let {
                try {
                    if (it.isPlaying) it.stop()
                } catch (_: Exception) {
                } catch (_: Error) {
                }
                it.release()
            }
        } catch (_: Exception) {
        } catch (_: Error) {
        }
        music = null
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun action(action: String): PendingIntent = PendingIntent.getForegroundService(this, action.hashCode(),
        Intent(this, FocusService::class.java).setAction(action)
            .setData(android.net.Uri.parse("focus://${packageName}/${timer.sessionId}/$action"))
            .putExtra(EXTRA_SESSION, timer.sessionId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun notification(message: String? = null): Notification {
        val running = timer.phase == FocusPhase.RUNNING
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(if (running) "Focus in progress" else "Focus paused")
            .setContentText(message ?: if (running) "Timer continues in the background" else "${(timer.remainingMs + 999) / 1000 / 60} min remaining")
            .setContentIntent(openApp()).setOnlyAlertOnce(true).setOngoing(running)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
        if (message == null) {
            if (running) builder.setWhen(System.currentTimeMillis() + timer.remainingMs)
                .setUsesChronometer(true).setChronometerCountDown(true)
            builder.addAction(0, if (running) "Pause" else "Resume", action(if (running) PAUSE else RESUME))
                .addAction(0, "Cancel", action(CANCEL))
        }
        return builder.build()
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        scope.cancel()
        // onDestroy is not guaranteed after force-stop. Persisted timer is recovered on next open.
        releaseDnd()
        releaseMusic()
        super.onDestroy()
    }

    companion object {
        private const val MUSIC_VOLUME = 0.7f
        const val START = "com.minimalist.launcher.focus.START"
        const val PAUSE = "com.minimalist.launcher.focus.PAUSE"
        const val RESUME = "com.minimalist.launcher.focus.RESUME"
        const val CANCEL = "com.minimalist.launcher.focus.CANCEL"
        const val SYNC = "com.minimalist.launcher.focus.SYNC"
        private const val EXTRA_MINUTES = "minutes"
        private const val EXTRA_SESSION = "session"
        private const val CHANNEL = "focus_timer"
        private const val DONE_CHANNEL = "focus_completed"
        private const val NOTIFICATION_ID = 2401
        private const val COMPLETION_ID = 2402
        private const val TAG = "FocusService"
        val error = MutableStateFlow<String?>(null)

        fun bootCount(context: Context): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

        /** Call from visible UI or a user notification action, not arbitrary background work. */
        fun send(context: Context, action: String, minutes: Int = 25, sessionId: String? = null): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, FocusService::class.java)
                .setAction(action).putExtra(EXTRA_MINUTES, minutes).putExtra(EXTRA_SESSION, sessionId))
            true
        } catch (e: Exception) {
            Log.w(TAG, "Cannot start focus service", e)
            error.value = "Android could not start the timer. Try again with Focus open."
            false
        } catch (e: Error) {
            Log.w(TAG, "Cannot start focus service", e)
            error.value = "Android could not start the timer. Try again with Focus open."
            false
        }
    }
}
