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
package org.isoron.uhabits.core.models.sqlite

import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.database.AutoPauseRepository
import org.isoron.uhabits.core.models.AutoPauseDays

class SQLiteAutoPauseDays(private val repository: AutoPauseRepository) : AutoPauseDays() {
    var habitId: Long? = null
    private var isLoaded = false

    private fun load() {
        if (isLoaded) return
        // A habit that is not saved yet has no days, and nothing can be written for it
        val habitId = habitId ?: return
        isLoaded = true
        for ((day, overridden) in repository.findAllByHabitId(habitId)) {
            super.restore(LocalDate(day), overridden)
        }
    }

    /** Writes the state of [day] to the database after a change. */
    private fun save(day: LocalDate) {
        val id = habitId ?: return
        when {
            super.getOverriddenDays().contains(day) -> repository.upsert(id, day.daysSince2000, true)
            super.getOutsideDays().contains(day) -> repository.upsert(id, day.daysSince2000, false)
            else -> repository.delete(id, day.daysSince2000)
        }
    }

    override fun getOutsideDays(): Set<LocalDate> {
        load()
        return super.getOutsideDays()
    }

    override fun getOverriddenDays(): Set<LocalDate> {
        load()
        return super.getOverriddenDays()
    }

    override fun setOutside(day: LocalDate) {
        load()
        super.setOutside(day)
        save(day)
    }

    override fun setInside(day: LocalDate) {
        load()
        super.setInside(day)
        save(day)
    }

    override fun override(day: LocalDate) {
        load()
        super.override(day)
        save(day)
    }

    override fun removeOverride(day: LocalDate) {
        load()
        super.removeOverride(day)
        save(day)
    }

    override fun restore(day: LocalDate, isOverridden: Boolean) {
        load()
        super.restore(day, isOverridden)
        save(day)
    }

    override fun clear() {
        load()
        habitId?.let { repository.deleteByHabitId(it) }
        super.clear()
    }
}
