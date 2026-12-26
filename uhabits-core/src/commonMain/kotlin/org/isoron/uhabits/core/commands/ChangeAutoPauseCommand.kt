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

import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.models.AutoPauseSettings
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList

/**
 * Changes the automatic pause by location of [habit] (see #230). Days that were paused
 * automatically before stay as they are, so history never changes; only today's pause is released
 * if the setting is turned off, because no check will look after it any more.
 */
data class ChangeAutoPauseCommand(
    val habitList: HabitList,
    val habit: Habit,
    val settings: AutoPauseSettings
) : Command {
    override fun run() {
        habit.autoPause = settings
        if (!settings.isActive) habit.autoPauseDays.setInside(getToday())
        habitList.update(habit)
        habit.observable.notifyListeners()
        habit.recompute()
        habitList.resort()
    }
}
