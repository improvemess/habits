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
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Every stored schedule has a description in the words of the editor (see #168). */
class ScheduleDescriptionTest : BaseUnitTest() {

    private fun yesNo(num: Int, den: Int, calendar: Boolean = false, unit: PeriodUnit? = null) =
        ScheduleDescription.of(Frequency(num, den, unit), calendarPeriod = calendar)

    private fun measurable(
        num: Int,
        den: Int,
        calendar: Boolean = false,
        countDays: Boolean = false,
        negative: Boolean = false,
        unit: PeriodUnit? = null
    ) = ScheduleDescription.of(
        Frequency(num, den, unit),
        calendarPeriod = calendar,
        countDays = countDays,
        isNumerical = true,
        isNegative = negative
    )

    @Test
    fun testDaily() {
        assertEquals(ScheduleDescription(ScheduleKind.DAILY), yesNo(1, 1))
        // x/x is stored as 1/1
        assertEquals(ScheduleDescription(ScheduleKind.DAILY), yesNo(3, 3))
    }

    @Test
    fun testDaysPerRollingAndCalendarPeriod() {
        assertEquals(
            ScheduleDescription(ScheduleKind.DAYS_PER_PERIOD, 3, 1, PeriodUnit.WEEK),
            yesNo(3, 7)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.DAYS_PER_PERIOD, 3, 1, PeriodUnit.WEEK, calendar = true),
            yesNo(3, 7, calendar = true)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.DAYS_PER_PERIOD, 2, 1, PeriodUnit.MONTH, calendar = true),
            yesNo(2, 30, calendar = true)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.DAYS_PER_PERIOD, 10, 1, PeriodUnit.YEAR),
            yesNo(10, Frequency.YEAR_DAYS)
        )
    }

    @Test
    fun testSeveralUnitsOfThePeriod() {
        // "6 days per 2 months" is stored as 6/60 with the unit month (see #163)
        assertEquals(
            ScheduleDescription(ScheduleKind.DAYS_PER_PERIOD, 6, 2, PeriodUnit.MONTH, calendar = true),
            yesNo(6, 60, calendar = true, unit = PeriodUnit.MONTH)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.DAYS_PER_PERIOD, 3, 2, PeriodUnit.WEEK),
            yesNo(3, 14, unit = PeriodUnit.WEEK)
        )
    }

    @Test
    fun testUnusualPeriodsStayInDays() {
        // "3 days per 10 days": no week, month or year, so the period is counted in days
        assertEquals(
            ScheduleDescription(ScheduleKind.DAYS_PER_PERIOD, 3, 10, PeriodUnit.DAY),
            yesNo(3, 10)
        )
        // A calendar flag on a period of days means nothing
        assertEquals(
            ScheduleDescription(ScheduleKind.DAYS_PER_PERIOD, 3, 10, PeriodUnit.DAY),
            yesNo(3, 10, calendar = true)
        )
    }

    @Test
    fun testFixedWeekdaysWinOverTheFrequency() {
        assertEquals(
            ScheduleDescription(ScheduleKind.WEEKDAYS),
            ScheduleDescription.of(Frequency.DAILY, hasFixedWeekdays = true)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.WEEKDAYS, quit = true),
            ScheduleDescription.of(Frequency.DAILY, hasFixedWeekdays = true, isNumerical = true, isNegative = true)
        )
    }

    @Test
    fun testMeasurableSumPerPeriod() {
        assertEquals(ScheduleDescription(ScheduleKind.SUM_PER_PERIOD), measurable(1, 1))
        assertEquals(
            ScheduleDescription(ScheduleKind.SUM_PER_PERIOD, 1, 1, PeriodUnit.WEEK, calendar = true),
            measurable(1, 7, calendar = true)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.SUM_PER_PERIOD, 1, 2, PeriodUnit.WEEK, calendar = true),
            measurable(1, 14, calendar = true, unit = PeriodUnit.WEEK)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.SUM_PER_PERIOD, 1, 1, PeriodUnit.MONTH, quit = true),
            measurable(1, 30, negative = true)
        )
    }

    @Test
    fun testMeasurableTargetDays() {
        assertEquals(
            ScheduleDescription(ScheduleKind.TARGET_DAYS_PER_PERIOD, 3, 1, PeriodUnit.WEEK),
            measurable(3, 7, countDays = true)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.TARGET_DAYS_PER_PERIOD, 3, 2, PeriodUnit.WEEK, calendar = true),
            measurable(3, 14, calendar = true, countDays = true, unit = PeriodUnit.WEEK)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.TARGET_DAYS_PER_PERIOD, 3, 1, PeriodUnit.WEEK, calendar = true, quit = true),
            measurable(3, 7, calendar = true, countDays = true, negative = true)
        )
        // Counting days needs a period longer than a day
        assertEquals(ScheduleDescription(ScheduleKind.SUM_PER_PERIOD), measurable(1, 1, countDays = true))
    }

    @Test
    fun testRecordOnlyAndQuitYesNo() {
        assertEquals(
            ScheduleDescription(ScheduleKind.RECORD_ONLY),
            ScheduleDescription.of(Frequency(3, 7), isNumerical = true, recordOnly = true)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.DAYS_PER_PERIOD, 5, 1, PeriodUnit.WEEK, calendar = true, quit = true),
            ScheduleDescription.of(Frequency(5, 7), calendarPeriod = true, isNegative = true)
        )
    }

    @Test
    fun testIntervalSchedules() {
        assertEquals(
            ScheduleDescription(ScheduleKind.EVERY_INTERVAL, 1, 3, PeriodUnit.DAY),
            ScheduleDescription.of(Frequency(1, 3), intervalMode = IntervalMode.FIXED)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.EVERY_INTERVAL, 1, 2, PeriodUnit.WEEK, fromLast = true),
            ScheduleDescription.of(Frequency(1, 14, PeriodUnit.WEEK), intervalMode = IntervalMode.FROM_LAST)
        )
        assertEquals(
            ScheduleDescription(ScheduleKind.DAILY),
            ScheduleDescription.of(Frequency.DAILY, intervalMode = IntervalMode.FROM_LAST)
        )
    }

    @Test
    fun testEveryHabitOfAHabitHasADescriptionAndKeepsItsScore() {
        val habit = modelFactory.buildHabit()
        habit.frequency = Frequency(3, 7)
        for (i in 1..20) habit.originalEntries.add(Entry(LocalDate(2015, 1, i), Entry.YES_MANUAL))
        habit.recompute()
        val score = (1..20).map { habit.scores[LocalDate(2015, 1, it)] }
        val streaks = habit.streaks.getBest(10)
        val description = ScheduleDescription.of(habit)
        assertEquals(ScheduleKind.DAYS_PER_PERIOD, description.kind)
        assertEquals(score, (1..20).map { habit.scores[LocalDate(2015, 1, it)] })
        assertEquals(streaks, habit.streaks.getBest(10))
    }

    @Test
    fun testAllCombinationsOfTheOldEditorAreDescribed() {
        for (den in listOf(1, 2, 3, 7, 10, 14, 30, 60, 90, 365)) {
            for (num in 1..minOf(den, 6)) {
                for (calendar in listOf(false, true)) {
                    for (countDays in listOf(false, true)) {
                        for (numerical in listOf(false, true)) {
                            for (negative in listOf(false, true)) {
                                val d = ScheduleDescription.of(
                                    Frequency(num, den),
                                    calendarPeriod = calendar,
                                    countDays = countDays,
                                    isNumerical = numerical,
                                    isNegative = negative
                                )
                                assertEquals(negative, d.quit)
                                assertFalse(d.calendar && d.unit == PeriodUnit.DAY)
                                assertEquals(true, d.periodCount >= 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
