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
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Html
import android.text.InputFilter
import android.text.InputType
import android.text.Spanned
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import com.android.datetimepicker.time.RadialPickerLayout
import com.android.datetimepicker.time.TimePickerDialog
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialogFactory
import org.isoron.uhabits.activities.common.dialogs.DurationPickerDialog
import org.isoron.uhabits.activities.common.dialogs.WeekdayPickerDialog
import org.isoron.uhabits.activities.common.dialogs.withNewCategoryRow
import org.isoron.uhabits.activities.common.views.nameRes
import org.isoron.uhabits.activities.settings.SettingsActivity
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.models.CheatDayLevel
import org.isoron.uhabits.core.models.CheatDayOverrides
import org.isoron.uhabits.core.models.CustomCheatDays
import org.isoron.uhabits.core.models.DueDays
import org.isoron.uhabits.core.models.DurationFormat
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.HealthConnectDataType
import org.isoron.uhabits.core.models.IntervalMode
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.PeriodUnit
import org.isoron.uhabits.core.models.Reminder
import org.isoron.uhabits.core.models.ScheduleChoice
import org.isoron.uhabits.core.models.ScheduleDescription
import org.isoron.uhabits.core.models.ScheduleOption
import org.isoron.uhabits.core.models.ScheduleOptions
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.models.UnitKind
import org.isoron.uhabits.core.models.WeekdayList
import org.isoron.uhabits.core.models.asCustom
import org.isoron.uhabits.core.models.timeOfDayForStorage
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.JointGroups
import org.isoron.uhabits.core.sharing.SharingServers
import org.isoron.uhabits.core.ui.HabitColorScheme
import org.isoron.uhabits.databinding.ActivityEditHabitBinding
import org.isoron.uhabits.healthconnect.HealthConnectAvailability
import org.isoron.uhabits.healthconnect.HealthConnectSyncWork
import org.isoron.uhabits.healthconnect.backgroundReadPermissions
import org.isoron.uhabits.healthconnect.healthConnectAvailability
import org.isoron.uhabits.healthconnect.nameRes
import org.isoron.uhabits.healthconnect.rationaleName
import org.isoron.uhabits.healthconnect.readPermission
import org.isoron.uhabits.healthconnect.sourceLabel
import org.isoron.uhabits.sharing.ShareSyncWork
import org.isoron.uhabits.sharing.connectJointHabits
import org.isoron.uhabits.sharing.friendName
import org.isoron.uhabits.sharing.joinNames
import org.isoron.uhabits.sharing.scheduleFriendsSync
import org.isoron.uhabits.utils.InterfaceUtils
import org.isoron.uhabits.utils.applyBottomInset
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.applyToolbarInsets
import org.isoron.uhabits.utils.dismissCurrentAndShow
import org.isoron.uhabits.utils.formatTime
import org.isoron.uhabits.utils.is24HourTimeFormat
import org.isoron.uhabits.utils.requestFocusWithKeyboard
import org.isoron.uhabits.utils.tintUnderline
import org.isoron.uhabits.utils.toFormattedString
import org.isoron.uhabits.utils.toText
import kotlin.math.roundToInt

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

    /** How the frequency is read: the usual "x times in n days", or "every n units" (see #164). Set in the frequency sheet (see #171). */
    var intervalMode = IntervalMode.NONE
    var countDays = false
    var recordOnly = false

    /** `null` = not chosen yet: a new measurable habit has to pick a unit kind explicitly (see #266). Editor only, never stored. */
    var unitKind: UnitKind? = null
    var streakUnit: StreakUnit? = null
    var streakDisplay = StreakDisplay.DEFAULT

    /** The cheat days of this habit as "x per y completed days"; null uses the global level until one is set (see #273, #303). */
    var cheatDays: CustomCheatDays? = null
    var fixedWeekdays = 0

    /** Target per weekday, Sunday first, null for a weekday that is not rated; null for the single target (see #157). */
    var weeklyPlanValues: List<Double?>? = null

    /**
     * Names of the chosen categories, the first one is the header the habit is listed under (see #197).
     * Categories that do not exist yet are only created when the habit is saved.
     */
    var categoryNames: List<String> = emptyList()

    /** Friendship ids of the friends a new habit is done together with (#443). */
    private var together = emptySet<String>()

    /** The edited habit is a joint habit already. */
    private var alreadyJoint = false

    var reminderHour = -1
    var reminderMin = -1
    var reminderDays: WeekdayList = WeekdayList.EVERY_DAY
    var targetType = NumericalHabitType.AT_LEAST

    /** A habit to build that was stored as "at most" keeps the target type picker, so it can still be switched (see #63). */
    private var legacyAtMost = false

    /** Target of a measurable habit in its own unit; it is set in the target sheet, with the schedule (see #309). */
    var targetText = ""

    /** Upper value of a range target, set next to the target in the target sheet (see #470, #523); blank for a plain target. */
    var upperText = ""

    /** A new measurable habit has no target preselected: the user has to choose one (see #309). Editor only, never stored. */
    var targetChosen = false
    var isNegative = false
    var negativeSince: LocalDate? = null
    var healthConnectDataType: HealthConnectDataType? = null

    private val requestHealthConnectPermission =
        registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
            val requested = pendingHealthConnectRequest ?: return@registerForActivityResult
            pendingHealthConnectRequest = null
            if (requested.readPermission() in granted) {
                healthConnectDataType = requested
                applyHealthConnectDefaults(requested)
            } else {
                Toast.makeText(this, R.string.health_connect_permission_denied, Toast.LENGTH_LONG).show()
            }
            updateHealthConnectSource()
        }

    /** The data type a permission request was just made for, until the result comes back. */
    private var pendingHealthConnectRequest: HealthConnectDataType? = null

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
        // Single-line fields: pasted line breaks become spaces
        listOf(binding.nameInput, binding.notesInput, binding.unitInput).forEach { input ->
            input.filters += InputFilter { source, _, _, _, _, _ ->
                if (source.any { it == LF || it == CR }) source.replace(LINE_BREAKS, " ") else null
            }
        }
        binding.toolbar.applyToolbarInsets()
        setContentView(binding.root)

        binding.headerTitle.text = getString(R.string.create_habit)
        if (intent.hasExtra("habitId")) {
            binding.headerTitle.text = getString(R.string.edit_habit)
            habitId = intent.getLongExtra("habitId", -1)
            val habit = component.habitList.getById(habitId)!!
            habitType = habit.type
            alreadyJoint = component.jointGroups.isJoint(habit)
            color = habit.color
            freqNum = habit.frequency.numerator
            freqDen = habit.frequency.denominator
            freqUnit = habit.frequency.unit
            calendarPeriod = habit.calendarPeriod
            intervalMode = habit.intervalMode
            countDays = habit.countDays
            recordOnly = habit.recordOnly
            unitKind = habit.unitKind
            streakUnit = habit.streakUnit
            streakDisplay = habit.streakDisplay
            cheatDays = habit.cheatDayOverrides.current.let { it as? CustomCheatDays ?: (it as? CheatDayLevel)?.asCustom() }
            fixedWeekdays = habit.dueDays.current ?: 0
            weeklyPlanValues = habit.weeklyPlan.current
            // A range is an at-least target with an upper value, shown in its own field (see #470)
            targetType = if (habit.targetType == NumericalHabitType.BETWEEN) NumericalHabitType.AT_LEAST else habit.targetType
            legacyAtMost = habitType == HabitType.NUMERICAL && !habit.isNegative && habit.targetType == NumericalHabitType.AT_MOST
            negativeSince = habit.negativeSince
            isNegative = habit.isNegative
            healthConnectDataType = habit.healthConnectDataType
            habit.reminder?.let {
                reminderHour = it.hour
                reminderMin = it.minute
                reminderDays = it.days
            }
            binding.nameInput.setText(habit.name.singleLine())
            binding.notesInput.setText(habit.description.singleLine())
            categoryNames = habit.categories.map { it.name }
            binding.unitInput.setText(habit.unit.singleLine())
            binding.stepInput.setText(habit.stepSize.toString())
            binding.progressionSwitch.isChecked = habit.trackProgression
            binding.privateBlurSwitch.isChecked = habit.privateBlur
            targetText = habit.targetValue.toString()
            targetChosen = true
            if (habit.targetType == NumericalHabitType.BETWEEN) upperText = habit.targetValueUpper.toString()
            val targetMinutes = habit.targetValue.roundToInt()
            binding.targetHours.setText((targetMinutes / 60).toString())
            binding.targetMinutes.setText((targetMinutes % 60).toString())
        } else {
            habitType = HabitType.fromInt(intent.getIntExtra("habitType", HabitType.YES_NO.value))
            isNegative = intent.getBooleanExtra("negative", false)
            // The "+" of a category header in the list starts with this category chosen (see #197)
            intent.getStringExtra("category")?.takeIf { it.isNotBlank() }?.let { categoryNames = listOf(it) }
            recordOnly = intent.getBooleanExtra("recordOnly", false) && habitType == HabitType.NUMERICAL
            if (isNegative && habitType == HabitType.NUMERICAL) targetType = NumericalHabitType.AT_MOST
            // Start with the color of the kind from the create menu; the user may change it (see #193)
            color = defaultColorOfKind(isNegative, recordOnly)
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
            intervalMode = IntervalMode.fromId(state.getInt("intervalMode"))
            countDays = state.getBoolean("countDays")
            recordOnly = state.getBoolean("recordOnly")
            unitKind = UnitKind.values().firstOrNull { it.id == state.getInt("unitKind", -1) }
            streakUnit = StreakUnit.fromId(state.getInt("streakUnit", StreakUnit.AUTO_ID))
            streakDisplay = StreakDisplay.fromId(state.getInt("streakDisplay", StreakDisplay.DEFAULT.id))
            cheatDays = CustomCheatDays.fromId(state.getInt("cheatDays", CheatDayOverrides.FOLLOW_GLOBAL_ID))
            fixedWeekdays = state.getInt("fixedWeekdays")
            weeklyPlanValues = state.getDoubleArray("weeklyPlan")?.map { if (it.isNaN()) null else it }
            reminderHour = state.getInt("reminderHour")
            reminderMin = state.getInt("reminderMin")
            reminderDays = WeekdayList(state.getInt("reminderDays"))
            isNegative = state.getBoolean("isNegative")
            healthConnectDataType = HealthConnectDataType.fromId(state.getString("healthConnectDataType"))
            categoryNames = state.getStringArray("categoryNames")?.toList() ?: categoryNames
            targetText = state.getString("targetText", targetText)
            upperText = state.getString("upperText", upperText)
            targetChosen = state.getBoolean("targetChosen", targetChosen)
            together = state.getStringArray("together").orEmpty().toSet()
        }
        populateCategories()

        // Notes, category and streak settings sit in a collapsed group; it opens by itself if one of them is set (see #172)
        // The notes field is only offered for an existing habit, not while creating one (see #498)
        binding.notesRow.visibility = if (habitId >= 0) View.VISIBLE else View.GONE
        binding.moreHeader.setOnClickListener { setMoreExpanded(!moreExpanded) }
        setMoreExpanded(
            state?.getBoolean("moreExpanded")
                ?: (!binding.notesInput.text.isNullOrBlank() || categoryNames.isNotEmpty() || streakUnit != null || streakDisplay != StreakDisplay.DEFAULT || cheatDays != null)
        )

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
                binding.progressionOuterBox.visibility = View.GONE
                binding.targetOuterBox.visibility = View.GONE
                binding.targetTypeOuterBox.visibility = View.GONE
            }
            HabitType.NUMERICAL -> {
                binding.nameInput.hint = getString(R.string.measurable_short_example)
                // The target type follows from "build" (at least) or "quit" (at most), see #63.
                // Only legacy habits to build that are stored as "at most" still show the picker,
                // so they are not silently changed and can still be switched.
                // "At least" or "between" for habits to build; the picker is hidden for quit habits (see #63, #224)
            }
            HabitType.TIME_OF_DAY -> {
                binding.nameInput.hint = getString(R.string.time_of_day_short_example)
                binding.unitOuterBox.visibility = View.GONE
                binding.stepOuterBox.visibility = View.GONE
                binding.progressionOuterBox.visibility = View.GONE
                binding.targetLabel.text = getString(R.string.time_of_day_target)
            }
        }

        if (isNegative) applyQuitTexts()
        updateFrequencyVisibility()
        updateRecordOnlyVisibility()
        populateTargetTime()
        if (habitType == HabitType.TIME_OF_DAY && !component.preferences.isMidnightDelayEnabled) {
            // Without the extended day, a time after midnight belongs to the new day (see #173)
            binding.timeOfDayHint.visibility = View.VISIBLE
            binding.timeOfDayHint.setOnClickListener {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
        }
        binding.targetDurationPicker.setOnClickListener {
            val total = durationTarget().toInt()
            DurationPickerDialog.show(this, total) { picked ->
                binding.targetHours.setText((picked / 60).toString())
                binding.targetMinutes.setText((picked % 60).toString())
                binding.targetDurationPicker.error = null
                populateTargetTime()
            }
        }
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
                if (hours == null) 6 else hours % 24,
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
                populateTargetType()
                updateUnitKind()
                populateFrequency()
                dialog.dismiss()
            }
            builder.create().dismissCurrentAndShow()
        }
        updateHealthConnectSource()
        binding.healthConnectSourcePicker.setOnClickListener { showHealthConnectSourcePicker() }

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
        binding.frequencyOuterBox.setOnClickListener { showFrequencySheet() }
        // The unit is part of the text of the target row
        binding.unitInput.doAfterTextChanged { populateFrequency() }

        binding.categoryPicker.setOnClickListener { showCategoryPicker(categoryNames) }
        binding.showStreakPicker.setOnClickListener {
            // No "follow list setting" row: the list setting is preselected, Reset goes back to following it
            val options = listOf(StreakDisplay.STREAK, StreakDisplay.SCORE, StreakDisplay.NONE)
            val checked = options.indexOf(if (streakDisplay == StreakDisplay.DEFAULT) listStreakDisplay() else streakDisplay)
            AlertDialog.Builder(this)
                .setTitle(R.string.show_streak)
                .setSingleChoiceItems(options.map { streakDisplayLabel(it) }.toTypedArray(), checked) { dialog, which ->
                    streakDisplay = options[which]
                    populateShowStreak()
                    dialog.dismiss()
                }
                .setNeutralButton(R.string.show_streak_reset) { _, _ ->
                    streakDisplay = StreakDisplay.DEFAULT
                    populateShowStreak()
                }
                .create()
                .dismissCurrentAndShow()
        }
        binding.cheatDaysPicker.setOnClickListener { showCheatDaysDialog() }
        binding.togetherPicker.setOnClickListener { showTogetherPicker() }
        updateTogether()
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
            val options = mutableListOf(NumericalHabitType.AT_LEAST)
            // "At most" stays for time-of-day habits and for habits that were stored that way. A range is no
            // choice here: it is an optional upper value of the target (see #470).
            if (timeOfDay || targetType == NumericalHabitType.AT_MOST) options.add(NumericalHabitType.AT_MOST)
            for (option in options) {
                arrayAdapter.add(
                    getString(
                        when (option) {
                            NumericalHabitType.AT_LEAST -> if (timeOfDay) R.string.time_at_earliest else R.string.target_type_at_least
                            NumericalHabitType.AT_MOST -> if (timeOfDay) R.string.time_at_latest else R.string.target_type_at_most
                            NumericalHabitType.BETWEEN -> R.string.target_type_at_least
                        }
                    )
                )
            }
            builder.setAdapter(arrayAdapter) { dialog, which ->
                targetType = options[which]
                populateTargetType()
                dialog.dismiss()
            }
            val dialog = builder.create()
            dialog.dismissCurrentAndShow()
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
            if (validate()) confirmUncheckedThenSave()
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

        habit.name = binding.nameInput.text.toString().singleLine()
        habit.description = binding.notesInput.text.toString().singleLine()
        habit.categories = categoryNames.mapNotNull { component.habitList.categories.getOrCreate(it) }.distinct()
        habit.color = color
        if (reminderHour >= 0) {
            habit.reminder = Reminder(reminderHour, reminderMin, reminderDays)
        } else {
            habit.reminder = null
        }

        habit.frequency = Frequency(freqNum, freqDen, freqUnit)
        habit.calendarPeriod = calendarPeriod && habit.frequency.hasCalendarChoice
        // The frequency sheet keeps the interval mode together with the frequency (see #171)
        habit.intervalMode = intervalMode
        habit.recordOnly = recordOnly && habitType == HabitType.NUMERICAL && !isNegative
        habit.countDays = countDays && !habit.recordOnly && habitType == HabitType.NUMERICAL && freqDen > 1 && fixedWeekdays == 0
        habit.streakUnit = streakUnit
        habit.streakDisplay = streakDisplay
        // A new cheat day level only counts from today on, a new habit has it from the start (see #228)
        if (cheatDays != habit.cheatDayOverrides.current) {
            habit.cheatDayOverrides = habit.cheatDayOverrides.changedFrom(if (habitId >= 0) getToday() else LocalDate(0), cheatDays)
        }
        // A change of the fixed weekdays only counts from today on, a new habit has them from the start
        val dueSince = if (habitId >= 0) getToday() else LocalDate(0)
        habit.dueDays = habit.dueDays.changedFrom(dueSince, if (!isNegative) fixedWeekdays else 0)
        habit.weeklyPlan = habit.weeklyPlan.changedFrom(dueSince, weeklyPlanValues.takeIf { habitType != HabitType.YES_NO && !habit.recordOnly })
        if (habitType == HabitType.TIME_OF_DAY) {
            // A time is judged per day against hours and minutes; there is no unit or step
            habit.unitKind = UnitKind.OWN
            habit.unit = ""
            habit.stepSize = 1.0
            habit.targetValue = timeOfDayForStorage(durationTarget().toInt(), component.preferences.midnightDelayHours).toDouble()
            habit.targetType = targetType
            habit.recordOnly = false
            habit.healthConnectDataType = null
        } else if (habitType == HabitType.NUMERICAL) {
            habit.unitKind = unitKind ?: UnitKind.OWN
            if (!habit.recordOnly) habit.targetValue = if (unitKind == UnitKind.DURATION) durationTarget() else targetText.toDoubleOrNull() ?: weeklyPlanValues?.firstNotNullOfOrNull { it } ?: 0.0
            // A filled-in upper value makes the target a range; without one it stays one-sided (see #470)
            val upper = rangeUpper()
            if (!habit.recordOnly) habit.targetType = if (upper != null) NumericalHabitType.BETWEEN else targetType
            habit.targetValueUpper = upper ?: 0.0
            habit.unit = if (unitKind == UnitKind.DURATION) "" else binding.unitInput.text.toString().singleLine()
            habit.stepSize = binding.stepInput.text.toString().toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
            habit.healthConnectDataType = healthConnectDataType
        } else {
            habit.healthConnectDataType = null
        }
        habit.type = habitType
        habit.trackProgression = habitType == HabitType.NUMERICAL && binding.progressionSwitch.isChecked
        habit.privateBlur = binding.privateBlurSwitch.isChecked
        habit.negativeSince = if (isNegative) negativeSince ?: initialNegativeSince(original) else null
        if (habitId < 0) {
            habit.createdOn = getToday()
            habit.listId = component.preferences.selectedListId
        }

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
        val friends = chosenFriends()
        if (friends.isEmpty() || habit.recordOnly) {
            component.commandRunner.run(command)
        } else {
            createJointHabit(applicationContext as HabitsApplication, command, habit, friends)
        }
        // Backfills right away instead of waiting for the next periodic run (see #235).
        if (habit.healthConnectDataType != null && habit.healthConnectDataType != original?.healthConnectDataType) {
            HealthConnectSyncWork.schedulePeriodicSync(this)
            HealthConnectSyncWork.syncNow(this)
        }
        setResult(RESULT_OK)
        finish()
    }

    /** The friends a new habit can be done with: on the sharing server of the settings. */
    private fun togetherCandidates(): List<FriendPin> {
        if (habitId >= 0 || recordOnly) return emptyList()
        val component = (application as HabitsApplication).component
        val server = SharingServers.normalize(component.preferences.sharingServerUrl, BuildConfig.DEBUG)
            ?: return emptyList()
        return component.jointGroups.candidates(server).sortedBy { friendName(it).lowercase() }
    }

    private fun chosenFriends(): List<FriendPin> = togetherCandidates().filter { it.friendshipId in together }

    private fun isJoint() = alreadyJoint || chosenFriends().isNotEmpty()

    private fun updateTogether() {
        val candidates = togetherCandidates()
        binding.togetherOuterBox.visibility = if (candidates.isEmpty()) View.GONE else View.VISIBLE
        val names = chosenFriends().map { friendName(it) }
        binding.togetherPicker.text = if (names.isEmpty()) getString(R.string.joint_together_none) else joinNames(names)
        populateCheatDays()
    }

    private fun showTogetherPicker() {
        val candidates = togetherCandidates()
        val picked = chosenFriends().mapNotNull { it.friendshipId }.toMutableSet()
        val checked = BooleanArray(candidates.size) { candidates[it].friendshipId in picked }
        AlertDialog.Builder(this)
            .setTitle(R.string.joint_together_with)
            .setMultiChoiceItems(candidates.map { friendName(it) }.toTypedArray(), checked) { dialog, which, isChecked ->
                val id = candidates[which].friendshipId.orEmpty()
                if (!isChecked) {
                    picked.remove(id)
                } else if (picked.size < JointGroups.MAX_MEMBERS - 1) {
                    picked.add(id)
                } else {
                    checked[which] = false
                    (dialog as AlertDialog).listView.setItemChecked(which, false)
                    val message = getString(R.string.joint_max_members, JointGroups.MAX_MEMBERS)
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                }
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                together = picked
                updateTogether()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .dismissCurrentAndShow()
    }

    /** Sharing with a friend who was not checked needs an explicit yes first (section 3.8 of the spec). */
    private fun confirmUncheckedThenSave() {
        val unchecked = chosenFriends().filter { !it.verified }.map { friendName(it) }
        if (unchecked.isEmpty()) {
            save()
            return
        }
        val names = joinNames(unchecked)
        AlertDialog.Builder(this)
            .setTitle(
                if (unchecked.size == 1) {
                    getString(R.string.share_unchecked_title, names)
                } else {
                    getString(R.string.share_unchecked_many_title)
                }
            )
            .setMessage(getString(R.string.share_unchecked_message, names))
            .setPositiveButton(R.string.share_unchecked_confirm) { _, _ -> save() }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .dismissCurrentAndShow()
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
            // A limit is always "at most"
            targetType = NumericalHabitType.AT_MOST
            binding.targetTypeOuterBox.visibility = View.GONE
        }
    }

    /** Without a target there is no target, no period and no streak to set (see #166). */
    private fun isDurationHabit() = habitType == HabitType.TIME_OF_DAY || unitKind == UnitKind.DURATION

    private fun updateRecordOnlyVisibility() {
        populateFrequency()
        updateRequiredMarks()
        if (habitType != HabitType.NUMERICAL) return
        val hidden = recordOnly
        updateTargetBoxVisibility()
        updateStreakRows()
        // At least is the only choice for a habit to build (a range is an optional upper value, see #470);
        // only a habit stored as "at most" keeps the picker
        binding.targetTypeOuterBox.visibility = if (!hidden && !isNegative && legacyAtMost) View.VISIBLE else View.GONE
    }

    private fun updateFrequencyVisibility() {
        // A yes/no habit to quit is always daily: nothing to choose
        val hidden = habitType == HabitType.YES_NO && isNegative
        binding.frequencyOuterBox.visibility = if (hidden) View.GONE else View.VISIBLE
    }

    /** The rules of [validate], shared with the asterisks of the editor so the two cannot drift apart (see #270). */
    private fun isTargetRequired() = habitType != HabitType.YES_NO && !recordOnly

    /** Marks the required fields with an asterisk; for a screen reader the label says "required" instead. */
    private fun updateRequiredMarks() {
        markRequired(binding.nameLabel, true)
        markRequired(binding.unitKindLabel, habitType == HabitType.NUMERICAL)
        markRequired(binding.targetLabel, isTargetRequired())
    }

    private fun markRequired(label: TextView, required: Boolean) {
        val base = label.text.toString().removeSuffix(REQUIRED_MARK)
        label.text = if (required) base + REQUIRED_MARK else base
        label.contentDescription = if (required) getString(R.string.required_field, base) else null
    }

    private fun validate(): Boolean {
        var isValid = true
        if (binding.nameInput.text.isEmpty()) {
            binding.nameInput.error = getFormattedValidationError(R.string.validation_cannot_be_blank)
            isValid = false
        }
        if (habitType == HabitType.NUMERICAL && unitKind == null) {
            binding.unitKindPicker.error = getString(R.string.validation_cannot_be_blank)
            isValid = false
        }
        if (isTargetRequired()) {
            if (usesSheetTarget()) {
                // The target is chosen in the target sheet; a weekly plan has one per day instead (see #309)
                if (!targetChosen || (targetText.isBlank() && !usesWeeklyPlan())) {
                    binding.frequencyPicker.error = getString(R.string.validation_cannot_be_blank)
                    isValid = false
                }
            } else if (binding.targetHours.text.isEmpty() && binding.targetMinutes.text.isEmpty()) {
                (if (habitType == HabitType.TIME_OF_DAY) binding.targetTimePicker else binding.targetDurationPicker).error = getString(R.string.validation_cannot_be_blank)
                isValid = false
            }
        }
        // The upper value is optional; when it is filled in, it has to be a number that is not below the target
        if (rangeAllowed() && upperText.isNotBlank()) {
            val lower = targetText.toDoubleOrNull()
            val upper = rangeUpper()
            if (upper == null) {
                binding.frequencyPicker.error = getString(R.string.validation_cannot_be_blank)
                isValid = false
            } else if (lower != null && upper < lower) {
                binding.frequencyPicker.error = getString(R.string.validation_upper_below_lower)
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

    private var moreExpanded = false

    private fun setMoreExpanded(expanded: Boolean) {
        moreExpanded = expanded
        binding.moreContent.visibility = if (expanded) View.VISIBLE else View.GONE
        binding.moreHeader.setCompoundDrawablesRelativeWithIntrinsicBounds(
            0,
            0,
            if (expanded) R.drawable.ic_editor_chevron_up else R.drawable.ic_editor_chevron_down,
            0
        )
        ViewCompat.setStateDescription(
            binding.moreHeader,
            getString(if (expanded) R.string.more_expanded else R.string.more_collapsed)
        )
    }

    private fun populateCategories() {
        binding.categoryPicker.text = if (categoryNames.isEmpty()) getString(R.string.category_none) else categoryNames.joinToString(", ")
    }

    /** Existing categories of the list, plus chosen ones that are not saved yet. */
    private fun selectableCategories(chosen: List<String>): List<String> {
        val existing = (application as HabitsApplication).component.habitList.categories.getAll().map { it.name }
        return existing + chosen.filter { name -> existing.none { it.equals(name, ignoreCase = true) } }
    }

    /** Multi-select of the existing categories with a "New category" row below them (see #197, #461). */
    private fun showCategoryPicker(chosen: List<String>) {
        val names = selectableCategories(chosen)
        val picked = chosen.toMutableList()
        val checked = BooleanArray(names.size) { i -> picked.any { it.equals(names[i], ignoreCase = true) } }
        AlertDialog.Builder(this)
            .setTitle(R.string.category)
            .setMultiChoiceItems(names.toTypedArray(), checked) { _, which, isChecked ->
                val name = names[which]
                if (isChecked) {
                    picked.add(name)
                } else {
                    picked.removeAll { it.equals(name, ignoreCase = true) }
                }
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                categoryNames = picked
                populateCategories()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .withNewCategoryRow(names.size) { showNewCategoryPrompt(picked) }
            .dismissCurrentAndShow()
    }

    /** Asks for the name of a new category and returns to the multi-select with it chosen. */
    private fun showNewCategoryPrompt(chosen: List<String>) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE
            tintUnderline(androidColor)
        }
        val pad = InterfaceUtils.dpToPixels(this, 24f).toInt()
        val content = FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.category_new)
            .setView(content)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val typed = input.text.trim().toString()
                // An existing name (in any spelling) is chosen instead of creating a twin
                val name = selectableCategories(chosen).firstOrNull { it.equals(typed, ignoreCase = true) } ?: typed
                val result = if (name.isEmpty() || chosen.any { it.equals(name, ignoreCase = true) }) chosen else chosen + name
                showCategoryPicker(result)
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> showCategoryPicker(chosen) }
            .create()
            .also { dialog ->
                input.setOnEditorActionListener { _, actionId, _ ->
                    if (actionId == EditorInfo.IME_ACTION_DONE) {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
                        true
                    } else {
                        false
                    }
                }
                dialog.dismissCurrentAndShow()
                input.requestFocusWithKeyboard()
            }
    }

    /** The streak unit only matters with a streak; a habit that only records values has none (see #166, #227). */
    private fun updateStreakRows() {
        val noStreak = habitType == HabitType.NUMERICAL && recordOnly
        binding.showStreakOuterBox.visibility = if (noStreak) View.GONE else View.VISIBLE
        binding.streakUnitOuterBox.visibility = if (noStreak || !streakDisplay.hasStreak) View.GONE else View.VISIBLE
        binding.cheatDaysOuterBox.visibility = if (noStreak || !streakDisplay.hasStreak) View.GONE else View.VISIBLE
    }

    private fun populateShowStreak() {
        binding.showStreakPicker.text = streakDisplayLabel(streakDisplay)
        updateStreakRows()
    }

    private fun listStreakDisplay(): StreakDisplay =
        if ((application as HabitsApplication).component.preferences.isStreakFlameEnabled) StreakDisplay.STREAK else StreakDisplay.SCORE

    private fun streakDisplayLabel(display: StreakDisplay): String = when (display) {
        StreakDisplay.DEFAULT -> {
            val global = (application as HabitsApplication).component.preferences.isStreakFlameEnabled
            getString(R.string.show_streak_default, getString(if (global) R.string.show_streak_streak else R.string.show_streak_score))
        }
        StreakDisplay.STREAK -> getString(R.string.show_streak_streak)
        StreakDisplay.SCORE -> getString(R.string.show_streak_score)
        StreakDisplay.NONE -> getString(R.string.show_streak_none)
    }

    /** What the picker shows: the rule of the habit, or the name of the global level while it has none of its own. */
    private fun cheatDaysLabel(): String {
        // A joint habit always has a rule of its own: it starts with the global one.
        val rule = cheatDays
            ?: (application as HabitsApplication).component.preferences.cheatDayLevel.asCustom().takeIf { isJoint() }
        if (rule != null) return getString(R.string.cheat_days_per_completed, rule.count, rule.perDays)
        return getString((application as HabitsApplication).component.preferences.cheatDayLevel.nameRes)
    }

    private fun populateCheatDays() {
        binding.cheatDaysPicker.text = cheatDaysLabel()
    }

    /**
     * "x cheat days per y completed days" for this habit, in a sheet like the frequency sheet (see #273, #303).
     * Applying takes the entered rate, cancelling changes nothing.
     */
    private fun showCheatDaysDialog() {
        val start = cheatDays ?: (application as HabitsApplication).component.preferences.cheatDayLevel.asCustom()
        // A joint habit cannot follow the global setting.
        val reset: (() -> Unit)? = if (cheatDays == null || isJoint()) {
            null
        } else {
            {
                cheatDays = null
                populateCheatDays()
            }
        }
        CheatDaysSheet(this, start, androidColor, {
            cheatDays = it
            populateCheatDays()
        }, reset).show()
    }

    private fun populateStreakUnit() {
        binding.streakUnitPicker.text = streakUnitLabel(streakUnit ?: defaultStreakUnit())
    }

    private fun populateFrequency() {
        populateFrequencyLabel()
        populateStreakUnit()
        populateShowStreak()
        populateCheatDays()
        binding.frequencyPicker.text = scheduleText()
    }

    /** The schedule as set so far, in the words used everywhere else (see #168). */
    private fun scheduleText(): String {
        if (usesSheetTarget() && !recordOnly && !targetChosen) return getString(R.string.target_choose)
        val schedule = scheduleTextWithoutTarget()
        // The target is part of the row: "5 km · Every day"; the upper bound of a range follows the target (see #523)
        val target = targetText.trim().let { lower -> rangeUpper()?.let { "$lower–${upperText.trim()}" } ?: lower }
        if (!usesSheetTarget() || recordOnly || target.isEmpty() || usesWeeklyPlan()) return schedule
        return "${listOf(target, binding.unitInput.text.toString().trim()).filter { it.isNotEmpty() }.joinToString(" ")} · $schedule"
    }

    private fun scheduleTextWithoutTarget(): String {
        val fixed = fixedWeekdays.takeIf { it != 0 && !isNegative }
        val plan = weeklyPlanValues
        if (plan != null && usesWeeklyPlan()) return WeeklyPlanDialog.summary(plan, isDurationHabit(), habitType == HabitType.TIME_OF_DAY)
        return scheduleDescription().toText(resources, fixed?.let { DueDays.toWeekdayList(it).toFormattedString(this) })
    }

    private fun scheduleDescription() = ScheduleDescription.of(
        frequency = Frequency(freqNum, freqDen, freqUnit),
        calendarPeriod = calendarPeriod,
        countDays = countDays,
        intervalMode = intervalMode,
        hasFixedWeekdays = fixedWeekdays != 0 && !isNegative,
        isNumerical = habitType == HabitType.NUMERICAL,
        recordOnly = recordOnly,
        isNegative = isNegative
    )

    /** A weekly plan is the weekdays option without fixed weekdays (see #157, #171). */
    private fun usesWeeklyPlan() = weeklyPlanValues != null && fixedWeekdays == 0 && !recordOnly && habitType != HabitType.YES_NO

    /** The choice the frequency sheet starts with; a combination the kind does not offer starts at its default. */
    private fun currentChoice(): ScheduleChoice {
        if (usesWeeklyPlan()) return ScheduleChoice(ScheduleOption.WEEKDAYS, plan = true)
        return ScheduleChoice.of(scheduleDescription(), if (isNegative) 0 else fixedWeekdays)
            .takeIf { it.isAllowedFor(habitType, isNegative) }
            ?: ScheduleOptions.default(habitType, isNegative)
    }

    private fun showFrequencySheet() {
        val delay = (application as HabitsApplication).component.preferences.midnightDelayHours
        val isTime = habitType == HabitType.TIME_OF_DAY
        val fallback = when {
            isTime -> timeOfDayForStorage(durationTarget().toInt(), delay).toDouble()
            isDurationHabit() -> durationTarget()
            else -> targetText.toDoubleOrNull()
        }
        FrequencySheet(
            activity = this,
            type = habitType,
            quit = isNegative,
            initial = currentChoice(),
            plan = weeklyPlanValues,
            planFallback = fallback,
            asDuration = isDurationHabit(),
            isTimeOfDay = isTime,
            offersRecordOnly = habitId >= 0,
            midnightDelayHours = delay,
            accent = androidColor,
            // Duration and time-of-day targets keep their own fields in the editor
            target = targetText.takeIf { usesSheetTarget() },
            upper = upperText.takeIf { rangeAllowed() },
            targetLabel = if (isNegative) R.string.quit_target else R.string.target,
            targetUnit = binding.unitInput.text.toString().trim(),
            onResult = ::onScheduleChosen
        ).show()
    }

    private fun onScheduleChosen(choice: ScheduleChoice, plan: List<Double?>?, target: String?, upper: String?) {
        // One value, two places to edit it: the sheet hands back what the editor field shows (see #262)
        if (target != null) targetText = target
        if (upper != null) upperText = upper
        targetChosen = true
        binding.frequencyPicker.error = null
        applyChoice(choice, plan)
    }

    private fun applyChoice(choice: ScheduleChoice, plan: List<Double?>?) {
        val fields = choice.toFields()
        freqNum = fields.frequency.numerator
        freqDen = fields.frequency.denominator
        freqUnit = fields.frequency.unit
        calendarPeriod = fields.calendarPeriod
        countDays = fields.countDays
        intervalMode = fields.intervalMode
        fixedWeekdays = fields.fixedWeekdays
        recordOnly = fields.recordOnly
        weeklyPlanValues = plan
        updateRecordOnlyVisibility()
        updateTogether()
    }

    private fun populateFrequencyLabel() {
        // The row holds the target of a plain measurable habit and the "x per period" of the others (see #168, #309)
        binding.frequencyLabel.setText(
            when {
                usesSheetTarget() -> if (isNegative) R.string.quit_target else R.string.target
                habitType == HabitType.YES_NO -> R.string.target
                isNegative -> R.string.quit_period
                else -> R.string.frequency
            }
        )
        markRequired(binding.frequencyLabel, usesSheetTarget() && !recordOnly)
    }

    /** A measurable habit counted in its own unit sets the target in the target sheet, not in a field of the editor (see #309). */
    private fun usesSheetTarget() = habitType == HabitType.NUMERICAL && !isDurationHabit()

    private fun updateTargetBoxVisibility() {
        val hidden = habitType == HabitType.YES_NO || (habitType == HabitType.NUMERICAL && recordOnly) || usesSheetTarget()
        binding.targetOuterBox.visibility = if (hidden) View.GONE else View.VISIBLE
    }

    /** Shows the target time of a time-of-day habit, or asks for it while it is not set yet (see #165). */
    private fun populateTargetTime() {
        val hours = binding.targetHours.text.toString().toIntOrNull()
        val minutes = binding.targetMinutes.text.toString().toIntOrNull()
        binding.targetDurationPicker.text = if (hours == null && minutes == null) {
            getString(R.string.duration_set)
        } else {
            DurationFormat.format((hours ?: 0) * 60.0 + (minutes ?: 0))
        }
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
            binding.targetDurationBox.visibility = View.GONE
            binding.targetDurationPicker.visibility = View.GONE
            binding.targetTimePicker.visibility = View.VISIBLE
            return
        }
        if (habitType != HabitType.NUMERICAL) {
            binding.unitKindOuterBox.visibility = View.GONE
            return
        }
        val duration = unitKind == UnitKind.DURATION
        binding.unitKindPicker.text = getString(when (unitKind) { UnitKind.DURATION -> R.string.unit_kind_duration; UnitKind.OWN -> R.string.unit_kind_own; null -> R.string.unit_kind_choose })
        if (unitKind != null) binding.unitKindPicker.error = null
        binding.unitOuterBox.visibility = if (duration || unitKind == null) View.GONE else View.VISIBLE
        updateTargetBoxVisibility()
        binding.targetDurationPicker.visibility = if (duration) View.VISIBLE else View.GONE
        binding.stepLabel.text = getString(if (duration) R.string.step_size_minutes else R.string.step_size)
    }

    /** The "Source" row (see #236): only for measurable habits, like the unit and target above it. */
    private fun updateHealthConnectSource() {
        binding.healthConnectOuterBox.visibility = if (habitType == HabitType.NUMERICAL) View.VISIBLE else View.GONE
        binding.healthConnectSourcePicker.text = healthConnectDataType?.let { sourceLabelOf(it) } ?: getString(R.string.source_manual)
    }

    /**
     * Step 1 of the source choice (#529): where the values come from, "Manual input" or "Health
     * Connect". "Manual" (unlinking) always works, even if Health Connect itself is not
     * available right now: a habit linked earlier must stay switchable back without that being
     * blocked by Health Connect's current state. Health Connect leads on to step 2.
     */
    private fun showHealthConnectSourcePicker() {
        val labels = arrayOf(getString(R.string.source_manual), getString(R.string.source_health_connect))
        AlertDialog.Builder(this)
            .setAdapter(ArrayAdapter(this, android.R.layout.select_dialog_item, labels)) { dialog, which ->
                dialog.dismiss()
                if (which == 0) selectHealthConnectSource(null) else showHealthConnectDataPicker()
            }
            .create()
            .dismissCurrentAndShow()
    }

    /** Step 2 (#529): what exactly to import from Health Connect, one entry per [HealthConnectDataType]. */
    private fun showHealthConnectDataPicker() {
        val options = HealthConnectDataType.entries
        val labels = options.map { getString(it.nameRes()) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.source_health_connect)
            .setAdapter(ArrayAdapter(this, android.R.layout.select_dialog_item, labels)) { dialog, which ->
                selectHealthConnectSource(options[which])
                dialog.dismiss()
            }
            .create()
            .dismissCurrentAndShow()
    }

    /**
     * Unlinking (null) needs no permission and no availability check. Linking checks that Health
     * Connect itself is usable first; if it is, a short rationale is shown before the permission
     * is requested.
     */
    private fun selectHealthConnectSource(type: HealthConnectDataType?) {
        if (type == null) {
            healthConnectDataType = null
            updateHealthConnectSource()
            return
        }
        val availability = healthConnectAvailability(this)
        if (availability != HealthConnectAvailability.AVAILABLE) {
            AlertDialog.Builder(this)
                .setTitle(R.string.health_connect_unavailable_title)
                .setMessage(
                    if (availability == HealthConnectAvailability.NEEDS_UPDATE) {
                        R.string.health_connect_needs_update_message
                    } else {
                        R.string.health_connect_unavailable_message
                    }
                )
                .setPositiveButton(android.R.string.ok, null)
                .show()
            return
        }
        val explanation = type.rationaleName(this)
        AlertDialog.Builder(this)
            .setTitle(R.string.health_connect_permission_rationale_title)
            .setMessage(getString(R.string.health_connect_permission_rationale_message, explanation))
            .setPositiveButton(R.string.health_connect_permission_continue) { _, _ ->
                pendingHealthConnectRequest = type
                requestHealthConnectPermission.launch(
                    setOf(type.readPermission()) + backgroundReadPermissions(HealthConnectClient.getOrCreate(this))
                )
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Steps and sleep keep their own labels; every other type is "Health Connect – <name>". */
    private fun sourceLabelOf(type: HealthConnectDataType): String = when (type) {
        HealthConnectDataType.STEPS -> getString(R.string.source_health_connect_steps)
        HealthConnectDataType.SLEEP_DURATION -> getString(R.string.source_health_connect_sleep_duration)
        else -> type.sourceLabel(this)
    }

    /**
     * Linking a type fills in what it needs (see #527): durations are shown as h:mm (see #285);
     * every other type gets its unit and a fitting step size, but only while the unit is still
     * empty, so a unit or step size the user typed is never overwritten.
     */
    private fun applyHealthConnectDefaults(type: HealthConnectDataType) {
        if (type.isDuration) {
            if (unitKind != UnitKind.DURATION) {
                unitKind = UnitKind.DURATION
                populateTargetType()
                updateUnitKind()
                populateFrequency()
            }
            return
        }
        if (unitKind == null) {
            unitKind = UnitKind.OWN
            populateTargetType()
            updateUnitKind()
        }
        if (unitKind == UnitKind.OWN && binding.unitInput.text.toString().isBlank()) {
            binding.unitInput.setText(type.unit)
            binding.stepInput.setText(type.stepSize.toString())
            populateFrequency()
        }
    }

    private fun populateTargetType() {
        binding.targetTypePicker.text = when (targetType) {
            NumericalHabitType.AT_MOST -> getString(if (habitType == HabitType.TIME_OF_DAY) R.string.time_at_latest else R.string.target_type_at_most)
            else -> getString(if (habitType == HabitType.TIME_OF_DAY) R.string.time_at_earliest else R.string.target_type_at_least)
        }
    }

    /**
     * An optional upper value turns the target into a range (see #224, #470). Not for durations, times,
     * limits ("at most") or habits that only record values.
     */
    private fun rangeAllowed() = habitType == HabitType.NUMERICAL && !recordOnly && !isNegative && unitKind != UnitKind.DURATION && targetType == NumericalHabitType.AT_LEAST

    /** The upper value of the range, or null while the target has none. */
    private fun rangeUpper(): Double? = if (rangeAllowed()) upperText.trim().toDoubleOrNull() else null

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

    /** The create menu colors, appended to the palette: turquoise (build), purple (quit), slate grey (track only). */
    private fun defaultColorOfKind(quit: Boolean, track: Boolean) = PaletteColor(
        when {
            track -> 22
            quit -> 21
            else -> 20
        }
    )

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
        binding.moreHeader.setTextColor(opaque or scheme.ink)
        tintSwitch(binding.progressionSwitch, opaque or scheme.main)
        tintSwitch(binding.privateBlurSwitch, opaque or scheme.main)
        binding.moreHeader.compoundDrawableTintList = ColorStateList.valueOf(opaque or scheme.ink)
        window.statusBarColor = background
        WindowCompat.getInsetsController(window, binding.root).isAppearanceLightStatusBars = !themeSwitcher.isNightMode
    }

    /** Checked thumb and track follow the habit color; the unchecked state keeps the theme default (see #495). */
    private fun tintSwitch(view: androidx.appcompat.widget.SwitchCompat, accent: Int) {
        val checked = intArrayOf(android.R.attr.state_checked)
        val unchecked = intArrayOf(-android.R.attr.state_checked)
        val neutral = themeColor(R.attr.editorMuted)
        view.thumbTintList = ColorStateList(arrayOf(checked, unchecked), intArrayOf(accent, neutral))
        val trackOn = (accent and 0x00FFFFFF) or 0x80000000.toInt()
        val trackOff = (neutral and 0x00FFFFFF) or 0x55000000
        view.trackTintList = ColorStateList(arrayOf(checked, unchecked), intArrayOf(trackOn, trackOff))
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
            putInt("intervalMode", intervalMode.id)
            putBoolean("countDays", countDays)
            putBoolean("recordOnly", recordOnly)
            putInt("unitKind", unitKind?.id ?: -1)
            putInt("streakUnit", streakUnit?.id ?: StreakUnit.AUTO_ID)
            putInt("streakDisplay", streakDisplay.id)
            putInt("cheatDays", cheatDays?.id ?: CheatDayOverrides.FOLLOW_GLOBAL_ID)
            putInt("fixedWeekdays", fixedWeekdays)
            weeklyPlanValues?.let { plan -> putDoubleArray("weeklyPlan", DoubleArray(7) { plan[it] ?: Double.NaN }) }
            putInt("reminderHour", reminderHour)
            putInt("reminderMin", reminderMin)
            putInt("reminderDays", reminderDays.toInteger())
            putBoolean("isNegative", isNegative)
            putString("healthConnectDataType", healthConnectDataType?.id)
            putStringArray("categoryNames", categoryNames.toTypedArray())
            putBoolean("moreExpanded", moreExpanded)
            putString("targetText", targetText)
            putString("upperText", upperText)
            putBoolean("targetChosen", targetChosen)
            putStringArray("together", together.toTypedArray())
        }
    }
}

/** Lives as long as the process: the editor closes before the invitations are sent. */
private val jointScope = MainScope()

/** Creates the habit with [command] as a joint habit with [friends] and sends the invitations. */
private fun createJointHabit(app: HabitsApplication, command: Command, model: Habit, friends: List<FriendPin>) {
    val component = app.component
    jointScope.launch {
        component.commandRunner.runExclusively { command.also { it.run() } }
        val habit = component.habitList.getByUUID(model.uuid) ?: return@launch
        component.jointGroups.create(habit, friends, friends.first().serverUrl)
        val sent = component.connectJointHabits(app)
        ShareSyncWork.scheduleFriendsSync(app)
        if (!sent) Toast.makeText(app, R.string.joint_invitations_later, Toast.LENGTH_LONG).show()
    }
}

private const val REQUIRED_MARK = " *"
private const val LF = '\n'
private const val CR = '\r'
private val LINE_BREAKS = Regex("[\r\n]+")

/** Replaces line breaks with spaces and trims, for fields that are single-line by design. */
fun String.singleLine(): String = replace(Regex("\\s*[\r\n]+\\s*"), " ").trim()
