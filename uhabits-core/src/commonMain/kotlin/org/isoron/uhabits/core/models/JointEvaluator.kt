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

/**
 * One member of a joint habit (see #440). [habit] holds the member's own entries, already recomputed,
 * with the shared settings; it is null while the member's data has not arrived. [history] is only used
 * if the habit has no cheat day rule of its own. The member counts from [countsSince] on, until the
 * day before they left ([leftOn]), and in their [earlier] memberships, except while they are
 * [dormant]. [countsSince] is null while somebody who joins again does not count yet. [knownUntil] is the day the data
 * was fetched last: nothing from that day on can count as missed yet. Null if the data is complete.
 */
data class JointMember(
    val id: String,
    val habit: Habit?,
    val countsSince: LocalDate?,
    val leftOn: LocalDate? = null,
    val dormant: List<Dormancy> = emptyList(),
    val history: CheatDayHistory = CheatDayHistory(),
    val knownUntil: LocalDate? = null,
    val earlier: List<Membership> = emptyList()
) {
    private val periods: List<Membership> =
        (earlier + listOfNotNull(countsSince?.let { Membership(it, leftOn) })).filter { it.counted }

    /** First day the member ever counted. */
    val firstSince: LocalDate? get() = periods.minByOrNull { it.since.daysSince2000 }?.since

    /** Whether the member takes part in the unit [start]..[end]; only in units they belong to completely. */
    fun countsIn(start: LocalDate, end: LocalDate): Boolean =
        periods.any { !start.isOlderThan(it.since) && (it.left == null || end.isOlderThan(it.left)) } &&
            dormant.none { it.overlaps(start, end) }

    /** Whether a unit ending on [date] that is not done may only look so because data is missing. */
    fun isStale(date: LocalDate, today: LocalDate): Boolean {
        val known = knownUntil ?: return false
        return if (date.isOlderThan(today)) !known.isNewerThan(date) else known.isOlderThan(today)
    }
}

enum class JointState {
    /** Every member who had to do it did it. */
    DONE,

    /** Nobody missed it, and at least one member used a cheat day of their own. */
    BRIDGED,

    /** A member missed it and had no cheat day left. */
    MISSED,

    /** Not decided yet: a member can still do it, or their data has not arrived. */
    OPEN,

    /** Everyone was excused (skip or pause). */
    NEUTRAL
}

/** One unit of a joint habit and who did what in it; [date] is its last day, as in [UnitOutcome]. */
data class JointUnit(
    val date: LocalDate,
    val start: LocalDate,
    val state: JointState,
    val done: List<String> = emptyList(),
    val bridged: List<String> = emptyList(),
    val missed: List<String> = emptyList(),
    val waiting: List<String> = emptyList(),
    val excused: List<String> = emptyList(),
    /** Members whose data has not arrived yet. */
    val pending: List<String> = emptyList()
)

/**
 * The joint streak [count], whether it is still [alive], every unit (oldest first) and the own cheat
 * days of every member.
 */
data class JointResult(
    val count: Int,
    val alive: Boolean,
    val units: List<JointUnit>,
    val cheatDays: Map<String, CheatDayResult> = emptyMap()
)

/**
 * Combines the units of several members: a unit is done only if every counting member did it. Each
 * member is evaluated with their own entries, skips, pauses and cheat days; an excused member is left
 * out of that unit.
 */
object JointEvaluator {
    private class Half(
        val member: JointMember,
        val outcomes: Map<LocalDate, UnitOutcome>,
        val bridged: Set<LocalDate>,
        val cheatDays: CheatDayResult?
    )

    /** With [perspective] only the units in which that member counts are looked at. */
    fun evaluate(
        members: List<JointMember>,
        unit: StreakUnit,
        today: LocalDate,
        firstWeekday: DayOfWeek,
        perspective: String? = null
    ): JointResult {
        val halves = members.map { halfOf(it, unit, today, firstWeekday) }
        val starts = mutableMapOf<LocalDate, LocalDate>()
        for (half in halves) {
            for (outcome in half.outcomes.values) {
                val known = starts[outcome.date]
                if (known == null || outcome.start.isOlderThan(known)) starts[outcome.date] = outcome.start
            }
        }
        // Today is a unit even if nobody has done it yet, so the UI can say who is missing
        if (unit == StreakUnit.DAYS && today !in starts && members.any { it.countsIn(today, today) }) {
            starts[today] = today
        }

        var count = 0
        var alive = false
        val units = starts.keys.sortedBy { it.daysSince2000 }.mapNotNull { date ->
            val start = starts.getValue(date)
            if (perspective != null && members.none { it.id == perspective && it.countsIn(start, date) }) {
                return@mapNotNull null
            }
            val result = unitAt(halves, unit, date, start, today) ?: return@mapNotNull null
            when (result.state) {
                JointState.DONE -> {
                    alive = true
                    if (halves.any { it.member.id in result.done && it.outcomes.getValue(date).counts }) count++
                }
                JointState.MISSED -> {
                    alive = false
                    count = 0
                }
                else -> {}
            }
            result
        }
        val cheatDays = halves.mapNotNull { half -> half.cheatDays?.let { half.member.id to it } }.toMap()
        return JointResult(count, alive, units, cheatDays)
    }

    private fun halfOf(member: JointMember, unit: StreakUnit, today: LocalDate, firstWeekday: DayOfWeek): Half {
        val habit = member.habit ?: return Half(member, emptyMap(), emptySet(), null)
        // A unit that is not done because data is missing is not missed and costs no cheat day
        val outcomes = CheatDayEvaluator.unitsOf(habit, unit, today, firstWeekday)
            .filter { member.countsIn(it.start, it.date) && (it.done || !member.isStale(it.date, today)) }
        // Own cheat days only: the stock starts when the member joins
        val start = member.firstSince?.takeIf { !it.isNewerThan(today) }
        val result = CheatDayEvaluator.evaluate(outcomes, unit, start) {
            habit.cheatDayOverrides.levelOn(it, member.history)
        }
        return Half(member, outcomes.associateBy { it.date }, result.bridged.map { it.end }.toSet(), result)
    }

    private fun unitAt(
        halves: List<Half>,
        unit: StreakUnit,
        date: LocalDate,
        start: LocalDate,
        today: LocalDate
    ): JointUnit? {
        val done = mutableListOf<String>()
        val bridged = mutableListOf<String>()
        val missed = mutableListOf<String>()
        val waiting = mutableListOf<String>()
        val excused = mutableListOf<String>()
        val pending = mutableListOf<String>()
        // The running unit can still change; day units are over before today
        val running = !date.isOlderThan(today)
        for (half in halves) {
            val member = half.member
            if (!member.countsIn(start, date)) continue
            val outcome = half.outcomes[date]
            val list = when {
                member.habit == null -> pending
                outcome?.done == true -> done
                member.isStale(date, today) -> pending
                outcome != null -> if (date in half.bridged) bridged else missed
                !running -> excused
                unit == StreakUnit.DAYS && member.habit.computedEntries.get(date).value == Entry.SKIP -> excused
                else -> waiting
            }
            list.add(member.id)
        }
        val state = when {
            missed.isNotEmpty() -> JointState.MISSED
            waiting.isNotEmpty() || pending.isNotEmpty() -> JointState.OPEN
            bridged.isNotEmpty() -> JointState.BRIDGED
            done.isNotEmpty() -> JointState.DONE
            excused.isNotEmpty() -> JointState.NEUTRAL
            else -> return null
        }
        return JointUnit(date, start, state, done, bridged, missed, waiting, excused, pending)
    }
}
