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

package org.isoron.uhabits.activities.habits.edit

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.content.res.Resources
import android.os.Bundle
import android.text.Html
import android.text.Spanned
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.widget.ArrayAdapter
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.fragment.app.DialogFragment
import com.android.datetimepicker.time.RadialPickerLayout
import com.android.datetimepicker.time.TimePickerDialog
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialogFactory
import org.isoron.uhabits.activities.common.dialogs.FrequencyPickerDialog
import org.isoron.uhabits.activities.common.dialogs.WeekdayPickerDialog
import org.isoron.uhabits.activities.common.views.nameRes
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.models.DueDays
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.PeriodUnit
import org.isoron.uhabits.core.models.Reminder
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.models.UnitKind
import org.isoron.uhabits.core.models.WeekdayList
import org.isoron.uhabits.core.ui.HabitColorScheme
import org.isoron.uhabits.databinding.ActivityEditHabitBinding
import org.isoron.uhabits.utils.applyBottomInset
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.applyToolbarInsets
import org.isoron.uhabits.utils.dismissCurrentAndShow
import org.isoron.uhabits.utils.formatTime
import org.isoron.uhabits.utils.is24HourTimeFormat
import org.isoron.uhabits.utils.toFormattedString
import kotlin.math.roundToInt

/** "3 times in 2 weeks" or "Every 2 weeks" for a period of several weeks, months or years (see #163). */
fun formatNPeriods(freqNum: Int, frequency: Frequency, resources: Resources, calendarPeriod: Boolean, countDays: Boolean = false): String {
    val n = frequency.periodCount
    val text = when {
        countDays -> resources.getString(
            when (frequency.period) {
                PeriodUnit.MONTH -> R.string.days_in_n_months
                PeriodUnit.YEAR -> R.string.days_in_n_years
                else -> R.string.days_in_n_weeks
            },
            freqNum,
            n
        )
        freqNum == 1 -> resources.getString(
            when (frequency.period) {
                PeriodUnit.MONTH -> R.string.every_n_months
                PeriodUnit.YEAR -> R.string.every_n_years
                else -> R.string.every_n_weeks
            },
            n
        )
        else -> resources.getString(
            when (frequency.period) {
                PeriodUnit.MONTH -> R.string.x_times_in_n_months
                PeriodUnit.YEAR -> R.string.x_times_in_n_years
                else -> R.string.x_times_in_n_weeks
            },
            freqNum,
            n
        )
    }
    return if (calendarPeriod) resources.getString(R.string.with_calendar_periods, text) else text
}

fun formatFrequency(
    freqNum: Int,
    freqDen: Int,
    resources: Resources,
    calendarPeriod: Boolean = false,
    unit: PeriodUnit? = null
): String = when {
    unit != null && Frequency(freqNum, freqDen, unit).unit != null && freqDen > 1 ->
        formatNPeriods(freqNum, Frequency(freqNum, freqDen, unit), resources, calendarPeriod)
    freqNum == 1 && freqDen == Frequency.YEAR_DAYS ->
        resources.getString(if (calendarPeriod) R.string.every_calendar_year else R.string.every_year)
    freqDen == Frequency.YEAR_DAYS ->
        resources.getString(
            if (calendarPeriod) R.string.x_times_per_calendar_year else R.string.x_times_per_year,
            freqNum
        )
    freqNum == 1 && (freqDen == 30 || freqDen == 31) ->
        resources.getString(if (calendarPeriod) R.string.every_calendar_month else R.string.every_month)
    freqDen == 30 || freqDen == 31 ->
        resources.getString(
            if (calendarPeriod) R.string.x_times_per_calendar_month else R.string.x_times_per_month,
            freqNum
        )
    freqNum == 1 && freqDen == 1 -> resources.getString(R.string.every_day)
    freqNum == 1 && freqDen == 7 ->
        resources.getString(if (calendarPeriod) R.string.every_calendar_week else R.string.every_week)
    freqNum == 1 && freqDen > 1 -> resources.getString(R.string.every_x_days, freqDen)
    freqDen == 7 ->
        resources.getString(
            if (calendarPeriod) R.string.x_times_per_calendar_week else R.string.x_times_per_week,
            freqNum
        )
    else -> resources.getString(R.string.x_times_per_y_days, freqNum, freqDen)
}

class EditHabitActivity : AppCompatActivity() {

    private lateinit var themeSwitcher: AndroidThemeSwitcher
    private lateinit var binding: ActivityEditHabitBinding
    private lateinit var commandRunner: CommandRunner

    var habitId = -1L
    lateinit var habitType: HabitType
    var unit = ""
    var color = PaletteColor(11)
    var androidColor = 0
    var freqNum = 1
    var freqDen = 1

    /** Unit of the period when it is not what the denominator stands for, see [Frequency.unit]. */
    var freqUnit: PeriodUnit? = null
    var calendarPeriod = false
    var countDays = false
    var recordOnly = false
    var unitKind = UnitKind.OWN
    var streakUnit: StreakUnit? = null
    var fixedWeekdays = 0

    /** More than one makes a new yes/no habit a measurable one with this target and step 1 (see #43). */
    var timesPerDay = 1
    var reminderHour = -1
    var reminderMin = -1
    var reminderDays: WeekdayList = WeekdayList.EVERY_DAY
    var targetType = NumericalHabitType.AT_LEAST
    var isNegative = false
    var negativeSince: LocalDate? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)

        val component = (application as HabitsApplication).component
        themeSwitcher = AndroidThemeSwitcher(this, component.preferences)
        themeSwitcher.apply()

        binding = ActivityEditHabitBinding.inflate(layoutInflater)
        binding.root.applyRootViewInsets()
        // With the keyboard open there is little room left: the save button gives way to the fields
        binding.root.applyBottomInset { imeVisible ->
            binding.buttonSave.visibility = if (imeVisible) View.GONE else View.VISIBLE
        }
        binding.toolbar.applyToolbarInsets()
        setContentView(binding.root)

        binding.headerTitle.text = getString(R.string.create_habit)
        if (intent.hasExtra("habitId")) {
            binding.headerTitle.text = getString(R.string.edit_habit)
            habitId = intent.getLongExtra("habitId", -1)
            val habit = component.habitList.getById(habitId)!!
            habitType = habit.type
            color = habit.color
            freqNum = habit.frequency.numerator
            freqDen = habit.frequency.denominator
            freqUnit = habit.frequency.unit
            calendarPeriod = habit.calendarPeriod
            countDays = habit.countDays
            recordOnly = habit.recordOnly
            unitKind = habit.unitKind
            streakUnit = habit.streakUnit
            fixedWeekdays = habit.dueDays.current ?: 0
            targetType = habit.targetType
            negativeSince = habit.negativeSince
            isNegative = habit.isNegative
            habit.reminder?.let {
                reminderHour = it.hour
                reminderMin = it.minute
                reminderDays = it.days
            }
            binding.nameInput.setText(habit.name)
            binding.notesInput.setText(habit.description)
            binding.categoryInput.setText(habit.category)
            binding.unitInput.setText(habit.unit)
            binding.stepInput.setText(habit.stepSize.toString())
            binding.targetInput.setText(habit.targetValue.toString())
            val targetMinutes = habit.targetValue.roundToInt()
            binding.targetHours.setText((targetMinutes / 60).toString())
            binding.targetMinutes.setText((targetMinutes % 60).toString())
        } else {
            habitType = HabitType.fromInt(intent.getIntExtra("habitType", HabitType.YES_NO.value))
            isNegative = intent.getBooleanExtra("negative", false)
            recordOnly = intent.getBooleanExtra("recordOnly", false) && habitType == HabitType.NUMERICAL
            if (isNegative && habitType == HabitType.NUMERICAL) targetType = NumericalHabitType.AT_MOST
            // "Get up by 6:45" is the usual wish, so a new time-of-day habit starts as "at the latest"
            if (habitType == HabitType.TIME_OF_DAY) targetType = NumericalHabitType.AT_MOST
        }

        if (state != null) {
            habitId = state.getLong("habitId")
            habitType = HabitType.fromInt(state.getInt("habitType"))
            color = PaletteColor(state.getInt("paletteColor"))
            freqNum = state.getInt("freqNum")
            freqDen = state.getInt("freqDen")
            freqUnit = PeriodUnit.fromId(state.getInt("freqUnit", -1))
            calendarPeriod = state.getBoolean("calendarPeriod")
            countDays = state.getBoolean("countDays")
            recordOnly = state.getBoolean("recordOnly")
            unitKind = UnitKind.fromId(state.getInt("unitKind"))
            streakUnit = StreakUnit.fromId(state.getInt("streakUnit", StreakUnit.AUTO_ID))
            fixedWeekdays = state.getInt("fixedWeekdays")
            timesPerDay = state.getInt("timesPerDay", 1)
            reminderHour = state.getInt("reminderHour")
            reminderMin = state.getInt("reminderMin")
            reminderDays = WeekdayList(state.getInt("reminderDays"))
            isNegative = state.getBoolean("isNegative")
        }

        // The time of a time-of-day habit is entered like a duration: hours and minutes (see #165)
        if (habitType == HabitType.TIME_OF_DAY) {
            unitKind = UnitKind.DURATION
            // A time is never summed: "2 per week" means on 2 days
            countDays = true
        }

        updateColors()
        updatePill()

        when (habitType) {
            HabitType.YES_NO -> {
                binding.unitOuterBox.visibility = View.GONE
                binding.stepOuterBox.visibility = View.GONE
                binding.targetOuterBox.visibility = View.GONE
                binding.targetTypeOuterBox.visibility = View.GONE
            }
            HabitType.NUMERICAL -> {
                binding.nameInput.hint = getString(R.string.measurable_short_example)
                // The target type follows from "build" (at least) or "quit" (at most), see #63.
                // Only legacy habits to build that are stored as "at most" still show the picker,
                // so they are not silently changed and can still be switched.
                if (targetType != NumericalHabitType.AT_MOST) {
                    binding.targetTypeOuterBox.visibility = View.GONE
                }
            }
            HabitType.TIME_OF_DAY -> {
                binding.nameInput.hint = getString(R.string.time_of_day_short_example)
                binding.unitOuterBox.visibility = View.GONE
                binding.stepOuterBox.visibility = View.GONE
                binding.targetLabel.text = getString(R.string.time_of_day_target)
            }
        }

        if (isNegative) applyQuitTexts()
        updateFrequencyVisibility()
        updateRecordOnlyVisibility()
        populateTargetTime()
        binding.targetTimePicker.setOnClickListener {
            val hours = binding.targetHours.text.toString().toIntOrNull()
            val minutes = binding.targetMinutes.text.toString().toIntOrNull()
            val dialog = TimePickerDialog.newInstance(
                object : TimePickerDialog.OnTimeSetListener {
                    override fun onTimeSet(view: RadialPickerLayout?, hourOfDay: Int, minute: Int) {
                        binding.targetHours.setText(hourOfDay.toString())
                        binding.targetMinutes.setText(minute.toString())
                        binding.targetTimePicker.error = null
                        populateTargetTime()
                    }

                    override fun onTimeCleared(view: RadialPickerLayout?) {
                        binding.targetHours.text?.clear()
                        binding.targetMinutes.text?.clear()
                        populateTargetTime()
                    }
                },
                hours ?: 6,
                minutes ?: 0,
                DateFormat.is24HourFormat(this),
                androidColor
            )
            dialog.dismissCurrentAndShow(supportFragmentManager, "targetTimePicker")
        }
        updateUnitKind()
        binding.unitKindPicker.setOnClickListener {
            val builder = AlertDialog.Builder(this)
            val arrayAdapter = ArrayAdapter<String>(this, android.R.layout.select_dialog_item)
            arrayAdapter.add(getString(R.string.unit_kind_own))
            arrayAdapter.add(getString(R.string.unit_kind_duration))
            builder.setAdapter(arrayAdapter) { dialog, which ->
                unitKind = UnitKind.fromId(which)
                updateUnitKind()
                dialog.dismiss()
            }
            builder.create().dismissCurrentAndShow()
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowHomeEnabled(true)
        supportActionBar?.elevation = 0f
        supportActionBar?.setDisplayShowTitleEnabled(false)
        binding.toolbar.setNavigationIcon(R.drawable.ic_editor_close)
        binding.toolbar.setNavigationContentDescription(R.string.editor_close)

        val colorPickerDialogFactory = ColorPickerDialogFactory(this)
        binding.colorButton.setOnClickListener {
            val picker = colorPickerDialogFactory.create(color, themeSwitcher.currentTheme)
            picker.setListener { paletteColor ->
                this.color = paletteColor
                updateColors()
            }
            picker.dismissCurrentAndShow(supportFragmentManager, "colorPicker")
        }

        populateFrequency()
        binding.booleanFrequencyPicker.setOnClickListener {
            val picker = FrequencyPickerDialog(
                freqNum,
                freqDen,
                calendarPeriod,
                fixedWeekdays = fixedWeekdays,
                timesPerDay = timesPerDay,
                timesPerDayEditable = habitId < 0,
                freqUnit = freqUnit
            )
            picker.onUnitPicked = { freqUnit = it }
            picker.onFixedDaysPicked = { days ->
                fixedWeekdays = days
                populateFrequency()
            }
            picker.onTimesPerDayPicked = { times ->
                timesPerDay = times
                populateFrequency()
            }
            picker.onFrequencyPicked = { num, den, week ->
                freqNum = num
                freqDen = den
                calendarPeriod = week
                populateFrequency()
            }
            picker.dismissCurrentAndShow(supportFragmentManager, "frequencyPicker")
        }

        binding.streakUnitPicker.setOnClickListener {
            val names = StreakUnit.entries.map { streakUnitLabel(it) }
            AlertDialog.Builder(this)
                .setItems(names.toTypedArray()) { dialog, which ->
                    val picked = StreakUnit.entries[which]
                    streakUnit = if (picked == defaultStreakUnit()) null else picked
                    populateStreakUnit()
                    dialog.dismiss()
                }
                .create()
                .dismissCurrentAndShow()
        }

        populateTargetType()
        binding.targetTypePicker.setOnClickListener {
            val builder = AlertDialog.Builder(this)
            val arrayAdapter = ArrayAdapter<String>(this, android.R.layout.select_dialog_item)
            val timeOfDay = habitType == HabitType.TIME_OF_DAY
            arrayAdapter.add(getString(if (timeOfDay) R.string.time_at_earliest else R.string.target_type_at_least))
            arrayAdapter.add(getString(if (timeOfDay) R.string.time_at_latest else R.string.target_type_at_most))
            builder.setAdapter(arrayAdapter) { dialog, which ->
                targetType = when (which) {
                    0 -> NumericalHabitType.AT_LEAST
                    else -> NumericalHabitType.AT_MOST
                }
                populateTargetType()
                dialog.dismiss()
            }
            val dialog = builder.create()
            dialog.dismissCurrentAndShow()
        }

        binding.numericalFrequencyPicker.setOnClickListener {
            if (habitType == HabitType.TIME_OF_DAY) {
                // Every day, days per week or month, or specific weekdays: the options that fit a time
                val timePicker = FrequencyPickerDialog(
                    freqNum,
                    freqDen,
                    calendarPeriod,
                    fixedWeekdays = fixedWeekdays,
                    timesPerDayEditable = false,
                    freqUnit = freqUnit,
                    timeOfDay = true
                )
                timePicker.onUnitPicked = { freqUnit = it }
                timePicker.onFixedDaysPicked = { days ->
                    fixedWeekdays = days
                    populateFrequency()
                }
                timePicker.onFrequencyPicked = { num, den, period ->
                    freqNum = num
                    freqDen = den
                    calendarPeriod = period
                    populateFrequency()
                }
                timePicker.dismissCurrentAndShow(supportFragmentManager, "frequencyPicker")
                return@setOnClickListener
            }
            val picker = FrequencyPickerDialog(
                freqNum,
                freqDen,
                calendarPeriod,
                measurable = true,
                quit = isNegative,
                fixedWeekdays = fixedWeekdays,
                countDays = countDays,
                freqUnit = freqUnit
            )
            picker.onUnitPicked = { freqUnit = it }
            picker.onFixedDaysPicked = { days ->
                fixedWeekdays = days
                populateFrequency()
            }
            picker.onCountDaysPicked = { days ->
                countDays = days
            }
            picker.onFrequencyPicked = { num, den, period ->
                freqNum = num
                freqDen = den
                calendarPeriod = period
                populateFrequency()
            }
            picker.dismissCurrentAndShow(supportFragmentManager, "frequencyPicker")
        }

        populateReminder()
        binding.reminderTimePicker.setOnClickListener {
            val currentHour = if (reminderHour >= 0) reminderHour else 8
            val currentMin = if (reminderMin >= 0) reminderMin else 0
            val is24HourMode = is24HourTimeFormat(this)
            val dialog = TimePickerDialog.newInstance(
                object : TimePickerDialog.OnTimeSetListener {
                    override fun onTimeSet(view: RadialPickerLayout?, hourOfDay: Int, minute: Int) {
                        reminderHour = hourOfDay
                        reminderMin = minute
                        populateReminder()
                    }

                    override fun onTimeCleared(view: RadialPickerLayout?) {
                        reminderHour = -1
                        reminderMin = -1
                        reminderDays = WeekdayList.EVERY_DAY
                        populateReminder()
                    }
                },
                currentHour,
                currentMin,
                is24HourMode,
                androidColor
            )
            dialog.dismissCurrentAndShow(supportFragmentManager, "timePicker")
        }

        binding.reminderDatePicker.setOnClickListener {
            val dialog = WeekdayPickerDialog()

            dialog.setListener { days: WeekdayList ->
                reminderDays = days
                if (reminderDays.isEmpty) reminderDays = WeekdayList.EVERY_DAY
                populateReminder()
            }
            dialog.setSelectedDays(reminderDays)
            dialog.dismissCurrentAndShow(supportFragmentManager, "dayPicker")
        }

        binding.buttonSave.setOnClickListener {
            if (validate()) save()
        }

        for (fragment in supportFragmentManager.fragments) {
            (fragment as DialogFragment).dismiss()
        }
    }

    private fun save() {
        val component = (application as HabitsApplication).component
        val habit = component.modelFactory.buildHabit()

        var original: Habit? = null
        if (habitId >= 0) {
            original = component.habitList.getById(habitId)!!
            habit.copyFrom(original)
        }

        habit.name = binding.nameInput.text.trim().toString()
        habit.description = binding.notesInput.text.trim().toString()
        habit.category = binding.categoryInput.text.trim().toString()
        habit.color = color
        if (reminderHour >= 0) {
            habit.reminder = Reminder(reminderHour, reminderMin, reminderDays)
        } else {
            habit.reminder = null
        }

        // A new habit with several repetitions per day is a measurable habit with steps of one
        val counted = habitId < 0 && habitType == HabitType.YES_NO && timesPerDay > 1 && fixedWeekdays == 0 && freqDen == 1
        if (counted) habitType = HabitType.NUMERICAL

        habit.frequency = Frequency(freqNum, freqDen, freqUnit)
        habit.calendarPeriod = calendarPeriod && habit.frequency.hasCalendarChoice
        habit.recordOnly = recordOnly && habitType == HabitType.NUMERICAL && !isNegative
        habit.countDays = countDays && !habit.recordOnly && habitType == HabitType.NUMERICAL && freqDen > 1 && fixedWeekdays == 0
        habit.streakUnit = streakUnit
        // A change of the fixed weekdays only counts from today on, a new habit has them from the start
        val dueSince = if (habitId >= 0) getToday() else LocalDate(0)
        habit.dueDays = habit.dueDays.changedFrom(dueSince, if (!isNegative) fixedWeekdays else 0)
        if (counted) {
            habit.targetValue = timesPerDay.toDouble()
            habit.targetType = NumericalHabitType.AT_LEAST
            habit.unit = ""
            habit.unitKind = UnitKind.OWN
            habit.stepSize = 1.0
        } else if (habitType == HabitType.TIME_OF_DAY) {
            // A time is judged per day against hours and minutes; there is no unit or step
            habit.unitKind = UnitKind.OWN
            habit.unit = ""
            habit.stepSize = 1.0
            habit.targetValue = durationTarget()
            habit.targetType = targetType
            habit.recordOnly = false
        } else if (habitType == HabitType.NUMERICAL) {
            habit.unitKind = unitKind
            if (!habit.recordOnly) habit.targetValue = if (unitKind == UnitKind.DURATION) durationTarget() else binding.targetInput.text.toString().toDouble()
            if (!habit.recordOnly) habit.targetType = targetType
            habit.unit = if (unitKind == UnitKind.DURATION) "" else binding.unitInput.text.trim().toString()
            habit.stepSize = binding.stepInput.text.toString().toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
        }
        habit.type = habitType
        habit.negativeSince = if (isNegative) negativeSince ?: initialNegativeSince(original) else null
        if (habitId < 0) habit.createdOn = getToday()

        val command = if (habitId >= 0) {
            EditHabitCommand(
                component.habitList,
                habitId,
                habit
            )
        } else {
            CreateHabitCommand(
                component.modelFactory,
                component.habitList,
                habit
            )
        }
        component.commandRunner.run(command)
        setResult(RESULT_OK)
        finish()
    }

    /** Avoided habits count as done from the day of the oldest entry, or today if there is none. */
    private fun initialNegativeSince(original: Habit?): LocalDate {
        val today = getToday()
        val oldest = original?.originalEntries?.getKnown()?.lastOrNull()?.date
        return if (oldest != null && oldest.isOlderThan(today)) oldest else today
    }

    /** Wording and options for habits the user wants to quit. */
    private fun applyQuitTexts() {
        if (habitId < 0) binding.headerTitle.text = getString(R.string.quit_habit)
        if (habitType == HabitType.YES_NO) {
            binding.nameInput.hint = getString(R.string.quit_short_example)
        } else {
            binding.nameInput.hint = getString(R.string.quit_measurable_short_example)
            binding.unitInput.hint = getString(R.string.quit_units_example)
            binding.targetLabel.text = getString(R.string.quit_target)
            binding.numericalFrequencyLabel.text = getString(R.string.quit_period)
            binding.targetInput.hint = getString(R.string.quit_target_example)
            // A limit is always "at most"
            targetType = NumericalHabitType.AT_MOST
            binding.targetTypeOuterBox.visibility = View.GONE
        }
    }

    /** Without a target there is no target, no period and no streak to set (see #166). */
    private fun updateRecordOnlyVisibility() {
        if (habitType != HabitType.NUMERICAL) return
        val hidden = recordOnly
        val visibility = if (hidden) View.GONE else View.VISIBLE
        binding.targetOuterBox.visibility = visibility
        binding.streakUnitOuterBox.visibility = visibility
        if (hidden) {
            binding.targetTypeOuterBox.visibility = View.GONE
        } else if (targetType == NumericalHabitType.AT_MOST && !isNegative) {
            binding.targetTypeOuterBox.visibility = View.VISIBLE
        }
    }

    private fun updateFrequencyVisibility() {
        val hidden = habitType != HabitType.YES_NO || isNegative
        binding.frequencyOuterBox.visibility = if (hidden) View.GONE else View.VISIBLE
    }

    private fun validate(): Boolean {
        var isValid = true
        if (binding.nameInput.text.isEmpty()) {
            binding.nameInput.error = getFormattedValidationError(R.string.validation_cannot_be_blank)
            isValid = false
        }
        if (habitType != HabitType.YES_NO) {
            val targetMissing = if (unitKind == UnitKind.DURATION) {
                binding.targetHours.text.isEmpty() && binding.targetMinutes.text.isEmpty()
            } else {
                binding.targetInput.text.isEmpty()
            }
            if (!recordOnly && targetMissing) {
                (if (habitType == HabitType.TIME_OF_DAY) binding.targetTimePicker else if (unitKind == UnitKind.DURATION) binding.targetHours else binding.targetInput).error = getString(R.string.validation_cannot_be_blank)
                isValid = false
            }
        }
        return isValid
    }

    private fun populateReminder() {
        if (reminderHour < 0) {
            binding.reminderTimePicker.text = getString(R.string.reminder_off)
            binding.reminderDaysBox.visibility = View.GONE
        } else {
            val time = formatTime(this, reminderHour, reminderMin)
            binding.reminderTimePicker.text = time
            binding.reminderDaysBox.visibility = View.VISIBLE
            binding.reminderDatePicker.text = reminderDays.toFormattedString(this)
        }
    }

    @SuppressLint("StringFormatMatches")
    private fun defaultStreakUnit() = StreakUnit.defaultFor(if (fixedWeekdays != 0) Frequency.DAILY else Frequency(freqNum, freqDen, freqUnit))

    private fun streakUnitLabel(unit: StreakUnit): String =
        if (unit == defaultStreakUnit()) {
            getString(R.string.streak_unit_default, getString(unit.nameRes))
        } else {
            getString(unit.nameRes)
        }

    private fun populateStreakUnit() {
        binding.streakUnitPicker.text = streakUnitLabel(streakUnit ?: defaultStreakUnit())
    }

    private fun populateFrequency() {
        populateFrequencyLabel()
        populateStreakUnit()
        val fixedText = fixedWeekdays.takeIf { it != 0 && !isNegative }?.let { DueDays.toWeekdayList(it).toFormattedString(this) }
        val timesText = if (timesPerDay > 1 && freqDen == 1) getString(R.string.x_times_per_day, timesPerDay) else null
        binding.booleanFrequencyPicker.text = fixedText ?: timesText ?: formatFrequency(freqNum, freqDen, resources, calendarPeriod, freqUnit)
        binding.numericalFrequencyPicker.text = fixedText
            ?: nPeriodsText()
            ?: daysText()
            ?: periodText(freqDen) ?: "$freqNum/$freqDen"
    }

    /** Day, week, month or year period of a measurable habit; "per ..." wording for limits. */
    private fun periodText(den: Int): String? = when (den) {
        1 -> getString(if (isNegative) R.string.quit_per_day else R.string.every_day)
        7 -> getString(
            when {
                isNegative -> if (calendarPeriod) R.string.quit_per_calendar_week else R.string.quit_per_rolling_week
                else -> if (calendarPeriod) R.string.every_calendar_week else R.string.every_rolling_week
            }
        )
        30 -> getString(
            when {
                isNegative -> if (calendarPeriod) R.string.quit_per_calendar_month else R.string.quit_per_rolling_month
                else -> if (calendarPeriod) R.string.every_calendar_month else R.string.every_rolling_month
            }
        )
        Frequency.YEAR_DAYS -> getString(
            when {
                isNegative -> if (calendarPeriod) R.string.quit_per_calendar_year else R.string.quit_per_rolling_year
                else -> if (calendarPeriod) R.string.every_calendar_year else R.string.every_rolling_year
            }
        )
        else -> null
    }

    /** Measurable habit with a period of several units or of other days than a week, month or year (see #163). */
    private fun nPeriodsText(): String? {
        val frequency = Frequency(freqNum, freqDen, freqUnit)
        if (frequency.unit == null || freqDen <= 1) return null
        return formatNPeriods(freqNum, frequency, resources, calendarPeriod, countDays)
    }

    /** "3 days per rolling week" for a measurable habit that counts the days that reach its target (see #81). */
    private fun daysText(): String? {
        if (!countDays || freqDen <= 1) return null
        val res = when {
            freqDen == 7 -> if (calendarPeriod) R.string.days_per_calendar_week else R.string.days_per_rolling_week
            freqDen == Frequency.YEAR_DAYS -> if (calendarPeriod) R.string.days_per_calendar_year else R.string.days_per_rolling_year
            freqDen >= 30 -> if (calendarPeriod) R.string.days_per_calendar_month else R.string.days_per_rolling_month
            else -> return null
        }
        return "$freqNum ${getString(res)}"
    }

    private fun populateFrequencyLabel() {
        binding.numericalFrequencyLabel.text = getString(
            when {
                countDays -> R.string.count_days_frequency
                isNegative -> R.string.quit_period
                else -> R.string.frequency
            }
        )
    }

    /** Shows the target time of a time-of-day habit, or asks for it while it is not set yet (see #165). */
    private fun populateTargetTime() {
        val hours = binding.targetHours.text.toString().toIntOrNull()
        val minutes = binding.targetMinutes.text.toString().toIntOrNull()
        binding.targetTimePicker.text = if (hours == null && minutes == null) {
            getString(R.string.time_of_day_pick)
        } else {
            formatTime(this, hours ?: 0, minutes ?: 0)
        }
    }

    /** Target of a duration habit in minutes, from the hours and minutes fields. */
    private fun durationTarget(): Double {
        val hours = binding.targetHours.text.toString().toIntOrNull() ?: 0
        val minutes = binding.targetMinutes.text.toString().toIntOrNull() ?: 0
        return hours * 60.0 + minutes
    }

    /** Shows the fields that fit the unit type: free text unit and number, or hours and minutes (see #167). */
    private fun updateUnitKind() {
        if (habitType == HabitType.TIME_OF_DAY) {
            binding.unitKindOuterBox.visibility = View.GONE
            binding.unitOuterBox.visibility = View.GONE
            binding.targetInput.visibility = View.GONE
            binding.targetDurationBox.visibility = View.GONE
            binding.targetTimePicker.visibility = View.VISIBLE
            return
        }
        if (habitType != HabitType.NUMERICAL) {
            binding.unitKindOuterBox.visibility = View.GONE
            return
        }
        val duration = unitKind == UnitKind.DURATION
        binding.unitKindPicker.text = getString(if (duration) R.string.unit_kind_duration else R.string.unit_kind_own)
        binding.unitOuterBox.visibility = if (duration) View.GONE else View.VISIBLE
        binding.targetInput.visibility = if (duration) View.GONE else View.VISIBLE
        binding.targetDurationBox.visibility = if (duration) View.VISIBLE else View.GONE
        binding.stepLabel.text = getString(if (duration) R.string.step_size_minutes else R.string.step_size)
    }

    private fun populateTargetType() {
        binding.targetTypePicker.text = when (targetType) {
            NumericalHabitType.AT_MOST -> getString(if (habitType == HabitType.TIME_OF_DAY) R.string.time_at_latest else R.string.target_type_at_most)
            else -> getString(if (habitType == HabitType.TIME_OF_DAY) R.string.time_at_earliest else R.string.target_type_at_least)
        }
    }

    /** "Build · Measurable": the direction and the kind of the habit, as a pill under the title. */
    private fun updatePill() {
        val direction = getString(if (isNegative) R.string.editor_direction_quit else R.string.editor_direction_build)
        val kind = getString(
            when (habitType) {
                HabitType.NUMERICAL -> R.string.measurable
                HabitType.TIME_OF_DAY -> R.string.time_of_day_kind
                HabitType.YES_NO -> R.string.yes_or_no
            }
        )
        binding.headerPill.text = getString(R.string.editor_kind_pill, direction, kind)
    }

    private fun themeColor(attr: Int): Int {
        val value = TypedValue()
        theme.resolveAttribute(attr, value, true)
        return value.data
    }

    /**
     * The habit color drives the accents: the fill of the save button and the color dot, the tint of the pill and
     * the text of the pill. Text on them is black or white and the accent text always reaches a contrast of
     * 4.5:1 (see [HabitColorScheme]). The meaning of a control never depends on the color.
     */
    private fun updateColors() {
        androidColor = themeSwitcher.currentTheme.color(color).toInt()
        val background = themeColor(R.attr.editorBackground)
        val scheme = HabitColorScheme.of(androidColor, themeColor(R.attr.editorCard), themeSwitcher.isNightMode)
        val opaque = 0xFF000000.toInt()
        binding.colorButton.backgroundTintList = ColorStateList.valueOf(androidColor)
        binding.buttonSave.backgroundTintList = ColorStateList.valueOf(opaque or scheme.main)
        binding.buttonSave.setTextColor(opaque or scheme.onMain)
        binding.headerPill.backgroundTintList = ColorStateList.valueOf(opaque or scheme.soft)
        binding.headerPill.setTextColor(opaque or scheme.ink)
        window.statusBarColor = background
        WindowCompat.getInsetsController(window, binding.root).isAppearanceLightStatusBars = !themeSwitcher.isNightMode
    }

    private fun getFormattedValidationError(@StringRes resId: Int): Spanned {
        val html = "<font color=#FFFFFF>${getString(resId)}</font>"
        return Html.fromHtml(html)
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        with(state) {
            putLong("habitId", habitId)
            putInt("habitType", habitType.value)
            putInt("paletteColor", color.paletteIndex)
            putInt("androidColor", androidColor)
            putInt("freqNum", freqNum)
            putInt("freqDen", freqDen)
            putInt("freqUnit", freqUnit?.id ?: -1)
            putBoolean("calendarPeriod", calendarPeriod)
            putBoolean("countDays", countDays)
            putBoolean("recordOnly", recordOnly)
            putInt("unitKind", unitKind.id)
            putInt("streakUnit", streakUnit?.id ?: StreakUnit.AUTO_ID)
            putInt("fixedWeekdays", fixedWeekdays)
            putInt("timesPerDay", timesPerDay)
            putInt("reminderHour", reminderHour)
            putInt("reminderMin", reminderMin)
            putInt("reminderDays", reminderDays.toInteger())
            putBoolean("isNegative", isNegative)
        }
    }
}
