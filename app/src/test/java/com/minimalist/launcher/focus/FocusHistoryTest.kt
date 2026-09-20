package com.minimalist.launcher.focus

import org.junit.Assert.*
import org.junit.Test

class FocusHistoryTest {
    private val date = "2026-09-17"
    private fun completed(id: String = "session") = FocusTimer.start(id, 5, 0, 1)
        .tick(300_000, 1_000_000, 1)

    @Test fun deathBeforeHistoryCommitCanRetry() {
        val stored = completed()
        // A failed transaction changes neither history nor its marker.
        assertEquals("$date\u000112", FocusHistory.record("$date\u00017", null, stored, date))
        assertEquals("$date\u000112", FocusHistory.record("$date\u00017", null, stored.copy(), date))
    }

    @Test fun deathAfterHistoryCommitBeforeRuntimeClaimDoesNotDoubleCredit() {
        val stored = completed()
        val history = FocusHistory.record(null, null, stored, date)
        assertEquals("$date\u00015", history)
        assertNull(FocusHistory.record(history, stored.sessionId, stored.copy(), date))
    }

    @Test fun subsequentSessionAddsMinutesAndLegacyClaimsStayClaimed() {
        assertEquals("$date\u000110", FocusHistory.record("$date\u00015", "previous", completed(), date))
        assertNull(FocusHistory.record(null, null, completed().copy(historyClaimed = true), date))
    }

    @Test fun canceledInterruptedAndRunningSessionsAreNeverCredited() {
        val running = FocusTimer.start("s", 5, 0, 1)
        listOf(running, running.cancel(), running.tick(0, 0, 2)).forEach {
            assertNull(FocusHistory.record(null, null, it, date))
        }
    }

    @Test fun retainsNewestNinetyDaysAndToleratesMalformedEntries() {
        val old = (1..99).joinToString("\n") { "2025-${it.toString().padStart(3, '0')}\u00011" }
        val history = requireNotNull(FocusHistory.record("$old\nbad\ninvalid\u0001oops", null, completed(), date))
        assertEquals(90, history.lines().size)
        assertTrue(history.endsWith("$date\u00015"))
        assertFalse(history.contains("bad"))
    }
}
