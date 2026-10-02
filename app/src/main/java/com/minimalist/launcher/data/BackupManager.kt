package com.minimalist.launcher.data

import org.json.JSONArray
import org.json.JSONObject

data class BackupPayload(
    val favorites: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val locked: Set<String> = emptySet(),
    val customNames: Map<String, String> = emptyMap(),
    val showIcons: Boolean = false,
    val colourfulIcons: Boolean = true,
    val bedtimeEnabled: Boolean = false,
    val bedtimeStart: Int = 23,
    val bedtimeEnd: Int = 6,
    val workEnabled: Boolean = false,
    val workStart: Int = 9,
    val workEnd: Int = 17,
    val workHide: Set<String> = emptySet(),
    val pinHash: String? = null,
    val pinSalt: String? = null,
    // v2 additions
    val suggestionsEnabled: Boolean = false,
    val widgetId: Int = -1,
    val clock24h: Boolean = true,
    val focusPresets: List<Int> = listOf(5, 15, 25, 50),
    val quoteHistory: List<String> = emptyList(),
    val favoriteOrder: List<String> = emptyList(),
    val gridSize: String = GridSize.DEFAULT.key
)

object BackupManager {
    const val VERSION = 2

    fun export(b: BackupPayload, includePin: Boolean = false): String {
        val names = JSONObject()
        for ((k, v) in b.customNames) names.put(k, v)
        val o = JSONObject()
            .put("v", VERSION)
            .put("favorites", JSONArray(b.favorites.toList()))
            .put("hidden", JSONArray(b.hidden.toList()))
            .put("locked", JSONArray(b.locked.toList()))
            .put("customNames", names)
            .put("showIcons", b.showIcons)
            .put("colourfulIcons", b.colourfulIcons)
            .put("bedtimeEnabled", b.bedtimeEnabled)
            .put("bedtimeStart", b.bedtimeStart)
            .put("bedtimeEnd", b.bedtimeEnd)
            .put("workEnabled", b.workEnabled)
            .put("workStart", b.workStart)
            .put("workEnd", b.workEnd)
            .put("workHide", JSONArray(b.workHide.toList()))
            .put("suggestionsEnabled", b.suggestionsEnabled)
            .put("widgetId", b.widgetId)
            .put("clock24h", b.clock24h)
            .put("focusPresets", JSONArray(b.focusPresets))
            .put("quoteHistory", JSONArray(b.quoteHistory.takeLast(60)))
            .put("favoriteOrder", JSONArray(FavoriteOrder.ordered(b.favorites, b.favoriteOrder)))
            .put("gridSize", GridSize.fromKey(b.gridSize).key)
        // PIN hash is brute-forceable (4-8 digits): only include on explicit opt-in.
        if (includePin && !b.pinHash.isNullOrBlank()) {
            o.put("pinHash", b.pinHash)
            if (!b.pinSalt.isNullOrBlank()) o.put("pinSalt", b.pinSalt)
        }
        return o.toString()
    }

    fun parse(json: String): BackupPayload? {
        return try {
            val o = JSONObject(json)
            val v = o.optInt("v", 0)
            if (v != 1 && v != 2) return null
            val favs = jsonStringSet(o, "favorites")
            val names = mutableMapOf<String, String>()
            val namesObj = o.optJSONObject("customNames")
            if (namesObj != null) {
                val keys = namesObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    names[k] = namesObj.optString(k, "")
                }
            }
            val presets = mutableListOf<Int>()
            val arr = o.optJSONArray("focusPresets")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optInt(i, -1).takeIf { it in 1..180 }?.let { presets.add(it) }
                }
            }
            val history = mutableListOf<String>()
            val hArr = o.optJSONArray("quoteHistory")
            if (hArr != null) {
                for (i in 0 until hArr.length()) {
                    hArr.optString(i, "").takeIf { it.isNotBlank() }?.let { history.add(it) }
                }
            }
            BackupPayload(
                favorites = favs,
                hidden = jsonStringSet(o, "hidden"),
                locked = jsonStringSet(o, "locked"),
                customNames = names.filterValues { it.isNotBlank() },
                showIcons = o.optBoolean("showIcons", false),
                colourfulIcons = o.optBoolean("colourfulIcons", true),
                bedtimeEnabled = o.optBoolean("bedtimeEnabled", false),
                bedtimeStart = o.optInt("bedtimeStart", 23),
                bedtimeEnd = o.optInt("bedtimeEnd", 6),
                workEnabled = o.optBoolean("workEnabled", false),
                workStart = o.optInt("workStart", 9),
                workEnd = o.optInt("workEnd", 17),
                workHide = jsonStringSet(o, "workHide"),
                pinHash = o.optString("pinHash", "").ifBlank { null },
                pinSalt = o.optString("pinSalt", "").ifBlank { null },
                suggestionsEnabled = o.optBoolean("suggestionsEnabled", false),
                widgetId = o.optInt("widgetId", -1),
                clock24h = o.optBoolean("clock24h", true),
                focusPresets = presets.distinct().sorted().ifEmpty { listOf(5, 15, 25, 50) },
                quoteHistory = history.takeLast(60),
                favoriteOrder = jsonStringSet(o, "favoriteOrder").toList(),
                gridSize = GridSize.fromKey(o.optString("gridSize", "")).key
            )
        } catch (_: Exception) {
            null
        }
    }

    /** v1 compat: favorites was JSONObject{ pkg:true }, sets were newline-joined strings. */
    private fun jsonStringSet(o: JSONObject, key: String): Set<String> {
        // v2: JSONArray
        val arr = o.optJSONArray(key)
        if (arr != null) {
            val out = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                arr.optString(i, "").trim().takeIf { it.isNotBlank() }?.let { out.add(it) }
            }
            return out
        }
        // v1: JSONObject (favorites)
        val obj = o.optJSONObject(key)
        if (obj != null) {
            val out = mutableSetOf<String>()
            val keys = obj.keys()
            while (keys.hasNext()) out.add(keys.next())
            return out
        }
        // v1: newline string (hidden/locked/workHide)
        val raw = o.optString(key, "")
        if (raw.isBlank()) return emptySet()
        // distinguish: if it looks like JSON array string, try parse
        if (raw.trimStart().startsWith("[")) {
            try {
                val a2 = JSONArray(raw)
                val out = mutableSetOf<String>()
                for (i in 0 until a2.length()) {
                    a2.optString(i, "").trim().takeIf { it.isNotBlank() }?.let { out.add(it) }
                }
                return out
            } catch (_: Exception) { /* fall through */ }
        }
        return raw.lines().map { it.trim() }.filter { it.isNotBlank() }.toSet()
    }
}
