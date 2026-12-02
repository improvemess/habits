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

package org.isoron.uhabits.activities.common.dialogs

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.RadioButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.DueDays
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.PeriodUnit
import org.isoron.uhabits.core.models.WeekdayList
import org.isoron.uhabits.databinding.FrequencyPickerDialogBinding
import org.isoron.uhabits.utils.toFormattedString
import java.util.Locale

class FrequencyPickerDialog(
    var freqNumerator: Int,
    var freqDenominator: Int,
    var calendarPeriod: Boolean = false,
    /** Measurable habits only choose day, week, month or year, there is no number of repetitions. */
    private val measurable: Boolean = false,
    /** Wording "per week" instead of "every week" for limits of habits to quit. */
    private val quit: Boolean = false,
    /** Bit mask of the fixed weekdays (see DueDays), 0 if the habit uses a frequency (see #19). */
    private val fixedWeekdays: Int = 0,
    /** Number of repetitions per day of a new habit; more than one makes it a measurable habit (see #43). */
    private val timesPerDay: Int = 1,
    /** Existing yes/no habits keep one repetition per day, as their entries cannot become counts. */
    private val timesPerDayEditable: Boolean = true,
    /** Measurable habits: the target is a threshold per day that must be reached on the chosen days (see #81). */
    private val countDays: Boolean = false,
    /** Unit of the period when it is not what the denominator stands for, e.g. weeks for 14 (see #163). */
    private val freqUnit: PeriodUnit? = null,
    /** A time-of-day habit: days per week or month, or specific weekdays; no times per day, no intervals (see #165). */
    private val timeOfDay: Boolean = false
) : AppCompatDialogFragment() {
    private val initialFrequency = Frequency(freqNumerator, freqDenominator, freqUnit)

    // The row "x times in n days, weeks, months or years": its own unit and mode, independent of the rows above
    private var freeUnit: PeriodUnit = if (freqUnit != null) initialFrequency.period else PeriodUnit.DAY
    private var freeCalendar = calendarPeriod && freqUnit != null
    private var freeDays = countDays && freqUnit != null
    private var freeLabel: TextView? = null

    // The rolling or calendar choice of the week row and of the month row are independent; only the
    // choice of the selected row is kept.
    private var weekCalendar = calendarPeriod && freqUnit == null && freqDenominator == 7
    private var monthCalendar = calendarPeriod && freqUnit == null && (freqDenominator == 30 || freqDenominator == 31)
    private var yearCalendar = calendarPeriod && freqUnit == null && freqDenominator == Frequency.YEAR_DAYS

    // Measurable habits: per row, whether "X days per ..." (days that reach the target) is chosen
    // instead of "every ..." (one total per period).
    private var weekDays = countDays && freqUnit == null && freqDenominator == 7
    private var monthDays = countDays && freqUnit == null && (freqDenominator == 30 || freqDenominator == 31)
    private var yearDays = countDays && freqUnit == null && freqDenominator == Frequency.YEAR_DAYS
    private var _binding: FrequencyPickerDialogBinding? = null
    private val binding get() = _binding!!

    /** The weekday choice is its own dialog; it must not outlive this one (see onDestroyView). */
    private var weekdayDialog: AlertDialog? = null

    var onFrequencyPicked: (num: Int, den: Int, calendarPeriod: Boolean) -> Unit = { _, _, _ -> }

    /** Called on save before [onFrequencyPicked]: the unit of the period, null if the denominator tells it. */
    var onUnitPicked: (unit: PeriodUnit?) -> Unit = {}

    /** Called on save by measurable habits: whether the days that reach the target are counted. */
    var onCountDaysPicked: (countDays: Boolean) -> Unit = {}

    /** Called on save with the chosen weekdays, or 0 if a frequency was chosen instead. */
    var onFixedDaysPicked: (weekdays: Int) -> Unit = {}

    /** Called on save with the number of repetitions per day, 1 unless "times per day" was chosen. */
    var onTimesPerDayPicked: (times: Int) -> Unit = {}

    private var pickedDays = fixedWeekdays

    constructor() : this(1, 1)

    override fun onDestroyView() {
        // Otherwise tapping OK in a weekday choice left open after this dialog was closed
        // (back, rotation) would update views that no longer exist and crash.
        weekdayDialog?.dismiss()
        weekdayDialog = null
        super.onDestroyView()
        _binding = null
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = FrequencyPickerDialogBinding.inflate(LayoutInflater.from(requireActivity()))

        if (measurable) {
            setUpMeasurableRows()
        } else {
            binding.everyDayText.setText(R.string.times_per_day)
            binding.timesPerDayTextView.setText(timesPerDay.toString())
            binding.timesPerDayTextView.isEnabled = timesPerDayEditable
            addBeforeAfterText(
                this.getString(R.string.every_x_days),
                binding.everyXDaysContainer
            )

            addBeforeAfterText(
                "%d " + getString(if (timeOfDay) R.string.days else R.string.times),
                binding.xTimesPerWeekContainer
            )

            addBeforeAfterText(
                "%d " + getString(if (timeOfDay) R.string.days else R.string.times),
                binding.xTimesPerMonthContainer
            )

            addBeforeAfterText(
                "%d " + getString(if (timeOfDay) R.string.days else R.string.times),
                binding.xTimesPerYearContainer
            )

            addBeforeAfterText(
                this.getString(R.string.x_times_in_y),
                binding.xTimesPerYDaysContainer
            )
        }

        setUpFixedDays()
        updateModeTexts()
        setUpModePicker(binding.weekModePicker, binding.xTimesPerWeekRadioButton, Period.WEEK)
        setUpModePicker(binding.monthModePicker, binding.xTimesPerMonthRadioButton, Period.MONTH)
        setUpModePicker(binding.yearModePicker, binding.xTimesPerYearRadioButton, Period.YEAR)
        setUpFreeRow()
        if (timeOfDay) setUpTimeOfDayRows()

        binding.everyDayRadioButton.setOnClickListener {
            check(binding.everyDayRadioButton)
            selectInputField(binding.timesPerDayTextView)
        }

        binding.timesPerDayTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.everyDayRadioButton)
        }

        binding.everyXDaysRadioButton.setOnClickListener {
            check(binding.everyXDaysRadioButton)
            val everyXDaysTextView = binding.everyXDaysTextView
            selectInputField(everyXDaysTextView)
        }

        binding.everyXDaysTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.everyXDaysRadioButton)
        }

        binding.xTimesPerWeekRadioButton.setOnClickListener {
            check(binding.xTimesPerWeekRadioButton)
            selectInputField(binding.xTimesPerWeekTextView)
        }

        binding.xTimesPerWeekTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.xTimesPerWeekRadioButton)
        }

        binding.xTimesPerMonthRadioButton.setOnClickListener {
            check(binding.xTimesPerMonthRadioButton)
            selectInputField(binding.xTimesPerMonthTextView)
        }

        binding.xTimesPerMonthTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.xTimesPerMonthRadioButton)
        }

        binding.xTimesPerYearRadioButton.setOnClickListener {
            check(binding.xTimesPerYearRadioButton)
            selectInputField(binding.xTimesPerYearTextView)
        }

        binding.xTimesPerYearTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.xTimesPerYearRadioButton)
        }

        binding.xTimesPerYDaysRadioButton.setOnClickListener {
            check(binding.xTimesPerYDaysRadioButton)
            selectInputField(binding.xTimesPerYDaysXTextView)
        }

        binding.xTimesPerYDaysXTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.xTimesPerYDaysRadioButton)
        }

        binding.xTimesPerYDaysYTextView.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) check(binding.xTimesPerYDaysRadioButton)
        }

        return AlertDialog.Builder(requireActivity())
            .setView(binding.root)
            .setPositiveButton(R.string.save) { _, _ -> onSaveClicked() }
            .create()
    }

    /** A time is judged per day, so only days per week or month and fixed weekdays make sense (see #165). */
    private fun setUpTimeOfDayRows() {
        binding.everyDayText.setText(R.string.every_day)
        binding.timesPerDayTextView.visibility = View.GONE
        binding.everyXDaysContainer.visibility = View.GONE
        binding.xTimesPerYearContainer.visibility = View.GONE
        binding.yearModePicker.visibility = View.GONE
        binding.xTimesPerYDaysContainer.visibility = View.GONE
        binding.yModePicker.visibility = View.GONE
    }

    /** Row "specific days": a dropdown with the chosen weekdays, picked in a multi-choice dialog. */
    private fun setUpFixedDays() {
        // Habits to quit are always daily, they have no fixed days
        if (quit) binding.fixedDaysContainer.visibility = View.GONE
        updateFixedDaysText()
        binding.fixedDaysRadioButton.setOnClickListener {
            check(binding.fixedDaysRadioButton)
            if (pickedDays == 0) showWeekdayChoice()
        }
        binding.fixedDaysPicker.setOnClickListener {
            check(binding.fixedDaysRadioButton)
            showWeekdayChoice()
        }
    }

    private fun updateFixedDaysText() {
        binding.fixedDaysPicker.text = if (pickedDays == 0) {
            getString(R.string.specific_days)
        } else {
            DueDays.toWeekdayList(pickedDays).toFormattedString(requireContext())
        }
    }

    private fun showWeekdayChoice() {
        val selected = DueDays.toWeekdayList(pickedDays).toArray()
        weekdayDialog = AlertDialog.Builder(requireActivity())
            .setTitle(R.string.select_weekdays)
            .setMultiChoiceItems(
                JavaLocalDateFormatter(Locale.getDefault()).longWeekdayNames(DayOfWeek.SATURDAY),
                selected
            ) { _, which, isChecked -> selected[which] = isChecked }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                pickedDays = DueDays.fromWeekdayList(WeekdayList(selected))
                if (_binding != null) updateFixedDaysText()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener { weekdayDialog = null }
            .show()
    }

    /** Measurable habits: the rows every day, week, month and year; a number only for "X days per ...". */
    private fun setUpMeasurableRows() {
        binding.everyXDaysContainer.visibility = View.GONE
        // The free row reads "every n weeks" or, for the days that reach the target, "x days in n weeks"
        freeLabel = TextView(activity).also { binding.xTimesPerYDaysContainer.addView(it, 2) }
        binding.timesPerDayTextView.visibility = View.GONE
        // The number of days only shows if "X days per ..." is chosen, see updateModeTexts
        binding.everyDayText.setText(if (quit) R.string.quit_per_day else R.string.every_day)
        // Without a number, the dropdown takes the place of the text: "Every rolling week"
        moveIntoRow(binding.weekModePicker, binding.xTimesPerWeekContainer)
        moveIntoRow(binding.monthModePicker, binding.xTimesPerMonthContainer)
        moveIntoRow(binding.yearModePicker, binding.xTimesPerYearContainer)
    }

    private fun setUpFreeRow() {
        binding.xTimesPerYDaysRadioButton.setOnClickListener {
            check(binding.xTimesPerYDaysRadioButton)
            selectInputField(binding.xTimesPerYDaysYTextView)
        }
        binding.yUnitPicker.setOnClickListener {
            check(binding.xTimesPerYDaysRadioButton)
            val menu = PopupMenu(requireActivity(), binding.yUnitPicker)
            PeriodUnit.entries.forEach { menu.menu.add(0, it.id, it.id, unitText(it)) }
            menu.setOnMenuItemClickListener {
                freeUnit = PeriodUnit.fromId(it.itemId) ?: PeriodUnit.DAY
                updateFreeTexts()
                true
            }
            menu.show()
        }
        binding.yModePicker.setOnClickListener {
            check(binding.xTimesPerYDaysRadioButton)
            val menu = PopupMenu(requireActivity(), binding.yModePicker)
            menu.menu.add(0, 0, 0, R.string.free_rolling)
            menu.menu.add(0, 1, 1, R.string.free_calendar)
            if (measurable) {
                menu.menu.add(0, 2, 2, R.string.free_days_rolling)
                menu.menu.add(0, 3, 3, R.string.free_days_calendar)
            }
            menu.setOnMenuItemClickListener {
                freeCalendar = it.itemId % 2 == 1
                freeDays = it.itemId >= 2
                updateFreeTexts()
                true
            }
            menu.show()
        }
        updateFreeTexts()
    }

    private fun unitText(unit: PeriodUnit): Int = when (unit) {
        PeriodUnit.DAY -> R.string.unit_days
        PeriodUnit.WEEK -> R.string.unit_weeks
        PeriodUnit.MONTH -> R.string.unit_months
        PeriodUnit.YEAR -> R.string.unit_years
    }

    private fun updateFreeTexts() {
        binding.yUnitPicker.setText(unitText(freeUnit))
        // Calendar periods only exist for weeks, months and years; days always roll
        if (freeUnit == PeriodUnit.DAY) freeCalendar = false
        binding.yModePicker.visibility = if (freeUnit == PeriodUnit.DAY && !measurable) View.GONE else View.VISIBLE
        binding.yModePicker.setText(
            when {
                measurable && freeDays -> if (freeCalendar) R.string.free_days_calendar else R.string.free_days_rolling
                freeCalendar -> R.string.free_calendar
                else -> R.string.free_rolling
            }
        )
        if (measurable) {
            binding.xTimesPerYDaysXTextView.visibility = if (freeDays) View.VISIBLE else View.GONE
            freeLabel?.setText(if (freeDays) R.string.free_days_in else R.string.free_every)
        }
    }

    private fun moveIntoRow(picker: TextView, row: LinearLayout) {
        (picker.parent as ViewGroup).removeView(picker)
        val density = resources.displayMetrics.density
        row.addView(
            picker,
            LinearLayout.LayoutParams(0, (40 * density).toInt(), 1f).apply {
                marginStart = (8 * density).toInt()
            }
        )
    }

    private fun addBeforeAfterText(
        str: String,
        container: LinearLayout
    ) {
        val parts = str.split("%d")
        for (i in parts.indices) {
            container.addView(
                TextView(activity).apply { text = parts[i].trim() },
                2 * i + 1
            )
        }
    }

    private fun onSaveClicked() {
        if (binding.fixedDaysRadioButton.isChecked && pickedDays != 0) {
            onFixedDaysPicked(pickedDays)
            onTimesPerDayPicked(1)
            dismiss()
            return
        }
        onFixedDaysPicked(0)
        onTimesPerDayPicked(pickedTimesPerDay())
        saveFrequency()
    }

    /** More than one repetition per day, only if that row is chosen of a yes/no habit. */
    private fun pickedTimesPerDay(): Int {
        if (measurable || timeOfDay || !binding.everyDayRadioButton.isChecked || !timesPerDayEditable) return 1
        return binding.timesPerDayTextView.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 1
    }

    private fun saveFrequency() {
        var numerator = 1
        var denominator = 1
        if (measurable && binding.xTimesPerYDaysRadioButton.isChecked) {
            saveFreeMeasurable()
            return
        }
        if (measurable) {
            onUnitPicked(null)
            denominator = when {
                binding.xTimesPerWeekRadioButton.isChecked -> 7
                binding.xTimesPerMonthRadioButton.isChecked -> 30
                binding.xTimesPerYearRadioButton.isChecked -> Frequency.YEAR_DAYS
                else -> 1
            }
            val days = selectedDays(denominator)
            if (days) {
                val field = when (denominator) {
                    7 -> binding.xTimesPerWeekTextView
                    30 -> binding.xTimesPerMonthTextView
                    else -> binding.xTimesPerYearTextView
                }
                // At least one day, and fewer than the period has: all of them is "every day"
                numerator = (field.text.toString().toIntOrNull() ?: 1).coerceIn(1, maxOf(1, denominator - 1))
            }
            onCountDaysPicked(days)
            onFrequencyPicked(numerator, denominator, selectedCalendar(denominator))
            dismiss()
            return
        }
        var pickedUnit: PeriodUnit? = null
        when {
            binding.everyDayRadioButton.isChecked -> {
                // NOP
            }

            binding.everyXDaysRadioButton.isChecked -> {
                if (binding.everyXDaysTextView.text.isNotEmpty()) {
                    denominator = Integer.parseInt(binding.everyXDaysTextView.text.toString())
                }
            }

            binding.xTimesPerWeekRadioButton.isChecked -> {
                if (binding.xTimesPerWeekTextView.text.isNotEmpty()) {
                    numerator = Integer.parseInt(binding.xTimesPerWeekTextView.text.toString())
                    denominator = 7
                }
            }

            binding.xTimesPerYDaysRadioButton.isChecked -> {
                if (binding.xTimesPerYDaysXTextView.text.isNotEmpty() && binding.xTimesPerYDaysYTextView.text.isNotEmpty()) {
                    numerator =
                        Integer.parseInt(binding.xTimesPerYDaysXTextView.text.toString())
                    denominator =
                        Integer.parseInt(binding.xTimesPerYDaysYTextView.text.toString()) * freeUnit.days
                    pickedUnit = freeUnit.takeIf { it != PeriodUnit.DAY }
                }
            }

            binding.xTimesPerYearRadioButton.isChecked -> {
                if (binding.xTimesPerYearTextView.text.isNotEmpty()) {
                    numerator = Integer.parseInt(binding.xTimesPerYearTextView.text.toString())
                    denominator = Frequency.YEAR_DAYS
                }
            }

            else -> {
                if (binding.xTimesPerMonthTextView.text.isNotEmpty()) {
                    numerator = Integer.parseInt(binding.xTimesPerMonthTextView.text.toString())
                    denominator = 30
                }
            }
        }
        if (numerator >= denominator || numerator < 1) {
            numerator = 1
            denominator = 1
        }
        // The unit is only kept if the period was valid, i.e. not turned into "every day" below
        val unit = pickedUnit.takeIf { denominator > 1 }
        val calendar = if (unit != null) freeCalendar else selectedCalendar(denominator)
        onUnitPicked(unit)
        onFrequencyPicked(numerator, denominator, calendar)
        dismiss()
    }

    /** Measurable habits, row "every n weeks" or "x days in n weeks" (see #163). */
    private fun saveFreeMeasurable() {
        val periods = (binding.xTimesPerYDaysYTextView.text.toString().toIntOrNull() ?: 1).coerceAtLeast(1)
        val denominator = periods * freeUnit.days
        val days = freeDays && denominator > 1
        // At least one day, and fewer than the period has: all of them is "every day"
        val numerator = if (days) {
            (binding.xTimesPerYDaysXTextView.text.toString().toIntOrNull() ?: 1).coerceIn(1, maxOf(1, denominator - 1))
        } else {
            1
        }
        onUnitPicked(freeUnit.takeIf { it != PeriodUnit.DAY && denominator > 1 })
        onCountDaysPicked(days)
        onFrequencyPicked(numerator, denominator, freeCalendar && freeUnit != PeriodUnit.DAY)
        dismiss()
    }

    private enum class Period { WEEK, MONTH, YEAR }

    private fun modeText(period: Period, calendar: Boolean, days: Boolean = false): Int = when {
        measurable && days -> when (period) {
            Period.WEEK -> if (calendar) R.string.days_per_calendar_week else R.string.days_per_rolling_week
            Period.MONTH -> if (calendar) R.string.days_per_calendar_month else R.string.days_per_rolling_month
            Period.YEAR -> if (calendar) R.string.days_per_calendar_year else R.string.days_per_rolling_year
        }
        measurable && quit -> when (period) {
            Period.WEEK -> if (calendar) R.string.quit_per_calendar_week else R.string.quit_per_rolling_week
            Period.MONTH -> if (calendar) R.string.quit_per_calendar_month else R.string.quit_per_rolling_month
            Period.YEAR -> if (calendar) R.string.quit_per_calendar_year else R.string.quit_per_rolling_year
        }
        measurable -> when (period) {
            Period.WEEK -> if (calendar) R.string.every_calendar_week else R.string.every_rolling_week
            Period.MONTH -> if (calendar) R.string.every_calendar_month else R.string.every_rolling_month
            Period.YEAR -> if (calendar) R.string.every_calendar_year else R.string.every_rolling_year
        }
        else -> when (period) {
            Period.WEEK -> if (calendar) R.string.per_calendar_week else R.string.per_rolling_week
            Period.MONTH -> if (calendar) R.string.per_calendar_month else R.string.per_rolling_month
            Period.YEAR -> if (calendar) R.string.per_calendar_year else R.string.per_rolling_year
        }
    }

    private fun setUpModePicker(picker: TextView, radio: RadioButton, period: Period) {
        picker.setOnClickListener {
            check(radio)
            val menu = PopupMenu(requireActivity(), picker)
            menu.menu.add(0, 0, 0, modeText(period, false))
            menu.menu.add(0, 1, 1, modeText(period, true))
            if (measurable) {
                // Items 2 and 3: the days that reach the target are counted (see #81)
                menu.menu.add(0, 2, 2, modeText(period, false, days = true))
                menu.menu.add(0, 3, 3, modeText(period, true, days = true))
            }
            menu.setOnMenuItemClickListener {
                val calendar = it.itemId % 2 == 1
                val days = it.itemId >= 2
                when (period) {
                    Period.WEEK -> {
                        weekCalendar = calendar
                        weekDays = days
                    }
                    Period.MONTH -> {
                        monthCalendar = calendar
                        monthDays = days
                    }
                    Period.YEAR -> {
                        yearCalendar = calendar
                        yearDays = days
                    }
                }
                updateModeTexts()
                true
            }
            menu.show()
        }
    }

    private fun selectedCalendar(denominator: Int) = when (denominator) {
        7 -> weekCalendar
        30 -> monthCalendar
        Frequency.YEAR_DAYS -> yearCalendar
        else -> false
    }

    private fun updateModeTexts() {
        binding.weekModePicker.setText(modeText(Period.WEEK, weekCalendar, weekDays))
        binding.monthModePicker.setText(modeText(Period.MONTH, monthCalendar, monthDays))
        binding.yearModePicker.setText(modeText(Period.YEAR, yearCalendar, yearDays))
        if (measurable) {
            binding.xTimesPerWeekTextView.visibility = if (weekDays) View.VISIBLE else View.GONE
            binding.xTimesPerMonthTextView.visibility = if (monthDays) View.VISIBLE else View.GONE
            binding.xTimesPerYearTextView.visibility = if (yearDays) View.VISIBLE else View.GONE
        }
    }

    /** Whether the row of the given period counts days that reach the target (measurable habits). */
    private fun selectedDays(denominator: Int) = measurable && when (denominator) {
        7 -> weekDays
        30 -> monthDays
        Frequency.YEAR_DAYS -> yearDays
        else -> false
    }

    private fun check(view: RadioButton) {
        uncheckAll()
        view.isChecked = true
        view.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        populateViews()
    }

    private fun populateViews() {
        uncheckAll()
        if (fixedWeekdays != 0 && !quit) {
            binding.fixedDaysRadioButton.isChecked = true
            return
        }
        if (measurable && isFreeFrequency()) {
            binding.xTimesPerYDaysRadioButton.isChecked = true
            binding.xTimesPerYDaysYTextView.setText(initialFrequency.periodCount.toString())
            if (countDays) binding.xTimesPerYDaysXTextView.setText(freqNumerator.toString())
            return
        }
        if (measurable) {
            val shown = if (countDays) freqNumerator.toString() else null
            when (freqDenominator) {
                7 -> {
                    binding.xTimesPerWeekRadioButton.isChecked = true
                    shown?.let { binding.xTimesPerWeekTextView.setText(it) }
                }
                30, 31 -> {
                    binding.xTimesPerMonthRadioButton.isChecked = true
                    shown?.let { binding.xTimesPerMonthTextView.setText(it) }
                }
                Frequency.YEAR_DAYS -> {
                    binding.xTimesPerYearRadioButton.isChecked = true
                    shown?.let { binding.xTimesPerYearTextView.setText(it) }
                }
                else -> binding.everyDayRadioButton.isChecked = true
            }
            return
        }
        if (freqUnit != null) {
            binding.xTimesPerYDaysRadioButton.isChecked = true
            binding.xTimesPerYDaysXTextView.setText(freqNumerator.toString())
            binding.xTimesPerYDaysYTextView.setText(initialFrequency.periodCount.toString())
        } else if (freqDenominator == Frequency.YEAR_DAYS) {
            binding.xTimesPerYearRadioButton.isChecked = true
            binding.xTimesPerYearTextView.setText(freqNumerator.toString())
            selectInputField(binding.xTimesPerYearTextView)
        } else if (freqDenominator == 30 || freqDenominator == 31) {
            binding.xTimesPerMonthRadioButton.isChecked = true
            binding.xTimesPerMonthTextView.setText(freqNumerator.toString())
            selectInputField(binding.xTimesPerMonthTextView)
        } else {
            if (freqNumerator == 1 && !(freqDenominator == 7 && calendarPeriod)) {
                if (freqDenominator == 1) {
                    binding.everyDayRadioButton.isChecked = true
                    selectInputField(binding.timesPerDayTextView)
                } else {
                    binding.everyXDaysRadioButton.isChecked = true
                    binding.everyXDaysTextView.setText(freqDenominator.toString())
                    selectInputField(binding.everyXDaysTextView)
                }
            } else {
                if (freqDenominator == 7) {
                    binding.xTimesPerWeekRadioButton.isChecked = true
                    binding.xTimesPerWeekTextView.setText(freqNumerator.toString())
                    selectInputField(binding.xTimesPerWeekTextView)
                } else {
                    binding.xTimesPerYDaysRadioButton.isChecked = true
                    binding.xTimesPerYDaysXTextView.setText(freqNumerator.toString())
                    binding.xTimesPerYDaysYTextView.setText(freqDenominator.toString())
                }
            }
        }
    }

    /** Measurable: a period of several units, or of days other than a day, week, month or year. */
    private fun isFreeFrequency() = freqUnit != null ||
        (freqDenominator > 1 && freqDenominator !in listOf(7, 30, 31, Frequency.YEAR_DAYS))

    private fun selectInputField(view: EditText) {
        view.setSelection(view.text.length)
    }

    private fun uncheckAll() {
        binding.everyDayRadioButton.isChecked = false
        binding.everyXDaysRadioButton.isChecked = false
        binding.xTimesPerWeekRadioButton.isChecked = false
        binding.xTimesPerMonthRadioButton.isChecked = false
        binding.xTimesPerYearRadioButton.isChecked = false
        binding.xTimesPerYDaysRadioButton.isChecked = false
        binding.fixedDaysRadioButton.isChecked = false
    }
}
