package com.aistra.hail.ui.home

object HomeSelection {
    fun <T> setSelected(selected: MutableList<T>, item: T, isSelected: Boolean): Boolean {
        val index = selected.indexOf(item)
        return when {
            isSelected && index < 0 -> {
                selected.add(item)
                true
            }

            !isSelected && index >= 0 -> {
                selected.removeAt(index)
                true
            }

            else -> false
        }
    }

    fun <T> toggle(selected: MutableList<T>, item: T): Boolean =
        setSelected(selected, item, item !in selected)

    fun <T> selectAll(selected: MutableList<T>, items: List<T>): Boolean {
        var changed = false
        items.forEach { item ->
            if (item !in selected) {
                selected.add(item)
                changed = true
            }
        }
        return changed
    }

    fun <T> deselect(selected: MutableList<T>, items: List<T>): Boolean {
        val removing = items.toSet()
        val oldSize = selected.size
        selected.removeAll { it in removing }
        return selected.size != oldSize
    }

    fun <T> allSelected(selected: List<T>, items: List<T>): Boolean =
        items.isNotEmpty() && items.all { it in selected }

    fun <T> applyRange(
        selected: MutableList<T>,
        base: Set<T>,
        items: List<T>,
        spanCount: Int,
        anchorPosition: Int,
        currentPosition: Int,
        select: Boolean
    ): Set<Int> {
        if (spanCount <= 0 || anchorPosition !in items.indices || currentPosition !in items.indices) {
            return emptySet()
        }
        val firstRow = anchorPosition / spanCount
        val lastRow = currentPosition / spanCount
        val firstCol = anchorPosition % spanCount
        val lastCol = currentPosition % spanCount
        val rowRange = minOf(firstRow, lastRow)..maxOf(firstRow, lastRow)
        val colRange = minOf(firstCol, lastCol)..maxOf(firstCol, lastCol)
        val selectedSet = selected.toMutableSet()
        val changed = linkedSetOf<Int>()
        items.forEachIndexed { index, item ->
            val inRange = index / spanCount in rowRange && index % spanCount in colRange
            val target = if (inRange) select else item in base
            val isSelected = item in selectedSet
            if (target && !isSelected) {
                selected.add(item)
                selectedSet.add(item)
                changed.add(index)
            } else if (!target && isSelected) {
                selected.remove(item)
                selectedSet.remove(item)
                changed.add(index)
            }
        }
        return changed
    }
}

data class HomeSortKey(
    val pinned: Boolean,
    val whitelisted: Boolean,
    val frozen: Boolean
)

object HomeSorting {
    fun compare(a: HomeSortKey, b: HomeSortKey): Int = when {
        a.pinned != b.pinned -> if (a.pinned) -1 else 1
        a.whitelisted != b.whitelisted -> if (a.whitelisted) 1 else -1
        a.frozen != b.frozen -> if (a.frozen) 1 else -1
        else -> 0
    }
}
