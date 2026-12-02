package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList

/** Deletes [category]. Its habits are never deleted; they just lose the category. */
data class DeleteCategoryCommand(
    val habitList: HabitList,
    val category: Category
) : Command {
    /** The habits that were filed under [category] before the command ran. */
    var affectedHabits: List<Habit> = emptyList()
        private set

    override fun run() {
        val rename = RenameCategoryCommand(habitList, category, "")
        rename.run()
        affectedHabits = rename.affectedHabits
    }
}
