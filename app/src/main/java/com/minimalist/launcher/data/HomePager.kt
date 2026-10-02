package com.minimalist.launcher.data

/**
 * Pure paging math for the multi-page home grid.
 *
 * The home grid chunks one flat, ordered favourites list (see [FavoriteOrder])
 * into pages of `rows * columns` items. Apps therefore keep their page for as
 * long as their position is stable, and new pins simply spill onto the next
 * page — no page ids in preferences, nothing to migrate.
 *
 * Dependency-free so it can be unit-tested without Android.
 */
object HomePager {

    /** Icons per row on the home grid. */
    const val COLUMNS = 4

    /**
     * Rows that fit in a grid [heightDp] tall, given a [rowHeightDp] cell and a
     * [spacingDp] gap between rows. Never returns less than 1: a single row that
     * overflows is still tappable (and still scrolls), whereas 0 rows would make
     * every app unpinnable in the UI.
     *
     * The 1dp slack absorbs float rounding so a container a fraction short of an
     * exact row fit still reports that row. Under-counting is the expensive
     * mistake here: losing a whole row moves four apps onto the next page.
     */
    fun rowsFor(heightDp: Float, rowHeightDp: Float, spacingDp: Float): Int {
        if (heightDp <= 0f || rowHeightDp <= 0f) return 1
        val stride = rowHeightDp + spacingDp
        return ((heightDp + spacingDp + 1f) / stride).toInt().coerceAtLeast(1)
    }

    /** Apps per page for [rows] rows. */
    fun perPage(rows: Int, columns: Int = COLUMNS): Int {
        val cols = if (columns > 0) columns else COLUMNS
        return (rows.coerceAtLeast(1) * cols).coerceAtLeast(cols)
    }

    /** Pages needed to hold [itemCount] apps; 0 when nothing is pinned. */
    fun pageCount(itemCount: Int, perPage: Int): Int {
        if (itemCount <= 0 || perPage <= 0) return 0
        return (itemCount + perPage - 1) / perPage
    }

    /**
     * The slice of [items] shown on [pageIndex], clamped to the list bounds so a
     * stale page index after an uninstall can never throw.
     */
    fun <T> page(items: List<T>, pageIndex: Int, perPage: Int): List<T> {
        if (perPage <= 0 || items.isEmpty() || pageIndex < 0) return emptyList()
        val start = (pageIndex * perPage).coerceAtMost(items.size)
        val end = (start + perPage).coerceAtMost(items.size)
        return items.subList(start, end)
    }
}
