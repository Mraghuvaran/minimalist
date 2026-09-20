package com.minimalist.launcher.data

/**
 * Pure ordering logic for manual favorite arrangement.
 * Kept dependency-free so it is unit-testable without Android.
 */
object FavoriteOrder {

    /**
     * Returns favorites arranged by stored order; favorites missing from the
     * stored order are appended alphabetically, and stale entries (uninstalled
     * / unfavorited) are dropped.
     */
    fun ordered(favorites: Set<String>, stored: List<String>): List<String> {
        if (favorites.size < 2) return favorites.toList()
        val inOrder = stored.filter { it in favorites }.distinct()
        val missing = favorites.filter { f -> stored.none { it == f } }.sorted()
        return inOrder + missing
    }

    /** Moves [pkg] by [delta] positions, clamped to list bounds. */
    fun move(list: List<String>, pkg: String, delta: Int): List<String> {
        if (delta == 0) return list
        val idx = list.indexOf(pkg)
        if (idx < 0) return list
        val target = (idx + delta).coerceIn(0, list.lastIndex)
        if (target == idx) return list
        val mutable = list.toMutableList()
        mutable.removeAt(idx)
        mutable.add(target, pkg)
        return mutable
    }
}
