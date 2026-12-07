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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A different target per weekday (see #157). Fixed "today" is Sunday, 2015-01-25. */
class WeeklyPlanTest : BaseUnitTest() {
    private fun day(d: Int) = LocalDate(2015, 1, d)

    // Sunday = index 0: Sunday is not rated, Monday to Friday 5, Saturday 10
    private val cigarettes: List<Double?> = listOf(null, 5.0, 5.0, 5.0, 5.0, 5.0, 10.0)

    @Test
    fun testEmptyHistoryUsesTheSingleTarget() {
        val plan = WeeklyPlan()
        assertFalse(plan.isEverPlanned)
        assertNull(plan.current)
        assertEquals(3.0, plan.targetOn(day(20), 3.0))
    }

    @Test
    fun testTargetPerWeekday() {
        val plan = WeeklyPlan().changedFrom(day(1), cigarettes)
        assertEquals(5.0, plan.targetOn(day(19), 0.0)) // Monday
        assertEquals(10.0, plan.targetOn(day(24), 0.0)) // Saturday
        assertNull(plan.targetOn(day(25), 0.0)) // Sunday: not rated
    }

    @Test
    fun testChangeNeverAppliesToThePast() {
        val old = WeeklyPlan().changedFrom(day(1), cigarettes)
        val changed = old.changedFrom(day(20), List(7) { 7.0 })
        assertEquals(5.0, changed.targetOn(day(19), 0.0))
        assertEquals(7.0, changed.targetOn(day(21), 0.0))
        assertEquals(7.0, changed.targetOn(day(25), 0.0))
    }

    @Test
    fun testSwitchingBackToSingleTargetKeepsThePast() {
        val plan = WeeklyPlan().changedFrom(day(1), cigarettes).changedFrom(day(20), null)
        assertNull(plan.current)
        assertEquals(5.0, plan.targetOn(day(19), 3.0))
        assertEquals(3.0, plan.targetOn(day(21), 3.0))
        assertTrue(plan.isEverPlanned)
    }

    @Test
    fun testUnchangedPlanAddsNoChange() {
        val plan = WeeklyPlan().changedFrom(day(1), cigarettes).changedFrom(day(10), cigarettes)
        assertEquals(1, plan.changes.size)
    }

    @Test
    fun testEncodeAndDecode() {
        val plan = WeeklyPlan().changedFrom(day(1), cigarettes).changedFrom(day(20), null)
        val decoded = WeeklyPlan.decode(plan.encode())
        assertEquals(plan, decoded)
        assertEquals(WeeklyPlan(), WeeklyPlan.decode(""))
        assertEquals(WeeklyPlan(), WeeklyPlan.decode(null))
        assertEquals(WeeklyPlan(), WeeklyPlan.decode("garbage,1:2|3"))
    }

    private fun plannedHabit(type: NumericalHabitType, vararg values: Pair<Int, Double>): Habit {
        val h = modelFactory.buildHabit()
        h.type = HabitType.NUMERICAL
        h.targetType = type
        h.targetValue = 1.0
        h.weeklyPlan = WeeklyPlan().changedFrom(day(1), cigarettes)
        values.forEach { (d, v) -> h.originalEntries.add(Entry(day(d), (v * 1000).toInt())) }
        h.recompute()
        return h
    }

    @Test
    fun testEachDayIsJudgedByItsWeekdayTarget() {
        // Monday 6 is over 5, Saturday 8 is under 10, Tuesday 5 is within 5
        val h = plannedHabit(NumericalHabitType.AT_MOST, 19 to 6.0, 20 to 5.0, 24 to 8.0)
        assertFalse(h.computedEntries.get(day(19)).completed)
        assertTrue(h.computedEntries.get(day(20)).completed)
        assertTrue(h.computedEntries.get(day(24)).completed)
    }

    @Test
    fun testNotRatedDayIsSkippedAndKeepsTheStreak() {
        val h = plannedHabit(NumericalHabitType.AT_MOST, 23 to 4.0, 24 to 9.0, 26 to 1.0)
        // Sunday 25 has no value, and is not rated
        assertEquals(Entry.SKIP, h.computedEntries.get(day(25)).value)
        assertTrue(h.isRestDay(day(25)))
        assertFalse(h.isRestDay(day(24)))
        assertTrue(h.streaks.getOngoingStreak(day(24)) != null)
    }

    @Test
    fun testHabitWithoutPlanKeepsItsBehavior() {
        val h = modelFactory.buildHabit()
        h.type = HabitType.NUMERICAL
        h.targetType = NumericalHabitType.AT_LEAST
        h.targetValue = 2.0
        assertFalse(h.hasWeeklyPlan)
        assertEquals(2.0, h.targetOn(day(25)))
        assertFalse(h.isRestDay(day(25)))
    }
}
