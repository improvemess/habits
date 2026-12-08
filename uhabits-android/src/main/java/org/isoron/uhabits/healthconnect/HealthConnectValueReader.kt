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

/**
 * Reads values from Health Connect.
 *
 * Kept separate from [HealthConnectSync] so the sync policy (which habits,
 * which days, whether to overwrite) can be tested on the JVM with a fake,
 * without touching the real androidx Health Connect SDK.
 */
interface HealthConnectValueReader {
    /** Whether Health Connect itself can be used right now. */
    suspend fun isAvailable(): Boolean

    /** Whether the user has granted the permission needed to read [type]. */
    suspend fun hasPermission(type: HealthConnectDataType): Boolean

    /**
     * The aggregated value of [type] for the habit day [date] (its [window]), or null if
     * Health Connect has no data for that day. Steps as a plain count, sleep duration in minutes.
     */
    suspend fun read(type: HealthConnectDataType, date: LocalDate): Double?
}
