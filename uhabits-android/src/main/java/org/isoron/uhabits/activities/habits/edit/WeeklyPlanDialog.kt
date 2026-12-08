/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.activities.habits.edit

import org.isoron.uhabits.core.models.DurationFormat
import org.isoron.uhabits.core.models.timeOfDayForStorage
import org.isoron.uhabits.core.models.timeOfDayOnClock
import java.text.DateFormatSymbols
import java.util.Calendar

/**
 * Text of the weekly plan of a habit (see #157; entered in the frequency sheet): one value per weekday. An empty
 * field means the weekday is not rated. The values use the storage unit of the habit; for a time of
 * day they are entered as h:mm and shifted past midnight like the single target.
 */
object WeeklyPlanDialog {
    /** Index of each row in a plan (Sunday = 0): Monday first. */
    private val ORDER = listOf(1, 2, 3, 4, 5, 6, 0)

    fun format(value: Double, asDuration: Boolean, isTimeOfDay: Boolean): String = when {
        isTimeOfDay -> DurationFormat.format(timeOfDayOnClock(value.toInt()).toDouble())
        asDuration -> DurationFormat.format(value)
        else -> if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
    }

    fun parse(text: String, asDuration: Boolean, isTimeOfDay: Boolean, midnightDelayHours: Int): Double? {
        if (text.isBlank()) return null
        if (!asDuration) return text.trim().replace(',', '.').toDoubleOrNull()
        val minutes = DurationFormat.parse(text) ?: return null
        return if (isTimeOfDay) timeOfDayForStorage(minutes.toInt(), midnightDelayHours).toDouble() else minutes
    }

    /** Short text for the editor row, e.g. "Mon–Fri 5 · Sat 10 · Sun –". */
    fun summary(values: List<Double?>, asDuration: Boolean, isTimeOfDay: Boolean): String {
        val names = DateFormatSymbols.getInstance().shortWeekdays
        return ORDER.joinToString(" · ") { index ->
            val value = values[index]
            "${names[(index % 7) + Calendar.SUNDAY]} ${if (value == null) "–" else format(value, asDuration, isTimeOfDay)}"
        }
    }
}
