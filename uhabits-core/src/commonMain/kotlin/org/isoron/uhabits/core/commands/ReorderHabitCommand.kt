/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList

sealed class ReorderTarget {
    data class Before(val ref: Habit) : ReorderTarget()

    data class After(val ref: Habit) : ReorderTarget()
}

data class ReorderHabitCommand(
    val habitList: HabitList,
    val habit: Habit,
    val target: ReorderTarget?,
    val category: Category?,
    /** The category the habit was dragged out of. Null: it was not under one (or the caller does not know). */
    val sourceCategory: Category? = null
) : Command {
    override fun run() {
        val current = habit.categories
        habit.categories = when {
            // dropped where the habit already is: only its position changes
            category != null && category in current -> current
            // a copy moved out of one category: the other categories stay
            sourceCategory != null && sourceCategory in current ->
                current.mapNotNull { if (it == sourceCategory) category else it }.distinct()
            category == null -> if (sourceCategory == null) emptyList() else current
            else -> listOf(category)
        }
        when (target) {
            is ReorderTarget.Before -> habitList.moveBefore(habit, target.ref)
            is ReorderTarget.After -> habitList.moveAfter(habit, target.ref)
            null -> {}
        }
        habitList.update(listOf(habit))
        habitList.resort()
    }
}
