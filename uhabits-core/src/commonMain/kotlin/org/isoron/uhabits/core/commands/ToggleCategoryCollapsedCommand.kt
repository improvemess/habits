package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.HabitList

/** Collapses or expands a category header; the state is stored with the category (see #198). */
data class ToggleCategoryCollapsedCommand(
    val habitList: HabitList,
    val category: Category
) : Command {
    override fun run() {
        category.collapsed = !category.collapsed
        habitList.categories.update(category)
        habitList.resort()
    }
}
