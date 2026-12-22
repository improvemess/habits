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

import android.content.res.Resources
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.PeriodUnit
import org.isoron.uhabits.core.models.ScheduleDescription
import org.isoron.uhabits.core.models.ScheduleKind

/**
 * The schedule in words, the same everywhere a habit shows it: "On 3 days per calendar week",
 * "On 3 days in 2 calendar weeks", "On 3 days in the last 7 days", "In sum in 2 calendar weeks",
 * "Every 3 days" (see #168, #525).
 *
 * [weekdays] is the list of the fixed weekdays, which is shown instead of the general wording.
 */
fun ScheduleDescription.toText(resources: Resources, weekdays: String? = null): String = when (kind) {
    ScheduleKind.DAILY -> resources.getString(if (quit) R.string.schedule_daily_quit else R.string.schedule_daily)
    ScheduleKind.WEEKDAYS ->
        weekdays ?: resources.getString(if (quit) R.string.schedule_weekdays_quit else R.string.schedule_weekdays)
    ScheduleKind.RECORD_ONLY -> resources.getString(R.string.schedule_record_only)
    ScheduleKind.DAYS_PER_PERIOD -> daysText(
        resources,
        if (quit) R.plurals.schedule_days_per_quit else R.plurals.schedule_days_per,
        if (quit) R.plurals.schedule_days_in_quit else R.plurals.schedule_days_in,
        if (quit) R.plurals.schedule_days_in_last_quit else R.plurals.schedule_days_in_last
    )
    ScheduleKind.TARGET_DAYS_PER_PERIOD -> daysText(
        resources,
        R.plurals.schedule_target_days_per,
        R.plurals.schedule_target_days_in,
        R.plurals.schedule_target_days_in_last
    )
    ScheduleKind.SUM_PER_PERIOD ->
        if (isLastDays) {
            resources.getString(R.string.schedule_sum_last, lastDays)
        } else if (periodCount > 1) {
            resources.getString(R.string.schedule_sum_in, periodInText(resources))
        } else {
            resources.getString(R.string.schedule_sum_per, periodText(resources))
        }
    ScheduleKind.EVERY_INTERVAL -> {
        val text = resources.getQuantityString(everyPlural(), periodCount, periodCount)
        if (fromLast) resources.getString(R.string.schedule_from_last, text) else text
    }
}

/** Whether the period is a window of the last days ("last 7 days") and not a calendar period or a day. */
private val ScheduleDescription.isLastDays: Boolean get() = !calendar && lastDays > 1

/** Length of the window in days: 7 for a week, 30 for a month, 365 for a year (see [PeriodUnit.days]). */
private val ScheduleDescription.lastDays: Int get() = periodCount * unit.days

/** One period ("per week") or several ("in 2 weeks"): "in" for several units, "per" for one (see #525). */
private fun ScheduleDescription.daysText(
    resources: Resources,
    perPlural: Int,
    inPlural: Int,
    lastPlural: Int
): String = when {
    isLastDays -> resources.getQuantityString(lastPlural, count, count, lastDays)
    periodCount > 1 -> resources.getQuantityString(inPlural, count, count, periodInText(resources))
    else -> resources.getQuantityString(perPlural, count, count, periodText(resources))
}

/** "2 calendar weeks" in the form that follows "in" (dative in German). */
private fun ScheduleDescription.periodInText(resources: Resources): String = resources.getString(
    when (unit) {
        PeriodUnit.DAY -> R.string.schedule_in_days
        PeriodUnit.WEEK -> R.string.schedule_in_calendar_weeks
        PeriodUnit.MONTH -> R.string.schedule_in_calendar_months
        PeriodUnit.YEAR -> R.string.schedule_in_calendar_years
    },
    periodCount
)

/** "calendar week", "2 calendar months" or "day": the period the days or the sum are counted in. */
private fun ScheduleDescription.periodText(resources: Resources): String = resources.getQuantityString(
    when (unit) {
        PeriodUnit.DAY -> R.plurals.schedule_period_days
        PeriodUnit.WEEK -> R.plurals.schedule_period_calendar_weeks
        PeriodUnit.MONTH -> R.plurals.schedule_period_calendar_months
        PeriodUnit.YEAR -> R.plurals.schedule_period_calendar_years
    },
    periodCount,
    periodCount
)

private fun ScheduleDescription.everyPlural(): Int = when (unit) {
    PeriodUnit.DAY -> R.plurals.schedule_every_days
    PeriodUnit.WEEK -> R.plurals.schedule_every_weeks
    PeriodUnit.MONTH -> R.plurals.schedule_every_months
    PeriodUnit.YEAR -> R.plurals.schedule_every_years
}
