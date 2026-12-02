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

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate

/**
 * Unit of the period of a [Frequency] ("x days per n weeks"). [days] is the length that the
 * denominator of the frequency counts per unit, so 2 weeks are stored as denominator 14 and
 * 2 months as 60 (see #163).
 */
enum class PeriodUnit(val id: Int, val days: Int) {
    DAY(0, 1),
    WEEK(1, 7),
    MONTH(2, 30),
    YEAR(3, 365);

    companion object {
        fun fromId(id: Int): PeriodUnit? = entries.firstOrNull { it.id == id }

        /** Unit that a plain denominator stands for when none is stored: 7 weeks, 30 months, 365 years. */
        fun derive(denominator: Int): PeriodUnit = when {
            denominator == 7 -> WEEK
            denominator == 30 || denominator == 31 -> MONTH
            denominator == Frequency.YEAR_DAYS -> YEAR
            else -> DAY
        }
    }
}

/**
 * Splits the calendar into periods of [count] × [unit]. For one unit they are the plain calendar
 * weeks, months or years. For more than one unit they are counted from the start of the unit that
 * contains [anchor] (the creation day of the habit), so that the periods do not shift (see #163).
 */
class PeriodGrid(
    val unit: PeriodUnit,
    val count: Int,
    anchor: LocalDate,
    private val firstWeekday: DayOfWeek
) {
    private val anchorStart = unitStart(anchor)

    private fun unitStart(date: LocalDate): LocalDate = when (unit) {
        PeriodUnit.DAY -> date
        PeriodUnit.WEEK -> date.startOfWeek(firstWeekday)
        PeriodUnit.MONTH -> date.startOfMonth()
        PeriodUnit.YEAR -> date.startOfYear()
    }

    private fun unitsBetween(from: LocalDate, to: LocalDate): Int = when (unit) {
        PeriodUnit.DAY -> from.daysUntil(to)
        PeriodUnit.WEEK -> from.daysUntil(to) / 7
        PeriodUnit.MONTH -> (to.year * 12 + to.month) - (from.year * 12 + from.month)
        PeriodUnit.YEAR -> to.year - from.year
    }

    private fun addUnits(start: LocalDate, units: Int): LocalDate = when (unit) {
        PeriodUnit.DAY -> start.plus(units)
        PeriodUnit.WEEK -> start.plus(7 * units)
        PeriodUnit.MONTH -> {
            val months = start.year * 12 + (start.month - 1) + units
            LocalDate(months.floorDiv(12), months.mod(12) + 1, 1)
        }
        PeriodUnit.YEAR -> LocalDate(start.year + units, 1, 1)
    }

    /** First day of the period that contains [date]. */
    fun startOf(date: LocalDate): LocalDate {
        val start = unitStart(date)
        if (count <= 1) return start
        val index = unitsBetween(anchorStart, start).floorDiv(count)
        return addUnits(anchorStart, index * count)
    }

    /** First day after the period that starts on [start]. */
    fun nextStart(start: LocalDate): LocalDate = addUnits(start, maxOf(1, count))

    /** Last day of the period that starts on [start]. */
    fun endOf(start: LocalDate): LocalDate = nextStart(start).minus(1)
}
