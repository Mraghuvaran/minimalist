package com.minimalist.launcher.ui

import com.minimalist.launcher.data.AppInfo
import java.util.Locale

/**
 * Score ladder: exact > prefix > word-start > contains > fuzzy (single chars: prefix/word-start only).
 * Returns Triple(score, highlight range in displayName or null, matchedViaOriginal).
 */
private val WS_RUN = "\\s+".toRegex()

private fun isWordStart(text: String, index: Int): Boolean =
    index == 0 || text[index - 1] == ' '

/** Word-start match without allocating split lists. Returns range or null. */
private fun matchWordStart(text: String, token: String): IntRange? {
    var i = 0
    val n = text.length
    while (i <= n - token.length) {
        if (isWordStart(text, i) && text.startsWith(token, i)) {
            return i until i + token.length
        }
        // jump to next word start
        var j = i + 1
        while (j < n && text[j] != ' ') j++
        i = j + 1
    }
    return null
}

fun matchToken(display: String, original: String, token: String): Triple<Int, IntRange?, Boolean>? {
    fun rankIn(text: String, base: Int): Pair<Int, IntRange?>? {
        if (text == token) return (base + 30) to (0 until token.length)
        if (text.startsWith(token)) return (base + 20) to (0 until token.length)
        matchWordStart(text, token)?.let { return (base + 10) to it }
        if (token.length > 1) {
            val i = text.indexOf(token)
            if (i >= 0) return base to (i until i + token.length)
            // fuzzy: edit distance 1 for tokens >= 4 (typo tolerance), no highlight
            if (token.length >= 4 && fuzzyContains(text, token)) return (base - 15) to null
        }
        return null
    }
    rankIn(display, 100)?.let { return Triple(it.first, it.second, false) }
    rankIn(original, 60)?.let { return Triple(it.first, null, true) }
    return null
}

fun normalizeQuery(raw: String): String =
    raw.trim().replace(WS_RUN, " ").lowercase(Locale.ROOT)

fun fuzzyContains(haystack: String, needle: String): Boolean {
    // Cheap rejects before the sliding window.
    val n = needle.length
    if (n == 0) return true
    if (n > haystack.length + 1) return false
    // Sliding window only when the needle fits: a longer needle would read
    // past the end of haystack in editDistance1Region (crash on long queries
    // vs short app names). Longer-by-one needles are still matched per-word below.
    if (n <= haystack.length) {
        val end = haystack.length - n
        var i = 0
        while (i <= end) {
            if (editDistance1Region(haystack, i, n, needle)) return true
            i++
        }
    }
    // check each word (length-compatible only)
    var wStart = 0
    var j = 0
    while (j <= haystack.length) {
        if (j == haystack.length || haystack[j] == ' ') {
            val wLen = j - wStart
            if (wLen in (n - 1)..(n + 1) && editDistance1Region(haystack, wStart, wLen, needle)) return true
            wStart = j + 1
        }
        j++
    }
    return false
}

/** Edit-distance<=1 between haystack[start, start+len) and needle, no substring allocs. */
private fun editDistance1Region(haystack: String, start: Int, len: Int, needle: String): Boolean {
    // Defensive bounds: callers must not read past the end of haystack.
    if (start < 0 || len < 0 || start + len > haystack.length) return false
    val n = needle.length
    if (len == n) {
        var edits = 0
        for (k in 0 until n) {
            if (haystack[start + k] != needle[k]) {
                edits++
                if (edits > 1) return false
            }
        }
        return true
    }
    if (kotlin.math.abs(len - n) != 1) return false
    var i = 0
    var j = 0
    var edits = 0
    while (i < len && j < n) {
        if (haystack[start + i] == needle[j]) { i++; j++ } else {
            edits++
            if (edits > 1) return false
            if (len > n) i++ else j++
        }
    }
    edits += (len - i) + (n - j)
    return edits <= 1
}

fun editDistance1(a: String, b: String): Boolean {
    if (a == b) return true
    if (kotlin.math.abs(a.length - b.length) > 1) return false
    var i = 0
    var j = 0
    var edits = 0
    while (i < a.length && j < b.length) {
        if (a[i] == b[j]) { i++; j++ } else {
            edits++
            if (edits > 1) return false
            if (a.length == b.length) { i++; j++ }
            else if (a.length > b.length) i++ else j++
        }
    }
    edits += (a.length - i) + (b.length - j)
    return edits <= 1
}

data class PrefsSnapshot(
    val favs: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val locked: Set<String> = emptySet(),
    val names: Map<String, String> = emptyMap()
)

fun buildDisplayApp(app: AppInfo, prefs: PrefsSnapshot): DisplayApp {
    val displayName = prefs.names[app.packageName]?.takeIf { it.isNotBlank() } ?: app.originalName
    return DisplayApp(
        info = app,
        displayName = displayName,
        isFavorite = prefs.favs.contains(app.packageName),
        isHidden = prefs.hidden.contains(app.packageName),
        isLocked = prefs.locked.contains(app.packageName),
        lowerDisplay = displayName.lowercase(Locale.ROOT),
        lowerOriginal = app.originalName.lowercase(Locale.ROOT)
    )
}

object AppSearchFilterEngine {
    /**
     * Prebuilt per-app display data (names + lowercase forms). Build when the app
     * list or prefs change — NOT per keystroke — and reuse via [filterPrebuilt].
     * This removes 2x lowercase() + map lookups per app per keystroke.
     */
    fun buildDisplayList(apps: List<AppInfo>, prefsSnapshot: PrefsSnapshot): List<DisplayApp> =
        apps.map { buildDisplayApp(it, prefsSnapshot) }

    fun filterPrebuilt(
        apps: List<DisplayApp>,
        queryRaw: String,
        showHidden: Boolean,
        bedtimeActive: Boolean,
        workActive: Boolean,
        workHide: Set<String>,
        launchCounts: Map<String, Int>
    ): List<DisplayApp> {
        val visible = apps.filter { visibleInLauncher(it, showHidden, bedtimeActive, workActive, workHide) }
        val q = normalizeQuery(queryRaw)
        if (q.isEmpty()) {
            return visible.sortedWith(
                compareByDescending<DisplayApp> { it.isFavorite }
                    .thenByDescending { launchCounts[it.info.packageName] ?: 0 }
                    .thenBy { it.lowerDisplay }
            )
        }

        val tokens = q.split(' ')
        // Remove by index: removing by value drops the wrong token when the
        // same token text appears twice (e.g. "a a" left a stale extra token).
        val primaryIdx = tokens.indices.maxByOrNull { tokens[it].length } ?: 0
        val primary = tokens[primaryIdx]
        // matchToken(primary) already proves the primary token; only check the rest here.
        // This avoids running fuzzyContains twice for the primary token (prefilter + rank).
        val rest = tokens.filterIndexed { idx, _ -> idx != primaryIdx }
        return visible.mapNotNull { app ->
            val m = matchToken(app.lowerDisplay, app.lowerOriginal, primary)
                ?: return@mapNotNull null
            for (t in rest) {
                if (!(app.lowerDisplay.contains(t) || app.lowerOriginal.contains(t) ||
                        (t.length >= 4 && (fuzzyContains(app.lowerDisplay, t) || fuzzyContains(app.lowerOriginal, t))))) {
                    return@mapNotNull null
                }
            }
            var score = m.first
            if (app.isFavorite) score += 5
            score += ((launchCounts[app.info.packageName] ?: 0).coerceAtMost(50))
            val ranked = app.copy(
                highlight = m.second,
                alias = if (m.third) app.info.originalName else null
            )
            ranked to score
        }.sortedWith(
            compareByDescending<Pair<DisplayApp, Int>> { it.second }
                .thenByDescending { it.first.isFavorite }
                .thenBy { it.first.lowerDisplay }
        ).map { it.first }
    }

    fun filterAndRank(
        apps: List<AppInfo>,
        queryRaw: String,
        prefsSnapshot: PrefsSnapshot,
        showHidden: Boolean,
        bedtimeActive: Boolean,
        workActive: Boolean,
        workHide: Set<String>,
        launchCounts: Map<String, Int>
    ): List<DisplayApp> = filterPrebuilt(
        apps = buildDisplayList(apps, prefsSnapshot),
        queryRaw = queryRaw,
        showHidden = showHidden,
        bedtimeActive = bedtimeActive,
        workActive = workActive,
        workHide = workHide,
        launchCounts = launchCounts
    )
}
