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

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.CustomCheatDays
import org.isoron.uhabits.utils.dismissCurrentAndShow
import org.isoron.uhabits.utils.tintUnderline

/**
 * The sheet in which the cheat days of a habit are chosen (see #303): "x cheat days per y completed days",
 * laid out like the [FrequencySheet] (a bottom sheet with a card, number fields and Apply / Cancel).
 */
class CheatDaysSheet(
    private val activity: Activity,
    initial: CustomCheatDays,
    private val accent: Int,
    private val onResult: (CustomCheatDays) -> Unit,
    /** Set while the habit has a rule of its own: offers going back to the global setting. */
    private val onReset: (() -> Unit)? = null
) {
    private val dp = activity.resources.displayMetrics.density
    private val dialog = BottomSheetDialog(activity)
    private val initialCount = initial.count
    private val initialPerDays = initial.perDays

    fun show() {
        val title = TextView(activity).apply {
            setText(R.string.cheat_days_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(textColor())
            setPadding(px(20), px(20), px(20), px(8))
        }
        val count = number(R.id.cheatDaysCount, initialCount, CustomCheatDays.MAX_COUNT)
        val perDays = number(R.id.cheatDaysPerDays, initialPerDays, CustomCheatDays.MAX_PER_DAYS)
        val error = TextView(activity).apply {
            id = R.id.cheatDaysError
            setTextColor(0xFFD32F2F.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            visibility = android.view.View.GONE
        }
        val fields = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(count)
            addView(label(activity.getString(R.string.cheat_days_per)))
            addView(perDays)
            addView(label(activity.getString(R.string.cheat_days_completed_days)))
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(14), px(16), px(14))
            background = GradientDrawable().apply {
                cornerRadius = px(12).toFloat()
                setStroke(px(2), accent)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(px(16), px(4), px(16), px(4)) }
            addView(
                TextView(activity).apply {
                    setText(R.string.cheat_days_rule)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setTextColor(accent)
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                }
            )
            addView(fields)
            addView(error)
            if (onReset != null) {
                // Not in the button row: three labels do not fit next to each other, least of all in German (see #520)
                addView(
                    MaterialButton(activity, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
                        id = R.id.cheatDaysReset
                        setText(R.string.cheat_days_reset)
                        setTextColor(accent)
                        maxLines = 1
                        setOnClickListener {
                            dialog.dismiss()
                            onReset.invoke()
                        }
                    },
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { gravity = Gravity.START }
                )
            }
        }
        val apply = MaterialButton(activity).apply {
            id = R.id.cheatDaysApply
            setText(R.string.apply)
            maxLines = 1
            backgroundTintList = ColorStateList.valueOf(accent)
            setTextColor(0xFFFFFFFF.toInt())
            setOnClickListener {
                val x = count.text.toString().toIntOrNull()
                val y = perDays.text.toString().toIntOrNull()
                val rule = if (x != null && y != null) CustomCheatDays(x, y) else null
                if (rule == null || !rule.isValid) {
                    error.text = activity.getString(R.string.cheat_days_invalid, CustomCheatDays.MAX_COUNT, CustomCheatDays.MAX_PER_DAYS)
                    error.visibility = android.view.View.VISIBLE
                } else {
                    dialog.dismiss()
                    onResult(rule)
                }
            }
        }
        val cancel = MaterialButton(activity, null, androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            id = R.id.cheatDaysCancel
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
            addView(card)
            addView(buttons)
        }
        root.setBackgroundColor(themeColor(R.attr.editorCard))
        dialog.setContentView(root)
        dialog.setOnShowListener {
            dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            dialog.behavior.skipCollapsed = true
        }
        dialog.dismissCurrentAndShow()
    }

    private fun number(viewId: Int, value: Int, max: Int) = EditText(activity).apply {
        id = viewId
        inputType = InputType.TYPE_CLASS_NUMBER
        filters = arrayOf(InputFilter.LengthFilter(max.toString().length))
        setText(value.toString())
        gravity = Gravity.CENTER
        minEms = 2
        setSelectAllOnFocus(true)
        tintUnderline(accent)
    }

    private fun label(text: String) = TextView(activity).apply {
        this.text = text
        setTextColor(textColor())
        setPadding(px(4), px(4), px(4), px(4))
    }

    private fun px(value: Int) = (value * dp).toInt()

    private fun textColor() = themeColor(R.attr.contrast100)

    private fun themeColor(attr: Int): Int {
        val value = TypedValue()
        activity.theme.resolveAttribute(attr, value, true)
        return value.data
    }
}
