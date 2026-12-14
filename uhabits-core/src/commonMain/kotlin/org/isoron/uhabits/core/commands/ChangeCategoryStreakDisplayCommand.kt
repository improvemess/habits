package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.StreakDisplay

/** Chooses what the header of [category] shows: the streak, the score or nothing (see #414). */
data class ChangeCategoryStreakDisplayCommand(
    val habitList: HabitList,
    val category: Category,
    val display: StreakDisplay
) : Command {
    override fun run() {
        category.streakDisplay = display
        habitList.categories.update(category)
        habitList.resort()
    }
}
