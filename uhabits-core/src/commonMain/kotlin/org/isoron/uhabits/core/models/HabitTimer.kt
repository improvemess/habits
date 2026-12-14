/*
 * Copyright (C) 2016-2021 Álinson Santos Xavier <git@axavier.org>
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

package org.isoron.uhabits.core.models

import org.isoron.platform.time.LocalDate
import kotlin.math.roundToInt

/**
 * A timer running for a duration habit (see #24). Only the start is stored, so the timer keeps
 * running while the app is in the background or closed. The time is added to the day the timer
 * was started on, also if it runs past midnight.
 */
data class HabitTimer(
    val habitId: Long,
    val startMillis: Long,
    val date: LocalDate,
    /** Length of a countdown in milliseconds; 0 for a plain stopwatch (see #416). */
    val durationMillis: Long = 0
) {
    fun elapsedMillis(nowMillis: Long): Long = (nowMillis - startMillis).coerceAtLeast(0)

    val isCountdown: Boolean get() = durationMillis > 0

    /** Time left of a countdown, never below zero. */
    fun remainingMillis(nowMillis: Long): Long = (durationMillis - elapsedMillis(nowMillis)).coerceAtLeast(0)

    /** When a countdown ends, in epoch millis. */
    val endMillis: Long get() = startMillis + durationMillis

    /** Elapsed time as an entry value: thousandths of a minute, like all measurable values. */
    fun elapsedValue(nowMillis: Long): Int {
        // A countdown never records more than its duration, even if it is stopped late
        val elapsed = if (isCountdown) minOf(elapsedMillis(nowMillis), durationMillis) else elapsedMillis(nowMillis)
        return (elapsed / 60.0).roundToInt()
    }

    companion object {
        /** Formats [millis] as h:mm:ss for a running display. */
        fun formatElapsed(millis: Long): String {
            val total = millis / 1000
            val h = total / 3600
            val m = total % 3600 / 60
            val s = total % 60
            return "$h:${m.pad()}:${s.pad()}"
        }

        private fun Long.pad() = if (this < 10) "0$this" else "$this"

        /** Serializes timers for the preferences: `habitId,startMillis,daysSince2000[,durationMillis]` joined by `;`. */
        fun serialize(timers: Collection<HabitTimer>): String =
            timers.joinToString(";") { "${it.habitId},${it.startMillis},${it.date.daysSince2000},${it.durationMillis}" }

        /** Reads what [serialize] wrote; entries that cannot be read are skipped. */
        fun deserialize(text: String): List<HabitTimer> =
            text.split(";").mapNotNull {
                val p = it.split(",")
                if (p.size != 3 && p.size != 4) return@mapNotNull null
                HabitTimer(
                    p[0].toLongOrNull() ?: return@mapNotNull null,
                    p[1].toLongOrNull() ?: return@mapNotNull null,
                    LocalDate(p[2].toIntOrNull() ?: return@mapNotNull null),
                    if (p.size == 4) p[3].toLongOrNull() ?: return@mapNotNull null else 0L
                )
            }
    }
}
