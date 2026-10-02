package com.minimalist.launcher.ui

import android.app.Application
import android.appwidget.AppWidgetHost
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.minimalist.launcher.data.AppInfo
import com.minimalist.launcher.data.AppIconCache
import com.minimalist.launcher.data.BackupManager
import com.minimalist.launcher.data.GridSize
import com.minimalist.launcher.data.LauncherPrefs
import com.minimalist.launcher.data.LauncherRepository
import com.minimalist.launcher.data.PrefKeys
import com.minimalist.launcher.data.QuotesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

enum class LauncherScreen {
    HOME, DRAWER, SETTINGS, FOCUS
}

private fun hourOfDay(millis: Long): Int = LauncherRuleEngine.hourOfDay(millis)

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = LauncherPrefs(application)
    private val repo = LauncherRepository(application)
    private val quotesRepo = QuotesRepository(application.applicationContext)
    val iconCache = AppIconCache(application.applicationContext)

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    private val _queryRaw = MutableStateFlow("")
    private val _screen = MutableStateFlow(LauncherScreen.HOME)
    private val _showHidden = MutableStateFlow(false)
    private val _nowMillis = MutableStateFlow(System.currentTimeMillis())

    // Debounced query for filtering (P2: fast typing doesn't jank list)
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _queryRaw
    val screen: StateFlow<LauncherScreen> = _screen

    private val pinCredentials = prefs.pinCredentials
        .stateIn(viewModelScope, SharingStarted.Eagerly, null to null)
    val pinHash: StateFlow<String?> = pinCredentials.map { it.first }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val showIcons: StateFlow<Boolean> = prefs.showIcons
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val colourfulIcons: StateFlow<Boolean> = prefs.colourfulIcons
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val clock24h: StateFlow<Boolean> = prefs.clock24h
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val focusPresets: StateFlow<List<Int>> = prefs.focusPresets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), listOf(5, 15, 25, 50))
    val focusHistory: StateFlow<Map<String, Int>> = prefs.focusHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    val launchCounts: StateFlow<Map<String, Int>> = prefs.launchCounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    private val favoriteOrderRaw: StateFlow<List<String>> = prefs.favoriteOrder
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val modesState: StateFlow<ModesState> =
        combine(
            combine(prefs.bedtimeEnabled, prefs.bedtimeStart, prefs.bedtimeEnd) { e, s, n -> Triple(e, s, n) },
            combine(prefs.workEnabled, prefs.workStart, prefs.workEnd) { e, s, n -> Triple(e, s, n) },
            _nowMillis
        ) { b, w, now ->
            val h = hourOfDay(now)
            ModesState(
                bedtimeActive = b.first && isQuietHour(h, b.second, b.third),
                workActive = w.first && isQuietHour(h, w.second, w.third)
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ModesState())

    val modes: StateFlow<ModesState> = modesState

    private data class ListEnv(
        val loaded: Boolean = false,
        val snap: PrefsSnapshot = PrefsSnapshot(),
        val workHide: Set<String> = emptySet(),
        val bedtimeActive: Boolean = false,
        val workActive: Boolean = false,
        val launches: Map<String, Int> = emptyMap()
    )

    private val listEnv: StateFlow<ListEnv> =
        combine(prefs.preferences, _nowMillis, launchCounts) { p, now, launches ->
            val b = prefs.backupSnapshot(p)
            val hour = hourOfDay(now)
            ListEnv(
                loaded = true,
                snap = PrefsSnapshot(b.favorites, b.hidden, b.locked, b.customNames),
                workHide = b.workHide,
                bedtimeActive = b.bedtimeEnabled && isQuietHour(hour, b.bedtimeStart, b.bedtimeEnd),
                workActive = b.workEnabled && isQuietHour(hour, b.workStart, b.workEnd),
                launches = launches
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ListEnv())

    /**
     * Prebuilt display list: names + lowercase forms computed when apps/prefs change,
     * NOT per keystroke. The query flow below only ranks/filters this list.
     */
    private val displayBase: StateFlow<List<DisplayApp>> =
        combine(_apps, listEnv) { apps, env ->
            if (!env.loaded) return@combine emptyList()
            AppSearchFilterEngine.buildDisplayList(apps, env.snap)
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val displayApps: StateFlow<List<DisplayApp>> =
        combine(displayBase, _query, listEnv, _showHidden) { base, qRaw, env, showHidden ->
            if (!env.loaded) return@combine emptyList()
            AppSearchFilterEngine.filterPrebuilt(
                apps = base,
                queryRaw = qRaw,
                showHidden = showHidden,
                bedtimeActive = env.bedtimeActive,
                workActive = env.workActive,
                workHide = env.workHide,
                launchCounts = env.launches
            )
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favorites: StateFlow<List<DisplayApp>> =
        combine(_apps, listEnv, _showHidden, favoriteOrderRaw) { apps, env, showHidden, order ->
            if (!env.loaded) return@combine emptyList()
            val byPackage = apps.associateBy { it.packageName }
            com.minimalist.launcher.data.FavoriteOrder.ordered(
                favorites = env.snap.favs,
                stored = order
            ).mapNotNull { pkg -> byPackage[pkg] }
                .map { buildDisplayApp(it, env.snap) }
                .filter { visibleInLauncher(it, showHidden, env.bedtimeActive, env.workActive, env.workHide) }
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hiddenSet: StateFlow<Set<String>> = prefs.hidden
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val lockedSet: StateFlow<Set<String>> = prefs.locked
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val favoriteSet: StateFlow<Set<String>> = prefs.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val customNameMap: StateFlow<Map<String, String>> = prefs.customNames
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val showHidden: StateFlow<Boolean> = _showHidden

    val bedtimeEnabled: StateFlow<Boolean> = prefs.bedtimeEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val bedtimeStart: StateFlow<Int> = prefs.bedtimeStart
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 23)
    val bedtimeEnd: StateFlow<Int> = prefs.bedtimeEnd
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 6)

    val workEnabled: StateFlow<Boolean> = prefs.workEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val workStart: StateFlow<Int> = prefs.workStart
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 9)
    val workEnd: StateFlow<Int> = prefs.workEnd
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 17)
    val workHide: StateFlow<Set<String>> = prefs.workHide
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val suggestionsEnabled: StateFlow<Boolean> = prefs.suggestionsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)
    val biometricEnabled: StateFlow<Boolean> = prefs.biometricEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val contrastLevel: StateFlow<Int> = prefs.contrastLevel
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val hapticsEnabled: StateFlow<Boolean> = prefs.hapticsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val soundsEnabled: StateFlow<Boolean> = prefs.soundsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val focusMusic: StateFlow<Boolean> = prefs.focusMusic
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val widgetId: StateFlow<Int> = prefs.widgetId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), -1)

    private val _suggested = MutableStateFlow<List<String>>(emptyList())
    val suggestedApps: StateFlow<List<DisplayApp>> =
        combine(_suggested, _apps, listEnv, prefs.suggestionsEnabled, _nowMillis) { packages, apps, env, enabled, _ ->
            if (!env.loaded || !enabled || !hasUsageAccess()) emptyList()
            else {
                val byPackage = apps.associateBy { it.packageName }
                visibleSuggestions(
                    packages.mapNotNull { byPackage[it] }.map { buildDisplayApp(it, env.snap) },
                    enabled, env.bedtimeActive, env.workActive, env.workHide
                )
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val widgetHost = AppWidgetHost(getApplication(), 0x4D494E)

    private var coldStarted = false
    private val suggestionRefresh = MutableStateFlow(0L)

    init {
        // P2: debounce raw query -> filtered query (120ms)
        viewModelScope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            _queryRaw.debounce(120).collect { _query.value = it }
        }
        // immediate first paint: also mirror instantly if empty
        viewModelScope.launch {
            _queryRaw.collect { v -> if (v.isEmpty()) _query.value = "" }
        }
        viewModelScope.launch {
            prefs.quoteHistory.first()?.let { stored ->
                // Rule 3: _quoteHistory/histPos are shared with Dispatchers.Default
                // writers (shuffleQuote) — every access runs under this monitor.
                synchronized(_quoteHistory) {
                    _quoteHistory.addAll(stored.takeLast(60))
                    histPos = _quoteHistory.lastIndex
                    if (histPos >= 0) {
                        _quote.value = _quoteHistory[histPos]
                        _canGoBack.value = histPos > 0
                    }
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                _nowMillis.value = System.currentTimeMillis()
            }
        }
        // Cancel old usage queries on disable/refresh. Display metadata and privacy filters
        // are derived separately from the latest stored preferences, never cached here.
        viewModelScope.launch {
            combine(_apps, prefs.suggestionsEnabled, suggestionRefresh) { a, s, _ -> a to s }
                .collectLatest { (apps, enabled) ->
                    _suggested.value = emptyList()
                    if (enabled) refreshSuggestions(apps)
                }
        }
        refreshApps()
    }

    override fun onCleared() {
        try { widgetHost.stopListening() } catch (_: Exception) {} catch (_: Error) {}
        super.onCleared()
    }

    /** Lightweight foreground refresh: app list only. Quote + counter only on cold start. */
    fun refreshApps() {
        _nowMillis.value = System.currentTimeMillis()
        _suggested.value = emptyList()
        suggestionRefresh.value += 1
        viewModelScope.launch {
            _apps.value = repo.loadApps()
            if (!coldStarted) {
                coldStarted = true
                try { quotesRepo.loadQuotes() } catch (_: Exception) {} catch (_: Error) {}
                if (_quote.value.isBlank() && synchronized(_quoteHistory) { _quoteHistory.isEmpty() }) {
                    quotesRepo.randomQuote()?.let {
                        _quote.value = it
                        synchronized(_quoteHistory) {
                            _quoteHistory.add(it)
                            histPos = _quoteHistory.lastIndex
                        }
                        _canGoBack.value = false
                        persistHistory()
                    }
                }
                val today = try {
                    LocalDate.now().toString()
                } catch (_: Exception) {
                    ""
                }
                _opensToday.value = if (today.isBlank()) 0 else prefs.registerOpen(today)
            }
        }
    }

    private val _opensToday = MutableStateFlow(0)
    val opensToday: StateFlow<Int> = _opensToday

    private val _quote = MutableStateFlow("")
    val quote: StateFlow<String> = _quote

    private val _quoteHistory = mutableListOf<String>()
    private var histPos = -1
    private val _canGoBack = MutableStateFlow(false)
    val canGoBack: StateFlow<Boolean> = _canGoBack

    fun shuffleQuote() {
        viewModelScope.launch(Dispatchers.Default) {
            try { quotesRepo.loadQuotes() } catch (_: Exception) {} catch (_: Error) {}
            quotesRepo.randomQuote(exclude = _quote.value.ifBlank { null })?.let {
                _quote.value = it
                val canGoBack = synchronized(_quoteHistory) {
                    _quoteHistory.add(it)
                    if (_quoteHistory.size > 60) _quoteHistory.removeAt(0)
                    histPos = _quoteHistory.lastIndex
                    histPos > 0
                }
                _canGoBack.value = canGoBack
                persistHistory()
            }
        }
    }

    fun prevQuote() {
        synchronized(_quoteHistory) {
            if (histPos > 0 && histPos < _quoteHistory.size) {
                histPos--
                _quote.value = _quoteHistory[histPos]
                _canGoBack.value = histPos > 0
            } else {
                _canGoBack.value = false
            }
        }
    }

    private fun persistHistory() {
        val snapshot = synchronized(_quoteHistory) { _quoteHistory.toList() }
        viewModelScope.launch {
            prefs.setQuoteHistory(snapshot)
        }
    }

    fun launch(packageName: String): Boolean {
        val ok = repo.launchApp(packageName)
        if (ok) {
            viewModelScope.launch { prefs.recordLaunch(packageName) }
        }
        return ok
    }

    fun getAppShortcuts(packageName: String): List<LauncherRepository.AppShortcut> =
        repo.getShortcuts(packageName)

    fun launchShortcut(packageName: String, shortcutId: String): Boolean {
        val ok = repo.launchShortcut(packageName, shortcutId)
        if (ok) {
            viewModelScope.launch { prefs.recordLaunch(packageName) }
        }
        return ok
    }

    fun onQueryChange(value: String) {
        _queryRaw.value = value
        // fast path for single-char typing: update filtered query immediately for short queries
        if (value.length <= 2) _query.value = value
    }

    fun launchTopResult(): Boolean {
        val top = displayApps.value.firstOrNull() ?: return false
        if (top.isLocked) return false
        return launch(top.info.packageName)
    }

    fun openScreen(screen: LauncherScreen) {
        _screen.value = screen
        if (screen != LauncherScreen.DRAWER) {
            _queryRaw.value = ""
            _query.value = ""
        }
    }

    // Home edge-rail → Drawer letter jump: one-shot request the Drawer consumes
    // once its letter index is built (apps may still be loading).
    private val _pendingLetter = MutableStateFlow<Char?>(null)
    val pendingLetter: StateFlow<Char?> = _pendingLetter

    fun requestLetterJump(letter: Char) {
        _pendingLetter.value = letter
        openScreen(LauncherScreen.DRAWER)
    }

    fun consumeLetterJump() {
        _pendingLetter.value = null
    }

    // Drawer → Home pin: one-shot request naming the package just pinned. Home
    // consumes it to scroll the new icon into view, since a fresh pin lands at the
    // end of the order and is usually off-screen. Set only when we actually added
    // something, so un-pinning never yanks the user home.
    private val _pendingReveal = MutableStateFlow<String?>(null)
    val pendingReveal: StateFlow<String?> = _pendingReveal

    fun revealPkg(pkg: String) {
        _pendingReveal.value = pkg
    }

    fun consumeReveal() {
        _pendingReveal.value = null
    }

    /**
     * Pin straight from the Drawer and bounce back to Home.
     *
     * Without the navigation the pin is invisible: the app joins the home grid
     * behind the Drawer, the search query stays, and it looks like nothing
     * happened. Removals keep the user where they are (that is a tidying action,
     * not a navigation intent).
     */
    fun pinAndGoHome(pkg: String, currentFavs: Set<String>) {
        if (currentFavs.contains(pkg)) return
        viewModelScope.launch {
            prefs.addToSet(PrefKeys.FAVORITES, pkg)
            revealPkg(pkg)
            openScreen(LauncherScreen.HOME)
        }
    }

    fun setShowHidden(show: Boolean) {
        _showHidden.value = show
    }

    fun toggleFavorite(pkg: String, currentFavs: Set<String>) {
        viewModelScope.launch {
            prefs.toggleInSet(PrefKeys.FAVORITES, pkg, currentFavs)
        }
    }

    fun moveFavorite(pkg: String, delta: Int) {
        viewModelScope.launch { prefs.moveFavorite(pkg, delta) }
    }

    fun toggleHidden(pkg: String, current: Set<String>) {
        viewModelScope.launch {
            prefs.toggleInSet(PrefKeys.HIDDEN, pkg, current)
        }
    }

    fun toggleLocked(pkg: String, current: Set<String>) {
        viewModelScope.launch {
            prefs.toggleInSet(PrefKeys.LOCKED, pkg, current)
        }
    }

    fun rename(pkg: String, name: String, current: Map<String, String>) {
        viewModelScope.launch {
            prefs.setCustomName(pkg, name, current)
        }
    }

    fun setPin(pin: String) {
        viewModelScope.launch {
            prefs.setPin(pin)
        }
    }

    fun clearPin() {
        viewModelScope.launch { prefs.clearPin() }
    }

    fun setShowIcons(show: Boolean) {
        viewModelScope.launch {
            prefs.setShowIcons(show)
        }
    }

    fun setColourfulIcons(enabled: Boolean) {
        viewModelScope.launch { prefs.setColourfulIcons(enabled) }
    }

    fun setClock24h(enabled: Boolean) {
        viewModelScope.launch { prefs.setClock24h(enabled) }
    }

    fun setFocusPresets(presets: List<Int>) {
        viewModelScope.launch { prefs.setFocusPresets(presets) }
    }

    fun recordFocus(dateIso: String, minutes: Int) {
        viewModelScope.launch { prefs.recordFocusSession(dateIso, minutes) }
    }

    fun setBedtime(enabled: Boolean, start: Int, end: Int) {
        viewModelScope.launch {
            prefs.setBedtime(enabled, start, end)
        }
    }

    fun setWork(enabled: Boolean, start: Int, end: Int) {
        viewModelScope.launch {
            prefs.setWork(enabled, start, end)
        }
    }

    fun toggleWorkHide(pkg: String, current: Set<String>) {
        viewModelScope.launch {
            prefs.toggleInSet(PrefKeys.WORK_HIDE, pkg, current)
        }
    }

    fun setSuggestionsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setSuggestionsEnabled(enabled)
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBiometricEnabled(enabled)
        }
    }

    fun setContrastLevel(level: Int) {
        viewModelScope.launch {
            prefs.setContrastLevel(level)
        }
    }

    /** Home grid density. Settings owns the choice; the grid just renders it. */
    val gridSize: StateFlow<GridSize> = prefs.gridSize
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GridSize.DEFAULT)

    fun setGridSize(size: GridSize) {
        viewModelScope.launch { prefs.setGridSize(size) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setHapticsEnabled(enabled) }
    }

    fun setSoundsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setSoundsEnabled(enabled) }
    }

    fun setFocusMusic(enabled: Boolean) {
        viewModelScope.launch { prefs.setFocusMusic(enabled) }
    }

    fun setWidgetId(id: Int) {
        viewModelScope.launch {
            prefs.setWidgetId(id)
        }
    }

    fun clearWidgetId() {
        viewModelScope.launch {
            val cur = prefs.widgetId.first()
            prefs.setWidgetId(-1)
            if (cur >= 0) releaseWidgetId(cur)
        }
    }

    fun allocateWidgetId(): Int {
        return try {
            widgetHost.allocateAppWidgetId()
        } catch (_: Exception) {
            -1
        } catch (_: Error) {
            -1
        }
    }

    fun releaseWidgetId(id: Int) {
        try {
            widgetHost.deleteAppWidgetId(id)
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    fun startWidgetListening() {
        try {
            widgetHost.startListening()
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    fun stopWidgetListening() {
        try {
            widgetHost.stopListening()
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    fun hasUsageAccess(): Boolean {
        return try {
            val ctx = getApplication<Application>()
            val appOps = ctx.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return false
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                ctx.packageName
            ) == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        } catch (_: Error) {
            false
        }
    }

    private suspend fun refreshSuggestions(apps: List<AppInfo>) {
        try {
            if (!hasUsageAccess() || apps.isEmpty()) {
                _suggested.value = emptyList()
                return
            }
            val ctx = getApplication<Application>()
            val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: run { _suggested.value = emptyList(); return }
            val end = System.currentTimeMillis()
            val start = end - 7L * 24 * 3600 * 1000
            val stats = withContext(Dispatchers.IO) {
                usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end) ?: emptyList()
            }
            val totals = stats.groupBy { it.packageName }
                .mapValues { (_, v) -> v.sumOf { it.totalTimeInForeground } }
            val rawCandidates = totals.entries
                .filter { (pkg, t) ->
                    t > 0 && pkg != ctx.packageName && apps.any { it.packageName == pkg }
                }
                .sortedByDescending { it.value }
                .map { it.key }
            val hour = hourOfDay(end)
            _suggested.value = com.minimalist.launcher.data.ContextPredictionEngine.rankPredictions(
                candidatePackages = rawCandidates,
                apps = apps,
                launchCounts = launchCounts.value,
                hourOfDay = hour
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _suggested.value = emptyList()
        } catch (_: Error) {
            _suggested.value = emptyList()
        }
    }

    suspend fun exportBackupJson(includePin: Boolean = false): String =
        BackupManager.export(prefs.backupSnapshot(), includePin = includePin)

    suspend fun importBackupJson(json: String): Boolean {
        val payload = BackupManager.parse(json) ?: return false
        prefs.restoreAll(payload)
        val restoredHistory = prefs.quoteHistory.first()
        withContext(Dispatchers.Main.immediate) {
            synchronized(_quoteHistory) {
                _quoteHistory.clear()
                _quoteHistory.addAll(restoredHistory)
                histPos = _quoteHistory.lastIndex
                _quote.value = _quoteHistory.lastOrNull().orEmpty()
                _canGoBack.value = histPos > 0
            }
        }
        refreshApps()
        return true
    }

    fun checkPin(pin: String, hash: String?): Boolean {
        val credentials = pinCredentials.value
        // Reject stale dialogs instead of mixing their old hash with a new salt.
        return hash == credentials.first && prefs.checkPin(pin, credentials.first, credentials.second)
    }
}
