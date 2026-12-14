/*
 * Copyright (C) 2016-2026 Álinson Santos Xavier <git@axavier.org>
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
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsPresenter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The joint view of a habit that is done together (see #444). */
class JointProgressTest : BaseUnitTest() {

    // Fixed "today" is Sunday, 2015-01-25
    private fun day(d: Int) = LocalDate(2015, 1, d)

    /** A daily habit created on the 21st; [pattern] has one char per day: x done, . nothing. */
    private fun habit(pattern: String, numerical: Boolean = false): Habit {
        val h = modelFactory.buildHabit()
        h.createdOn = day(21)
        h.cheatDayOverrides = CheatDayOverrides().changedFrom(day(1), CustomCheatDays(0, 30))
        if (numerical) {
            h.type = HabitType.NUMERICAL
            h.targetValue = 10.0
        }
        entries(pattern, numerical).forEach { (date, value) -> h.originalEntries.add(Entry(date, value)) }
        h.recompute()
        return h
    }

    private fun entries(pattern: String, numerical: Boolean = false): Map<LocalDate, Int> =
        pattern.mapIndexedNotNull { i, c ->
            if (c == 'x') day(21 + i) to (if (numerical) 12_000 else Entry.YES_MANUAL) else null
        }.toMap()

    private fun Habit.together(
        other: Map<LocalDate, Int>?,
        knownUntil: LocalDate? = day(25),
        since: LocalDate? = day(21)
    ): Habit {
        team = JointTeam(
            me = "me",
            members = listOf(
                TeamMember("me", "Me", since),
                TeamMember("ben", "Ben", day(21), entries = other, knownUntil = knownUntil)
            ),
            firstWeekday = DayOfWeek.MONDAY,
            asOf = day(25)
        )
        recompute()
        return this
    }

    private fun Habit.card() = ListHabitsPresenter.cardState(this, 1, 5)

    @Test
    fun aDayTheOtherMissedIsNotDone() {
        val habit = habit("xxxxx").together(entries("x.xxx"))
        assertTrue(habit.isCompletedOn(day(22)))
        assertFalse(habit.overall.isCompletedOn(day(22)))
        assertEquals(3, habit.card().streak)
        assertEquals(listOf(3, 1), habit.overall.streaks.getBest(5).map { it.length })
        assertEquals(5, habit.streaks.getBest(5).single().length)
        assertTrue(habit.overall.scores[day(25)].value < habit.scores[day(25)].value)
        // The values stay the own ones
        assertEquals(habit.card().checkmarks, List(5) { Entry.YES_MANUAL })
        assertNull(habit.card().together)
    }

    @Test
    fun whenEveryoneDidItNothingChanges() {
        for (numerical in listOf(false, true)) {
            val habit = habit("xx.xx", numerical).together(entries("xx.xx", numerical))
            assertEquals(habit.scores[day(25)].value, habit.overall.scores[day(25)].value)
            assertEquals(2, habit.card().streak)
        }
    }

    @Test
    fun todayTheCardCountsWhoIsMissing() {
        val habit = habit("xxxxx", numerical = true).together(entries("xxxx.", numerical = true))
        val card = habit.card()
        assertEquals(1, card.together!!.done)
        assertEquals(2, card.together!!.total)
        assertEquals(listOf("Ben"), card.together!!.missing)
        assertFalse(card.streakDoneToday)
        assertFalse(card.completed.first())
        assertEquals(12_000, card.checkmarks.first())
        assertEquals(4, card.streak)
    }

    @Test
    fun missingDataIsPendingAndNotMissed() {
        val habit = habit("xxxxx").together(entries("xx"), knownUntil = day(23))
        val states = habit.joint!!.result.units.associate { it.date to it.state }
        assertEquals(JointState.OPEN, states[day(23)])
        assertEquals(JointState.OPEN, states[day(24)])
        assertEquals(2, habit.card().streak)
        assertTrue(habit.overall.isCompletedOn(day(24)))
        assertEquals(setOf(day(23), day(24)), habit.overall.jointPendingDays)
        assertEquals(MemberState.NO_DATA, habit.joint!!.now!!.stateOf("ben"))
    }

    @Test
    fun nothingReceivedAtAllBreaksNothing() {
        val habit = habit("xxxxx").together(null, knownUntil = day(1))
        assertEquals(5, habit.streaks.getBest(5).single().length)
        assertEquals(listOf(4), habit.overall.streaks.getBest(5).map { it.length })
        assertEquals(0, habit.card().streak)
    }

    @Test
    fun beforeTheMembershipTheHabitIsPersonal() {
        val habit = habit("xxxxx").together(entries(""), since = null)
        assertNull(habit.joint)
        assertSame(habit, habit.overall)
        assertEquals(5, habit.card().streak)
    }
}
