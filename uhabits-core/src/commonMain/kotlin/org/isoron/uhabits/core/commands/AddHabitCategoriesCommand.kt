package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList

/**
 * Adds the [selected] habits to the [add] categories (created when they have no id yet) and takes
 * them out of the [remove] categories. Other categories of a habit stay (see #418).
 */
data class AddHabitCategoriesCommand(
    val habitList: HabitList,
    val selected: List<Habit>,
    val add: List<Category>,
    val remove: List<Category> = emptyList()
) : Command {
    override fun run() {
        val resolved = add.map { c -> if (c.id == null) habitList.categories.getOrCreate(c.name)!! else c }
        for (h in selected) {
            h.categories = (h.categories.filter { it !in remove } + resolved).distinct()
        }
        habitList.update(selected)
        habitList.resort()
    }
}
