package com.minimalist.launcher.focus

import org.junit.Assert.*
import org.junit.Test

class FocusTimerTest {
    @Test fun persistedDeadlineSurvivesProcessDeathAndWallClockChanges() {
        val stored = FocusTimer.start("session", 5, 10_000, 4)
        val restored = stored.copy().tick(70_000, 900_000_000, 4)
        assertEquals(240_000L, restored.remainingMs)
        assertEquals(310_000L, restored.deadlineElapsedMs)
        assertEquals(FocusPhase.RUNNING, restored.phase)
    }

    @Test fun pauseDoesNotCountBackgroundTimeAndResumeUsesRemainder() {
        val paused = FocusTimer.start("s", 1, 1000, 1).pause(21_000, 21_000, 1)
        assertEquals(40_000L, paused.remainingMs)
        assertEquals(paused, paused.tick(90_000, 90_000, 1))
        val resumed = paused.resume(90_000, 1)
        assertEquals(130_000L, resumed.deadlineElapsedMs)
        assertEquals(FocusPhase.COMPLETED, resumed.tick(130_000, 130_000, 1).phase)
    }

    @Test fun rebootInterruptsRatherThanAwardingCompletion() {
        val running = FocusTimer.start("s", 1, 1000, 2)
        assertEquals(FocusPhase.INTERRUPTED, running.tick(100_000, 1_000_000, 3).phase)
        assertEquals(FocusPhase.INTERRUPTED, running.pause(2000, 2000, 2).tick(100, 999, 3).phase)
        assertNull(running.tick(100, 1_000_000, 3).claimHistory())
    }

    @Test fun completionClaimIsAtMostOnceAndPauseAtDeadlineCompletes() {
        val finished = FocusTimer.start("s", 1, 0, 1).pause(65_000, 165_000, 1)
        assertEquals(FocusPhase.COMPLETED, finished.phase)
        assertEquals(160_000L, finished.completionWallMs)
        val claimed = requireNotNull(finished.claimHistory())
        assertNull(claimed.tick(100_000, 200_000, 1).claimHistory())
    }

    @Test fun cancelNeverCompletesAndDuplicateResumeDoesNotExtendDeadline() {
        val running = FocusTimer.start("s", 1, 1000, 1)
        assertEquals(running, running.resume(10_000, 1))
        val canceled = running.cancel()
        assertEquals(canceled, canceled.tick(1_000_000, 1_000_000, 1))
        assertNull(canceled.claimHistory())
    }

    @Test fun invalidDurationIsClampedAndUnknownBootCannotRecover() {
        assertEquals(60_000L, FocusTimer.start("s", 0, 0, 1).totalMs)
        assertEquals(180 * 60_000L, FocusTimer.start("s", 999, 0, 1).totalMs)
        assertEquals(FocusPhase.INTERRUPTED, FocusTimer.start("s", 1, 0, -1).tick(1, 1, -1).phase)
    }
}
