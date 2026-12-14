/*
 * Copyright (C) 2026 Christoph Schmidtmeier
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

package org.isoron.uhabits.activities.common.views

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Amount
import org.isoron.uhabits.core.models.AmountRows
import org.isoron.uhabits.utils.formatTime
import java.text.DecimalFormat

/**
 * The logged amounts of a day as rows such as "08:15 · 250 ml", newest first (see #279). Only the latest
 * row shows ([AmountRows.MAX_VISIBLE], see #457); a "Show more" link below unfolds the others in place and
 * folds them again.
 */
class AmountListView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    private val header = TextView(context)
    private val visibleRows = LinearLayout(context).apply { orientation = VERTICAL }
    private val hiddenRows = LinearLayout(context).apply {
        orientation = VERTICAL
        visibility = GONE
    }
    private val toggle = TextView(context)
    private var hiddenCount = 0

    /** Color of the "show more" link and its chevron, usually the habit color (see #304). */
    var accentColor: Int? = null
        set(value) {
            field = value
            applyAccent()
        }

    /** Whether the rows beyond the latest one are shown. */
    var expanded = false
        private set

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        header.apply {
            text = context.getString(R.string.amounts_logged)
            gravity = Gravity.CENTER
            textSize = 14f
        }
        toggle.apply {
            gravity = Gravity.CENTER
            textSize = 14f
            setPadding(0, dp(4), 0, dp(4))
            isClickable = true
            setOnClickListener { setExpanded(!expanded) }
        }
        addView(header)
        addView(visibleRows)
        addView(hiddenRows)
        addView(toggle)
        visibility = GONE
    }

    /** Shows [amounts] (oldest first, as stored) with [unit] behind each value. */
    fun setAmounts(amounts: List<Amount>, unit: String) {
        val rows = AmountRows.of(amounts)
        visibleRows.removeAllViews()
        hiddenRows.removeAllViews()
        rows.visible.forEach { visibleRows.addView(row(it, unit)) }
        rows.hidden.forEach { hiddenRows.addView(row(it, unit)) }
        hiddenCount = rows.hidden.size
        toggle.visibility = if (hiddenCount > 0) VISIBLE else GONE
        visibility = if (amounts.isEmpty()) GONE else VISIBLE
        setExpanded(false)
    }

    fun setExpanded(value: Boolean) {
        expanded = value && hiddenCount > 0
        hiddenRows.visibility = if (expanded) VISIBLE else GONE
        toggle.text = if (expanded) {
            context.getString(R.string.amounts_show_fewer)
        } else {
            context.resources.getQuantityString(R.plurals.amounts_show_more, hiddenCount, hiddenCount)
        }
        toggle.setCompoundDrawablesRelativeWithIntrinsicBounds(
            0,
            0,
            if (expanded) R.drawable.ic_editor_chevron_up else R.drawable.ic_editor_chevron_down,
            0
        )
        toggle.compoundDrawablePadding = dp(4)
        applyAccent()
        ViewCompat.setStateDescription(
            toggle,
            context.getString(if (expanded) R.string.more_expanded else R.string.more_collapsed)
        )
    }

    private fun applyAccent() {
        val color = accentColor ?: return
        toggle.setTextColor(color)
        toggle.compoundDrawableTintList = ColorStateList.valueOf(color)
    }

    private fun row(amount: Amount, unit: String): View {
        val time = amount.timeOfDay?.let { formatTime(context, it / 60, it % 60) }
            ?: context.getString(R.string.amount_without_time)
        val value = DecimalFormat("#.##").format(amount.value / 1000.0)
        return TextView(context).apply {
            text = context.getString(R.string.amount_row, time, if (unit.isBlank()) value else "$value $unit")
            gravity = Gravity.CENTER
            textSize = 14f
            setPadding(0, dp(2), 0, dp(2))
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
