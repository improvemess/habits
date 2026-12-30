package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.models.HabitList

/** Renames the built-in "Other" category; an empty [newName] brings back the default name (see #547). */
data class RenameOtherCategoryCommand(
    val habitList: HabitList,
    val newName: String
) : Command {
    override fun run() {
        habitList.categories.updateOther(habitList.categories.getOther().copy(name = newName.trim()))
        habitList.resort()
    }
}
