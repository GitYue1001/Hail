package com.aistra.hail.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSelectionTest {
    @Test
    fun toggleAddsAndRemovesWithoutDuplicates() {
        val selected = mutableListOf<String>()
        assertTrue(HomeSelection.toggle(selected, "a"))
        assertTrue(HomeSelection.toggle(selected, "a"))
        assertEquals(emptyList<String>(), selected)
    }

    @Test
    fun selectAllAddsOnlyMissingVisibleItems() {
        val selected = mutableListOf("other", "a")
        assertTrue(HomeSelection.selectAll(selected, listOf("a", "b", "c")))
        assertEquals(listOf("other", "a", "b", "c"), selected)
        assertFalse(HomeSelection.selectAll(selected, listOf("a", "b")))
    }

    @Test
    fun deselectRemovesOnlyRequestedVisibleItems() {
        val selected = mutableListOf("other", "a", "b")
        assertTrue(HomeSelection.deselect(selected, listOf("a", "b")))
        assertEquals(listOf("other"), selected)
        assertFalse(HomeSelection.deselect(selected, listOf("a", "b")))
    }

    @Test
    fun allSelectedRequiresNonEmptyVisibleList() {
        assertFalse(HomeSelection.allSelected(listOf("a"), emptyList()))
        assertFalse(HomeSelection.allSelected(listOf("a"), listOf("a", "b")))
        assertTrue(HomeSelection.allSelected(listOf("a", "b", "other"), listOf("a", "b")))
    }

    @Test
    fun homeSortingOrdersPinnedThenWhitelistThenFrozen() {
        val items = listOf(
            HomeSortKey(pinned = false, whitelisted = true, frozen = true),
            HomeSortKey(pinned = false, whitelisted = false, frozen = true),
            HomeSortKey(pinned = false, whitelisted = false, frozen = false),
            HomeSortKey(pinned = false, whitelisted = true, frozen = false),
            HomeSortKey(pinned = true, whitelisted = true, frozen = true)
        )

        assertEquals(
            listOf(
                HomeSortKey(pinned = true, whitelisted = true, frozen = true),
                HomeSortKey(pinned = false, whitelisted = false, frozen = false),
                HomeSortKey(pinned = false, whitelisted = false, frozen = true),
                HomeSortKey(pinned = false, whitelisted = true, frozen = false),
                HomeSortKey(pinned = false, whitelisted = true, frozen = true)
            ),
            items.sortedWith(HomeSorting::compare)
        )
    }

    @Test
    fun extendingDownAtLastColumnSelectsWholeRows() {
        val items = (0 until 12).map { "app$it" }
        val selected = mutableListOf<String>()
        val base = emptySet<String>()

        HomeSelection.applyRange(selected, base, items, 4, 0, 3, true)
        assertEquals(items.subList(0, 4), selected)

        val changed = HomeSelection.applyRange(selected, base, items, 4, 0, 7, true)
        assertEquals(items.subList(0, 8), selected)
        assertEquals((4..7).toSet(), changed)
    }

    @Test
    fun shrinkingRangeRestoresItemsOutsideRectangle() {
        val items = (0 until 12).map { "app$it" }
        val base = setOf(items[5])
        val selected = base.toMutableList()

        HomeSelection.applyRange(selected, base, items, 4, 0, 11, true)
        assertEquals(items.toSet(), selected.toSet())
        assertEquals(items.size, selected.size)

        val changed = HomeSelection.applyRange(selected, base, items, 4, 0, 3, true)
        assertTrue(items[5] in selected)
        assertEquals(items.subList(0, 4).toSet() + items[5], selected.toSet())
        assertFalse(items[4] in selected)
        assertFalse(items[9] in selected)
        assertEquals(setOf(4, 6, 7, 8, 9, 10, 11), changed)
    }

    @Test
    fun selectedAnchorDeselectsRectangleAndKeepsOutsideSelection() {
        val items = (0 until 8).map { "app$it" }
        val base = setOf(items[0], items[1], items[5])
        val selected = base.toMutableList()

        val changed = HomeSelection.applyRange(selected, base, items, 4, 0, 2, false)
        assertEquals(listOf(items[5]), selected)
        assertEquals(setOf(0, 1), changed)
    }
}
