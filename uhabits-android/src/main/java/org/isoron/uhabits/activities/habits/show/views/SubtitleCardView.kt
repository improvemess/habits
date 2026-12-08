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
package org.isoron.uhabits.activities.habits.show.views

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.views.toShortString
import org.isoron.uhabits.core.models.DueDays
import org.isoron.uhabits.core.models.DurationFormat
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.ui.screens.habits.show.views.SubtitleCardState
import org.isoron.uhabits.databinding.ShowHabitSubtitleBinding
import org.isoron.uhabits.utils.InterfaceUtils
import org.isoron.uhabits.utils.formatTime
import org.isoron.uhabits.utils.toFormattedString
import org.isoron.uhabits.utils.toText

class SubtitleCardView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {

    private val binding = ShowHabitSubtitleBinding.inflate(LayoutInflater.from(context), this)

    init {
        val fontAwesome = InterfaceUtils.getFontAwesome(context)
        binding.targetIcon.typeface = fontAwesome
        binding.frequencyIcon.typeface = fontAwesome
        binding.reminderIcon.typeface = fontAwesome
        binding.categoryIcon.typeface = fontAwesome
    }

    @SuppressLint("SetTextI18n")
    fun setState(state: SubtitleCardState) {
        val reminder = state.reminder
        val fixed = state.fixedWeekdays
        binding.frequencyLabel.text = state.schedule.toText(
            resources,
            fixed?.let { DueDays.toWeekdayList(it).toFormattedString(context) }
        )
        binding.reminderLabel.text = if (reminder != null) {
            formatTime(context, reminder.hour, reminder.minute)
        } else {
            resources.getString(R.string.reminder_off)
        }
        val isRange = state.targetType == NumericalHabitType.BETWEEN
        binding.targetText.text = when {
            state.hasWeeklyPlan -> resources.getString(R.string.weekly_plan)
            state.isDuration -> DurationFormat.format(state.targetValue)
            isRange -> "${state.targetValue.toShortString()}–${state.targetValueUpper.toShortString()} ${state.unit}"
            else -> "${state.targetValue.toShortString()} ${state.unit}"
        }

        binding.targetIcon.visibility = View.VISIBLE
        binding.targetText.visibility = View.VISIBLE
        if (state.isNumerical && state.hasTarget) {
            binding.targetIcon.text = when (state.targetType) {
                NumericalHabitType.AT_LEAST -> resources.getString(R.string.fa_arrow_circle_up)
                NumericalHabitType.BETWEEN -> resources.getString(R.string.fa_arrows_v)
                else -> resources.getString(R.string.fa_arrow_circle_down)
            }
        } else {
            binding.targetIcon.visibility = View.GONE
            binding.targetText.visibility = View.GONE
        }
        // Without a target there is no frequency to show either (see #166)
        val frequencyVisibility = if (state.hasTarget) View.VISIBLE else View.GONE
        binding.frequencyIcon.visibility = frequencyVisibility
        binding.frequencyLabel.visibility = frequencyVisibility
        binding.categoryLabel.text = state.category
        binding.categoryRow.visibility = if (state.category.isBlank()) {
            View.GONE
        } else {
            View.VISIBLE
        }

        postInvalidate()
    }
}
