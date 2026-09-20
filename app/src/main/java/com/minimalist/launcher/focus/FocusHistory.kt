package com.minimalist.launcher.focus

/** Matches LauncherPrefs' history encoding. Called inside the same transaction as the session marker. */
internal object FocusHistory {
    fun record(raw: String?, lastSessionId: String?, timer: FocusTimer, date: String): String? {
        if (timer.phase != FocusPhase.COMPLETED || timer.sessionId.isBlank() ||
            timer.historyClaimed || lastSessionId == timer.sessionId) return null
        val history = raw.orEmpty().lines().mapNotNull { line ->
            val separator = line.indexOf('\u0001')
            if (separator <= 0) null else line.substring(separator + 1).toIntOrNull()?.let {
                line.substring(0, separator) to it
            }
        }.toMap().toMutableMap()
        history[date] = ((history[date] ?: 0).toLong() + timer.totalMs / 60_000)
            .coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        return history.toSortedMap().entries.toList().takeLast(90)
            .joinToString("\n") { "${it.key}\u0001${it.value}" }
    }
}
