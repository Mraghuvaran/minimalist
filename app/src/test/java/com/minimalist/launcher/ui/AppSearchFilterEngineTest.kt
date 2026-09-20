package com.minimalist.launcher.ui

import com.minimalist.launcher.data.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchFilterEngineTest {

    private val appA = AppInfo(packageName = "com.app.alpha", className = ".Main", originalName = "Alpha Music")
    private val appB = AppInfo(packageName = "com.app.beta", className = ".Main", originalName = "Beta Browser")
    private val appC = AppInfo(packageName = "com.app.gamma", className = ".Main", originalName = "Gamma Camera")

    @Test
    fun testNormalizeQuery() {
        assertEquals("hello world", normalizeQuery("   Hello    World   "))
    }

    @Test
    fun testEditDistance1() {
        assertTrue(editDistance1("camera", "camera"))
        assertTrue(editDistance1("camra", "camera"))
        assertTrue(editDistance1("camera", "camerax"))
        assertTrue(editDistance1("camara", "camera"))
        assertFalse(editDistance1("camxxx", "camera"))
    }

    @Test
    fun testFuzzyContains() {
        assertTrue(fuzzyContains("gamma camera", "camra"))
        assertTrue(fuzzyContains("spotify music", "spotfy"))
        assertFalse(fuzzyContains("alpha", "zzzzz"))
    }

    @Test
    fun testMatchTokenPriority() {
        val exact = matchToken("camera", "camera", "camera")
        assertNotNull(exact)

        val prefix = matchToken("camera", "camera", "cam")
        assertNotNull(prefix)
        assertTrue(exact!!.first > prefix!!.first)

        val wordStart = matchToken("gamma camera", "gamma camera", "cam")
        assertNotNull(wordStart)
    }

    @Test
    fun testEmptyQueryReturnsSortedByDefault() {
        val apps = listOf(appC, appA, appB)
        val snapshot = PrefsSnapshot(favs = setOf(appB.packageName))
        val results = AppSearchFilterEngine.filterAndRank(
            apps = apps,
            queryRaw = "",
            prefsSnapshot = snapshot,
            showHidden = false,
            bedtimeActive = false,
            workActive = false,
            workHide = emptySet(),
            launchCounts = mapOf(appA.packageName to 10)
        )

        // appB is favorite so it should come first
        assertEquals(appB.packageName, results[0].info.packageName)
        // appA has 10 launches vs appC with 0, so appA comes next
        assertEquals(appA.packageName, results[1].info.packageName)
        assertEquals(appC.packageName, results[2].info.packageName)
    }

    @Test
    fun testFilteringByQueryAndFuzzyMatch() {
        val apps = listOf(appA, appB, appC)
        val snapshot = PrefsSnapshot()
        // Query typo for "Music" -> "musc"
        val results = AppSearchFilterEngine.filterAndRank(
            apps = apps,
            queryRaw = "musc",
            prefsSnapshot = snapshot,
            showHidden = false,
            bedtimeActive = false,
            workActive = false,
            workHide = emptySet(),
            launchCounts = emptyMap()
        )

        assertEquals(1, results.size)
        assertEquals("Alpha Music", results[0].displayName)
    }

    @Test
    fun testBedtimeFiltersNonFavorites() {
        val apps = listOf(appA, appB)
        val snapshot = PrefsSnapshot(favs = setOf(appA.packageName))
        val results = AppSearchFilterEngine.filterAndRank(
            apps = apps,
            queryRaw = "",
            prefsSnapshot = snapshot,
            showHidden = false,
            bedtimeActive = true,
            workActive = false,
            workHide = emptySet(),
            launchCounts = emptyMap()
        )

        assertEquals(1, results.size)
        assertEquals(appA.packageName, results[0].info.packageName)
    }

    @Test
    fun testWorkModeHidesWorkApp() {
        val apps = listOf(appA, appB)
        val snapshot = PrefsSnapshot()
        val results = AppSearchFilterEngine.filterAndRank(
            apps = apps,
            queryRaw = "",
            prefsSnapshot = snapshot,
            showHidden = false,
            bedtimeActive = false,
            workActive = true,
            workHide = setOf(appB.packageName),
            launchCounts = emptyMap()
        )

        assertEquals(1, results.size)
        assertEquals(appA.packageName, results[0].info.packageName)
    }

    @Test
    fun testCustomDisplayNameAndAliasHighlight() {
        val apps = listOf(appA)
        val snapshot = PrefsSnapshot(names = mapOf(appA.packageName to "Tunes"))
        val results = AppSearchFilterEngine.filterAndRank(
            apps = apps,
            queryRaw = "alpha",
            prefsSnapshot = snapshot,
            showHidden = false,
            bedtimeActive = false,
            workActive = false,
            workHide = emptySet(),
            launchCounts = emptyMap()
        )

        assertEquals(1, results.size)
        assertEquals("Tunes", results[0].displayName)
        assertEquals("Alpha Music", results[0].alias)
    }
}
