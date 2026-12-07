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

package org.isoron.uhabits.activities.habits.list.views

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.CategoryDay
import org.isoron.uhabits.utils.dim
import org.isoron.uhabits.utils.dp
import org.isoron.uhabits.utils.sres
import org.isoron.uhabits.utils.toMeasureSpec

/**
 * [showAdd]: the "+" at the right edge that creates a habit in this category (see #197).
 * [collapsed]: the habits of the category are hidden; the arrow in front of the name points right (see #198).
 * [today]: the derived check mark (see #199): shown for done, dimmed for open, absent when nothing is due.
 */
data class CategoryViewState(
    val text: String,
    val showAdd: Boolean = false,
    val collapsed: Boolean = false,
    /** Check mark derived from the habits of the category; never set by hand (see #199). */
    val today: CategoryDay = CategoryDay.NEUTRAL,
    /** Streak in days, shown small; hidden at 0. */
    val streak: Int = 0
)

class CategoryView(context: Context) : LinearLayout(context) {

    private var state = CategoryViewState("")
    private val arrow: ImageView
    private val label: TextView
    private val streakText: TextView
    private val check: ImageView
    private val addButton: ImageButton

    /** Called when the "+" is tapped. It is a separate tap target, so it never reaches the row itself. */
    var onAddClick: () -> Unit = {}

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val padding = dp(3f).toInt()
        setPadding(padding, 0, padding, 0)
        arrow = ImageView(context).apply {
            setImageResource(R.drawable.ic_category_expanded)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(24f).toInt(), dp(24f).toInt()).apply {
                leftMargin = dp(4f).toInt()
            }
        }
        addView(arrow)
        label = TextView(context).apply {
            setTextColor(sres.getColor(R.attr.contrast80))
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                leftMargin = dp(4f).toInt()
            }
        }
        addView(label)
        streakText = TextView(context).apply {
            setTextColor(sres.getColor(R.attr.contrast60))
            textSize = 12f
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                leftMargin = dp(4f).toInt()
                rightMargin = dp(4f).toInt()
            }
        }
        addView(streakText)
        check = ImageView(context).apply {
            setImageResource(R.drawable.ic_category_done)
            visibility = View.INVISIBLE
            // Display only: the tap goes to the row, never to the check mark
            layoutParams = LinearLayout.LayoutParams(dp(24f).toInt(), dp(24f).toInt())
        }
        addView(check)

        val ripple = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
        addButton = ImageButton(context).apply {
            setImageResource(R.drawable.ic_category_add)
            setBackgroundResource(ripple.resourceId)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = context.getString(R.string.add_habit_to_category)
            visibility = View.GONE
            // 48dp tap target at the right edge, so the "+" is clearly apart from the tap area of the row
            layoutParams = LinearLayout.LayoutParams(dp(48f).toInt(), dp(48f).toInt()).apply {
                rightMargin = dp(4f).toInt()
            }
            setOnClickListener { onAddClick() }
        }
        addView(addButton)
    }

    fun setState(newState: CategoryViewState) {
        state = newState
        label.text = newState.text
        arrow.rotation = if (newState.collapsed) -90f else 0f
        streakText.visibility = if (newState.streak > 0) View.VISIBLE else View.GONE
        streakText.text = "${newState.streak} ${context.getString(R.string.streak_unit_days_short)}"
        streakText.contentDescription = context.getString(R.string.category_streak, newState.streak)
        check.visibility = if (newState.today == CategoryDay.NEUTRAL) View.INVISIBLE else View.VISIBLE
        check.alpha = if (newState.today == CategoryDay.DONE) 1f else 0.25f
        check.contentDescription = context.getString(
            if (newState.today == CategoryDay.DONE) R.string.category_done_today else R.string.category_open_today
        )
        addButton.visibility = if (newState.showAdd) View.VISIBLE else View.GONE
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = dim(R.dimen.checkmarkHeight).toInt()
        super.onMeasure(widthMeasureSpec, height.toMeasureSpec(EXACTLY))
    }
}
