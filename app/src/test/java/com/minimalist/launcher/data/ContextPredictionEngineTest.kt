package com.minimalist.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextPredictionEngineTest {

    private val newsApp = AppInfo("com.google.android.apps.magazines", ".Main", "Google News")
    private val workApp = AppInfo("com.slack", ".Main", "Slack")
    private val musicApp = AppInfo("com.spotify.music", ".Main", "Spotify")
    private val bookApp = AppInfo("com.amazon.kindle", ".Main", "Kindle")

    @Test
    fun testTimeSlotDivision() {
        assertEquals(ContextPredictionEngine.TimeSlot.MORNING, ContextPredictionEngine.getTimeSlot(8))
        assertEquals(ContextPredictionEngine.TimeSlot.AFTERNOON, ContextPredictionEngine.getTimeSlot(14))
        assertEquals(ContextPredictionEngine.TimeSlot.EVENING, ContextPredictionEngine.getTimeSlot(20))
        assertEquals(ContextPredictionEngine.TimeSlot.NIGHT, ContextPredictionEngine.getTimeSlot(1))
    }

    @Test
    fun testMorningPredictionBoost() {
        val apps = listOf(newsApp, workApp, musicApp, bookApp)
        val candidates = listOf(workApp.packageName, newsApp.packageName)
        val launchCounts = mapOf(workApp.packageName to 2, newsApp.packageName to 2)

        val ranked = ContextPredictionEngine.rankPredictions(
            candidatePackages = candidates,
            apps = apps,
            launchCounts = launchCounts,
            hourOfDay = 8 // Morning
        )

        // News should be boosted in the morning
        assertEquals(newsApp.packageName, ranked[0])
    }

    @Test
    fun testAfternoonWorkBoost() {
        val apps = listOf(newsApp, workApp, musicApp, bookApp)
        val candidates = listOf(musicApp.packageName, workApp.packageName)
        val launchCounts = mapOf(musicApp.packageName to 2, workApp.packageName to 2)

        val ranked = ContextPredictionEngine.rankPredictions(
            candidatePackages = candidates,
            apps = apps,
            launchCounts = launchCounts,
            hourOfDay = 15 // Afternoon
        )

        // Work app should be boosted in the afternoon
        assertEquals(workApp.packageName, ranked[0])
    }

    @Test
    fun testNightReadingBoost() {
        val apps = listOf(newsApp, workApp, musicApp, bookApp)
        val candidates = listOf(workApp.packageName, bookApp.packageName)
        val launchCounts = mapOf(workApp.packageName to 5, bookApp.packageName to 5)

        val ranked = ContextPredictionEngine.rankPredictions(
            candidatePackages = candidates,
            apps = apps,
            launchCounts = launchCounts,
            hourOfDay = 23 // Night
        )

        // Book/Kindle app should be boosted at night
        assertEquals(bookApp.packageName, ranked[0])
    }
}
