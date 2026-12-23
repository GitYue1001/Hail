package com.aistra.hail.ui.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppsGroupingTest {
    private data class Entry(val packageName: String)

    @Test
    fun checkedAppsFormTopGroupAndBothGroupsPreserveOrder() {
        val items = listOf(
            Entry("com.a"),
            Entry("com.checked.one"),
            Entry("com.b"),
            Entry("com.checked.two")
        )
        val groups = AppsGrouping.group(
            items,
            Entry::packageName,
            setOf("com.checked.one", "com.checked.two")::contains,
            collapsed = false,
            searching = false
        )
        assertEquals(listOf("com.checked.one", "com.checked.two"), groups.checked.map(Entry::packageName))
        assertEquals(listOf("com.a", "com.b"), groups.other.map(Entry::packageName))
        assertFalse(groups.checkedCollapsed)
    }

    @Test
    fun collapsedGroupKeepsCountDataWhileHidingItsApps() {
        val groups = AppsGrouping.group(
            listOf(Entry("com.checked"), Entry("com.other")),
            Entry::packageName,
            setOf("com.checked")::contains,
            collapsed = true,
            searching = false
        )
        assertEquals(1, groups.checked.size)
        assertTrue(groups.checkedCollapsed)
        assertEquals(listOf("com.other"), groups.other.map(Entry::packageName))
    }

    @Test
    fun searchingTemporarilyExpandsCollapsedGroup() {
        val groups = AppsGrouping.group(
            listOf(Entry("com.checked"), Entry("com.other")),
            Entry::packageName,
            setOf("com.checked")::contains,
            collapsed = true,
            searching = true
        )
        assertFalse(groups.checkedCollapsed)
    }

    @Test
    fun emptyCheckedGroupIsNeverCollapsed() {
        val groups = AppsGrouping.group(
            listOf(Entry("com.other")),
            Entry::packageName,
            isChecked = { false },
            collapsed = true,
            searching = false
        )
        assertTrue(groups.checked.isEmpty())
        assertFalse(groups.checkedCollapsed)
    }
}
