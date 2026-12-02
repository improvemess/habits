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

/** What a schedule asks for, independent of how it is stored (see #168). */
enum class ScheduleKind {
    /** Every day. */
    DAILY,

    /** A yes/no or time-of-day habit that is done on [ScheduleDescription.count] days per period. */
    DAYS_PER_PERIOD,

    /** A measurable habit whose daily target is reached on [ScheduleDescription.count] days per period. */
    TARGET_DAYS_PER_PERIOD,

    /** A measurable habit whose values are summed per period and compared with one target. */
    SUM_PER_PERIOD,

    /** Once every n days, weeks, months or years (see #164). */
    EVERY_INTERVAL,

    /** On fixed weekdays. */
    WEEKDAYS,

    /** A measurable habit that only records values (see #166). */
    RECORD_ONLY
}

/**
 * The schedule of a habit in the words of the editor: how often, over which period, and counted per
 * calendar period or per rolling window. It is derived from the stored fields only and never changes
 * how a habit is scored; every combination the editor can store has a description (see #168).
 */
data class ScheduleDescription(
    val kind: ScheduleKind,
    /** Days per period for the "days per period" kinds, otherwise 1. */
    val count: Int = 1,
    /** Number of units of the period, e.g. 2 for "2 calendar weeks". */
    val periodCount: Int = 1,
    val unit: PeriodUnit = PeriodUnit.DAY,
    /** Whether the period is a calendar period; always false for periods of days. */
    val calendar: Boolean = false,
    /** Interval schedules that count from the last completion instead of a fixed rhythm. */
    val fromLast: Boolean = false,
    /** Habit to quit: the days are days of abstaining or of staying within the limit. */
    val quit: Boolean = false
) {
    companion object {
        /** Description of the schedule that [frequency] alone stands for, as for a plain yes/no habit. */
        fun ofFrequency(frequency: Frequency, calendarPeriod: Boolean = false): ScheduleDescription =
            of(frequency = frequency, calendarPeriod = calendarPeriod)

        fun of(habit: Habit): ScheduleDescription = of(
            frequency = habit.frequency,
            calendarPeriod = habit.calendarPeriod,
            countDays = habit.countDays,
            intervalMode = habit.intervalMode,
            hasFixedWeekdays = (habit.dueDays.current ?: 0) != 0 && !habit.isNegative,
            isNumerical = habit.type == HabitType.NUMERICAL,
            recordOnly = habit.isRecordOnly,
            isNegative = habit.isNegative
        )

        @Suppress("LongParameterList")
        fun of(
            frequency: Frequency,
            calendarPeriod: Boolean = false,
            countDays: Boolean = false,
            intervalMode: IntervalMode = IntervalMode.NONE,
            hasFixedWeekdays: Boolean = false,
            isNumerical: Boolean = false,
            recordOnly: Boolean = false,
            isNegative: Boolean = false
        ): ScheduleDescription {
            val unit = frequency.period
            val n = frequency.periodCount
            val calendar = calendarPeriod && unit != PeriodUnit.DAY
            fun describe(kind: ScheduleKind, count: Int = 1, fromLast: Boolean = false) = ScheduleDescription(
                kind = kind,
                count = count,
                periodCount = n,
                unit = unit,
                calendar = calendar,
                fromLast = fromLast,
                quit = isNegative
            )
            return when {
                isNumerical && recordOnly -> ScheduleDescription(ScheduleKind.RECORD_ONLY, quit = isNegative)
                hasFixedWeekdays -> ScheduleDescription(ScheduleKind.WEEKDAYS, quit = isNegative)
                intervalMode != IntervalMode.NONE ->
                    if (unit == PeriodUnit.DAY && n <= 1) {
                        ScheduleDescription(ScheduleKind.DAILY, quit = isNegative)
                    } else {
                        describe(ScheduleKind.EVERY_INTERVAL, fromLast = intervalMode == IntervalMode.FROM_LAST)
                    }
                isNumerical && countDays && frequency.denominator > 1 ->
                    describe(ScheduleKind.TARGET_DAYS_PER_PERIOD, frequency.numerator)
                // A measurable habit is compared per period, so a daily one is a sum per day
                isNumerical -> describe(ScheduleKind.SUM_PER_PERIOD)
                frequency.denominator <= 1 -> ScheduleDescription(ScheduleKind.DAILY, quit = isNegative)
                else -> describe(ScheduleKind.DAYS_PER_PERIOD, frequency.numerator)
            }
        }
    }
}
