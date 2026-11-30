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
import kotlin.test.assertTrue

/** Habits whose entry is a time of day, judged "at the latest" or "at the earliest" (see #165). */
class TimeOfDayHabitTest : BaseUnitTest() {

    // Fixed "today" is Sunday, 2015-01-25
    private fun day(d: Int) = LocalDate(2015, 1, d)

    private fun at(hour: Int, minute: Int) = (hour * 60 + minute) * 1000

    private fun habit(
        targetHour: Int,
        targetMinute: Int,
        targetType: NumericalHabitType,
        frequency: Frequency = Frequency.DAILY,
        vararg values: Pair<Int, Int>
    ): Habit {
        val h = modelFactory.buildHabit()
        h.type = HabitType.TIME_OF_DAY
        h.targetType = targetType
        h.targetValue = targetHour * 60.0 + targetMinute
        h.frequency = frequency
        values.forEach { (d, v) -> h.originalEntries.add(Entry(day(d), v)) }
        h.recompute()
        return h
    }

    @Test
    fun testTypeValuesAreStable() {
        assertEquals(2, HabitType.TIME_OF_DAY.value)
        assertEquals(HabitType.TIME_OF_DAY, HabitType.fromInt(2))
    }

    @Test
    fun testKindFlags() {
        val h = habit(7, 0, NumericalHabitType.AT_MOST)
        assertTrue(h.isTimeOfDay)
        assertTrue(h.isNumerical)
        assertTrue(h.isDuration)
        assertTrue(h.hasTarget)
        assertFalse(modelFactory.buildHabit().isTimeOfDay)
    }

    @Test
    fun testAtTheLatest() {
        val h = habit(
            7,
            0,
            NumericalHabitType.AT_MOST,
            values = arrayOf(23 to at(6, 45), 24 to at(7, 0), 25 to at(7, 1))
        )
        assertTrue(h.isCompletedOn(day(23)))
        // Exactly on time still counts
        assertTrue(h.isCompletedOn(day(24)))
        assertFalse(h.isCompletedOn(day(25)))
        // The time itself is kept for display
        assertEquals(at(7, 1), h.computedEntries.get(day(25)).value)
    }

    @Test
    fun testAtTheEarliest() {
        val h = habit(
            22,
            0,
            NumericalHabitType.AT_LEAST,
            values = arrayOf(23 to at(21, 59), 24 to at(22, 0), 25 to at(23, 30))
        )
        assertFalse(h.isCompletedOn(day(23)))
        assertTrue(h.isCompletedOn(day(24)))
        assertTrue(h.isCompletedOn(day(25)))
    }

    @Test
    fun testNoEntryIsNotDone() {
        // "At the latest" must not be reached by having no time at all
        val h = habit(7, 0, NumericalHabitType.AT_MOST, values = arrayOf(23 to at(6, 0)))
        assertTrue(h.isCompletedOn(day(23)))
        assertFalse(h.isCompletedOn(day(24)))
        assertFalse(h.isCompletedToday())
    }

    @Test
    fun testZeroIsNotATime() {
        val h = habit(7, 0, NumericalHabitType.AT_MOST, values = arrayOf(24 to 0))
        assertFalse(h.isCompletedOn(day(24)))
    }

    @Test
    fun testStreakCountsOnlyDaysOnTime() {
        val h = habit(
            7,
            0,
            NumericalHabitType.AT_MOST,
            values = arrayOf(21 to at(6, 0), 22 to at(6, 30), 23 to at(8, 0), 24 to at(6, 50), 25 to at(6, 55))
        )
        assertEquals(2, h.streaks.getCurrentStreak()?.length)
        assertTrue(h.scores[day(25)].value > 0.0)
    }

    @Test
    fun testTimesAreNeverSummedOverAPeriod() {
        // 3 days per week: two times on time and one late are 2 days, not a sum of minutes
        val h = habit(
            7,
            0,
            NumericalHabitType.AT_MOST,
            Frequency(3, 7),
            23 to at(6, 0),
            24 to at(6, 30),
            25 to at(9, 0)
        )
        assertTrue(h.countsDays)
        assertFalse(h.isCompletedOn(day(25)))
        val three = habit(
            7,
            0,
            NumericalHabitType.AT_MOST,
            Frequency(3, 7),
            23 to at(6, 0),
            24 to at(6, 30),
            25 to at(6, 45)
        )
        assertTrue(three.isCompletedOn(day(25)))
    }

    @Test
    fun testNoIntervalSchedule() {
        val h = habit(7, 0, NumericalHabitType.AT_MOST)
        h.intervalMode = IntervalMode.FROM_LAST
        assertFalse(h.isInterval)
        assertEquals(Frequency.DAILY, h.effectiveFrequency)
    }

    @Test
    fun testRecordOnlyHasNoTarget() {
        val h = habit(7, 0, NumericalHabitType.AT_MOST, values = arrayOf(25 to at(6, 0)))
        h.recordOnly = true
        h.recompute()
        assertFalse(h.hasTarget)
        assertFalse(h.isCompletedOn(day(25)))
        assertEquals(at(6, 0), h.computedEntries.get(day(25)).value)
    }
}
