/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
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
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Interval schedules "every n days, weeks or months", optionally from the last completion (see #164). */
class IntervalScheduleTest : BaseUnitTest() {

    // Fixed "today" is Sunday, 2015-01-25
    private fun day(d: Int) = LocalDate(2015, 1, d)

    private fun habit(
        count: Int,
        unit: PeriodUnit,
        mode: IntervalMode,
        createdDay: Int = 1,
        vararg yes: Int
    ): Habit {
        val h = modelFactory.buildHabit()
        h.frequency = Frequency(1, count * unit.days, unit)
        h.intervalMode = mode
        h.createdOn = day(createdDay)
        yes.forEach { h.originalEntries.add(Entry(day(it), Entry.YES_MANUAL)) }
        h.recompute()
        return h
    }

    @Test
    fun testFromLastAddsTheIntervalToTheCompletion() {
        val days = IntervalSchedule(IntervalMode.FROM_LAST, PeriodUnit.DAY, 3, day(1))
        assertEquals(day(23), days.nextDueAfter(day(20)))
        val weeks = IntervalSchedule(IntervalMode.FROM_LAST, PeriodUnit.WEEK, 6, day(1))
        assertEquals(LocalDate(2015, 3, 3), weeks.nextDueAfter(day(20)))
    }

    @Test
    fun testMonthsKeepTheDayAndClampToTheMonthLength() {
        val month = IntervalSchedule(IntervalMode.FROM_LAST, PeriodUnit.MONTH, 1, day(1))
        assertEquals(LocalDate(2015, 2, 28), month.nextDueAfter(LocalDate(2015, 1, 31)))
        assertEquals(LocalDate(2015, 4, 30), month.nextDueAfter(LocalDate(2015, 3, 31)))
        assertEquals(LocalDate(2015, 12, 15), month.nextDueAfter(LocalDate(2015, 11, 15)))
        assertEquals(LocalDate(2016, 1, 15), month.nextDueAfter(LocalDate(2015, 12, 15)))
        val year = IntervalSchedule(IntervalMode.FROM_LAST, PeriodUnit.MONTH, 12, day(1))
        assertEquals(LocalDate(2017, 2, 28), year.nextDueAfter(LocalDate(2016, 2, 29)))
    }

    @Test
    fun testFixedRhythmCountsFromTheCreationDay() {
        // Every 2 weeks from Thursday 2015-01-01: due on Jan 1, Jan 15, Jan 29
        val fixed = IntervalSchedule(IntervalMode.FIXED, PeriodUnit.WEEK, 2, day(1))
        assertEquals(day(15), fixed.nextDueAfter(day(1)))
        assertEquals(day(15), fixed.nextDueAfter(day(10)))
        assertEquals(day(29), fixed.nextDueAfter(day(15)))
        assertEquals(day(29), fixed.nextDueAfter(day(28)))
        assertEquals(day(1), fixed.nextDueAfter(LocalDate(2014, 12, 20)))
    }

    @Test
    fun testFixedRhythmOverManyYears() {
        val fixed = IntervalSchedule(IntervalMode.FIXED, PeriodUnit.DAY, 10, day(1))
        // Day 3650 after the anchor is itself a due day, so the next one is 10 days later
        val completion = day(1).plus(3650)
        assertEquals(completion.plus(10), fixed.nextDueAfter(completion))
        assertEquals(completion.plus(10), fixed.nextDueAfter(completion.plus(9)))
        val months = IntervalSchedule(IntervalMode.FIXED, PeriodUnit.MONTH, 3, day(1))
        assertEquals(LocalDate(2015, 4, 1), months.nextDueAfter(day(25)))
        assertEquals(LocalDate(2016, 1, 1), months.nextDueAfter(LocalDate(2015, 11, 3)))
    }

    @Test
    fun testPlainHabitHasNoDueDay() {
        val h = habit(3, PeriodUnit.DAY, IntervalMode.NONE)
        assertNull(h.nextDueDate())
        assertFalse(h.isInterval)
        assertFalse(h.isOverdue())
    }

    @Test
    fun testDaysBetweenCompletionAndDueDayAreRestDays() {
        val h = habit(3, PeriodUnit.DAY, IntervalMode.FROM_LAST, 1, 20)
        assertEquals(day(23), h.nextDueDate())
        assertEquals(Entry.SKIP, h.computedEntries.get(day(21)).value)
        assertEquals(Entry.SKIP, h.computedEntries.get(day(22)).value)
        assertNotEquals(Entry.SKIP, h.computedEntries.get(day(23)).value)
        assertTrue(h.isOverdue())
    }

    @Test
    fun testHabitDoneRecentlyIsNotOverdue() {
        val h = habit(3, PeriodUnit.DAY, IntervalMode.FROM_LAST, 1, 20, 24)
        assertEquals(day(27), h.nextDueDate())
        assertFalse(h.isOverdue())
        assertEquals(Entry.SKIP, h.computedEntries.get(day(25)).value)
    }

    @Test
    fun testNeverCompletedHabitIsDueFromTheCreationDay() {
        val h = habit(3, PeriodUnit.DAY, IntervalMode.FROM_LAST, 20)
        assertEquals(day(20), h.nextDueDate())
        assertTrue(h.isOverdue())
    }

    @Test
    fun testCompletingEarlyMovesTheDueDayFromThatCompletion() {
        val h = habit(3, PeriodUnit.DAY, IntervalMode.FROM_LAST, 1, 20, 21)
        assertEquals(day(24), h.nextDueDate())
    }

    @Test
    fun testScoreDoesNotDropOnRestDaysButOnOverdueDays() {
        val onTime = habit(3, PeriodUnit.DAY, IntervalMode.FROM_LAST, 1, 12, 15, 18, 21, 24)
        val rested = onTime.scores[day(25)].value
        assertEquals(onTime.scores[day(24)].value, rested, 1e-9)
        val late = habit(3, PeriodUnit.DAY, IntervalMode.FROM_LAST, 1, 12, 15, 18)
        // Due on Jan 21: from then on every day is missed
        assertTrue(late.scores[day(25)].value < late.scores[day(20)].value)
        assertTrue(rested > late.scores[day(25)].value)
    }

    @Test
    fun testRestDaysDoNotBreakTheStreak() {
        val h = habit(3, PeriodUnit.DAY, IntervalMode.FROM_LAST, 1, 18, 21, 24)
        val best = h.streaks.getBest(1)[0]
        assertEquals(day(18), best.start)
        // The rest days after the last completion belong to the streak while the habit is not due yet
        assertTrue(best.end >= day(24))
    }

    @Test
    fun testMissedDueDayBreaksTheStreak() {
        val h = habit(3, PeriodUnit.DAY, IntervalMode.FROM_LAST, 1, 12, 15, 19)
        // Due on Jan 18 but done on Jan 19: Jan 16 and 17 rest, Jan 18 was missed
        val streaks = h.streaks.getBest(5)
        assertTrue(streaks.none { it.start <= day(15) && it.end >= day(19) })
    }

    @Test
    fun testFixedRhythmHabit() {
        // Every 5 days from Jan 1: due Jan 6, 11, 16, 21, 26
        val h = habit(5, PeriodUnit.DAY, IntervalMode.FIXED, 1, 21)
        assertEquals(day(26), h.nextDueDate())
        assertFalse(h.isOverdue())
        assertEquals(Entry.SKIP, h.computedEntries.get(day(23)).value)
    }

    @Test
    fun testMeasurableHabitNeedsTheTargetEachTime() {
        val h = modelFactory.buildHabit()
        h.type = HabitType.NUMERICAL
        h.targetValue = 5.0
        h.frequency = Frequency(1, 3, PeriodUnit.DAY)
        h.intervalMode = IntervalMode.FROM_LAST
        h.createdOn = day(1)
        h.originalEntries.add(Entry(day(20), 6000))
        h.originalEntries.add(Entry(day(23), 4000))
        h.recompute()
        // Jan 23 stays due: 4 km do not reach the 5 km
        assertEquals(day(23), h.nextDueDate())
        assertEquals(Entry.SKIP, h.computedEntries.get(day(22)).value)
        h.originalEntries.add(Entry(day(24), 5000))
        h.recompute()
        assertEquals(day(27), h.nextDueDate())
    }

    @Test
    fun testIntervalIsIgnoredForOtherHabitKinds() {
        val negative = habit(3, PeriodUnit.DAY, IntervalMode.FROM_LAST, 1, 20)
        negative.negativeSince = day(1)
        assertFalse(negative.isInterval)
        val fixedWeekdays = habit(3, PeriodUnit.DAY, IntervalMode.FROM_LAST, 1, 20)
        fixedWeekdays.dueDays = fixedWeekdays.dueDays.changedFrom(day(1), DueDays.bit(day(1).dayOfWeek))
        assertFalse(fixedWeekdays.isInterval)
    }

    @Test
    fun testModeIdsRoundTrip() {
        IntervalMode.entries.forEach { assertEquals(it, IntervalMode.fromId(it.id)) }
        assertEquals(IntervalMode.NONE, IntervalMode.fromId(null))
        assertEquals(IntervalMode.NONE, IntervalMode.fromId(99))
    }
}
