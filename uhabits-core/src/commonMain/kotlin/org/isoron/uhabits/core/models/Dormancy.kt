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
package org.isoron.uhabits.core.models

import org.isoron.platform.time.LocalDate

/**
 * A stretch in which a member of a joint habit is dormant and does not count:
 * from [since] until the day before [until], or still. Any member can start and
 * end one; of two versions of the same stretch the newest change wins.
 */
data class Dormancy(
    val since: LocalDate,
    val until: LocalDate? = null,
    /** When it was changed last (epoch millis). */
    val changedAt: Long = 0,
    /** Fingerprint of the member who changed it last. */
    val changedBy: String = ""
) {
    /** Whether a day of [start]..[end] is part of it. */
    fun overlaps(start: LocalDate, end: LocalDate): Boolean =
        !since.isNewerThan(end) && (until == null || start.isOlderThan(until) && since.isOlderThan(until))

    companion object {
        /** Combines two views of the stretches of one member, in any order with the same result. */
        fun merge(a: List<Dormancy>, b: List<Dormancy>): List<Dormancy> = (a + b)
            .groupBy { it.since }
            .map { (_, versions) ->
                versions.maxWith(
                    compareBy<Dormancy> { it.changedAt }.thenBy { it.changedBy }.thenBy { it.until?.daysSince2000 }
                )
            }
            .sortedBy { it.since.daysSince2000 }
    }
}
