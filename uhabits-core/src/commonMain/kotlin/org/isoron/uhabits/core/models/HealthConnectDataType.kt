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
package org.isoron.uhabits.core.models

/**
 * Which Health Connect record type a measurable habit is automatically filled in
 * from (see the Health Connect epic, #239). Null (the default) means manual: the
 * habit is not linked and behaves exactly as before.
 *
 * Kept as a plain id here, independent of the actual `androidx.health.connect`
 * types: `uhabits-core` is multiplatform and does not depend on that
 * Android-only library. The mapping to real record types, the sync itself and
 * the permission handling live in `uhabits-android` (#235, #236).
 */
enum class HealthConnectDataType(val id: String) {
    STEPS("steps"),
    SLEEP_DURATION("sleep_duration");

    companion object {
        fun fromId(id: String?): HealthConnectDataType? = entries.firstOrNull { it.id == id }
    }
}
