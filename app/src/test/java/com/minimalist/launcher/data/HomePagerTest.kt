package com.minimalist.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * HomePagerTest — paging math for the multi-page home grid.
 *
 * The UI passes the measured grid height and slices the favourites list by hand,
 * so the invariants that matter are: never 0 rows, never a page count below 1
 * for pinned apps, and a partition that loses and duplicates nothing.
 */
class HomePagerTest {

    private val row = 68f
    private val gap = 16f
    private val stride = row + gap // 84dp

    @Test
    fun `rowsFor fits exact row counts`() {
        // 1 row, 2 rows, 3 rows, 4 rows exactly.
        assertEquals(1, HomePager.rowsFor(68f, row, gap))
        assertEquals(2, HomePager.rowsFor(68f * 2 + 16f, row, gap))
        assertEquals(3, HomePager.rowsFor(68f * 3 + 16f * 2, row, gap))
        assertEquals(4, HomePager.rowsFor(68f * 4 + 16f * 3, row, gap))
    }

    @Test
    fun `rowsFor tolerates float noise on an exact fit`() {
        // A container a hair short of two rows must still report 2: dropping a
        // row silently moves four apps onto the next page.
        val exactTwo = 68f * 2 + 16f
        assertEquals(2, HomePager.rowsFor(exactTwo - 0.4f, row, gap))
        assertEquals(2, HomePager.rowsFor(exactTwo - 0.99f, row, gap))
    }

    @Test
    fun `rowsFor floors partial rows`() {
        // Enough for 2 full rows plus most of a third -> 2.
        assertEquals(2, HomePager.rowsFor(stride * 2 + 10f, row, gap))
        // Barely one row -> 1.
        assertEquals(1, HomePager.rowsFor(70f, row, gap))
    }

    @Test
    fun `rowsFor never returns zero`() {
        assertEquals(1, HomePager.rowsFor(0f, row, gap))
        assertEquals(1, HomePager.rowsFor(-40f, row, gap))
        assertEquals(1, HomePager.rowsFor(200f, 0f, gap))
        assertEquals(1, HomePager.rowsFor(Float.NaN, row, gap))
    }

    @Test
    fun `perPage is rows times columns and never below one row`() {
        assertEquals(8, HomePager.perPage(2))
        assertEquals(12, HomePager.perPage(3))
        assertEquals(4, HomePager.perPage(0))
        assertEquals(4, HomePager.perPage(-3))
        assertEquals(6, HomePager.perPage(2, columns = 3))
        // A bogus column count falls back to the default grid width.
        assertEquals(8, HomePager.perPage(2, columns = 0))
    }

    @Test
    fun `pageCount rounds up and is zero when empty`() {
        assertEquals(0, HomePager.pageCount(0, 8))
        assertEquals(0, HomePager.pageCount(-4, 8))
        assertEquals(1, HomePager.pageCount(1, 8))
        assertEquals(1, HomePager.pageCount(8, 8))
        assertEquals(2, HomePager.pageCount(9, 8))
        assertEquals(3, HomePager.pageCount(17, 8))
        assertEquals(0, HomePager.pageCount(9, 0))
    }

    @Test
    fun `page slices items by index`() {
        val apps = (1..10).map { "app$it" }
        assertEquals(listOf("app1", "app2", "app3", "app4"), HomePager.page(apps, 0, 4))
        assertEquals(listOf("app5", "app6", "app7", "app8"), HomePager.page(apps, 1, 4))
        assertEquals(listOf("app9", "app10"), HomePager.page(apps, 2, 4))
    }

    @Test
    fun `page clamps stale indexes instead of throwing`() {
        val apps = (1..3).map { "app$it" }
        // Uninstalling apps can leave the pager on a page that no longer exists.
        assertEquals(emptyList<String>(), HomePager.page(apps, 3, 4))
        assertEquals(emptyList<String>(), HomePager.page(apps, 99, 4))
        assertEquals(emptyList<String>(), HomePager.page(apps, -1, 4))
        assertEquals(emptyList<String>(), HomePager.page(emptyList<String>(), 0, 4))
        assertEquals(emptyList<String>(), HomePager.page(apps, 0, 0))
    }

    @Test
    fun `pages partition the list exactly once`() {
        // The invariant the UI relies on: every pinned app shows up on some page
        // and no app appears twice, whatever the count and page size.
        val counts = listOf(1, 2, 3, 4, 7, 8, 9, 15, 16, 17, 33, 64)
        val perPages = listOf(4, 8, 12, 20)
        for (itemCount in counts) {
            val apps = (1..itemCount).map { "pkg$it" }
            for (perPage in perPages) {
                val pages = HomePager.pageCount(itemCount, perPage)
                assertTrue("$itemCount/$perPage needs >=1 page", pages >= 1)
                assertTrue("$itemCount/$perPage fits in $pages pages", itemCount <= pages * perPage)
                val flat = (0 until pages).flatMap { HomePager.page(apps, it, perPage) }
                assertEquals("$itemCount/$perPage partition", apps, flat)
            }
        }
    }
}
