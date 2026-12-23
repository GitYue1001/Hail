package com.aistra.hail.ui.apps

data class AppsGroups<T>(
    val checked: List<T>,
    val other: List<T>,
    val checkedCollapsed: Boolean
)

object AppsGrouping {
    fun <T> group(
        items: List<T>,
        packageName: (T) -> String,
        isChecked: (String) -> Boolean,
        collapsed: Boolean,
        searching: Boolean
    ): AppsGroups<T> {
        val (checked, other) = items.partition { isChecked(packageName(it)) }
        return AppsGroups(
            checked = checked,
            other = other,
            checkedCollapsed = checked.isNotEmpty() && collapsed && !searching
        )
    }
}
