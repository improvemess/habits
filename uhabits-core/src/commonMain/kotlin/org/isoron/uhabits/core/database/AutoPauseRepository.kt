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
package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.StepResult

/** The per-day result of the automatic pause of a habit (see #230): paused outside, or overridden. */
class AutoPauseRepository(private val db: Database) {
    private val findStmt by lazy {
        db.prepareStatement("SELECT day, overridden FROM HabitAutoPauseDays WHERE habit = ? ORDER BY day")
    }

    private val upsertStmt by lazy {
        db.prepareStatement("INSERT OR REPLACE INTO HabitAutoPauseDays(habit, day, overridden) VALUES (?, ?, ?)")
    }

    private val deleteStmt by lazy {
        db.prepareStatement("DELETE FROM HabitAutoPauseDays WHERE habit = ? AND day = ?")
    }

    private val deleteByHabitStmt by lazy {
        db.prepareStatement("DELETE FROM HabitAutoPauseDays WHERE habit = ?")
    }

    /** Returns pairs of (days since 2000, overridden). */
    fun findAllByHabitId(habitId: Long): List<Pair<Int, Boolean>> {
        findStmt.reset()
        findStmt.bindLong(1, habitId)
        val results = mutableListOf<Pair<Int, Boolean>>()
        while (findStmt.step() == StepResult.ROW) {
            results.add(Pair(findStmt.getInt(0), findStmt.getInt(1) != 0))
        }
        return results
    }

    fun upsert(habitId: Long, day: Int, overridden: Boolean) {
        upsertStmt.reset()
        upsertStmt.bindLong(1, habitId)
        upsertStmt.bindInt(2, day)
        upsertStmt.bindInt(3, if (overridden) 1 else 0)
        upsertStmt.step()
    }

    fun delete(habitId: Long, day: Int) {
        deleteStmt.reset()
        deleteStmt.bindLong(1, habitId)
        deleteStmt.bindInt(2, day)
        deleteStmt.step()
    }

    fun deleteByHabitId(habitId: Long) {
        deleteByHabitStmt.reset()
        deleteByHabitStmt.bindLong(1, habitId)
        deleteByHabitStmt.step()
    }
}
