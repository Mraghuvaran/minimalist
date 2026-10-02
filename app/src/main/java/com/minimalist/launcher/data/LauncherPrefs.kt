package com.minimalist.launcher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

val Context.launcherDataStore: DataStore<Preferences> by preferencesDataStore(name = "launcher_prefs")

object PrefKeys {
    val FAVORITES = stringSetPreferencesKey("favorites")
    val HIDDEN = stringSetPreferencesKey("hidden")
    val LOCKED = stringSetPreferencesKey("locked")
    val PIN_HASH = stringPreferencesKey("pin_hash")
    val PIN_SALT = stringPreferencesKey("pin_salt")
    val SHOW_ICONS = booleanPreferencesKey("show_icons")
    val COLOURFUL_ICONS = booleanPreferencesKey("colourful_icons")
    val CUSTOM_NAMES = stringPreferencesKey("custom_names_v1")
    val OPENS_DATE = stringPreferencesKey("opens_date")
    val OPENS_COUNT = intPreferencesKey("opens_count")
    val QUOTE_HISTORY = stringPreferencesKey("quote_history_v1")
    val BEDTIME_ENABLED = booleanPreferencesKey("bedtime_enabled")
    val BEDTIME_START = intPreferencesKey("bedtime_start")
    val BEDTIME_END = intPreferencesKey("bedtime_end")
    val WORK_ENABLED = booleanPreferencesKey("work_enabled")
    val WORK_START = intPreferencesKey("work_start")
    val WORK_END = intPreferencesKey("work_end")
    val WORK_HIDE = stringSetPreferencesKey("work_hide")
    val SUGGESTIONS_ENABLED = booleanPreferencesKey("suggestions_enabled")
    val WIDGET_ID = intPreferencesKey("widget_id")
    val CLOCK_24H = booleanPreferencesKey("clock_24h")
    val FOCUS_PRESETS = stringPreferencesKey("focus_presets_v1")
    val FOCUS_HISTORY = stringPreferencesKey("focus_history_v1")
    val LAUNCH_COUNTS = stringPreferencesKey("launch_counts_v1")
    val FAVORITE_ORDER = stringPreferencesKey("favorite_order_v1")
    val FOCUS_DND = booleanPreferencesKey("focus_dnd")
    val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
    val CONTRAST_LEVEL = intPreferencesKey("contrast_level_v1") // 0: 100%, 1: 80%, 2: 65% (E-ink calm)
    val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
    val SOUNDS_ENABLED = booleanPreferencesKey("sounds_enabled")
    val FOCUS_MUSIC = booleanPreferencesKey("focus_music")
    val GRID_SIZE = stringPreferencesKey("grid_size_v1")
}

class LauncherPrefs internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.launcherDataStore)

    internal val preferences: Flow<Preferences> = store.data

    /** Read credentials together; separate hash/salt flows can observe different edits. */
    val pinCredentials: Flow<Pair<String?, String?>> = store.data
        .map { it[PrefKeys.PIN_HASH] to it[PrefKeys.PIN_SALT] }

    /** A single persisted snapshot, never subscription-dependent UI defaults. */
    suspend fun backupSnapshot(): BackupPayload = backupSnapshot(store.data.first())

    internal fun backupSnapshot(p: Preferences): BackupPayload = BackupPayload(
        favorites = p[PrefKeys.FAVORITES] ?: emptySet(),
        hidden = p[PrefKeys.HIDDEN] ?: emptySet(),
        locked = p[PrefKeys.LOCKED] ?: emptySet(),
        customNames = decodeNames(p[PrefKeys.CUSTOM_NAMES]),
        showIcons = p[PrefKeys.SHOW_ICONS] ?: false,
        colourfulIcons = p[PrefKeys.COLOURFUL_ICONS] ?: true,
        bedtimeEnabled = p[PrefKeys.BEDTIME_ENABLED] ?: false,
        bedtimeStart = p[PrefKeys.BEDTIME_START] ?: 23,
        bedtimeEnd = p[PrefKeys.BEDTIME_END] ?: 6,
        workEnabled = p[PrefKeys.WORK_ENABLED] ?: false,
        workStart = p[PrefKeys.WORK_START] ?: 9,
        workEnd = p[PrefKeys.WORK_END] ?: 17,
        workHide = p[PrefKeys.WORK_HIDE] ?: emptySet(),
        pinHash = p[PrefKeys.PIN_HASH],
        pinSalt = p[PrefKeys.PIN_SALT],
        suggestionsEnabled = p[PrefKeys.SUGGESTIONS_ENABLED] ?: false,
        // Widget bindings are host/device-local, not portable backup data.
        widgetId = -1,
        clock24h = p[PrefKeys.CLOCK_24H] ?: true,
        focusPresets = decodeIntList(p[PrefKeys.FOCUS_PRESETS]) ?: listOf(5, 15, 25, 50),
        quoteHistory = p[PrefKeys.QUOTE_HISTORY]?.lines()?.filter { it.isNotBlank() } ?: emptyList(),
        favoriteOrder = decodeStringList(p[PrefKeys.FAVORITE_ORDER]),
        gridSize = GridSize.fromKey(p[PrefKeys.GRID_SIZE]).key
    )

    val favorites: Flow<Set<String>> = store.data
        .map { it[PrefKeys.FAVORITES] ?: emptySet() }

    val hidden: Flow<Set<String>> = store.data
        .map { it[PrefKeys.HIDDEN] ?: emptySet() }

    val locked: Flow<Set<String>> = store.data
        .map { it[PrefKeys.LOCKED] ?: emptySet() }

    val pinHash: Flow<String?> = store.data
        .map { it[PrefKeys.PIN_HASH] }

    val showIcons: Flow<Boolean> = store.data
        .map { it[PrefKeys.SHOW_ICONS] ?: false }

    /** true = original app colours (default), false = desaturated monochrome. */
    val colourfulIcons: Flow<Boolean> = store.data
        .map { it[PrefKeys.COLOURFUL_ICONS] ?: true }

    val customNames: Flow<Map<String, String>> = store.data
        .map { prefs -> decodeNames(prefs[PrefKeys.CUSTOM_NAMES]) }

    val quoteHistory: Flow<List<String>> = store.data
        .map { prefs ->
            prefs[PrefKeys.QUOTE_HISTORY]?.lines()?.filter { it.isNotBlank() } ?: emptyList()
        }

    val bedtimeEnabled: Flow<Boolean> = store.data
        .map { it[PrefKeys.BEDTIME_ENABLED] ?: false }

    val bedtimeStart: Flow<Int> = store.data
        .map { it[PrefKeys.BEDTIME_START] ?: 23 }

    val bedtimeEnd: Flow<Int> = store.data
        .map { it[PrefKeys.BEDTIME_END] ?: 6 }

    val workEnabled: Flow<Boolean> = store.data
        .map { it[PrefKeys.WORK_ENABLED] ?: false }

    val workStart: Flow<Int> = store.data
        .map { it[PrefKeys.WORK_START] ?: 9 }

    val workEnd: Flow<Int> = store.data
        .map { it[PrefKeys.WORK_END] ?: 17 }

    val workHide: Flow<Set<String>> = store.data
        .map { it[PrefKeys.WORK_HIDE] ?: emptySet() }

    val suggestionsEnabled: Flow<Boolean> = store.data
        .map { it[PrefKeys.SUGGESTIONS_ENABLED] ?: false }

    val widgetId: Flow<Int> = store.data
        .map { it[PrefKeys.WIDGET_ID] ?: -1 }

    val clock24h: Flow<Boolean> = store.data
        .map { it[PrefKeys.CLOCK_24H] ?: true }

    val focusPresets: Flow<List<Int>> = store.data
        .map { decodeIntList(it[PrefKeys.FOCUS_PRESETS]) ?: listOf(5, 15, 25, 50) }

    val focusHistory: Flow<Map<String, Int>> = store.data
        .map { decodeIntMap(it[PrefKeys.FOCUS_HISTORY]) }

    val launchCounts: Flow<Map<String, Int>> = store.data
        .map { decodeIntMap(it[PrefKeys.LAUNCH_COUNTS]) }

    val favoriteOrder: Flow<List<String>> = store.data
        .map { prefs -> decodeStringList(prefs[PrefKeys.FAVORITE_ORDER]) }

    val focusDnd: Flow<Boolean> = store.data
        .map { it[PrefKeys.FOCUS_DND] ?: false }

    val biometricEnabled: Flow<Boolean> = store.data
        .map { it[PrefKeys.BIOMETRIC_ENABLED] ?: true }

    val contrastLevel: Flow<Int> = store.data
        .map { it[PrefKeys.CONTRAST_LEVEL] ?: 0 }

    val hapticsEnabled: Flow<Boolean> = store.data
        .map { it[PrefKeys.HAPTICS_ENABLED] ?: true }

    val soundsEnabled: Flow<Boolean> = store.data
        .map { it[PrefKeys.SOUNDS_ENABLED] ?: true }

    /** Device-local feel pref (like haptics/sounds): soft ambient loop during focus. */
    val focusMusic: Flow<Boolean> = store.data
        .map { it[PrefKeys.FOCUS_MUSIC] ?: true }

    val pinSalt: Flow<String?> = store.data
        .map { it[PrefKeys.PIN_SALT] }

    /** Home grid density; unknown keys fall back to [GridSize.DEFAULT]. */
    val gridSize: Flow<GridSize> = store.data
        .map { GridSize.fromKey(it[PrefKeys.GRID_SIZE]) }

    suspend fun registerOpen(today: String): Int {
        var count = 0
        store.edit { prefs ->
            count = if (prefs[PrefKeys.OPENS_DATE] == today) {
                (prefs[PrefKeys.OPENS_COUNT] ?: 0) + 1
            } else {
                1
            }
            prefs[PrefKeys.OPENS_DATE] = today
            prefs[PrefKeys.OPENS_COUNT] = count
        }
        return count
    }

    suspend fun setQuoteHistory(history: List<String>) {
        store.edit { prefs ->
            prefs[PrefKeys.QUOTE_HISTORY] = history
                .map { it.replace("\n", " ").trim() }
                .filter { it.isNotBlank() }
                .takeLast(60)
                .joinToString("\n")
        }
    }

    suspend fun toggleInSet(key: Preferences.Key<Set<String>>, pkg: String, current: Set<String>) {
        // Atomic: ignore potentially-stale UI snapshot, read stored value inside edit.
        store.edit { prefs ->
            val stored = prefs[key] ?: emptySet()
            prefs[key] = if (stored.contains(pkg)) stored - pkg else stored + pkg
        }
    }

    /** Idempotent add. [toggleInSet] would need the caller to know the prior state. */
    suspend fun addToSet(key: Preferences.Key<Set<String>>, pkg: String) {
        store.edit { prefs ->
            val stored = prefs[key] ?: emptySet()
            if (pkg !in stored) prefs[key] = stored + pkg
        }
    }

    suspend fun toggleInSet(key: Preferences.Key<Set<String>>, pkg: String) {
        store.edit { prefs ->
            val stored = prefs[key] ?: emptySet()
            prefs[key] = if (stored.contains(pkg)) stored - pkg else stored + pkg
        }
    }

    suspend fun setCustomName(pkg: String, name: String, current: Map<String, String>) {
        store.edit { prefs ->
            val stored = decodeNames(prefs[PrefKeys.CUSTOM_NAMES])
            val mutable = stored.toMutableMap()
            if (name.isBlank()) mutable.remove(pkg) else mutable[pkg] = name.trim()
            prefs[PrefKeys.CUSTOM_NAMES] = encodeNames(mutable)
        }
    }

    suspend fun setPin(pin: String) {
        val salt = newSalt()
        store.edit { prefs ->
            prefs[PrefKeys.PIN_SALT] = salt
            prefs[PrefKeys.PIN_HASH] = sha256(salt + ":" + pin)
        }
    }

    suspend fun clearPin() {
        store.edit { prefs ->
            prefs.remove(PrefKeys.PIN_HASH)
            prefs.remove(PrefKeys.PIN_SALT)
        }
    }

    suspend fun setShowIcons(show: Boolean) {
        store.edit { prefs ->
            prefs[PrefKeys.SHOW_ICONS] = show
        }
    }

    suspend fun setColourfulIcons(enabled: Boolean) {
        store.edit { prefs ->
            prefs[PrefKeys.COLOURFUL_ICONS] = enabled
        }
    }

    suspend fun setBedtime(enabled: Boolean, start: Int, end: Int) {
        store.edit { prefs ->
            prefs[PrefKeys.BEDTIME_ENABLED] = enabled
            prefs[PrefKeys.BEDTIME_START] = start.coerceIn(0, 23)
            prefs[PrefKeys.BEDTIME_END] = end.coerceIn(0, 23)
        }
    }

    suspend fun setWork(enabled: Boolean, start: Int, end: Int) {
        store.edit { prefs ->
            prefs[PrefKeys.WORK_ENABLED] = enabled
            prefs[PrefKeys.WORK_START] = start.coerceIn(0, 23)
            prefs[PrefKeys.WORK_END] = end.coerceIn(0, 23)
        }
    }

    suspend fun setSuggestionsEnabled(enabled: Boolean) {
        store.edit { prefs ->
            prefs[PrefKeys.SUGGESTIONS_ENABLED] = enabled
        }
    }

    suspend fun setWidgetId(id: Int) {
        store.edit { prefs ->
            prefs[PrefKeys.WIDGET_ID] = id
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        store.edit { prefs ->
            prefs[PrefKeys.BIOMETRIC_ENABLED] = enabled
        }
    }

    suspend fun setContrastLevel(level: Int) {
        store.edit { prefs ->
            prefs[PrefKeys.CONTRAST_LEVEL] = level.coerceIn(0, 2)
        }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        store.edit { prefs ->
            prefs[PrefKeys.HAPTICS_ENABLED] = enabled
        }
    }

    suspend fun setSoundsEnabled(enabled: Boolean) {
        store.edit { prefs ->
            prefs[PrefKeys.SOUNDS_ENABLED] = enabled
        }
    }

    suspend fun setFocusMusic(enabled: Boolean) {
        store.edit { prefs ->
            prefs[PrefKeys.FOCUS_MUSIC] = enabled
        }
    }

    suspend fun setClock24h(enabled: Boolean) {
        store.edit { prefs ->
            prefs[PrefKeys.CLOCK_24H] = enabled
        }
    }

    suspend fun setFocusPresets(presets: List<Int>) {
        val clean = presets.map { it.coerceIn(1, 180) }.distinct().sorted().take(6)
            .ifEmpty { listOf(5, 15, 25, 50) }
        store.edit { prefs ->
            prefs[PrefKeys.FOCUS_PRESETS] = clean.joinToString(",")
        }
    }

    suspend fun recordFocusSession(dateIso: String, minutes: Int) {
        if (dateIso.isBlank() || minutes <= 0) return
        store.edit { prefs ->
            val cur = decodeIntMap(prefs[PrefKeys.FOCUS_HISTORY]).toMutableMap()
            cur[dateIso] = (cur[dateIso] ?: 0) + minutes
            // keep last 90 days
            val trimmed = cur.toSortedMap().entries.toList().takeLast(90).associate { it.key to it.value }
            prefs[PrefKeys.FOCUS_HISTORY] = encodeIntMap(trimmed)
        }
    }

    suspend fun recordLaunch(pkg: String) {
        if (pkg.isBlank()) return
        store.edit { prefs ->
            val cur = decodeIntMap(prefs[PrefKeys.LAUNCH_COUNTS]).toMutableMap()
            cur[pkg] = ((cur[pkg] ?: 0) + 1).coerceAtMost(9999)
            // cap map size: drop lowest counts beyond 300 entries
            if (cur.size > 300) {
                val keep = cur.entries.sortedByDescending { it.value }.take(300)
                    .associate { it.key to it.value }
                cur.clear()
                cur.putAll(keep)
            }
            prefs[PrefKeys.LAUNCH_COUNTS] = encodeIntMap(cur)
        }
    }

    suspend fun restoreAll(b: BackupPayload) {
        store.edit { prefs ->
            prefs[PrefKeys.FAVORITES] = b.favorites
            prefs[PrefKeys.HIDDEN] = b.hidden
            prefs[PrefKeys.LOCKED] = b.locked
            prefs[PrefKeys.CUSTOM_NAMES] = encodeNames(b.customNames)
            prefs[PrefKeys.SHOW_ICONS] = b.showIcons
            prefs[PrefKeys.COLOURFUL_ICONS] = b.colourfulIcons
            prefs[PrefKeys.BEDTIME_ENABLED] = b.bedtimeEnabled
            prefs[PrefKeys.BEDTIME_START] = b.bedtimeStart.coerceIn(0, 23)
            prefs[PrefKeys.BEDTIME_END] = b.bedtimeEnd.coerceIn(0, 23)
            prefs[PrefKeys.WORK_ENABLED] = b.workEnabled
            prefs[PrefKeys.WORK_START] = b.workStart.coerceIn(0, 23)
            prefs[PrefKeys.WORK_END] = b.workEnd.coerceIn(0, 23)
            prefs[PrefKeys.WORK_HIDE] = b.workHide
            prefs[PrefKeys.SUGGESTIONS_ENABLED] = b.suggestionsEnabled
            // Keep the current device's widget binding. Imported IDs belong to another host.
            prefs[PrefKeys.CLOCK_24H] = b.clock24h
            prefs[PrefKeys.FOCUS_PRESETS] = b.focusPresets.filter { it in 1..180 }
                .distinct().sorted().take(6).ifEmpty { listOf(5, 15, 25, 50) }.joinToString(",")
            prefs[PrefKeys.QUOTE_HISTORY] = b.quoteHistory
                .map { it.replace("\r", " ").replace("\n", " ").trim() }
                .filter { it.isNotBlank() }.takeLast(60).joinToString("\n")
            prefs[PrefKeys.FAVORITE_ORDER] = FavoriteOrder.ordered(b.favorites, b.favoriteOrder)
                .joinToString("\u0001")
            prefs[PrefKeys.GRID_SIZE] = GridSize.fromKey(b.gridSize).key
            // Missing credentials preserve the current pair. A legacy unsalted hash MUST
            // remove any previous salt; an orphan salt must never alter the current PIN.
            if (!b.pinHash.isNullOrBlank()) {
                prefs[PrefKeys.PIN_HASH] = b.pinHash
                if (b.pinSalt.isNullOrBlank()) prefs.remove(PrefKeys.PIN_SALT)
                else prefs[PrefKeys.PIN_SALT] = b.pinSalt
            }
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val snapshot = store.data.first()
        return checkPin(pin, snapshot[PrefKeys.PIN_HASH], snapshot[PrefKeys.PIN_SALT])
    }

    fun checkPin(pin: String, hash: String?): Boolean {
        if (hash.isNullOrEmpty()) return false
        return sha256(pin) == hash
    }

    /** New salted check; falls back to legacy unsalted sha256(pin) for migration. */
    fun checkPin(pin: String, hash: String?, salt: String?): Boolean {
        if (hash.isNullOrEmpty()) return false
        if (!salt.isNullOrBlank()) {
            return sha256(salt + ":" + pin) == hash
        }
        // legacy
        return sha256(pin) == hash
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun newSalt(): String {
        val bytes = ByteArray(16)
        java.security.SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun encodeNames(map: Map<String, String>): String {
        return map.entries.joinToString("\n") { (k, v) ->
            k + "\u0001" + v.replace("\n", " ")
        }
    }

    private fun decodeNames(raw: String?): Map<String, String> {
        if (raw.isNullOrEmpty()) return emptyMap()
        return raw.lines().mapNotNull { line ->
            val sep = line.indexOf("\u0001")
            if (sep <= 0) null else line.substring(0, sep) to line.substring(sep + 1)
        }.toMap()
    }

    private fun encodeIntMap(map: Map<String, Int>): String {
        return map.entries.joinToString("\n") { (k, v) -> k + "\u0001" + v.toString() }
    }

    private fun decodeIntMap(raw: String?): Map<String, Int> {
        if (raw.isNullOrEmpty()) return emptyMap()
        return raw.lines().mapNotNull { line ->
            val sep = line.indexOf("\u0001")
            if (sep <= 0) null else {
                val v = line.substring(sep + 1).toIntOrNull() ?: return@mapNotNull null
                line.substring(0, sep) to v
            }
        }.toMap()
    }

    private fun decodeIntList(raw: String?): List<Int>? {
        if (raw.isNullOrEmpty()) return null
        val list = raw.split(",").mapNotNull { it.trim().toIntOrNull()?.coerceIn(1, 180) }
            .distinct().sorted()
        return list.ifEmpty { null }
    }

    private fun decodeStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split("\u0001").map { it.trim() }.filter { it.isNotEmpty() }
    }

    suspend fun moveFavorite(pkg: String, delta: Int) {
        store.edit { prefs ->
            val ordered = FavoriteOrder.ordered(
                prefs[PrefKeys.FAVORITES] ?: emptySet(),
                decodeStringList(prefs[PrefKeys.FAVORITE_ORDER])
            )
            prefs[PrefKeys.FAVORITE_ORDER] = FavoriteOrder.move(ordered, pkg, delta)
                .joinToString("\u0001")
        }
    }

    suspend fun setFavoriteOrder(order: List<String>) {
        store.edit { prefs ->
            prefs[PrefKeys.FAVORITE_ORDER] = order.joinToString("\u0001")
        }
    }

    suspend fun setGridSize(size: GridSize) {
        store.edit { prefs ->
            prefs[PrefKeys.GRID_SIZE] = size.key
        }
    }

    suspend fun setFocusDnd(enabled: Boolean) {
        store.edit { prefs ->
            prefs[PrefKeys.FOCUS_DND] = enabled
        }
    }
}
