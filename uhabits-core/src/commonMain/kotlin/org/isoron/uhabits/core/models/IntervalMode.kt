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
package org.isoron.uhabits.core.models

import org.isoron.platform.time.LocalDate

/**
 * How the [Frequency] of a habit is read (see #164). With [NONE] it is the usual "x times in any
 * window of n days". With an interval it means "once every n units" and the habit is due on
 * certain days only, see [IntervalSchedule].
 */
enum class IntervalMode(val id: Int) {
    /** "At least x times in any window of n days": no due days. */
    NONE(0),

    /** A fixed rhythm: due on the first day of every interval, counted from the creation day. */
    FIXED(1),

    /** Due one interval after the last completion. */
    FROM_LAST(2);

    companion object {
        fun fromId(id: Int?): IntervalMode = entries.firstOrNull { it.id == id } ?: NONE
    }
}

/**
 * The due days of an interval habit: "every [count] [unit]s", counted either from the last
 * completion ([IntervalMode.FROM_LAST]) or in a fixed rhythm from [anchor] ([IntervalMode.FIXED]).
 */
class IntervalSchedule(
    val mode: IntervalMode,
    val unit: PeriodUnit,
    val count: Int,
    /** First day of a fixed rhythm: the creation day of the habit. */
    private val anchor: LocalDate
) {
    private val step = maxOf(1, count)

    /** [date] plus [units] units of the schedule; months and years keep the day, clamped to the month length. */
    private fun addUnits(date: LocalDate, units: Int): LocalDate = when (unit) {
        PeriodUnit.DAY -> date.plus(units)
        PeriodUnit.WEEK -> date.plus(7 * units)
        PeriodUnit.MONTH -> {
            val months = date.year * 12 + (date.month - 1) + units
            clampedDate(months.floorDiv(12), months.mod(12) + 1, date.day)
        }
        PeriodUnit.YEAR -> clampedDate(date.year + units, date.month, date.day)
    }

    private fun clampedDate(year: Int, month: Int, day: Int): LocalDate {
        return LocalDate(year, month, minOf(day, LocalDate(year, month, 1).monthLength))
    }

    /** The day on which the habit is due next after a completion on [completion]. */
    fun nextDueAfter(completion: LocalDate): LocalDate {
        if (mode == IntervalMode.FROM_LAST) return addUnits(completion, step)
        // Fixed rhythm: the next interval start after the interval that contains the completion
        // Start the search a little early: no interval of the unit is longer than this many days
        val longest = step * when (unit) { PeriodUnit.MONTH -> 31; PeriodUnit.YEAR -> 366; else -> unit.days }
        var index = maxOf(0, anchor.daysUntil(completion) / longest - 1)
        var next = addUnits(anchor, index * step)
        while (!next.isNewerThan(completion)) {
            index++
            next = addUnits(anchor, index * step)
        }
        return next
    }
}
