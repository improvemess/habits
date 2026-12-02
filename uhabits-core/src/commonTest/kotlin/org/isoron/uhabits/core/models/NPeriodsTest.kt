/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If
 * not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.core.models

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.setFirstWeekday
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Goals "x days per n weeks, months or years" (see #163). Fixed "today" is 2015-01-25. */
class NPeriodsTest : BaseUnitTest() {

    private fun booleanHabit(
        frequency: Frequency,
        calendarPeriod: Boolean,
        created: LocalDate?,
        vararg days: LocalDate
    ): Habit {
        val h = modelFactory.buildHabit()
        h.frequency = frequency
        h.calendarPeriod = calendarPeriod
        h.createdOn = created
        days.forEach { h.originalEntries.add(Entry(it, Entry.YES_MANUAL)) }
        h.recompute()
        return h
    }

    @Test
    fun testUnitAndCountOfAFrequency() {
        assertEquals(PeriodUnit.DAY, Frequency(3, 5).period)
        assertEquals(5, Frequency(3, 5).periodCount)
        assertEquals(PeriodUnit.WEEK, Frequency(3, 7).period)
        assertEquals(1, Frequency(3, 7).periodCount)
        assertEquals(PeriodUnit.WEEK, Frequency(3, 14, PeriodUnit.WEEK).period)
        assertEquals(2, Frequency(3, 14, PeriodUnit.WEEK).periodCount)
        assertEquals(PeriodUnit.DAY, Frequency(3, 14).period)
        assertEquals(2, Frequency(8, 60, PeriodUnit.MONTH).periodCount)
        assertEquals(3, Frequency(1, 3 * 365, PeriodUnit.YEAR).periodCount)
        assertEquals(1, Frequency(1, 31).periodCount)
    }

    @Test
    fun testDefaultUnitIsNotStored() {
        assertNull(Frequency(3, 7, PeriodUnit.WEEK).unit)
        assertEquals(Frequency(3, 7), Frequency(3, 7, PeriodUnit.WEEK))
        assertFalse(Frequency(3, 14) == Frequency(3, 14, PeriodUnit.WEEK))
    }

    @Test
    fun testFourteenDaysAreNoCalendarChoice() {
        assertFalse(EntryList.hasCalendarChoice(Frequency(3, 14)))
        assertTrue(EntryList.hasCalendarChoice(Frequency(3, 14, PeriodUnit.WEEK)))
        assertTrue(EntryList.hasCalendarChoice(Frequency(8, 60, PeriodUnit.MONTH)))
    }

    @Test
    fun testGridOfOneWeekIgnoresTheAnchor() {
        val grid = PeriodGrid(PeriodUnit.WEEK, 1, LocalDate(2015, 1, 7), DayOfWeek.MONDAY)
        assertEquals(LocalDate(2015, 1, 19), grid.startOf(LocalDate(2015, 1, 25)))
        assertEquals(LocalDate(2015, 1, 25), grid.endOf(LocalDate(2015, 1, 19)))
    }

    @Test
    fun testGridOfTwoWeeksCountsFromTheAnchorWeek() {
        // 2015-01-07 is a Wednesday; its week starts on Monday 2015-01-05
        val grid = PeriodGrid(PeriodUnit.WEEK, 2, LocalDate(2015, 1, 7), DayOfWeek.MONDAY)
        assertEquals(LocalDate(2015, 1, 5), grid.startOf(LocalDate(2015, 1, 18)))
        assertEquals(LocalDate(2015, 1, 19), grid.startOf(LocalDate(2015, 1, 19)))
        assertEquals(LocalDate(2015, 1, 18), grid.endOf(LocalDate(2015, 1, 5)))
        // Before the anchor the periods continue backwards
        assertEquals(LocalDate(2014, 12, 22), grid.startOf(LocalDate(2014, 12, 28)))
        assertEquals(LocalDate(2014, 12, 22), grid.startOf(LocalDate(2015, 1, 4)))
    }

    @Test
    fun testGridOfTwoMonthsAcrossTheYearAndLeapYear() {
        val grid = PeriodGrid(PeriodUnit.MONTH, 2, LocalDate(2011, 12, 15), DayOfWeek.MONDAY)
        assertEquals(LocalDate(2011, 12, 1), grid.startOf(LocalDate(2012, 1, 31)))
        assertEquals(LocalDate(2012, 2, 1), grid.startOf(LocalDate(2012, 2, 29)))
        assertEquals(LocalDate(2012, 3, 31), grid.endOf(LocalDate(2012, 2, 1)))
        assertEquals(LocalDate(2012, 1, 31), grid.endOf(LocalDate(2011, 12, 1)))
        assertEquals(LocalDate(2011, 10, 1), grid.startOf(LocalDate(2011, 11, 30)))
    }

    @Test
    fun testGridOfTwoYears() {
        val grid = PeriodGrid(PeriodUnit.YEAR, 2, LocalDate(2013, 6, 1), DayOfWeek.MONDAY)
        assertEquals(LocalDate(2013, 1, 1), grid.startOf(LocalDate(2014, 12, 31)))
        assertEquals(LocalDate(2015, 1, 1), grid.startOf(LocalDate(2015, 1, 1)))
        assertEquals(LocalDate(2016, 12, 31), grid.endOf(LocalDate(2015, 1, 1)))
        assertEquals(LocalDate(2011, 1, 1), grid.startOf(LocalDate(2012, 5, 5)))
    }

    @Test
    fun testGridFollowsTheFirstWeekday() {
        val monday = PeriodGrid(PeriodUnit.WEEK, 2, LocalDate(2015, 1, 7), DayOfWeek.MONDAY)
        val sunday = PeriodGrid(PeriodUnit.WEEK, 2, LocalDate(2015, 1, 7), DayOfWeek.SUNDAY)
        assertEquals(LocalDate(2015, 1, 5), monday.startOf(LocalDate(2015, 1, 7)))
        assertEquals(LocalDate(2015, 1, 4), sunday.startOf(LocalDate(2015, 1, 7)))
    }

    @Test
    fun testRollingTwoWeeksCoverFourteenDays() {
        // 3 per 2 weeks, rolling: the third check on 10 Jan fills 14 days from the first one
        val h = booleanHabit(
            Frequency(3, 14, PeriodUnit.WEEK),
            false,
            null,
            LocalDate(2015, 1, 1),
            LocalDate(2015, 1, 3),
            LocalDate(2015, 1, 10)
        )
        assertTrue(h.isCompletedOn(LocalDate(2015, 1, 14)))
        assertFalse(h.isCompletedOn(LocalDate(2015, 1, 15)))
    }

    @Test
    fun testCalendarTwoWeeksFillTheWholePeriodOnceTheGoalIsReached() {
        setFirstWeekday(DayOfWeek.MONDAY)
        // Created on Wed 2015-01-07, so the periods are 5-18 Jan, 19 Jan-1 Feb
        val h = booleanHabit(
            Frequency(2, 14, PeriodUnit.WEEK),
            true,
            LocalDate(2015, 1, 7),
            LocalDate(2015, 1, 6),
            LocalDate(2015, 1, 17)
        )
        assertTrue(h.isCompletedOn(LocalDate(2015, 1, 5)))
        assertTrue(h.isCompletedOn(LocalDate(2015, 1, 18)))
        assertFalse(h.isCompletedOn(LocalDate(2015, 1, 19)))
    }

    @Test
    fun testChecksInDifferentPeriodsDoNotAddUp() {
        setFirstWeekday(DayOfWeek.MONDAY)
        val h = booleanHabit(
            Frequency(2, 14, PeriodUnit.WEEK),
            true,
            LocalDate(2015, 1, 7),
            LocalDate(2015, 1, 17),
            LocalDate(2015, 1, 19)
        )
        assertFalse(h.isCompletedOn(LocalDate(2015, 1, 18)))
        assertFalse(h.isCompletedOn(LocalDate(2015, 1, 25)))
    }

    @Test
    fun testCalendarTwoMonthsAcrossLeapDay() {
        val h = booleanHabit(
            Frequency(2, 60, PeriodUnit.MONTH),
            true,
            LocalDate(2012, 1, 20),
            LocalDate(2012, 1, 5),
            LocalDate(2012, 2, 29)
        )
        assertTrue(h.isCompletedOn(LocalDate(2012, 1, 1)))
        assertTrue(h.isCompletedOn(LocalDate(2012, 2, 29)))
        assertFalse(h.isCompletedOn(LocalDate(2012, 3, 1)))
    }

    @Test
    fun testNumericalSumPerTwoWeeksInCalendarMode() {
        setFirstWeekday(DayOfWeek.MONDAY)
        val h = modelFactory.buildHabit()
        h.type = HabitType.NUMERICAL
        h.frequency = Frequency(1, 14, PeriodUnit.WEEK)
        h.targetValue = 30.0
        h.calendarPeriod = true
        h.createdOn = LocalDate(2015, 1, 7)
        h.originalEntries.add(Entry(LocalDate(2015, 1, 6), 10000))
        h.originalEntries.add(Entry(LocalDate(2015, 1, 17), 25000))
        h.originalEntries.add(Entry(LocalDate(2015, 1, 19), 10000))
        h.recompute()
        assertTrue(h.computedEntries.get(LocalDate(2015, 1, 6)).completed)
        assertTrue(h.computedEntries.get(LocalDate(2015, 1, 17)).completed)
        assertFalse(h.computedEntries.get(LocalDate(2015, 1, 19)).completed)
    }

    @Test
    fun testNumericalSumPerTwoWeeksRolling() {
        val h = modelFactory.buildHabit()
        h.type = HabitType.NUMERICAL
        h.frequency = Frequency(1, 14, PeriodUnit.WEEK)
        h.targetValue = 30.0
        h.originalEntries.add(Entry(LocalDate(2015, 1, 10), 10000))
        h.originalEntries.add(Entry(LocalDate(2015, 1, 20), 25000))
        h.recompute()
        assertTrue(h.computedEntries.get(LocalDate(2015, 1, 20)).completed)
        assertFalse(h.computedEntries.get(LocalDate(2015, 1, 10)).completed)
    }

    @Test
    fun testStreakUnitFollowsThePeriodUnit() {
        assertEquals(StreakUnit.WEEKS, StreakUnit.defaultFor(Frequency(3, 14, PeriodUnit.WEEK)))
        assertEquals(StreakUnit.MONTHS, StreakUnit.defaultFor(Frequency(8, 60, PeriodUnit.MONTH)))
        assertEquals(StreakUnit.YEARS, StreakUnit.defaultFor(Frequency(1, 730, PeriodUnit.YEAR)))
        assertEquals(StreakUnit.DAYS, StreakUnit.defaultFor(Frequency(3, 14)))
        assertFalse(StreakUnit.matchesGoal(Frequency(3, 14, PeriodUnit.WEEK), StreakUnit.WEEKS))
        assertTrue(StreakUnit.matchesGoal(Frequency(3, 7), StreakUnit.WEEKS))
    }
}
