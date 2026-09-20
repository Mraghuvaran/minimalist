package com.minimalist.launcher.focus

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.minimalist.launcher.data.PrefKeys
import com.minimalist.launcher.data.launcherDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.io.File

/** Runtime state is deliberately excluded from Android backup (elapsed clocks are device-local). */
class FocusStore private constructor(context: Context) {
    private val app = context.applicationContext
    private val store = PreferenceDataStoreFactory.create {
        File(app.noBackupFilesDir, "focus_runtime.preferences_pb")
    }
    private val key = stringPreferencesKey("timer_v1")
    private val recordedSession = stringPreferencesKey("focus_last_recorded_session_v1")
    val timer = store.data.map { decode(it[key]) }
    val dndEnabled = app.launcherDataStore.data.map { it[PrefKeys.FOCUS_DND] ?: false }

    suspend fun read(): FocusTimer = timer.first()
    suspend fun write(timer: FocusTimer) {
        store.edit { it[key] = encode(timer) }
    }
    /** History and its deduplication marker must commit together before claiming runtime state. */
    suspend fun recordCompletion(timer: FocusTimer, date: String) {
        app.launcherDataStore.edit { prefs ->
            val history = FocusHistory.record(prefs[PrefKeys.FOCUS_HISTORY], prefs[recordedSession], timer, date)
            if (history != null) {
                prefs[PrefKeys.FOCUS_HISTORY] = history
                prefs[recordedSession] = timer.sessionId
            }
        }
    }

    suspend fun setDnd(enabled: Boolean) {
        app.launcherDataStore.edit { it[PrefKeys.FOCUS_DND] = enabled }
    }

    private fun encode(t: FocusTimer): String = JSONObject()
        .put("id", t.sessionId).put("total", t.totalMs).put("remaining", t.remainingMs)
        .put("deadline", t.deadlineElapsedMs).put("boot", t.bootCount)
        .put("phase", t.phase.name).put("completed", t.completionWallMs)
        .put("claimed", t.historyClaimed).toString()

    private fun decode(raw: String?): FocusTimer {
        if (raw == null) return FocusTimer()
        return try {
            val o = JSONObject(raw)
            val total = o.getLong("total").coerceIn(60_000, 180 * 60_000L)
            FocusTimer(
                sessionId = o.getString("id"), totalMs = total,
                remainingMs = o.getLong("remaining").coerceIn(0, total),
                deadlineElapsedMs = o.getLong("deadline"), bootCount = o.getInt("boot"),
                phase = FocusPhase.valueOf(o.getString("phase")),
                completionWallMs = o.optLong("completed"), historyClaimed = o.optBoolean("claimed")
            )
        } catch (_: Exception) {
            // Corrupt state must never invent a completion or resume a stale DND session.
            FocusTimer(phase = FocusPhase.INTERRUPTED)
        }
    }

    companion object {
        @Volatile private var instance: FocusStore? = null
        fun get(context: Context): FocusStore = instance ?: synchronized(this) {
            instance ?: FocusStore(context.applicationContext).also { instance = it }
        }
    }
}
