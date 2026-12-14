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
package org.isoron.uhabits.core.models

/**
 * One logged amount of a measurable habit, e.g. one glass of water at 09:10. The entry of the day
 * keeps the sum as its value, so scores, streaks and charts do not need to know about amounts (see #161).
 */
data class Amount(
    /** Value in thousandths, like [Entry.value]. */
    val value: Int,
    /** Minutes since midnight at which the amount was logged, or null if unknown. */
    val timeOfDay: Int? = null
)

/**
 * The amounts of a day after the total became [newTotal]. A raised total adds the difference as a new
 * amount at [time]; a lowered total takes the difference off the latest amounts first, so undoing an
 * addition restores exactly what was there before. A day with a plain total and no amounts keeps that
 * total as an untimed first amount ([legacyTime] is its time).
 */
fun List<Amount>.withTotal(
    legacyTotal: Int,
    legacyTime: Int?,
    newTotal: Int,
    time: Int?
): List<Amount> {
    val base = when {
        isNotEmpty() -> this
        legacyTotal > 0 -> listOf(Amount(legacyTotal, legacyTime))
        else -> emptyList()
    }
    val diff = newTotal - base.sumOf { it.value }
    return when {
        newTotal <= 0 -> emptyList()
        diff > 0 -> base + Amount(diff, time)
        diff < 0 -> {
            var excess = -diff
            val kept = base.toMutableList()
            while (excess > 0 && kept.isNotEmpty()) {
                val last = kept.removeAt(kept.lastIndex)
                if (last.value > excess) {
                    kept.add(last.copy(value = last.value - excess))
                    excess = 0
                } else {
                    excess -= last.value
                }
            }
            kept
        }
        else -> base
    }
}

/**
 * The amounts of a day as a short list (see #279): newest first, so the latest one is always in
 * view; only [visible] rows are shown by default and the [hidden] ones unfold on demand.
 */
data class AmountRows(val visible: List<Amount>, val hidden: List<Amount>) {
    companion object {
        /** Rows shown before the rest is folded away: only the latest one (see #457). */
        const val MAX_VISIBLE = 1

        fun of(amounts: List<Amount>, maxVisible: Int = MAX_VISIBLE): AmountRows {
            val newestFirst = amounts.asReversed()
            return AmountRows(newestFirst.take(maxVisible), newestFirst.drop(maxVisible))
        }
    }
}
