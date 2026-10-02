package com.minimalist.launcher

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.minimalist.launcher.data.AppInfo
import com.minimalist.launcher.data.BackupManager
import com.minimalist.launcher.data.FavoriteOrder
import com.minimalist.launcher.data.GridSize
import com.minimalist.launcher.data.LauncherPrefs
import com.minimalist.launcher.data.PrefKeys
import com.minimalist.launcher.data.uniquePackageApps
import com.minimalist.launcher.ui.DisplayApp
import com.minimalist.launcher.ui.visibleInLauncher
import com.minimalist.launcher.ui.visibleSuggestions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression coverage for data/privacy invariants:
 * - backups carry consistent PIN hash/salt pairs and never restore device-local widget IDs
 * - export reads persisted values, not subscription-dependent UI defaults
 * - search and suggestions respect bedtime/work visibility
 * - app lists are unique per package (persisted keys and launch actions are package-scoped)
 */
class DataPrivacyRegressionTest {

    // ---- Backup / restore consistency ------------------------------------

    @Test
    fun `v1 unsalted pin restores without a stale salt`() = runTest {
        val store = FakeDataStore.store()
        val prefs = LauncherPrefs(store)
        store.edit {
            it[PrefKeys.PIN_SALT] = "stale-salt"
            it[PrefKeys.PIN_HASH] = "old-hash"
        }
        val restored = BackupManager.parse(
            """{"v":1,"pinHash":"legacy-unhashed"}"""
        )!!
        assertNull("v1 backups have no salt; parse must not invent one", restored.pinSalt)
        prefs.restoreAll(restored)
        val p = store.data.first()
        assertEquals("legacy-unhashed", p[PrefKeys.PIN_HASH])
        assertNull("orphan salt would corrupt legacy hash checks", p[PrefKeys.PIN_SALT])
    }

    @Test
    fun `missing pin in backup preserves current credentials`() = runTest {
        val store = FakeDataStore.store()
        val prefs = LauncherPrefs(store)
        store.edit {
            it[PrefKeys.PIN_SALT] = "current-salt"
            it[PrefKeys.PIN_HASH] = "current-hash"
        }
        prefs.restoreAll(BackupManager.parse("""{"v":2}""")!!)
        val p = store.data.first()
        assertEquals("current-hash", p[PrefKeys.PIN_HASH])
        assertEquals("current-salt", p[PrefKeys.PIN_SALT])
    }

    @Test
    fun `widget id is not exported and not restored`() = runTest {
        val store = FakeDataStore.store()
        val prefs = LauncherPrefs(store)
        store.edit { it[PrefKeys.WIDGET_ID] = 77 }
        val json = BackupManager.export(prefs.backupSnapshot())
        assertEquals(-1, BackupManager.parse(json)!!.widgetId)
        prefs.restoreAll(BackupManager.parse("""{"v":2,"widgetId":999}""")!!)
        assertEquals(77, store.data.first()[PrefKeys.WIDGET_ID])
    }

    @Test
    fun `restore coerces and defaults mode windows`() = runTest {
        val store = FakeDataStore.store()
        val prefs = LauncherPrefs(store)
        prefs.restoreAll(
            BackupManager.parse(
                """{"v":2,"bedtimeStart":99,"bedtimeEnd":-3,"workStart":31,"workEnd":0}"""
            )!!
        )
        val p = store.data.first()
        assertEquals(23, p[PrefKeys.BEDTIME_START])
        assertEquals(0, p[PrefKeys.BEDTIME_END])
        assertEquals(23, p[PrefKeys.WORK_START])
        assertEquals(0, p[PrefKeys.WORK_END])
    }

    @Test
    fun `export writes persisted values not ui defaults`() = runTest {
        val store = FakeDataStore.store()
        val prefs = LauncherPrefs(store)
        store.edit {
            it[PrefKeys.FAVORITES] = setOf("com.a")
            it[PrefKeys.SHOW_ICONS] = true
            it[PrefKeys.CLOCK_24H] = false
            it[PrefKeys.WORK_HIDE] = setOf("com.b")
            it[PrefKeys.FOCUS_PRESETS] = "10,20"
            it[PrefKeys.CUSTOM_NAMES] = "com.a\u0001Renamed"
        }
        val parsed = BackupManager.parse(
            BackupManager.export(prefs.backupSnapshot(), includePin = false)
        )!!
        assertEquals(setOf("com.a"), parsed.favorites)
        assertTrue(parsed.showIcons)
        assertFalse(parsed.clock24h)
        assertEquals(setOf("com.b"), parsed.workHide)
        assertEquals(listOf(10, 20), parsed.focusPresets)
        assertEquals(mapOf("com.a" to "Renamed"), parsed.customNames)
        assertNull(parsed.pinHash)
        assertNull(parsed.pinSalt)
    }

    @Test
    fun `favorite order roundtrips and drops stale entries`() {
        val payload = BackupManager.parse(
            BackupManager.export(
                com.minimalist.launcher.data.BackupPayload(
                    favorites = setOf("com.a", "com.b"),
                    favoriteOrder = listOf("com.b", "com.a", "com.gone")
                )
            )
        )!!
        assertEquals(listOf("com.b", "com.a"), payload.favoriteOrder)
        assertEquals(emptySet<String>(), payload.hidden)
    }

    @Test
    fun `salted pin and legacy replacement both verify from stored pairs`() = runTest {
        val prefs = LauncherPrefs(FakeDataStore.store())
        prefs.setPin("1234")
        assertTrue(prefs.verifyPin("1234"))
        assertFalse(prefs.verifyPin("9876"))
        val exported = prefs.backupSnapshot()
        prefs.restoreAll(com.minimalist.launcher.data.BackupPayload(pinSalt = "orphan"))
        assertTrue(prefs.verifyPin("1234"))
        assertEquals(exported.pinSalt, prefs.backupSnapshot().pinSalt)
        val legacyHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest("5678".toByteArray()).joinToString("") { "%02x".format(it) }
        prefs.restoreAll(com.minimalist.launcher.data.BackupPayload(pinHash = legacyHash))
        assertTrue(prefs.verifyPin("5678"))
        assertFalse(prefs.verifyPin("1234"))
    }

    @Test
    fun `empty restored history clears persisted history and order is replaced`() = runTest {
        val prefs = LauncherPrefs(FakeDataStore.store())
        prefs.setQuoteHistory(listOf("old quote"))
        prefs.setFavoriteOrder(listOf("com.b", "com.a"))
        prefs.restoreAll(com.minimalist.launcher.data.BackupPayload(favorites = setOf("com.a", "com.b")))
        assertTrue(prefs.quoteHistory.first().isEmpty())
        assertEquals(listOf("com.a", "com.b"), prefs.favoriteOrder.first())
    }

    // ---- Search / suggestions privacy filtering ---------------------------

    private fun app(
        pkg: String = "com.x",
        name: String = pkg,
        fav: Boolean = false,
        hidden: Boolean = false
    ) = DisplayApp(
        info = AppInfo(pkg, "$pkg.MainActivity", name),
        displayName = name,
        isFavorite = fav,
        isHidden = hidden,
        isLocked = false,
        lowerDisplay = name.lowercase(),
        lowerOriginal = name.lowercase()
    )

    @Test
    fun `search hides apps hidden by bedtime and work`() {
        val app = app("com.game", "Game")
        assertFalse(visibleInLauncher(app, false, bedtimeActive = true, workActive = false, workHide = emptySet()))
        assertFalse(visibleInLauncher(app, false, bedtimeActive = false, workActive = true, workHide = setOf("com.game")))
        assertTrue(visibleInLauncher(app, false, bedtimeActive = false, workActive = false, workHide = emptySet()))
        assertFalse(visibleInLauncher(app, false, bedtimeActive = true, workActive = true, workHide = emptySet()))
        assertTrue("explicit show-hidden overrides", visibleInLauncher(app(pkg = "com.h", hidden = true), true, false, false, emptySet()))
    }

    @Test
    fun `suggestions respect modes and never leak disabled state`() {
        val suggestions = listOf(app("com.a"), app("com.b"), app("com.c"), app("com.d"), app("com.e"))
        assertEquals(
            listOf("com.a", "com.b", "com.c", "com.d"),
            visibleSuggestions(suggestions, enabled = true, false, false, emptySet())
                .map { it.info.packageName }
        )
        assertTrue(visibleSuggestions(suggestions, enabled = false, false, false, emptySet()).isEmpty())
        val filtered = visibleSuggestions(
            listOf(app("com.game"), app("com.fav", fav = true)),
            enabled = true, bedtimeActive = true, workActive = false, workHide = emptySet()
        )
        assertEquals(listOf("com.fav"), filtered.map { it.info.packageName })
        val work = visibleSuggestions(
            suggestions, enabled = true, false, workActive = true, workHide = setOf("com.a", "com.b", "com.c")
        )
        assertFalse(work.any { it.info.packageName == "com.a" })
    }

    // ---- App identity ------------------------------------------------------

    @Test
    fun `duplicate launcher activities collapse to one package entry`() {
        val apps = listOf(
            AppInfo("com.b", "com.b.Two", "B"),
            AppInfo("com.a", "com.a.Alias", "A"),
            AppInfo("com.a", "com.a.Main", "A"),
            AppInfo("com.c", "com.c.Main", "C")
        )
        val unique = uniquePackageApps(apps)
        assertEquals(listOf("com.a", "com.b", "com.c"), unique.map { it.packageName })
        assertEquals(listOf("com.a.Alias", "com.b.Two", "com.c.Main"), unique.map { it.className })
    }

    @Test
    fun `case insensitive label sort is stable`() {
        val apps = listOf(
            AppInfo("com.z", "com.z.Main", "zebra"),
            AppInfo("com.a", "com.a.Main", "Apple"),
            AppInfo("com.m", "com.m.Main", "mango")
        )
        assertEquals(
            listOf("com.a", "com.m", "com.z"),
            uniquePackageApps(apps).map { it.packageName }
        )
    }

    // ---- FavoriteOrder shared by restore/export -----------------------------

    @Test
    fun `ordered appends unknown favorites alphabetically and keeps known order`() {
        assertEquals(
            listOf("com.b", "com.a", "com.c"),
            FavoriteOrder.ordered(setOf("com.a", "com.b", "com.c"), listOf("com.b"))
        )
        assertEquals(listOf("com.x"), FavoriteOrder.ordered(setOf("com.x"), listOf("com.x")))
        assertEquals(emptyList<String>(), FavoriteOrder.ordered(emptySet(), listOf("com.x")))
    }

    @Test
    fun `move clamps to bounds and ignores missing package`() {
        val list = listOf("a", "b", "c")
        assertEquals(listOf("b", "c", "a"), FavoriteOrder.move(list, "a", 5))
        assertEquals(list, FavoriteOrder.move(list, "a", -5))
        assertEquals(list, FavoriteOrder.move(list, "zz", 1))
        assertEquals(list, FavoriteOrder.move(list, "a", 0))
    }

    // ---- Grid density -------------------------------------------------------

    @Test
    fun `grid size roundtrips through a backup`() = runTest {
        val prefs = LauncherPrefs(FakeDataStore.store())
        prefs.restoreAll(com.minimalist.launcher.data.BackupPayload(gridSize = "large"))
        assertEquals(GridSize.LARGE, prefs.gridSize.first())
        val parsed = BackupManager.parse(
            BackupManager.export(prefs.backupSnapshot(), includePin = false)
        )!!
        assertEquals("large", parsed.gridSize)
    }

    @Test
    fun `garbage or missing grid size in a backup falls back to default`() = runTest {
        val prefs = LauncherPrefs(FakeDataStore.store())
        prefs.restoreAll(BackupManager.parse("""{"v":2,"gridSize":"gigantic"}""")!!)
        assertEquals(GridSize.DEFAULT, prefs.gridSize.first())
        val bare = LauncherPrefs(FakeDataStore.store())
        bare.restoreAll(BackupManager.parse("""{"v":2}""")!!)
        assertEquals(GridSize.DEFAULT, bare.gridSize.first())
    }
}

private object FakeDataStore {
    fun store(): androidx.datastore.core.DataStore<Preferences> = object : androidx.datastore.core.DataStore<Preferences> {
        private val state = kotlinx.coroutines.flow.MutableStateFlow(
            androidx.datastore.preferences.core.emptyPreferences()
        )
        private val mutex = kotlinx.coroutines.sync.Mutex()
        override val data: kotlinx.coroutines.flow.Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            mutex.lock()
            return try {
                transform(state.value).also { state.value = it }
            } finally {
                mutex.unlock()
            }
        }
    }
}
