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

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate

/**
 * From [since] on (inclusive), the target is [values] per weekday: index `DayOfWeek.daysSinceSunday`
 * (Sunday = 0, Monday = 1, Saturday = 6). A null value means the weekday is not rated. An empty list
 * means "no plan": the single target of the habit applies to every day.
 */
data class WeeklyPlanChange(val since: LocalDate, val values: List<Double?>) {
    val isPlan: Boolean get() = values.size == 7
}

/**
 * A different target (or, for time-of-day habits, a different time) per weekday, see #157.
 * Like [DueDays] the plan is a history: a change only applies from its day on, so that past days are
 * always judged by the plan that was valid back then. Days before the first change, and days after
 * a change back to "no plan", use the single target of the habit.
 */
data class WeeklyPlan(val changes: List<WeeklyPlanChange> = emptyList()) {
    /** The change list, oldest first, with one change per day at most. */
    private val sorted: List<WeeklyPlanChange> =
        changes.sortedBy { it.since.daysSince2000 }.associateBy { it.since }.values.toList()

    private fun changeOn(date: LocalDate): WeeklyPlanChange? =
        sorted.lastOrNull { !it.since.isNewerThan(date) }?.takeIf { it.isPlan }

    /** Whether a plan is valid on [date]. */
    fun isPlannedOn(date: LocalDate): Boolean = changeOn(date) != null

    /**
     * The target on [date]: [fallback] without a plan, the weekday value with a plan, and null if
     * the weekday is not rated.
     */
    fun targetOn(date: LocalDate, fallback: Double): Double? {
        val change = changeOn(date) ?: return fallback
        return change.values[date.dayOfWeek.daysSinceSunday]
    }

    /** The plan that is valid now (the latest change), or null without a plan. */
    val current: List<Double?>?
        get() = sorted.lastOrNull()?.takeIf { it.isPlan }?.values

    /** Whether the habit is or ever was planned per weekday. */
    val isEverPlanned: Boolean
        get() = sorted.any { it.isPlan }

    /** The first day from which a plan was valid. */
    val firstPlannedSince: LocalDate?
        get() = sorted.firstOrNull { it.isPlan }?.since

    /**
     * Returns the history with [values] (null or empty for "no plan") valid from [since] on.
     * Changes that were planned for later than [since] are replaced; nothing earlier is touched.
     */
    fun changedFrom(since: LocalDate, values: List<Double?>?): WeeklyPlan {
        val newValues = values?.takeIf { it.size == 7 } ?: emptyList()
        val kept = sorted.filter { it.since.isOlderThan(since) }
        val before = kept.lastOrNull()?.values ?: emptyList()
        if (before == newValues) return WeeklyPlan(kept)
        return WeeklyPlan(kept + WeeklyPlanChange(since, newValues))
    }

    /**
     * Text stored in the database: `daysSince2000:v0|v1|...|v6` changes separated by commas, where
     * an empty value is "not rated" and nothing after the colon is "no plan".
     */
    fun encode(): String = sorted.joinToString(",") { change ->
        "${change.since.daysSince2000}:" + change.values.joinToString("|") { it?.toString() ?: "" }
    }

    companion object {
        /** Index of [day] in a plan: Sunday = 0. */
        fun index(day: DayOfWeek): Int = day.daysSinceSunday

        fun decode(text: String?): WeeklyPlan {
            if (text.isNullOrBlank()) return WeeklyPlan()
            val result = mutableListOf<WeeklyPlanChange>()
            for (part in text.split(",")) {
                val colon = part.indexOf(':')
                if (colon < 0) continue
                val days = part.substring(0, colon).trim().toIntOrNull() ?: continue
                val body = part.substring(colon + 1)
                val values = if (body.isBlank()) {
                    emptyList()
                } else {
                    body.split("|").map { it.trim().toDoubleOrNull() }
                }
                if (values.isNotEmpty() && values.size != 7) continue
                result.add(WeeklyPlanChange(LocalDate(days), values))
            }
            return WeeklyPlan(result)
        }
    }
}
