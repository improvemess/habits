/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it under the terms
 * of the GNU General Public License as published by the Free Software Foundation, either version
 * 3 of the License, or (at your option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See
 * the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If
 * not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.core.commands

import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList

/**
 * Resumes a habit on [day] although it was paused automatically (see #230), or, with
 * [override] false, takes that back. An overridden day stays resumed, whatever the next location
 * check says.
 */
data class OverrideAutoPauseCommand(
    val habitList: HabitList,
    val habit: Habit,
    val day: LocalDate,
    val override: Boolean = true
) : Command {
    override fun run() {
        if (override) habit.autoPauseDays.override(day) else habit.autoPauseDays.removeOverride(day)
        habit.recompute()
        habitList.resort()
    }
}
