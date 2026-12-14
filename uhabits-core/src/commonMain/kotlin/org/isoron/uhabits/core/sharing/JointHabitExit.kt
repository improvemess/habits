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

/** What archiving and deleting do with joint habits: they leave the group first. */
interface JointHabitExit {
    /** Whether the user is still a member, so that archiving or deleting has to ask first. */
    fun mustLeave(habit: Habit): Boolean

    /** Whether deleting has to wait until the others know that the user left. */
    fun deletesLater(habit: Habit): Boolean

    /**
     * Leaves the joint habits of [habits], see [JointGroups.leave]. With
     * [delete] they are deleted as soon as the others know, see
     * [JointGroups.deleteWhenKnown].
     */
    fun leave(habits: List<Habit>, delete: Boolean, continueAlone: Boolean)
}
