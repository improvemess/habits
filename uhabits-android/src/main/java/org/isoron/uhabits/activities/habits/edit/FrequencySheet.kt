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
package org.isoron.uhabits.activities.habits.edit

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import androidx.annotation.StringRes
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.PeriodUnit
import org.isoron.uhabits.core.models.ScheduleChoice
import org.isoron.uhabits.core.models.ScheduleOption
import org.isoron.uhabits.core.models.ScheduleOptions
import org.isoron.uhabits.utils.dismissCurrentAndShow
import org.isoron.uhabits.utils.tintUnderline
import java.text.DateFormatSymbols
import java.util.Calendar

/**
 * The sheet in which the schedule of a habit is chosen (see #171). It offers the options that fit the
 * kind of the habit ([ScheduleOptions]); the chosen option opens its details below it. The weekly
 * plan (see #157) is part of the weekdays option.
 *
 * The result is a [ScheduleChoice] and, for a weekly plan, the target of each weekday (Sunday first,
 * null for a day that is not rated).
 */
class FrequencySheet(
    private val activity: Activity,
    private val type: HabitType,
    private val quit: Boolean,
    initial: ScheduleChoice,
    plan: List<Double?>?,
    /** Target to start a new weekly plan with, in the storage unit of the habit. */
    private val planFallback: Double?,
    private val asDuration: Boolean,
    private val isTimeOfDay: Boolean,
    /** Offer "Just record" although the habit is not one yet: true when editing a saved habit, so the change can be undone (see #545). */
    private val offersRecordOnly: Boolean = false,
    private val midnightDelayHours: Int,
    private val accent: Int,
    /** Target of a plain measurable habit as typed in the editor, or null where the sheet does not offer it (see #262). */
    target: String?,
    /** Upper value of a range target as typed in the editor (blank: none), or null where a range is not offered (see #523). */
    upper: String?,
    private val targetUnit: String,
    /** Label of the target row: "Target", "Limit" or "From" for a range (see #309). */
    @StringRes private val targetLabel: Int,
    private val onResult: (ScheduleChoice, List<Double?>?, String?, String?) -> Unit
) {
    private val dp = activity.resources.displayMetrics.density
    private val weekdayNames = DateFormatSymbols.getInstance().shortWeekdays

    private var option = initial.option

    /** "Record only" has its own step in the create flow; the sheet shows it for a habit that already is one (see #263) and when editing a saved habit (see #545). */
    private val isRecordOnly = initial.option == ScheduleOption.RECORD_ONLY
    private var count = initial.count
    private var periodCount = initial.periodCount
    private var unit = initial.unit
    private var calendar = initial.calendar
    private var fromLast = initial.fromLast
    private var weekdays = initial.weekdays

    /** The weekdays carry a weekly plan; a habit to quit has nothing else. */
    private var planOn = initial.plan || (quit && type != HabitType.YES_NO)
    private var planValues: List<Double?> = plan ?: List(7) { planFallback }
    private val offersTarget = target != null
    private var targetText = target.orEmpty()
    private var targetField: EditText? = null
    private val offersUpper = upper != null
    private var upperText = upper.orEmpty()
    private var upperField: EditText? = null

    /** The upper value was asked for but is still empty. */
    private var upperRequested = false

    private var countField: EditText? = null
    private var periodField: EditText? = null
    private var planFields: List<EditText> = emptyList()

    private val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val dialog = BottomSheetDialog(activity)

    fun show() {
        val title = TextView(activity).apply {
            setText(
                when {
                    offersTarget -> if (quit) R.string.quit_target else R.string.target
                    type == HabitType.YES_NO -> R.string.target
                    quit -> R.string.quit_period
                    else -> R.string.frequency
                }
            )
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(textColor())
            setPadding(px(20), px(20), px(20), px(8))
        }
        val scroll = ScrollView(activity).apply { addView(content) }
        val apply = MaterialButton(activity).apply {
            id = R.id.scheduleApply
            setText(R.string.apply)
            maxLines = 1
            backgroundTintList = ColorStateList.valueOf(accent)
            setTextColor(0xFFFFFFFF.toInt())
            setOnClickListener { finish() }
        }
        val cancel = MaterialButton(activity, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            id = R.id.scheduleCancel
            setText(android.R.string.cancel)
            maxLines = 1
            setTextColor(textColor())
            setOnClickListener { dialog.dismiss() }
        }
        val buttons = LinearLayout(activity).apply {
            gravity = Gravity.END
            setPadding(px(16), px(8), px(16), px(12))
            addView(cancel)
            addView(apply)
        }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(buttons)
        }
        root.setBackgroundColor(themeColor(R.attr.editorCard))
        dialog.setContentView(root)
        // The details of an option are long: open fully so the buttons stay in reach
        dialog.setOnShowListener {
            dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            dialog.behavior.skipCollapsed = true
        }
        render()
        dialog.dismissCurrentAndShow()
    }

    private fun render() {
        content.removeAllViews()
        for (candidate in ScheduleOptions.allowed(type, quit)) {
            if (candidate == ScheduleOption.RECORD_ONLY && !isRecordOnly && !offersRecordOnly) continue
            content.addView(card(candidate))
        }
    }

    private fun card(candidate: ScheduleOption): View {
        val selected = candidate == option
        val card = LinearLayout(activity).apply {
            id = optionId(candidate)
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(14), px(16), px(14))
            background = GradientDrawable().apply {
                cornerRadius = px(12).toFloat()
                setStroke(px(if (selected) 2 else 1), if (selected) accent else mutedColor())
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(px(16), px(4), px(16), px(4)) }
            setOnClickListener {
                if (!selected) {
                    capture()
                    option = candidate
                    // "3 days per 1 day" is no period: start with a week
                    if (unit == PeriodUnit.DAY && candidate in PERIOD_OPTIONS) unit = PeriodUnit.WEEK
                    render()
                }
            }
        }
        card.addView(
            TextView(activity).apply {
                setText(optionLabel(candidate))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTextColor(if (selected) accent else textColor())
                if (selected) setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
        )
        if (selected) details(candidate)?.let { card.addView(it) }
        return card
    }

    private fun details(candidate: ScheduleOption): View? {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, px(10), 0, 0)
        }
        countField = null
        periodField = null
        planFields = emptyList()
        targetField = null
        upperField = null
        if (hasTarget(candidate)) targetRows().forEach { box.addView(it) }
        when (candidate) {
            ScheduleOption.DAILY, ScheduleOption.RECORD_ONLY -> return box.takeIf { it.childCount > 0 }
            ScheduleOption.DAYS_PER_PERIOD, ScheduleOption.TARGET_DAYS_PER_PERIOD -> {
                val daysLabel = label("").apply { setPadding(px(4), px(4), px(4), px(4)) }
                val countInput = number(count, R.id.scheduleCount).also { countField = it }
                val periodInput = number(periodCount, R.id.schedulePeriodCount).also { periodField = it }
                // "on 3 days per week", "on 1 day in 2 weeks": singular for 1, "in" for several units
                val updateLabel = {
                    val days = countInput.text.toString().toIntOrNull() ?: count
                    val periods = periodInput.text.toString().toIntOrNull() ?: periodCount
                    daysLabel.text = activity.resources.getQuantityString(
                        if (periods > 1) R.plurals.schedule_row_days_in else R.plurals.schedule_row_days_per,
                        days
                    )
                }
                updateLabel()
                val watcher = object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) = updateLabel()
                }
                countInput.addTextChangedListener(watcher)
                periodInput.addTextChangedListener(watcher)
                box.addView(
                    row(
                        label(R.string.schedule_on),
                        countInput,
                        daysLabel,
                        periodInput,
                        unitSpinner(listOf(PeriodUnit.DAY, PeriodUnit.WEEK, PeriodUnit.MONTH, PeriodUnit.YEAR))
                    )
                )
                periodChoice(box)
            }
            ScheduleOption.SUM_PER_PERIOD -> {
                val perLabel = label(R.string.schedule_per)
                val periodInput = number(periodCount, R.id.schedulePeriodCount).also { periodField = it }
                // "per week", but "in 2 weeks"
                periodInput.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        val periods = s.toString().toIntOrNull() ?: 1
                        perLabel.setText(if (periods > 1) R.string.schedule_in else R.string.schedule_per)
                    }
                })
                if (periodCount > 1) perLabel.setText(R.string.schedule_in)
                box.addView(
                    row(
                        perLabel,
                        periodInput,
                        unitSpinner(listOf(PeriodUnit.WEEK, PeriodUnit.MONTH, PeriodUnit.YEAR, PeriodUnit.DAY))
                    )
                )
                periodChoice(box)
            }
            ScheduleOption.EVERY_INTERVAL -> {
                box.addView(
                    row(
                        label(R.string.schedule_every),
                        number(periodCount, R.id.schedulePeriodCount).also { periodField = it },
                        unitSpinner(listOf(PeriodUnit.DAY, PeriodUnit.WEEK, PeriodUnit.MONTH))
                    )
                )
                box.addView(
                    Switch(activity).apply {
                        id = R.id.scheduleFromLast
                        setText(R.string.schedule_from_last_switch)
                        isChecked = fromLast
                        setTextColor(textColor())
                        setOnCheckedChangeListener { _, checked -> fromLast = checked }
                    }
                )
            }
            ScheduleOption.WEEKDAYS -> weekdayDetails(box)
        }
        return box
    }

    /** The target is part of every option that rates the habit, except a weekly plan, which has one target per day. */
    private fun hasTarget(candidate: ScheduleOption): Boolean {
        if (!offersTarget || candidate == ScheduleOption.RECORD_ONLY) return false
        return !(candidate == ScheduleOption.WEEKDAYS && planOn && ScheduleOptions.supportsWeeklyPlan(type))
    }

    private fun decimalField(viewId: Int, value: String, hintRes: Int) = EditText(activity).apply {
        id = viewId
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        setText(value)
        setHint(hintRes)
        gravity = Gravity.CENTER
        minEms = 4
        setSelectAllOnFocus(true)
        tintUnderline(accent)
    }

    /**
     * The target and, where a range is offered, its upper value: a text button adds the second field and
     * removes it again (see #523).
     */
    private fun targetRows(): List<View> {
        val upperOn = offersUpper && upperText.isNotBlank() || upperRequested
        val hint = if (quit) R.string.quit_target_example else R.string.example_target
        val rows = mutableListOf<View>(
            row(
                label(if (upperOn) R.string.target_from else targetLabel),
                decimalField(R.id.scheduleTarget, targetText, hint).also { targetField = it },
                label(targetUnit)
            )
        )
        if (!offersUpper) return rows
        if (upperOn) {
            rows += row(
                label(R.string.target_to),
                decimalField(R.id.scheduleUpper, upperText, R.string.example_target_upper).also { upperField = it },
                label(targetUnit)
            )
        }
        rows += MaterialButton(activity, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            id = R.id.scheduleUpperToggle
            setText(if (upperOn) R.string.remove_upper_value else R.string.add_upper_value)
            setTextColor(accent)
            setOnClickListener {
                capture()
                if (upperOn) {
                    upperText = ""
                    upperRequested = false
                } else {
                    upperRequested = true
                }
                render()
            }
        }
        return rows
    }

    /** Rolling (the last n days) or calendar periods; days have no calendar mode. */
    private fun periodChoice(box: LinearLayout) {
        if (unit == PeriodUnit.DAY) return
        box.addView(
            row(
                segment(R.id.scheduleRolling, R.string.schedule_rolling, !calendar) { calendar = false; rerender() },
                segment(R.id.scheduleCalendar, R.string.calendar, calendar) { calendar = true; rerender() }
            )
        )
    }

    private fun weekdayDetails(box: LinearLayout) {
        val canPlan = ScheduleOptions.supportsWeeklyPlan(type)
        val canPick = ScheduleOptions.supportsWeekdaySelection(quit)
        if (canPlan && canPick) {
            box.addView(
                row(
                    segment(R.id.schedulePlanSame, R.string.schedule_plan_same, !planOn) { planOn = false; rerender() },
                    segment(R.id.schedulePlanWeekly, R.string.weekly_plan, planOn) { planOn = true; rerender() }
                )
            )
        }
        if (planOn && canPlan) {
            box.addView(
                label(R.string.weekly_plan_description).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setTextColor(mutedColor())
                }
            )
            planFields = ORDER.map { index ->
                EditText(activity).apply {
                    if (index == 1) id = R.id.schedulePlanMonday
                    hint = "–"
                    maxLines = 1
                    gravity = Gravity.END
                    inputType = if (asDuration) {
                        InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
                    } else {
                        InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    }
                    planValues[index]?.let { setText(WeeklyPlanDialog.format(it, asDuration, isTimeOfDay)) }
                }
            }
            ORDER.forEachIndexed { row, index ->
                box.addView(
                    LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(label(weekdayName(index)), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        addView(planFields[row], LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    }
                )
            }
        } else if (canPick) {
            val chips = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (index in ORDER) {
                val on = weekdays and (1 shl index) != 0
                chips.addView(
                    TextView(activity).apply {
                        text = weekdayName(index)
                        gravity = Gravity.CENTER
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        setTextColor(if (on) 0xFFFFFFFF.toInt() else textColor())
                        minHeight = px(40)
                        background = GradientDrawable().apply {
                            cornerRadius = px(20).toFloat()
                            if (on) setColor(accent) else setStroke(px(1), mutedColor())
                        }
                        contentDescription = weekdayNames[(index % 7) + Calendar.SUNDAY]
                        setOnClickListener {
                            capture()
                            weekdays = weekdays xor (1 shl index)
                            rerender()
                        }
                    },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(px(2), px(4), px(2), px(4)) }
                )
            }
            box.addView(chips)
        }
    }

    private fun rerender() {
        capture()
        render()
    }

    /** Takes over what was typed, before the sheet is drawn again or closed. */
    private fun capture() {
        countField?.text?.toString()?.toIntOrNull()?.let { count = it }
        periodField?.text?.toString()?.toIntOrNull()?.let { periodCount = it }
        targetField?.let { targetText = it.text.toString().trim() }
        upperField?.let { upperText = it.text.toString().trim() }
        if (planFields.isNotEmpty()) {
            planValues = MutableList<Double?>(7) { null }.also { values ->
                ORDER.forEachIndexed { row, index ->
                    values[index] = WeeklyPlanDialog.parse(planFields[row].text.toString(), asDuration, isTimeOfDay, midnightDelayHours)
                }
            }
        }
    }

    private fun finish() {
        capture()
        upperField?.let { field ->
            val lower = targetText.toDoubleOrNull()
            val high = upperText.toDoubleOrNull()
            if (upperText.isNotEmpty() && (high == null || (lower != null && high < lower))) {
                field.error = activity.getString(R.string.validation_upper_below_lower)
                return
            }
        }
        val plan = option == ScheduleOption.WEEKDAYS && planOn && ScheduleOptions.supportsWeeklyPlan(type)
        // A weekly plan has one target per day, no range
        if (plan) upperText = ""
        // A plan without any value would rate no day at all
        val values = planValues.takeIf { plan && it.any { value -> value != null } }
        val choice = ScheduleChoice(
            option = if (plan && values == null) ScheduleOption.DAILY else option,
            count = count,
            periodCount = periodCount,
            unit = unit,
            calendar = calendar,
            fromLast = fromLast,
            weekdays = if (plan) 0 else weekdays,
            plan = values != null
        )
        dialog.dismiss()
        onResult(choice, values, targetText.takeIf { offersTarget }, upperText.takeIf { offersUpper })
    }

    private fun optionLabel(candidate: ScheduleOption): Int = when (candidate) {
        ScheduleOption.DAILY -> R.string.every_day
        ScheduleOption.DAYS_PER_PERIOD -> R.string.schedule_option_days
        ScheduleOption.SUM_PER_PERIOD -> if (quit) R.string.schedule_option_limit else R.string.schedule_option_sum
        ScheduleOption.TARGET_DAYS_PER_PERIOD -> R.string.schedule_option_target_days
        ScheduleOption.EVERY_INTERVAL -> R.string.schedule_option_interval
        ScheduleOption.WEEKDAYS -> R.string.schedule_option_weekdays
        ScheduleOption.RECORD_ONLY -> R.string.schedule_option_record_only
    }

    private fun optionId(candidate: ScheduleOption): Int = when (candidate) {
        ScheduleOption.DAILY -> R.id.scheduleOptionDaily
        ScheduleOption.DAYS_PER_PERIOD -> R.id.scheduleOptionDays
        ScheduleOption.SUM_PER_PERIOD -> R.id.scheduleOptionSum
        ScheduleOption.TARGET_DAYS_PER_PERIOD -> R.id.scheduleOptionTargetDays
        ScheduleOption.EVERY_INTERVAL -> R.id.scheduleOptionInterval
        ScheduleOption.WEEKDAYS -> R.id.scheduleOptionWeekdays
        ScheduleOption.RECORD_ONLY -> R.id.scheduleOptionRecordOnly
    }

    private fun weekdayName(index: Int) = weekdayNames[(index % 7) + Calendar.SUNDAY]

    private fun label(text: Int) = TextView(activity).apply {
        setText(text)
        setTextColor(textColor())
        setPadding(px(4), px(4), px(4), px(4))
    }

    private fun label(text: String) = TextView(activity).apply {
        this.text = text
        setTextColor(textColor())
    }

    private fun number(value: Int, viewId: Int) = EditText(activity).apply {
        id = viewId
        inputType = InputType.TYPE_CLASS_NUMBER
        setText(value.toString())
        gravity = Gravity.CENTER
        minEms = 2
        setSelectAllOnFocus(true)
        tintUnderline(accent)
    }

    private fun unitSpinner(units: List<PeriodUnit>): Spinner {
        val shown = if (unit in units) units else units.also { unit = units.first() }
        val names = shown.map { activity.getString(unitName(it)) }
        return Spinner(activity).apply {
            id = R.id.scheduleUnit
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, names)
            setSelection(shown.indexOf(unit))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, itemId: Long) {
                    val picked = shown[position]
                    if (picked == unit) return
                    unit = picked
                    // Days have no rolling or calendar choice, so the details change with the unit
                    rerender()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
    }

    private fun unitName(unit: PeriodUnit) = when (unit) {
        PeriodUnit.DAY -> R.string.schedule_unit_days
        PeriodUnit.WEEK -> R.string.schedule_unit_weeks
        PeriodUnit.MONTH -> R.string.schedule_unit_months
        PeriodUnit.YEAR -> R.string.schedule_unit_years
    }

    private fun row(vararg views: View) = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        views.forEach { addView(it) }
    }

    private fun segment(viewId: Int, text: Int, on: Boolean, click: () -> Unit) = TextView(activity).apply {
        id = viewId
        setText(text)
        gravity = Gravity.CENTER
        setTextColor(if (on) 0xFFFFFFFF.toInt() else textColor())
        setPadding(px(14), px(8), px(14), px(8))
        background = GradientDrawable().apply {
            cornerRadius = px(18).toFloat()
            if (on) setColor(accent) else setStroke(px(1), mutedColor())
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(px(2), px(8), px(6), px(4)) }
        setOnClickListener { click() }
    }

    private fun px(value: Int) = (value * dp).toInt()

    private fun textColor() = themeColor(R.attr.contrast100)

    private fun mutedColor() = themeColor(R.attr.editorMuted)

    private fun themeColor(attr: Int): Int {
        val value = TypedValue()
        activity.theme.resolveAttribute(attr, value, true)
        return value.data
    }

    companion object {
        /** Monday first; the values of a plan and the weekday mask count from Sunday = 0. */
        private val ORDER = listOf(1, 2, 3, 4, 5, 6, 0)

        private val PERIOD_OPTIONS = setOf(
            ScheduleOption.DAYS_PER_PERIOD,
            ScheduleOption.TARGET_DAYS_PER_PERIOD,
            ScheduleOption.SUM_PER_PERIOD
        )
    }
}
