package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList

/** Files the [selected] habits under exactly the given [categories] (empty: no category). */
data class ChangeHabitCategoryCommand(
    val habitList: HabitList,
    val selected: List<Habit>,
    val categories: List<Category>
) : Command {
    override fun run() {
        val resolved = categories.map { c -> if (c.id == null) habitList.categories.getOrCreate(c.name)!! else c }
        for (h in selected) h.categories = resolved
        habitList.update(selected)
        habitList.resort()
    }
}
