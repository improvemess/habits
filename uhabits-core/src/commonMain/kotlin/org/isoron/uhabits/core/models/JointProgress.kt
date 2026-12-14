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
import org.isoron.uhabits.core.models.memory.MemoryModelFactory

/** A member of a joint habit with what this device knows about them. */
data class TeamMember(
    val id: String,
    /** As the user knows them. */
    val name: String,
    /** First day the member counts, null while not all connections are in place. */
    val countsSince: LocalDate?,
    val leftOn: LocalDate? = null,
    val dormant: List<Dormancy> = emptyList(),
    /** The entered values of the member; null while nothing arrived, and for the user. */
    val entries: Map<LocalDate, Int>? = null,
    val pauses: List<Pause> = emptyList(),
    /** When the data was fetched last (epoch millis). */
    val syncedAt: Long? = null,
    /** The day of [syncedAt]; nothing from that day on is missed yet. */
    val knownUntil: LocalDate? = null,
    /** The memberships before the current one. */
    val earlier: List<Membership> = emptyList()
) {
    /** Whether the member counts or counted once. */
    val everCounted: Boolean get() = countsSince != null || earlier.any { it.counted }
}

/** Everybody in a joint habit, the user ([me]) included. */
data class JointTeam(
    val me: String,
    val members: List<TeamMember>,
    /** The week starts as for the creator. */
    val firstWeekday: DayOfWeek,
    /** The day this was put together, so that a new day is a new team. */
    val asOf: LocalDate
) {
    fun nameOf(id: String): String? = members.firstOrNull { it.id == id }?.name
}

/** What a member has done in the running unit. */
enum class MemberState { DONE, NOT_YET, EXCUSED, NO_DATA, CHEAT_DAY, MISSED }

/** The running unit: [done] of [total] members did it; [missing] are the ids of the others. */
data class JointNow(val unit: JointUnit, val done: Int, val total: Int, val missing: List<String>, val iAmDone: Boolean) {
    /** The user did their part and others have not. */
    val waitingForOthers: Boolean
        get() = iAmDone && missing.isNotEmpty()

    fun stateOf(id: String): MemberState? = when (id) {
        in unit.done -> MemberState.DONE
        in unit.waiting -> MemberState.NOT_YET
        in unit.excused -> MemberState.EXCUSED
        in unit.pending -> MemberState.NO_DATA
        in unit.bridged -> MemberState.CHEAT_DAY
        in unit.missed -> MemberState.MISSED
        else -> null
    }
}

/** A joint habit as all members did it, computed from the own habit and the [JointTeam]. */
class JointProgress private constructor(
    /** The own habit with the joint result, see [Habit.overall]. */
    val view: Habit,
    val result: JointResult,
    val unit: StreakUnit,
    /** Null if the running unit does not concern the user. */
    val now: JointNow?
) {
    companion object {
        /** Null while the user does not count. */
        fun of(own: Habit, team: JointTeam): JointProgress? {
            val me = team.members.firstOrNull { it.id == team.me } ?: return null
            if (!me.everCounted) return null
            val today = team.asOf
            val unit = own.streakUnit ?: StreakUnit.defaultFor(own.effectiveFrequency)
            val members = team.members.mapNotNull { member ->
                if (!member.everCounted) return@mapNotNull null
                val habit = if (member.id == team.me) own else member.entries?.let { habitOf(own, team, member) }
                JointMember(
                    member.id,
                    habit,
                    member.countsSince,
                    member.leftOn,
                    member.dormant,
                    knownUntil = member.knownUntil,
                    earlier = member.earlier
                )
            }
            val result = JointEvaluator.evaluate(members, unit, today, team.firstWeekday, perspective = team.me)

            val view = copyOf(own, team)
            own.pauses.getAll().forEach { view.pauses.add(it) }
            own.originalEntries.getKnown().forEach { view.originalEntries.add(it) }
            val undone = mutableSetOf<LocalDate>()
            val pending = mutableSetOf<LocalDate>()
            for (u in result.units) {
                val running = !u.date.isOlderThan(today)
                val days = when (u.state) {
                    JointState.MISSED, JointState.BRIDGED -> undone
                    // A past unit is only open because data is missing: not missed
                    JointState.OPEN -> if (running) undone else pending
                    JointState.DONE, JointState.NEUTRAL -> continue
                }
                var day = u.start
                while (!day.isNewerThan(u.date)) {
                    days.add(day)
                    day = day.plus(1)
                }
            }
            view.showJointly(own, undone, pending, cheatDaysOf(own, team, unit, result))

            val running = result.units.lastOrNull()?.takeIf { !it.date.isOlderThan(today) }
            val now = running?.let { u ->
                val missing = u.waiting + u.pending + u.missed
                JointNow(u, u.done.size, u.done.size + u.bridged.size + missing.size, missing, team.me in u.done)
            }
            return JointProgress(view, result, unit, now)
        }

        /** The joint streak and the own cheat days, in the terms of a single habit. */
        private fun cheatDaysOf(own: Habit, team: JointTeam, unit: StreakUnit, result: JointResult): CheatDayResult {
            val mine = result.cheatDays[team.me]
            val cap = own.cheatDayOverrides.levelOn(team.asOf, CheatDayHistory()).capFor(unit)
            val bridged = mutableListOf<BridgedUnit>()
            var alive = false
            var tail = 0
            var used = false
            for (u in result.units) {
                when (u.state) {
                    JointState.DONE -> {
                        alive = true
                        tail = 0
                        used = false
                    }
                    JointState.BRIDGED -> if (alive) {
                        bridged.add(BridgedUnit(u.start, u.date))
                        tail++
                        used = true
                    }
                    JointState.MISSED -> {
                        alive = false
                        used = false
                        // Cheat days before the break saved nothing
                        repeat(tail) { bridged.removeAt(bridged.lastIndex) }
                        tail = 0
                    }
                    JointState.OPEN, JointState.NEUTRAL -> {}
                }
            }
            val stock = if (result.alive) mine?.cheatDays ?: 0 else 0
            return CheatDayResult(
                count = result.count,
                alive = result.alive,
                used = used && result.alive,
                cheatDays = stock,
                atRisk = result.alive && stock == 0 && cap > 0,
                untilNext = if (result.alive) mine?.untilNext else null,
                bridged = bridged
            )
        }

        /** An empty habit with the settings of [own]. */
        private fun copyOf(own: Habit, team: JointTeam): Habit = MemoryModelFactory().buildHabit().also {
            it.copyFrom(own)
            it.id = own.id
            it.weekStart = team.firstWeekday
        }

        /** The habit of [member]: the shared settings, which [own] has, with their entries and pauses. */
        private fun habitOf(own: Habit, team: JointTeam, member: TeamMember): Habit = copyOf(own, team).also { habit ->
            member.pauses.forEach { habit.pauses.add(it) }
            member.entries.orEmpty().forEach { (date, value) -> habit.originalEntries.add(Entry(date, value)) }
            habit.recompute()
        }
    }
}
