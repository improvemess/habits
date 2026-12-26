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
package org.isoron.uhabits.healthconnect

import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.models.HealthConnectDataType
import java.time.LocalDateTime
import java.time.LocalDate as JavaLocalDate

/** A half-open range of device-local times, [start] included, [end] excluded. */
data class HealthConnectWindow(val start: LocalDateTime, val end: LocalDateTime)

/** The hour at which the sleep of one habit day ends and the next one starts. */
const val SLEEP_DAY_START_HOUR = 18

/**
 * The time range read from Health Connect for a habit's day [date] (see #239).
 *
 * - Everything except sleep (steps, distance, heart rate, ...): the calendar day itself, midnight to midnight.
 * - Sleep duration: from 18:00 the evening before to 18:00 on [date], so a night is counted on
 *   the day you wake up instead of being split at midnight, together with naps before 18:00.
 *
 * A day is only written into the habit once its window has ended (see [HealthConnectSync]):
 * the sync never overwrites an entry, so a value written while the window is still open would
 * stay incomplete for good.
 */
fun HealthConnectDataType.window(date: LocalDate): HealthConnectWindow {
    val day = JavaLocalDate.of(date.year, date.month, date.day)
    return when (this) {
        HealthConnectDataType.SLEEP_DURATION ->
            HealthConnectWindow(
                day.minusDays(1).atTime(SLEEP_DAY_START_HOUR, 0),
                day.atTime(SLEEP_DAY_START_HOUR, 0)
            )
        else -> HealthConnectWindow(day.atStartOfDay(), day.plusDays(1).atStartOfDay())
    }
}
