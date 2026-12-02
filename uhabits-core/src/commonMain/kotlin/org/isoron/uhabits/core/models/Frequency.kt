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

data class Frequency(
    var numerator: Int,
    var denominator: Int,
    /**
     * Unit of the period when it differs from what the denominator stands for, so that "14 days"
     * and "2 weeks" can be told apart; null derives it from the denominator (see #163).
     */
    var unit: PeriodUnit? = null
) {
    init {
        if (numerator == denominator) {
            denominator = 1
            numerator = 1
        }
        if (unit == PeriodUnit.derive(denominator)) unit = null
    }

    /** Unit of the period: day, week, month or year. */
    val period: PeriodUnit get() = unit ?: PeriodUnit.derive(denominator)

    /** Number of units of the period, e.g. 2 for "3 days per 2 weeks". */
    val periodCount: Int
        get() = if (period == PeriodUnit.DAY) denominator else maxOf(1, (denominator + period.days / 2) / period.days)

    /** "X times per year": stored with the denominator 365, like months with 30 (see #79). */
    val isYearly: Boolean get() = period == PeriodUnit.YEAR && periodCount == 1

    val isWeekly: Boolean get() = period == PeriodUnit.WEEK && periodCount == 1

    val isMonthly: Boolean get() = period == PeriodUnit.MONTH && periodCount == 1

    /** Whether a period counts per rolling window or per calendar period (see #23, #163). */
    val hasCalendarChoice: Boolean get() = period != PeriodUnit.DAY

    fun toDouble(): Double {
        return numerator.toDouble() / denominator
    }

    companion object {
        /** Denominator of a yearly frequency. */
        const val YEAR_DAYS = 365

        val DAILY = Frequency(1, 1)

        val THREE_TIMES_PER_WEEK = Frequency(3, 7)

        val TWO_TIMES_PER_WEEK = Frequency(2, 7)

        val WEEKLY = Frequency(1, 7)
    }
}
