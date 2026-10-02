package com.minimalist.launcher.data

/**
 * Home grid density tiers.
 *
 * The home screen is a single scrolling grid, so "fit more apps at once" is
 * bought by trading icon size against columns per row. Each tier owns the whole
 * cell (row height, spacings) as well as the icon, so the grid and the icons it
 * draws can never drift apart.
 */
enum class GridSize(
    val key: String,
    val columns: Int,
    val iconDp: Int,
    val rowHeightDp: Int,
    val vSpacingDp: Int,
    val hSpacingDp: Int
) {
    COMPACT("compact", columns = 6, iconDp = 40, rowHeightDp = 56, vSpacingDp = 10, hSpacingDp = 8),
    COMFORTABLE("comfortable", columns = 4, iconDp = 48, rowHeightDp = 68, vSpacingDp = 16, hSpacingDp = 12),
    LARGE("large", columns = 3, iconDp = 64, rowHeightDp = 88, vSpacingDp = 20, hSpacingDp = 16);

    /** The icon box sits this much larger than the bitmap, for the press ripple. */
    val iconBoxDp: Int get() = iconDp + 6

    /** UI copy lives with the tier so a new size needs no second edit. */
    val label: String
        get() = when (this) {
            COMPACT -> "Compact"
            COMFORTABLE -> "Normal"
            LARGE -> "Large"
        }

    companion object {
        val DEFAULT = COMFORTABLE

        /** Unknown or missing keys (older backups, hand-edited prefs) fall back. */
        fun fromKey(key: String?): GridSize = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}
