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
package org.isoron.uhabits.core.commands

import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getTimeOfDay
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.models.Amount
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.withTotal

data class CreateRepetitionCommand(
    val habitList: HabitList,
    val habit: Habit,
    val date: LocalDate,
    val value: Int,
    val notes: String,
    val source: EntrySource = EntrySource.APP,
    /**
     * Time of day (minutes since midnight) chosen by the user, null for "no time". The default
     * [Entry.TIME_UNCHANGED] means the user did not touch it: keep the existing time or capture one.
     */
    val timeOfDay: Int? = Entry.TIME_UNCHANGED,
    /** Stamp the current time on a newly performed entry of today (the "save time of day" setting). */
    val captureTime: Boolean = false
) : Command {
    override fun run() {
        val entries = habit.originalEntries
        var newValue = value
        if (value == Entry.NO && (habit.pauses.isPaused(date) || habit.autoPauseDays.isAutoPaused(date))) {
            // On a paused day, "not done" means "still paused": the day returns to the paused
            // state instead of showing a cross.
            newValue = Entry.UNKNOWN
        }
        val existing = entries.get(date)
        var time = resolveTimeOfDay(existing, newValue)
        var amounts = emptyList<Amount>()
        if (habit.tracksAmounts && newValue > 0) {
            val previousTotal = if (existing.value == Entry.SKIP) 0 else existing.value
            var list = existing.amounts.withTotal(previousTotal, existing.timeOfDay, newValue, timeOfDayOfNewAmount())
            // Only the time was changed: it corrects the time of the latest amount
            if (list.size > 1 && newValue == previousTotal && timeOfDay != Entry.TIME_UNCHANGED) {
                list = list.dropLast(1) + list.last().copy(timeOfDay = timeOfDay)
            }
            when {
                // The entry carries the time of the latest amount
                list.size > 1 -> {
                    amounts = list
                    time = list.last().timeOfDay
                }
                // Back to a single amount: its time becomes the time of the entry again
                existing.amounts.isNotEmpty() && timeOfDay == Entry.TIME_UNCHANGED -> time = list.firstOrNull()?.timeOfDay
            }
        }
        entries.add(Entry(date, newValue, notes, timeOfDay = time, amounts = amounts))
        habit.recompute()
        habitList.resort()
    }

    /** The time of an amount added now: the chosen time, else the current time for today when capturing. */
    private fun timeOfDayOfNewAmount(): Int? = when {
        timeOfDay != Entry.TIME_UNCHANGED -> timeOfDay
        captureTime && date == getToday() -> getTimeOfDay()
        else -> null
    }

    /**
     * A time only makes sense for a performed entry. An explicit time wins; otherwise an existing
     * time is kept (e.g. when only the notes change); otherwise the current time is stamped, but
     * only for today, since checking a past day later says nothing about when it was done.
     */
    private fun resolveTimeOfDay(existing: Entry, newValue: Int): Int? {
        val performed = if (habit.isNumerical) newValue > 0 else newValue == Entry.YES_MANUAL
        if (!performed) return null
        if (timeOfDay != Entry.TIME_UNCHANGED) return timeOfDay
        existing.timeOfDay?.let { return it }
        // The value of a time-of-day habit is the time already, so no capture time is stamped (see #165)
        return if (captureTime && !habit.isTimeOfDay && date == getToday()) getTimeOfDay() else null
    }
}
