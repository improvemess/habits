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

package org.isoron.uhabits.utils

import android.content.Context
import android.text.format.DateFormat
import androidx.preference.PreferenceManager
import org.isoron.platform.time.DateFormats
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.TimeFormat
import org.isoron.uhabits.core.models.WeekdayList
import org.isoron.uhabits.core.models.formatTimeOfDay
import java.text.SimpleDateFormat
import java.util.Locale

fun String.toSimpleDataFormat(): SimpleDateFormat {
    val locale = Locale.getDefault()
    return DateFormats.fromSkeleton(DateFormat.getBestDateTimePattern(locale, this), locale)
}

fun WeekdayList.toFormattedString(context: Context): String {
    val formatter = JavaLocalDateFormatter(Locale.getDefault())
    val shortDayNames = formatter.shortWeekdayNames(DayOfWeek.SATURDAY)
    val longDayNames = formatter.longWeekdayNames(DayOfWeek.SATURDAY)
    val buffer = StringBuilder()
    var count = 0
    var first = 0
    var isFirst = true
    val array = this.toArray()
    for (i in 0..6) {
        if (array[i]) {
            if (isFirst) first = i else buffer.append(", ")
            buffer.append(shortDayNames[i])
            isFirst = false
            count++
        }
    }
    if (count == 1) return longDayNames[first]
    if (count == 2 && array[0] && array[1]) return context.getString(R.string.weekends)
    if (count == 5 && !array[0] && !array[1]) return context.getString(R.string.any_weekday)
    return if (count == 7) context.getString(R.string.any_day) else buffer.toString()
}

/** Whether times of day are shown in 24-hour mode, following the "Time format" setting. */
fun is24HourTimeFormat(context: Context): Boolean {
    val value = PreferenceManager.getDefaultSharedPreferences(context).getString("pref_time_format", "0")
    val format = TimeFormat.fromValue(value?.toIntOrNull() ?: 0)
    return format.is24Hour(DateFormat.is24HourFormat(context))
}

/**
 * Formats a time of day (minutes since midnight) following the "Time format" setting. The
 * localized "Uhr"-style suffix only applies in 24-hour mode, since AM/PM already marks the time.
 */
fun formatTimeOfDayText(context: Context, minutes: Int): String {
    val is24Hour = is24HourTimeFormat(context)
    val text = formatTimeOfDay(minutes, is24Hour)
    return if (is24Hour) context.getString(R.string.time_of_day_format, text) else text
}

fun formatTime(context: Context, hours: Int, minutes: Int): String? {
    return formatTimeOfDay(hours * 60 + minutes, is24HourTimeFormat(context))
}
