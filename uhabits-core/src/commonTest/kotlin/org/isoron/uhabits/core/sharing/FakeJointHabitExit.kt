/*
 * Copyright (C) 2016-2026 Álinson Santos Xavier <git@axavier.org>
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
package org.isoron.uhabits.core.sharing

import org.isoron.uhabits.core.models.Habit

class FakeJointHabitExit : JointHabitExit {
    /** Habits the user still takes part in. */
    val members = mutableSetOf<Habit>()

    /** Every call of [leave]: habits, delete, continue alone. */
    val left = mutableListOf<Triple<List<Habit>, Boolean, Boolean>>()

    override fun mustLeave(habit: Habit) = habit in members

    override fun deletesLater(habit: Habit) = false

    override fun leave(habits: List<Habit>, delete: Boolean, continueAlone: Boolean) {
        left.add(Triple(habits, delete, continueAlone))
    }
}
