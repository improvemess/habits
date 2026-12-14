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
package org.isoron.uhabits.core.sharing

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.CheatDayOverrides
import org.isoron.uhabits.core.models.CustomCheatDays
import org.isoron.uhabits.core.models.Dormancy
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.JointTeam
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.models.TeamMember
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What a joint habit has to tell (see #445). */
class JointNewsTest : BaseUnitTest() {

    // Fixed "today" is Sunday, 2015-01-25
    private fun day(d: Int) = LocalDate(2015, 1, d)

    private val today = day(25)
    private val yesterday = day(24)

    private val doneToday = JointEvent.EveryoneDone(today, StreakUnit.DAYS, past = false)
    private val doneYesterday = JointEvent.EveryoneDone(yesterday, StreakUnit.DAYS, past = true)

    /** A daily habit done together with Ben; [mine] and [other] are the days with an entry. */
    private fun habit(
        mine: List<Int>,
        other: List<Int>,
        knownUntil: LocalDate = day(25),
        atMost: Boolean = false
    ): Habit {
        val habit = modelFactory.buildHabit()
        habit.createdOn = day(21)
        habit.cheatDayOverrides = CheatDayOverrides().changedFrom(day(1), CustomCheatDays(0, 30))
        if (atMost) {
            habit.type = HabitType.NUMERICAL
            habit.targetType = NumericalHabitType.AT_MOST
            habit.targetValue = 10.0
        }
        val value = if (atMost) 5_000 else Entry.YES_MANUAL
        mine.forEach { habit.originalEntries.add(Entry(day(it), value)) }
        habit.team = JointTeam(
            me = "me",
            members = listOf(
                TeamMember("me", "Me", day(21)),
                TeamMember(
                    "ben",
                    "Ben",
                    day(21),
                    entries = other.associate { day(it) to value },
                    knownUntil = knownUntil
                )
            ),
            firstWeekday = DayOfWeek.MONDAY,
            asOf = today
        )
        habit.recompute()
        return habit
    }

    private fun member(fp: String, since: Int? = 21, left: Int? = null) = JointMember(
        jointId = "joint",
        fingerprint = fp,
        serverUrl = "https://h.example",
        friendshipId = null,
        friendShareId = null,
        state = JointMember.State.ACTIVE,
        countsSince = since?.let { day(it) },
        leftOn = left?.let { day(it) }
    )

    private val pair = listOf(member("me"), member("ben"))

    private fun news(habit: Habit, seen: Set<String>? = null, members: List<JointMember> = pair) =
        JointNews.of(habit, members, "me", seen)

    @Test
    fun everyoneDoneIsToldOnceForTodayAndYesterdayOnly() {
        val habit = habit(mine = listOf(22, 23, 24, 25), other = listOf(22, 23, 24, 25))
        val first = news(habit)
        assertEquals(listOf<JointEvent>(doneToday, doneYesterday), first.events)
        assertEquals(emptyList(), news(habit, first.seen).events)
    }

    @Test
    fun whileTheOtherIsMissingNothingIsSaidAndItIsWorthWaiting() {
        val habit = habit(mine = listOf(25), other = emptyList())
        assertEquals(emptyList(), news(habit).events)
        assertTrue(JointNews.isWaiting(habit))
        assertFalse(JointNews.isWaiting(habit(mine = listOf(25), other = listOf(25))))
        assertFalse(JointNews.isWaiting(habit(mine = emptyList(), other = emptyList())))
    }

    @Test
    fun onlyTheUserIsMissing() {
        val habit = habit(mine = emptyList(), other = listOf(25))
        val result = news(habit)
        assertEquals(
            listOf<JointEvent>(JointEvent.OnlyYouMissing(today, StreakUnit.DAYS, past = false)),
            result.events
        )
        assertEquals(emptyList(), news(habit, result.seen).events)
        assertFalse(JointNews.isWaiting(habit))
    }

    @Test
    fun atMostTargetsAreToldOnlyOnceTheDayIsOverForEverybody() {
        // Nothing entered counts as done, so today says nothing
        assertEquals(listOf<JointEvent>(doneYesterday), news(habit(listOf(21), listOf(21), atMost = true)).events)
        // Ben's data is from yesterday: he can have added something later that day
        val stale = habit(listOf(21), listOf(21), knownUntil = yesterday, atMost = true)
        assertEquals(emptyList(), news(stale).events)
    }

    @Test
    fun joiningAndLeavingAreToldOnce() {
        val habit = habit(mine = emptyList(), other = emptyList())
        val start = news(habit)
        assertEquals(emptyList(), start.events)

        val joined = news(habit, start.seen, pair + member("cleo", since = 25))
        assertEquals(listOf<JointEvent>(JointEvent.Joined("cleo")), joined.events)
        assertEquals(emptyList(), news(habit, joined.seen, pair + member("cleo", since = 25)).events)

        val members = pair + member("cleo", since = 25, left = 25)
        val left = news(habit, joined.seen, members)
        assertEquals(listOf<JointEvent>(JointEvent.Left("cleo")), left.events)
        assertEquals(emptyList(), news(habit, left.seen, members).events)
    }

    @Test
    fun beingSetDormantAndBackByOthersIsTold() {
        val habit = habit(mine = emptyList(), other = emptyList())
        val seen = news(habit).seen
        fun with(span: Dormancy) = listOf(member("me").copy(dormancies = listOf(span)), member("ben"))

        val dormant = news(habit, seen, with(Dormancy(today, changedBy = "ben")))
        assertEquals(listOf<JointEvent>(JointEvent.Dormant("me", "ben", true)), dormant.events)
        assertEquals(emptyList(), news(habit, dormant.seen, with(Dormancy(today, changedBy = "ben"))).events)

        val back = news(habit, dormant.seen, with(Dormancy(today, today, changedBy = "ben")))
        assertEquals(listOf<JointEvent>(JointEvent.Dormant("me", "ben", false)), back.events)

        // What the user did themselves is no news
        assertEquals(emptyList(), news(habit, seen, with(Dormancy(today, changedBy = "me"))).events)
    }

    @Test
    fun oldOrUnknownMembershipChangesAreNotTold() {
        val habit = habit(mine = emptyList(), other = emptyList())
        val seen = news(habit).seen
        // Joined before yesterday
        assertEquals(emptyList(), news(habit, seen, pair + member("cleo", since = 23)).events)
        // Never counted
        assertEquals(emptyList(), news(habit, seen, pair + member("cleo", since = 25, left = 25)).events)
        // Still joining themselves: the others are not news
        val joining = listOf(member("me", since = null), member("ben", since = 25))
        assertEquals(emptyList(), news(habit, seen - "member:ben:${day(21).daysSince2000}", joining).events)
    }
}
