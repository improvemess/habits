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

package org.isoron.uhabits.core.ui.screens.habits.show.views

import org.isoron.uhabits.core.models.DueDays
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.Reminder
import org.isoron.uhabits.core.models.ScheduleDescription
import org.isoron.uhabits.core.ui.views.Theme

data class SubtitleCardState(
    val color: PaletteColor,
    val frequency: Frequency,
    /** The schedule in words, see [ScheduleDescription]; derived from [frequency] alone when not given. */
    val schedule: ScheduleDescription = ScheduleDescription.ofFrequency(frequency),
    val isNumerical: Boolean,
    val hasTarget: Boolean = true,
    val reminder: Reminder?,
    val targetValue: Double = 0.0,
    /** The target differs per weekday, so no single target is shown (see #157). */
    val hasWeeklyPlan: Boolean = false,
    /** Upper bound of a [NumericalHabitType.BETWEEN] target (see #224). */
    val targetValueUpper: Double = 0.0,
    val targetType: NumericalHabitType = NumericalHabitType.AT_LEAST,
    val unit: String = "",
    val isDuration: Boolean = false,
    val category: String = "",
    /** Bit mask of the fixed weekdays (see [DueDays]) or null if the habit uses its frequency. */
    val fixedWeekdays: Int? = null,
    val theme: Theme
)

class SubtitleCardPresenter {
    companion object {
        fun buildState(
            habit: Habit,
            theme: Theme
        ): SubtitleCardState = SubtitleCardState(
            color = habit.color,
            frequency = habit.frequency,
            schedule = ScheduleDescription.of(habit),
            fixedWeekdays = habit.dueDays.current.takeIf { !habit.isNegative },
            isNumerical = habit.isNumerical,
            hasTarget = habit.hasTarget,
            reminder = habit.reminder,
            targetValue = habit.targetValue,
            hasWeeklyPlan = habit.hasWeeklyPlan,
            targetValueUpper = habit.targetValueUpper,
            targetType = habit.targetType,
            unit = habit.unit,
            isDuration = habit.isDuration,
            category = habit.categories.joinToString(", ") { it.name },
            theme = theme
        )
    }
}
