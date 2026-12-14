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

import org.isoron.platform.Synchronized
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.models.EntryList
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.JointProgress
import org.isoron.uhabits.core.models.JointState
import org.isoron.uhabits.core.models.StreakUnit

/**
 * Publishes the joint result with the own entries of a joint habit, so that
 * readers of a share do not have to apply the rules themselves. The wire format
 * is described in `docs/design/friends/JOINT_HABITS.md`.
 *
 * What every share carries is kept in [ShareStore]; only days whose result
 * changed are queued again, so that nothing is sent without a change.
 */
class JointPublisher(
    private val joint: JointHabitStore,
    private val shares: ShareStore,
    private val progress: JointProgressService,
    private val habitList: HabitList,
    private val source: ShareMetadataSource,
    private val now: () -> Long,
    private val onOutboxChanged: () -> Unit = {}
) {
    /**
     * Queues what changed; safe to call at any time, e.g. after data of members
     * arrived, after a change of the membership and before sending. Returns
     * whether something was queued.
     */
    @Synchronized
    fun publish(): Boolean {
        progress.attach()
        var queued = false
        for (entry in joint.findAll()) {
            val habit = habitList.getByUUID(entry.habitUuid) ?: continue
            // After leaving nothing is sent any more
            if (source.isFrozen(habit)) continue
            val result = habit.joint ?: continue
            for (share in shares.findActiveByHabit(entry.habitUuid)) {
                if (publish(share, habit, result)) queued = true
            }
        }
        if (queued) onOutboxChanged()
        return queued
    }

    private fun publish(share: Share, habit: Habit, progress: JointProgress): Boolean {
        val team = habit.team ?: return false
        val today = getToday()
        val rolling = progress.unit != StreakUnit.DAYS &&
            !EntryList.isCalendarPeriod(habit.effectiveFrequency, habit.calendarPeriod)
        val sent = shares.jointDays(share.id)
        val wanted = mutableMapOf<LocalDate, JointDay>()
        // Rolling windows move every day: earlier ones stay as they were sent, only today's is kept up to date
        if (rolling) wanted.putAll(sent.filter { (date, day) -> date.isOlderThan(today) && day.to == date })
        for ((date, day) in daysOf(progress, team.firstWeekday, rolling, share.historyStart)) {
            if (!rolling || date == today) wanted[date] = day
        }
        val changed = (sent.keys + wanted.keys).filter { sent[it] != wanted[it] }
        val time = now()
        for (date in changed) {
            // Stored first, so that whoever sends the item finds the new result
            shares.setJointDay(share.id, date, wanted[date])
            shares.enqueue(OutboxItem(share.id, OutboxItem.Kind.ENTRY, date, time))
        }
        return changed.isNotEmpty()
    }

    /** The result of every unit, by the day of the entry that carries it. */
    private fun daysOf(
        progress: JointProgress,
        firstWeekday: DayOfWeek,
        rolling: Boolean,
        historyStart: LocalDate
    ): List<Pair<LocalDate, JointDay>> = progress.result.units.mapNotNull { unit ->
        val members = unit.done.size + unit.bridged.size + unit.missed.size + unit.waiting.size + unit.pending.size
        // Everybody is excused: nothing to say
        if (members == 0) return@mapNotNull null
        val day = JointDay(unit.state == JointState.DONE, unit.done.size, members)
        if (progress.unit == StreakUnit.DAYS) {
            return@mapNotNull (unit.date to day).takeIf { !unit.date.isOlderThan(historyStart) }
        }
        val from = when {
            rolling -> unit.date.minus(progress.unit.days - 1)
            progress.unit == StreakUnit.WEEKS -> unit.date.startOfWeek(firstWeekday)
            progress.unit == StreakUnit.MONTHS -> unit.date.startOfMonth()
            else -> unit.date.startOfYear()
        }
        val to = when {
            rolling -> unit.date
            progress.unit == StreakUnit.WEEKS -> from.plus(6)
            progress.unit == StreakUnit.MONTHS -> from.plus(from.monthLength - 1)
            else -> from.plus(from.yearLength - 1)
        }
        // A calendar period has its first day as a fixed place while it is running
        val date = when {
            rolling -> to
            from.isOlderThan(historyStart) -> historyStart
            else -> from
        }
        (date to day.copy(from = from, to = to)).takeIf { !to.isOlderThan(historyStart) }
    }
}
