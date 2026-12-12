/*
 * Copyright (C) 2026 Christoph Schmidtmeier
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

/**
 * What the list shows in the indicator slot of a habit: the streak flame, the score ring or nothing
 * (see #272, #227). [id] is what the database stores in `show_streak`; 0 and 1 keep the meaning of the
 * old yes/no option, so older backups still import.
 */
enum class StreakDisplay(val id: Int) {
    /** Follows the global flame setting of the list. */
    DEFAULT(1),
    STREAK(2),
    SCORE(3),
    NONE(0);

    /** Whether the habit has a streak, with its card and cheat days. */
    val hasStreak: Boolean
        get() = this == DEFAULT || this == STREAK

    /** Whether the list shows the flame, given the global flame setting. */
    fun showsFlame(globalFlame: Boolean): Boolean = when (this) {
        STREAK -> true
        DEFAULT -> globalFlame
        SCORE, NONE -> false
    }

    /** Whether the list shows the score ring, given the global flame setting. */
    fun showsRing(globalFlame: Boolean): Boolean = when (this) {
        SCORE -> true
        DEFAULT -> !globalFlame
        STREAK, NONE -> false
    }

    companion object {
        fun fromId(id: Int): StreakDisplay = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
