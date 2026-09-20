package com.minimalist.launcher.focus

/** No Android dependencies: all deadlines use elapsed realtime, never the wall clock. */
enum class FocusPhase { IDLE, RUNNING, PAUSED, COMPLETED, CANCELED, INTERRUPTED }

data class FocusTimer(
    val sessionId: String = "",
    val totalMs: Long = 25 * 60_000L,
    val remainingMs: Long = totalMs,
    val deadlineElapsedMs: Long = 0,
    val bootCount: Int = -1,
    val phase: FocusPhase = FocusPhase.IDLE,
    val completionWallMs: Long = 0,
    val historyClaimed: Boolean = false
) {
    val active: Boolean get() = phase == FocusPhase.RUNNING || phase == FocusPhase.PAUSED

    fun tick(elapsedMs: Long, wallMs: Long, currentBoot: Int): FocusTimer {
        if (!active) return this
        // Never compare elapsed clocks from different boots or credit time while powered off.
        if (bootCount != currentBoot || currentBoot < 0) {
            return copy(phase = FocusPhase.INTERRUPTED, deadlineElapsedMs = 0)
        }
        if (phase != FocusPhase.RUNNING) return this
        val left = (deadlineElapsedMs - elapsedMs).coerceIn(0, totalMs)
        return if (left == 0L) copy(
            phase = FocusPhase.COMPLETED, remainingMs = 0, deadlineElapsedMs = 0,
            completionWallMs = wallMs - (elapsedMs - deadlineElapsedMs).coerceAtLeast(0)
        ) else copy(remainingMs = left)
    }

    fun pause(elapsedMs: Long, wallMs: Long, currentBoot: Int): FocusTimer {
        val current = tick(elapsedMs, wallMs, currentBoot)
        return if (current.phase == FocusPhase.RUNNING) {
            current.copy(phase = FocusPhase.PAUSED, deadlineElapsedMs = 0)
        } else current
    }

    fun resume(elapsedMs: Long, currentBoot: Int): FocusTimer =
        if (phase == FocusPhase.PAUSED && bootCount == currentBoot && currentBoot >= 0) {
            copy(phase = FocusPhase.RUNNING, deadlineElapsedMs = elapsedMs + remainingMs)
        } else this

    fun cancel(): FocusTimer = if (active) copy(
        phase = FocusPhase.CANCELED, deadlineElapsedMs = 0
    ) else this

    /** Mark runtime state only after the idempotent history transaction has succeeded. */
    fun claimHistory(): FocusTimer? =
        if (phase == FocusPhase.COMPLETED && !historyClaimed) copy(historyClaimed = true) else null

    companion object {
        fun start(id: String, minutes: Int, elapsedMs: Long, boot: Int): FocusTimer {
            val duration = minutes.coerceIn(1, 180) * 60_000L
            return FocusTimer(id, duration, duration, elapsedMs + duration, boot, FocusPhase.RUNNING)
        }
    }
}
