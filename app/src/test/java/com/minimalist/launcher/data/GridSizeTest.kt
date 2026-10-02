package com.minimalist.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The grid density tiers are the contract between Settings and the home grid:
 * every tier must be scrollable-able and self-consistent, and a bad key must
 * never be able to break the grid (unknown key -> DEFAULT, not a crash).
 */
class GridSizeTest {

    @Test
    fun `every tier is a usable, self-consistent grid`() {
        for (size in GridSize.entries) {
            assertTrue("${size.key}: needs at least 2 columns", size.columns >= 2)
            assertTrue("${size.key}: too many columns to fit anything", size.columns <= 8)
            // The icon plus its press-ripple box must fit inside the row, or cells
            // would clip and neighbours would visually touch.
            assertTrue(
                "${size.key}: icon box ${size.iconBoxDp}dp overflows row ${size.rowHeightDp}dp",
                size.iconBoxDp <= size.rowHeightDp
            )
            assertTrue("${size.key}: row must clear its vertical spacing", size.rowHeightDp > size.vSpacingDp)
            assertTrue("${size.key}: spacings must not be negative", size.vSpacingDp >= 0 && size.hSpacingDp >= 0)
        }
    }

    @Test
    fun `more columns means smaller icons`() {
        // Densest first (most columns), so each step must shrink the icons.
        val byDensity = GridSize.entries.sortedByDescending { it.columns }
        byDensity.zipWithNext { denser, looser ->
            assertTrue(
                "${denser.key} (${denser.columns} cols) should use <= ${looser.key}'s icon size",
                denser.iconDp <= looser.iconDp
            )
            assertTrue(
                "${denser.key} should not use more horizontal space than ${looser.key}",
                denser.hSpacingDp <= looser.hSpacingDp
            )
        }
        assertEquals(6, byDensity.first().columns)
        assertEquals(3, byDensity.last().columns)
    }

    @Test
    fun `known keys roundtrip and everything else falls back to default`() {
        for (size in GridSize.entries) {
            assertEquals(size, GridSize.fromKey(size.key))
        }
        // Old backups have no gridSize at all; hand-edited prefs can be garbage.
        assertEquals(GridSize.DEFAULT, GridSize.fromKey(null))
        assertEquals(GridSize.DEFAULT, GridSize.fromKey(""))
        assertEquals(GridSize.DEFAULT, GridSize.fromKey("COMFORTABLE"))
        assertEquals(GridSize.DEFAULT, GridSize.fromKey("huge"))
        assertEquals(GridSize.COMFORTABLE, GridSize.DEFAULT)
    }

    @Test
    fun `labels are unique and every tier has one`() {
        val labels = GridSize.entries.map { it.label }
        assertEquals(GridSize.entries.size, labels.size)
        assertEquals(GridSize.entries.size, labels.distinct().size)
        assertTrue(labels.none { it.isBlank() })
    }
}
