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

import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.JointState
import org.isoron.uhabits.core.models.JointUnit
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.models.TeamMember

/** Something in a joint habit the user can be told about. */
sealed interface JointEvent {
    /** About the running unit, or with [past] about the one that ended yesterday; [date] is its last day. */
    sealed interface UnitEvent : JointEvent {
        val date: LocalDate
        val unit: StreakUnit
        val past: Boolean
    }

    data class EveryoneDone(
        override val date: LocalDate,
        override val unit: StreakUnit,
        override val past: Boolean
    ) : UnitEvent

    data class OnlyYouMissing(
        override val date: LocalDate,
        override val unit: StreakUnit,
        override val past: Boolean
    ) : UnitEvent

    /** [member] is the fingerprint. */
    data class Joined(val member: String) : JointEvent

    data class Left(val member: String) : JointEvent

    /** Somebody else ([by]) set [member] dormant, or with [dormant] false back. */
    data class Dormant(val member: String, val by: String, val dormant: Boolean) : JointEvent
}

/** [events] not told yet, and what to remember so that they are not told again. */
data class JointNewsResult(val events: List<JointEvent>, val seen: Set<String>)

/**
 * What is new in a joint habit since the last look. Everything is told once;
 * about the past only what happened yesterday.
 */
object JointNews {

    /**
     * Whether the user did their part of the running unit and others still can,
     * so that it is worth looking for their data often. Needs an attached [Habit.team].
     */
    fun isWaiting(habit: Habit): Boolean {
        val now = habit.joint?.now ?: return false
        return now.iAmDone && (now.unit.waiting.isNotEmpty() || now.unit.pending.isNotEmpty())
    }

    /**
     * @param habit the own habit, with its team attached.
     * @param members all members as stored; [me] is the own fingerprint.
     * @param seen the [JointNewsResult.seen] of the last look, null on the first one,
     *   which tells nothing about members.
     */
    fun of(habit: Habit, members: List<JointMember>, me: String, seen: Set<String>?): JointNewsResult {
        val yesterday = getToday().minus(1)
        val events = mutableListOf<JointEvent>()
        val known = seen.orEmpty()
        // Units before yesterday are never told about again, so they can be forgotten
        val remember = known.filterTo(mutableSetOf()) { key ->
            val date = key.substringAfter(':').toIntOrNull()
            !(key.startsWith(DONE) || key.startsWith(MISSING)) || date == null || date >= yesterday.daysSince2000
        }

        val own = members.firstOrNull { it.fingerprint == me }
        // Nothing is news before the user counts, or after they left
        val counting = own?.countsSince != null && own.leftOn == null
        for (member in members) {
            val since = member.countsSince ?: continue
            if (member.leftOn == null) {
                for (span in member.dormancies) {
                    val from = "$DORMANT${member.fingerprint}:${span.since.daysSince2000}"
                    val until = span.until
                    val key = if (until == null) from else "$from:${until.daysSince2000}"
                    val date = until ?: span.since
                    // What the user did themselves is no news to them
                    if (remember.add(key) && seen != null && counting && span.changedBy != me &&
                        !date.isOlderThan(yesterday)
                    ) {
                        events.add(JointEvent.Dormant(member.fingerprint, span.changedBy, until == null))
                    }
                }
            }
            if (member.fingerprint == me) continue
            val joined = "$MEMBER${member.fingerprint}:${since.daysSince2000}"
            val left = member.leftOn
            if (left == null) {
                if (remember.add(joined) && seen != null && counting && !since.isOlderThan(yesterday)) {
                    events.add(JointEvent.Joined(member.fingerprint))
                }
            } else {
                val gone = "$LEFT${member.fingerprint}:${since.daysSince2000}"
                // Only about somebody the user knew as a member
                // Whom the user removed themselves is no news to them
                val news = remember.add(gone) && member.state != JointMember.State.REMOVED
                if (news && joined in known && counting && !left.isOlderThan(yesterday)) {
                    events.add(JointEvent.Left(member.fingerprint))
                }
            }
        }

        val progress = habit.joint ?: return JointNewsResult(events, remember)
        val team = habit.team ?: return JointNewsResult(events, remember)
        // A missing entry counts as done for these, so the day says nothing until it is over
        val provisional = habit.isNegative || habit.isNumerical && habit.targetType == NumericalHabitType.AT_MOST
        for (unit in progress.result.units.asReversed()) {
            if (unit.date.isOlderThan(yesterday)) break
            val past = unit.date == yesterday
            val everyone = unit.state == JointState.DONE && unit.done.any { it != team.me } &&
                (!provisional || past && unit.done.all { id -> team.members.isCompleteFor(id, unit) })
            if (everyone && remember.add("$DONE${unit.date.daysSince2000}")) {
                events.add(JointEvent.EveryoneDone(unit.date, progress.unit, past))
            }
            val missing = unit.waiting + unit.pending + unit.missed
            if (!provisional && unit.done.isNotEmpty() && missing == listOf(team.me) &&
                remember.add("$MISSING${unit.date.daysSince2000}")
            ) {
                events.add(JointEvent.OnlyYouMissing(unit.date, progress.unit, past))
            }
        }
        return JointNewsResult(events, remember)
    }

    /** Whether the data of the member was fetched after the unit was over. */
    private fun List<TeamMember>.isCompleteFor(id: String, unit: JointUnit): Boolean {
        val known = firstOrNull { it.id == id }?.knownUntil ?: return true
        return known.isNewerThan(unit.date)
    }

    private const val DONE = "done:"
    private const val MISSING = "missing:"
    private const val MEMBER = "member:"
    private const val LEFT = "left:"
    private const val DORMANT = "dormant:"
}
