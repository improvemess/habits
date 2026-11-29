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

import kotlin.math.roundToLong

/** What the values of a measurable habit mean (see #167). */
enum class UnitKind(val id: Int) {
    /** Free text unit, values are plain numbers. */
    OWN(0),

    /** Values are minutes, shown as h:mm. */
    DURATION(1);

    companion object {
        fun fromId(id: Int): UnitKind = values().firstOrNull { it.id == id } ?: OWN
    }
}

/** Formats and parses durations stored as minutes. */
object DurationFormat {
    /** Unit text used where only plain text fits, such as CSV export and sharing. */
    const val UNIT_TEXT = "min"

    /** Formats [minutes] as h:mm, rounded to whole minutes; hours may exceed 24. */
    fun format(minutes: Double): String {
        val total = minutes.roundToLong()
        val sign = if (total < 0) "-" else ""
        val abs = kotlin.math.abs(total)
        val h = abs / 60
        val m = abs % 60
        return "$sign$h:${if (m < 10) "0" else ""}$m"
    }

    /** Parses h:mm (or plain minutes) to minutes; null if the text is not a valid duration. */
    fun parse(text: String): Double? {
        val t = text.trim()
        if (t.isEmpty()) return null
        val parts = t.split(":")
        if (parts.size > 2) return null
        val numbers = parts.map { it.trim().toIntOrNull() ?: return null }
        if (numbers.any { it < 0 }) return null
        return if (numbers.size == 1) numbers[0].toDouble() else numbers[0] * 60.0 + numbers[1]
    }
}
