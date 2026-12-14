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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Joint habits: done only if every member did it (see #440). */
class JointEvaluatorTest : BaseUnitTest() {

    // Fixed "today" is Sunday, 2015-01-25; weeks start on Monday
    private fun day(d: Int) = LocalDate(2015, 1, d)

    private val strict = CustomCheatDays(0, 30)
    private val oneCheatDay = CustomCheatDays(1, 30)

    /** A daily habit created on the 21st; [pattern] has one char per day: x done, s skip, . nothing. */
    private fun habit(
        pattern: String,
        rule: CheatDayRule = strict,
        first: Int = 21,
        setup: Habit.() -> Unit = {}
    ): Habit {
        val h = modelFactory.buildHabit()
        h.setup()
        h.createdOn = day(first)
        h.cheatDayOverrides = CheatDayOverrides().changedFrom(day(1), rule)
        pattern.forEachIndexed { i, c ->
            val value = when (c) {
                'x' -> Entry.YES_MANUAL
                's' -> Entry.SKIP
                else -> return@forEachIndexed
            }
            h.originalEntries.add(Entry(day(first + i), value))
        }
        h.recompute()
        return h
    }

    private fun member(id: String, habit: Habit?, since: Int = 21, left: Int? = null, dormant: Int? = null) =
        JointMember(id, habit, day(since), left?.let { day(it) }, listOfNotNull(dormant?.let { Dormancy(day(it)) }))

    private fun evaluate(vararg members: JointMember, unit: StreakUnit = StreakUnit.DAYS, today: Int = 25) =
        JointEvaluator.evaluate(members.toList(), unit, day(today), DayOfWeek.MONDAY)

    private fun JointResult.on(d: Int) = units.first { it.date == day(d) }

    @Test
    fun countsOnlyDaysEveryoneDid() {
        val result = evaluate(member("a", habit("xxxxx")), member("b", habit("x.xxx")))
        assertEquals(JointState.MISSED, result.on(22).state)
        assertEquals(listOf("b"), result.on(22).missed)
        assertEquals(3, result.count)
        assertTrue(result.alive)
    }

    @Test
    fun todayWaitsForTheOthers() {
        val result = evaluate(member("a", habit("xxxxx")), member("b", habit("xxxx.")))
        assertEquals(JointState.OPEN, result.on(25).state)
        assertEquals(listOf("a"), result.on(25).done)
        assertEquals(listOf("b"), result.on(25).waiting)
        assertEquals(4, result.count)
    }

    @Test
    fun todayIsAUnitBeforeAnyoneDidIt() {
        val result = evaluate(member("a", habit("xxxx.")), member("b", habit("xxxx.")))
        assertEquals(listOf("a", "b"), result.on(25).waiting)
    }

    @Test
    fun aSkipExcusesOnlyThatMember() {
        val result = evaluate(
            member("a", habit("xxxxx")),
            member("b", habit("xsx.x")),
            member("c", habit("xxxxx"))
        )
        assertEquals(JointState.DONE, result.on(22).state)
        assertEquals(listOf("b"), result.on(22).excused)
        assertEquals(listOf("a", "c"), result.on(22).done)
        assertEquals(JointState.MISSED, result.on(24).state)
    }

    @Test
    fun aDayEveryoneSkippedIsNeutral() {
        val result = evaluate(member("a", habit("xsxxx")), member("b", habit("xsxxx")))
        assertTrue(result.units.none { it.date == day(22) && it.state != JointState.NEUTRAL })
        assertEquals(4, result.count)
    }

    @Test
    fun everyMemberSpendsTheirOwnCheatDay() {
        val result = evaluate(
            member("a", habit("x.xxx", oneCheatDay)),
            member("b", habit("xx.xx", oneCheatDay))
        )
        assertEquals(JointState.BRIDGED, result.on(22).state)
        assertEquals(listOf("a"), result.on(22).bridged)
        assertEquals(JointState.BRIDGED, result.on(23).state)
        assertEquals(3, result.count)
        assertTrue(result.alive)
    }

    @Test
    fun aMissWithoutCheatDayBreaksTheStreak() {
        val result = evaluate(
            member("a", habit("xx.xx", oneCheatDay)),
            member("b", habit("xx.xx"))
        )
        assertEquals(JointState.MISSED, result.on(23).state)
        assertEquals(2, result.count)
    }

    @Test
    fun aMemberWithoutDataIsPendingNotMissed() {
        val result = evaluate(member("a", habit("xxxxx")), member("b", null))
        assertEquals(JointState.OPEN, result.on(25).state)
        assertEquals(listOf("b"), result.on(25).pending)
        assertTrue(result.units.none { it.state == JointState.MISSED })
    }

    @Test
    fun joiningDoesNotRewriteThePast() {
        val result = evaluate(member("a", habit("xxxxx")), member("b", habit("..xxx"), since = 23))
        assertEquals(JointState.DONE, result.on(21).state)
        assertEquals(5, result.count)
    }

    @Test
    fun leavingAndDormancyKeepThePast() {
        for (gone in listOf(member("b", habit("x...."), left = 22), member("b", habit("x...."), dormant = 22))) {
            val result = evaluate(member("a", habit("xxxxx")), gone)
            assertEquals(listOf("a", "b"), result.on(21).done)
            assertEquals(listOf("a"), result.on(22).done)
            assertEquals(5, result.count)
        }
    }

    @Test
    fun comingBackFromDormancyDoesNotRewriteThePast() {
        val b = member("b", habit("x..xx")).copy(dormant = listOf(Dormancy(day(22), day(24))))
        val result = evaluate(member("a", habit("xxxxx")), b)
        assertEquals(listOf("a", "b"), result.on(21).done)
        assertEquals(listOf("a"), result.on(23).done)
        assertEquals(listOf("a", "b"), result.on(24).done)
        assertEquals(5, result.count)
    }

    @Test
    fun aDormancyEndedOnTheDayItStartedChangesNothing() {
        assertTrue(member("b", null).copy(dormant = listOf(Dormancy(day(22), day(22)))).countsIn(day(21), day(27)))
        assertFalse(member("b", null).copy(dormant = listOf(Dormancy(day(22), day(23)))).countsIn(day(21), day(27)))
    }

    @Test
    fun theNewestChangeOfADormancyWins() {
        val started = Dormancy(day(22), changedAt = 1, changedBy = "a")
        val ended = Dormancy(day(22), day(24), changedAt = 2, changedBy = "b")
        val again = Dormancy(day(22), changedAt = 3, changedBy = "a")
        for (order in listOf(listOf(started, ended, again), listOf(again, started, ended), listOf(ended, again, started))) {
            val merged = order.fold(emptyList<Dormancy>()) { all, next -> Dormancy.merge(all, listOf(next)) }
            assertEquals(listOf(again), merged)
        }
    }

    @Test
    fun anEarlierMembershipKeepsCounting() {
        val b = member("b", habit("x..xx"), since = 24).copy(earlier = listOf(Membership(day(21), day(22))))
        val result = evaluate(member("a", habit("xxxxx")), b)
        assertEquals(listOf("a", "b"), result.on(21).done)
        assertEquals(listOf("a"), result.on(22).done)
        assertEquals(listOf("a", "b"), result.on(24).done)
        assertEquals(5, result.count)
        assertEquals(day(21), b.firstSince)
    }

    @Test
    fun weeklyGoalsDoNotNeedTheSameDay() {
        val weekly: Habit.() -> Unit = { frequency = Frequency(2, 7); calendarPeriod = true }
        val result = evaluate(
            member("a", habit("xx.....", first = 12, setup = weekly), since = 12),
            member("b", habit(".....xx", first = 12, setup = weekly), since = 12),
            unit = StreakUnit.WEEKS,
            today = 24
        )
        assertEquals(JointState.DONE, result.on(18).state)
        assertEquals(1, result.count)
    }

    @Test
    fun joiningInTheMiddleOfAWeekCountsFromTheNextOne() {
        val weekly: Habit.() -> Unit = { frequency = Frequency(1, 7); calendarPeriod = true }
        val result = evaluate(
            member("a", habit("x......x", first = 12, setup = weekly), since = 12),
            member("b", habit("", first = 12, setup = weekly), since = 14),
            unit = StreakUnit.WEEKS
        )
        assertEquals(listOf("a"), result.on(18).done)
    }

    @Test
    fun numericalHabitsNeedEveryoneToReachTheTarget() {
        fun steps(today: Int) = habit("") {
            type = HabitType.NUMERICAL
            targetValue = 10000.0
        }.apply {
            originalEntries.add(Entry(day(25), today * 1000))
            recompute()
        }
        val waiting = evaluate(member("a", steps(11242), since = 25), member("b", steps(9000), since = 25))
        assertEquals(listOf("b"), waiting.on(25).waiting)
        val done = evaluate(member("a", steps(11242), since = 25), member("b", steps(10500), since = 25))
        assertEquals(JointState.DONE, done.on(25).state)
    }
}
