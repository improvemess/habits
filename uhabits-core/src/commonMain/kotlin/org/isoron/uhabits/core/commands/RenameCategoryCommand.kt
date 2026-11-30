package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList

/**
 * Renames [category]. When another category already has the new name, the two are merged: the
 * habits of [category] move to the existing one. A blank name deletes the category; its habits
 * stay and just lose it.
 */
data class RenameCategoryCommand(
    val habitList: HabitList,
    val category: Category,
    val newName: String
) : Command {
    /** The habits that were filed under [category] before the command ran. */
    var affectedHabits: List<Habit> = emptyList()
        private set

    override fun run() {
        affectedHabits = habitList.filter { h -> category in h.categories }
        val name = newName.trim()
        val other = if (name.isEmpty()) null else habitList.categories.getByName(name)
        when {
            name.isEmpty() -> replaceBy(null)
            other != null && other != category -> replaceBy(other)
            else -> {
                category.name = name
                habitList.categories.update(category)
            }
        }
        habitList.resort()
    }

    private fun replaceBy(target: Category?) {
        for (h in affectedHabits) {
            h.categories = h.categories.mapNotNull { if (it == category) target else it }.distinct()
        }
        habitList.update(affectedHabits)
        habitList.categories.remove(category)
    }
}
