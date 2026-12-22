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

package org.isoron.uhabits.activities.habits.show

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import org.isoron.platform.gui.FontAwesome
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Pause
import org.isoron.uhabits.core.ui.screens.habits.show.ShowHabitPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.ShowHabitState
import org.isoron.uhabits.databinding.ShowHabitBinding
import org.isoron.uhabits.sharing.RecordedRow
import org.isoron.uhabits.sharing.TogetherCard
import org.isoron.uhabits.utils.InterfaceUtils
import org.isoron.uhabits.utils.StyledResources
import org.isoron.uhabits.utils.applyBottomInset
import org.isoron.uhabits.utils.applyToolbarInsets
import org.isoron.uhabits.utils.setupToolbar

class ShowHabitView(context: Context) : FrameLayout(context) {
    private val binding = ShowHabitBinding.inflate(LayoutInflater.from(context))
    private var onRemovePause: (Pause) -> Unit = {}
    private var onEditPause: (Pause) -> Unit = {}

    init {
        binding.toolbar.applyToolbarInsets()
        addView(binding.root)
    }

    /** The row "Sharing" with [text]; hidden if null. */
    /**
     * The row of the automatic pause by location (#230); hidden without [text]. The row opens the
     * settings, the button (if [buttonText] is given) overrides or restores today.
     */
    fun setAutoPause(text: String?, buttonText: String?, onClick: () -> Unit, onButton: () -> Unit) {
        binding.autoPauseRow.visibility = if (text == null) GONE else VISIBLE
        binding.autoPauseText.text = text
        binding.autoPauseRow.setOnClickListener { onClick() }
        binding.autoPauseButton.visibility = if (buttonText == null) GONE else VISIBLE
        binding.autoPauseButton.text = buttonText
        binding.autoPauseButton.setOnClickListener { onButton() }
    }

    fun setSharing(text: String?, onClick: () -> Unit) {
        binding.sharingRow.visibility = if (text == null) GONE else VISIBLE
        binding.sharingText.text = text
        binding.sharingIcon.text = FontAwesome.SHARE
        binding.sharingIcon.typeface = InterfaceUtils.getFontAwesome(context)
        binding.sharingRow.setOnClickListener { onClick() }
    }

    /**
     * The card "Together with ..." of a joint habit (#444); hidden without [card]. It takes the
     * place of the sharing row and leads to the same screen.
     */
    fun setTogether(card: TogetherCard?, color: Int, onClick: () -> Unit) {
        binding.togetherCard.visibility = if (card == null) GONE else VISIBLE
        if (card == null) return
        binding.sharingRow.visibility = GONE
        binding.togetherCard.setOnClickListener { onClick() }
        binding.togetherTitle.text = card.title
        binding.togetherTitle.setTextColor(color)
        binding.togetherPeriod.text = card.period
        binding.togetherWarning.text = card.warning
        binding.togetherWarning.visibility = if (card.warning == null) GONE else VISIBLE
        binding.togetherList.removeAllViews()
        val dp = resources.displayMetrics.density
        val muted = StyledResources(context).getColor(R.attr.contrast60)
        for (member in card.rows) {
            val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            line.addView(
                TextView(context).apply {
                    text = member.name
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                },
                LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            )
            line.addView(
                TextView(context).apply {
                    text = member.state
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                }
            )
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, (8 * dp).toInt(), 0, 0)
                isFocusable = true
            }
            row.addView(line, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            if (member.details.isNotEmpty()) {
                row.addView(
                    TextView(context).apply {
                        text = member.details
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setTextColor(muted)
                    }
                )
            }
            binding.togetherList.addView(row)
        }
    }

    /** The card "Recorded by friends" (#373); hidden without [rows]. */
    fun setRecorded(rows: List<RecordedRow>, color: Int, onUndo: (String) -> Unit) {
        binding.recordedCard.visibility = if (rows.isEmpty()) GONE else VISIBLE
        binding.recordedTitle.setTextColor(color)
        binding.recordedList.removeAllViews()
        val dp = resources.displayMetrics.density
        for (entry in rows) {
            val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(
                TextView(context).apply {
                    text = entry.value
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                }
            )
            texts.addView(
                TextView(context).apply {
                    text = entry.label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                }
            )
            val undo = Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                setText(R.string.undo)
                isAllCaps = false
                setTextColor(color)
                contentDescription = context.getString(R.string.recorded_undo_description, entry.value)
                setOnClickListener { onUndo(entry.requestId) }
            }
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = (56 * dp).toInt()
            }
            row.addView(texts, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            row.addView(undo, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            binding.recordedList.addView(row)
        }
    }

    fun setState(data: ShowHabitState) {
        setupToolbar(
            binding.toolbar,
            title = data.title,
            color = data.color,
            theme = data.theme
        )
        binding.cheatDaysCard.setState(data.cheatDays)
        binding.subtitleCard.setState(data.subtitle)
        binding.overviewCard.setState(data.overview)
        binding.notesCard.setState(data.notes)
        binding.targetCard.setState(data.target)
        binding.streakCard.setState(data.streaks)
        binding.scoreCard.setState(data.scores)
        binding.frequencyCard.setState(data.frequency)
        binding.historyCard.setState(data.history)
        binding.barCard.setState(data.bar)
        if (data.isNumerical) {
            binding.overviewCard.visibility = GONE
        } else {
            binding.targetCard.visibility = GONE
        }
        if (!data.hasStreak) binding.streakCard.visibility = GONE
        if (!data.hasScore) binding.scoreCard.visibility = GONE
        if (!data.hasTarget) {
            // Only values: no target, score or streak (see #166)
            binding.targetCard.visibility = GONE
            binding.streakCard.visibility = GONE
            binding.scoreCard.visibility = GONE
        }
        setPauses(data.pauses)
        binding.linearLayout.applyBottomInset()
    }

    fun setOnRemovePauseListener(listener: (Pause) -> Unit) {
        onRemovePause = listener
    }

    fun setOnEditPauseListener(listener: (Pause) -> Unit) {
        onEditPause = listener
    }

    private fun setPauses(pauses: List<Pause>) {
        val container = binding.pauseList
        container.removeAllViews()
        val dp = resources.displayMetrics.density
        val format = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).apply {
            // LocalDate.unixTime is midnight UTC
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        fun fmt(d: LocalDate) = format.format(java.util.Date(d.unixTime))
        for (pause in pauses) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((12 * dp).toInt(), (2 * dp).toInt(), (4 * dp).toInt(), (2 * dp).toInt())
            }
            val label = TextView(context).apply {
                text = context.getString(
                    R.string.pause_period,
                    pause.title.ifBlank { context.getString(R.string.pause_default_title) },
                    fmt(pause.start),
                    fmt(pause.end)
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            }
            // A light frame shows that the buttons belong to this pause
            row.background = GradientDrawable().apply {
                cornerRadius = 8 * dp
                setStroke((1 * dp).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(label.currentTextColor, 80))
            }
            row.addView(label, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            // The stock icons are not theme aware, so tint them with the text color. Otherwise
            // they can be (almost) black on a dark background.
            fun iconButton(icon: Int, description: Int, onClick: () -> Unit) = ImageButton(context).apply {
                setImageResource(icon)
                imageTintList = ColorStateList.valueOf(label.currentTextColor)
                setBackgroundResource(android.R.color.transparent)
                val pad = (10 * dp).toInt()
                setPadding(pad, pad, pad, pad)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = context.getString(description)
                setOnClickListener { onClick() }
            }
            val size = (40 * dp).toInt()
            row.addView(
                iconButton(R.drawable.ic_action_edit_dark, R.string.pause_edit_description) { onEditPause(pause) },
                LinearLayout.LayoutParams(size, size)
            )
            row.addView(
                iconButton(android.R.drawable.ic_menu_close_clear_cancel, R.string.pause_remove_description) {
                    onRemovePause(pause)
                },
                LinearLayout.LayoutParams(size, size)
            )
            container.addView(
                row,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins((16 * dp).toInt(), (4 * dp).toInt(), (16 * dp).toInt(), (4 * dp).toInt()) }
            )
        }
    }

    fun setListener(presenter: ShowHabitPresenter) {
        binding.scoreCard.setListener(presenter.scoreCardPresenter)
        binding.historyCard.setListener(presenter.historyCardPresenter)
        binding.barCard.setListener(presenter.barCardPresenter)
    }
}
