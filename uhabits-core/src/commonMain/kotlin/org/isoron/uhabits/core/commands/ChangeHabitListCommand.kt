package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList

/** Moves the [selected] habits to the list with id [listId] (see #290). */
data class ChangeHabitListCommand(
    val habitList: HabitList,
    val selected: List<Habit>,
    val listId: Long
) : Command {
    override fun run() {
        for (h in selected) h.listId = listId
        habitList.update(selected)
        habitList.resort()
    }
}
