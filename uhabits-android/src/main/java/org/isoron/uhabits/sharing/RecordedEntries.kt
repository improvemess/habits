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
package org.isoron.uhabits.sharing

import android.content.Context
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.DurationFormat
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.sharing.InboundWrite
import org.isoron.uhabits.core.sharing.WriteRequest
import org.isoron.uhabits.inject.HabitsApplicationComponent
import org.isoron.uhabits.utils.formatTimeOfDayText
import java.text.DecimalFormat
import java.util.Calendar
import kotlin.math.max

/** One line of the card "Recorded by friends" on the habit screen. */
data class RecordedRow(val requestId: String, val value: String, val label: String)

/** Older entries are still in the history of the habit, only not listed for undoing. */
private const val MAX_ROWS = 7

/** The entries friends recorded in [habit] that still stand, newest day first (#373). */
fun Context.recordedRows(component: HabitsApplicationComponent, habit: Habit): List<RecordedRow> {
    val pins = component.friendPinStore.all()
    return component.writeInbox.recorded(habit).take(MAX_ROWS).map { write ->
        // Friendships are not part of backups, so a restored history has no names.
        val name = pins.firstOrNull { it.friendshipId == write.friendshipId }?.let { friendName(it) }
            ?: getString(R.string.recorded_a_friend)
        val time = Calendar.getInstance().apply { timeInMillis = write.createdAt }
        val minutes = time.get(Calendar.HOUR_OF_DAY) * 60 + time.get(Calendar.MINUTE)
        RecordedRow(
            write.requestId,
            getString(R.string.recorded_line, friendDay(write.date), recordedValue(habit, write.newValue)),
            getString(R.string.recorded_by, name, formatTimeOfDayText(this, minutes))
        )
    }
}

/** "Anna marked "Meditate" as done for today". */
fun Context.recordedSentence(name: String, habit: Habit, write: InboundWrite): String {
    val day = sentenceDay(write.date)
    val value = write.newValue ?: Entry.UNKNOWN
    return when {
        value == Entry.UNKNOWN -> getString(R.string.write_notification_removed, name, habit.name, day)
        !habit.isNumerical -> getString(
            if (value == Entry.NO) R.string.write_notification_not_done else R.string.write_notification_done,
            name,
            habit.name,
            day
        )
        write.op == WriteRequest.Op.ADD -> {
            val added = value - max(0, write.prevValue ?: 0)
            getString(R.string.write_notification_added, name, habit.name, day, recordedValue(habit, added))
        }
        else -> getString(R.string.write_notification_set, name, habit.name, day, recordedValue(habit, value))
    }
}

/** [value] as in [Entry.value], in the words of the habit. */
private fun Context.recordedValue(habit: Habit, value: Int?): String = when {
    value == null || value == Entry.UNKNOWN -> getString(R.string.recorded_removed)
    !habit.isNumerical -> getString(if (value == Entry.NO) R.string.recorded_not_done else R.string.recorded_done)
    habit.isTimeOfDay -> formatTimeOfDayText(this, value / 1000)
    habit.isDuration -> DurationFormat.format(value / 1000.0)
    else -> "${DecimalFormat("#.###").format(value / 1000.0)} ${habit.unit}".trim()
}

private fun Context.sentenceDay(date: LocalDate): String = when (date) {
    getToday() -> getString(R.string.write_for_today)
    getToday().minus(1) -> getString(R.string.write_for_yesterday)
    else -> friendDay(date)
}
