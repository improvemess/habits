package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.HabitList

/** Moves a category header one place up ([offset] = -1) or down (+1) in the habit list (see #198). */
data class MoveCategoryCommand(
    val habitList: HabitList,
    val category: Category,
    val offset: Int
) : Command {
    override fun run() {
        val all = habitList.categories.getAll().toMutableList()
        val from = all.indexOf(category)
        val to = from + offset
        if (from < 0 || to !in all.indices) return
        all.add(to, all.removeAt(from))
        all.forEachIndexed { index, c ->
            if (c.position != index) {
                c.position = index
                habitList.categories.update(c)
            }
        }
        habitList.resort()
    }
}
