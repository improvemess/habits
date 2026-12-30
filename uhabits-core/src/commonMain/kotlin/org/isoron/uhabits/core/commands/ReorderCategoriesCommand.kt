package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.HabitList

/**
 * Puts the categories in the given [order] (see #412). Categories missing from [order] keep their
 * relative order after the listed ones.
 */
data class ReorderCategoriesCommand(
    val habitList: HabitList,
    val order: List<Category>,
    /** The new place of the "Other" category, as the number of real categories before it; null leaves it (see #547). */
    val otherPosition: Int? = null
) : Command {
    override fun run() {
        val all = habitList.categories.getAll()
        val listed = order.mapNotNull { wanted -> all.firstOrNull { it == wanted } }.distinct()
        val sorted: List<Category> = listed + all.filter { it !in listed }
        sorted.forEachIndexed { index, c ->
            if (c.position != index) {
                c.position = index
                habitList.categories.update(c)
            }
        }
        if (otherPosition != null) {
            habitList.categories.updateOther(habitList.categories.getOther().copy(position = otherPosition))
        }
        habitList.resort()
    }
}
