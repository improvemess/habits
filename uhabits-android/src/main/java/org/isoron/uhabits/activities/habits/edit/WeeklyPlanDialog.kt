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

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.DurationFormat
import org.isoron.uhabits.core.models.timeOfDayForStorage
import org.isoron.uhabits.core.models.timeOfDayOnClock
import org.isoron.uhabits.utils.dismissCurrentAndShow
import java.text.DateFormatSymbols
import java.util.Calendar

/**
 * Dialog for the weekly plan of a habit (see #157): one field per weekday, Monday to Sunday. An empty
 * field means the weekday is not rated. The values use the storage unit of the habit; for a time of
 * day they are entered as h:mm and shifted past midnight like the single target.
 */
object WeeklyPlanDialog {
    /** Index of each row in a plan (Sunday = 0): Monday first. */
    private val ORDER = listOf(1, 2, 3, 4, 5, 6, 0)

    fun show(
        context: Context,
        current: List<Double?>?,
        fallback: Double?,
        asDuration: Boolean,
        isTimeOfDay: Boolean,
        midnightDelayHours: Int,
        onResult: (List<Double?>?) -> Unit
    ) {
        val dp = context.resources.displayMetrics.density
        val names = DateFormatSymbols.getInstance().weekdays
        val fields = Array(7) { index ->
            EditText(context).apply {
                hint = "–"
                maxLines = 1
                gravity = Gravity.END
                inputType = if (asDuration) {
                    InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
                } else {
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                }
                val value = (current ?: List(7) { fallback })[index]
                if (value != null) setText(format(value, asDuration, isTimeOfDay))
            }
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * dp).toInt(), (8 * dp).toInt(), (24 * dp).toInt(), 0)
            val description = TextView(context).apply {
                setText(R.string.weekly_plan_description)
                setPadding(0, 0, 0, (8 * dp).toInt())
            }
            addView(description)
            for (index in ORDER) {
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                val label = TextView(context).apply {
                    text = names[(index % 7) + Calendar.SUNDAY]
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    gravity = Gravity.CENTER_VERTICAL
                }
                fields[index].layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                row.addView(label)
                row.addView(fields[index])
                addView(row)
            }
        }
        val scroll = ScrollView(context).apply {
            addView(list)
            visibility = View.VISIBLE
        }
        AlertDialog.Builder(context)
            .setTitle(R.string.weekly_plan)
            .setView(scroll)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val values = fields.map { parse(it.text.toString(), asDuration, isTimeOfDay, midnightDelayHours) }
                // A plan without any value would rate no day at all
                onResult(if (values.all { it == null }) null else values)
            }
            .setNeutralButton(R.string.weekly_plan_off) { _, _ -> onResult(null) }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .dismissCurrentAndShow()
    }

    private fun format(value: Double, asDuration: Boolean, isTimeOfDay: Boolean): String = when {
        isTimeOfDay -> DurationFormat.format(timeOfDayOnClock(value.toInt()).toDouble())
        asDuration -> DurationFormat.format(value)
        else -> if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
    }

    private fun parse(text: String, asDuration: Boolean, isTimeOfDay: Boolean, midnightDelayHours: Int): Double? {
        if (text.isBlank()) return null
        if (!asDuration) return text.trim().replace(',', '.').toDoubleOrNull()
        val minutes = DurationFormat.parse(text) ?: return null
        return if (isTimeOfDay) timeOfDayForStorage(minutes.toInt(), midnightDelayHours).toDouble() else minutes
    }

    /** Short text for the editor row, e.g. "Mon–Fri 5 · Sat 10 · Sun –". */
    fun summary(values: List<Double?>, asDuration: Boolean, isTimeOfDay: Boolean): String {
        val names = DateFormatSymbols.getInstance().shortWeekdays
        return ORDER.joinToString(" · ") { index ->
            val value = values[index]
            "${names[(index % 7) + Calendar.SUNDAY]} ${if (value == null) "–" else format(value, asDuration, isTimeOfDay)}"
        }
    }
}
