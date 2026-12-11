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
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.DurationFormat
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.screens.habits.list.ZzState
import org.isoron.uhabits.inject.ActivityContext
import org.isoron.uhabits.utils.InterfaceUtils.getDimension
import org.isoron.uhabits.utils.OnColor
import org.isoron.uhabits.utils.dim
import org.isoron.uhabits.utils.drawNotesIndicator
import org.isoron.uhabits.utils.drawZz
import org.isoron.uhabits.utils.getFontAwesome
import org.isoron.uhabits.utils.sp
import org.isoron.uhabits.utils.sres
import java.text.DecimalFormat

data class NumberButtonState(
    val color: Int,
    val value: Double,
    val completed: Boolean,
    val units: String,
    val notes: String,
    val isNegative: Boolean = false,
    val zz: ZzState = ZzState.NONE,
    /** Habit without a target: a value is shown in the habit color, there is no goal to reach. */
    val recordOnly: Boolean = false,
    val isDuration: Boolean = false,
    /** An empty day that a cheat day bridged: shown with the outlined check instead of the value (see #180). */
    val bridged: Boolean = false,
    /** A time of day: an empty day shows a dash instead of 0 (see #165). */
    val isTimeOfDay: Boolean = false,
    /** Last value before today, shown in gray on a day without entry (see #220). */
    val proposal: Double? = null,
    /** The habit color the row is filled with (see #310); 0 for the normal card. */
    val background: Int = 0
)

private val BOLD_TYPEFACE = Typeface.create("sans-serif-condensed", Typeface.BOLD)
private val NORMAL_TYPEFACE = Typeface.create("sans-serif-condensed", Typeface.NORMAL)

fun Double.toShortString(): String = when {
    this >= 1e9 -> String.format("%.1fG", this / 1e9)
    this >= 1e8 -> String.format("%.0fM", this / 1e6)
    this >= 1e7 -> String.format("%.1fM", this / 1e6)
    this >= 1e6 -> String.format("%.1fM", this / 1e6)
    this >= 1e5 -> String.format("%.0fk", this / 1e3)
    this >= 1e4 -> String.format("%.1fk", this / 1e3)
    this >= 1e3 -> String.format("%.1fk", this / 1e3)
    this >= 1e2 -> DecimalFormat("#").format(this)
    this >= 1e1 -> DecimalFormat("#.#").format(this)
    else -> DecimalFormat("#.##").format(this)
}

class NumberButtonView(
    @ActivityContext context: Context,
    val preferences: Preferences
) : View(context) {

    private var state = NumberButtonState(0, 0.0, false, "", "")

    var onEdit: () -> Unit = { }

    var onIncrement: () -> Unit = { }

    private var drawer: Drawer = Drawer(context)

    fun setState(newState: NumberButtonState) {
        state = newState
        invalidate()
    }

    private val gestures = EntryButtonGestures(this) { preferences.isShortToggleEnabled }

    init {
        isClickable = true
        isLongClickable = true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = gestures.onTouchEvent(event)

    /** Main action: increments the value. */
    override fun performClick(): Boolean {
        super.performClick()
        onIncrement()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        return true
    }

    /** Opens the dialog for value, notes and corrections. */
    override fun performLongClick(): Boolean {
        onEdit()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawer.draw(canvas)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = getDimension(context, R.dimen.checkmarkWidth).toInt()
        val height = getDimension(context, R.dimen.checkmarkHeight).toInt()
        setMeasuredDimension(width, height)
    }

    private inner class Drawer(context: Context) {

        private val em: Float
        private val rect: RectF = RectF()

        private val themeLowContrast: Int
        private val themeMediumContrast: Int
        private var onColor: OnColor? = null
        private val lowContrast get() = colored()?.graphic ?: themeLowContrast
        private val mediumContrast get() = colored()?.text ?: themeMediumContrast

        private fun colored(): OnColor? {
            val background = this@NumberButtonView.state.background
            if (background == 0) return null
            if (onColor?.background != background) onColor = OnColor(background)
            return onColor
        }

        private val pNotesIndicator = Paint()

        private val paint = TextPaint().apply {
            typeface = getFontAwesome()
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }

        private val pUnit: TextPaint = TextPaint().apply {
            textSize = getDimension(context, R.dimen.smallerTextSize)
            typeface = NORMAL_TYPEFACE
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }

        private val pNumber: TextPaint = TextPaint().apply {
            textSize = dim(R.dimen.smallTextSize)
            typeface = BOLD_TYPEFACE
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }

        init {
            em = pNumber.measureText("m")
            themeLowContrast = sres.getColor(R.attr.contrast40)
            themeMediumContrast = sres.getColor(R.attr.contrast60)
        }

        /** The outlined check of a day that a cheat day bridged, like in the checkmark button (see #180). */
        private fun drawBridged(canvas: Canvas) {
            val check = resources.getString(R.string.fa_check)
            val paint = TextPaint().apply {
                typeface = getFontAwesome()
                isAntiAlias = true
                textAlign = Paint.Align.CENTER
                textSize = sp(13.0f)
                color = state.color
                strokeWidth = 5f
                style = Paint.Style.STROKE
            }
            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            rect.offset(0f, 0.5f * em)
            canvas.drawText(check, rect.centerX(), rect.centerY(), paint)
            paint.color = if (state.background != 0) state.background else sres.getColor(R.attr.cardBgColor)
            paint.style = Paint.Style.FILL
            canvas.drawText(check, rect.centerX(), rect.centerY(), paint)
            drawNotesIndicator(
                pNotesIndicator = pNotesIndicator,
                canvas = canvas,
                color = state.color,
                size = em,
                notes = state.notes
            )
        }

        fun draw(canvas: Canvas) {
            // A day without entry of a habit that tracks its progression shows the last value in gray
            val isProposal = this@NumberButtonView.state.proposal != null &&
                this@NumberButtonView.state.value == Entry.UNKNOWN.toDouble() / 1000
            val state = if (isProposal) {
                this@NumberButtonView.state.copy(value = this@NumberButtonView.state.proposal!!, bridged = false)
            } else {
                this@NumberButtonView.state
            }
            if (state.bridged && state.value <= 0.0 && state.value != Entry.SKIP.toDouble() / 1000) {
                drawBridged(canvas)
                return
            }
            // Skipped days, and with progression tracking days without entry, are shown as "zz"
            val isZz = state.zz != ZzState.NONE &&
                (state.value == Entry.SKIP.toDouble() / 1000 || state.value == Entry.UNKNOWN.toDouble() / 1000)
            val activeColor = when {
                isZz -> if (state.zz == ZzState.STREAK) state.color else lowContrast
                isProposal -> lowContrast
                state.isNegative && !state.completed && state.value > 0.0 -> if (state.background != 0) mediumContrast else NEGATIVE_RED
                state.recordOnly && state.value > 0.0 -> state.color
                state.completed -> state.color
                // A day without entry and an entry reset to 0 look the same
                state.value <= 0.0 -> lowContrast
                else -> mediumContrast
            }

            var label: String
            val typeface: Typeface
            val textSize: Float

            when {
                isZz -> {
                    // A day that does not affect the streak: bold "zz", like in the checkmark button
                    label = "zz"
                    textSize = dim(R.dimen.smallTextSize)
                    typeface = BOLD_TYPEFACE
                }

                state.value == Entry.SKIP.toDouble() / 1000 -> {
                    label = resources.getString(R.string.fa_skipped)
                    textSize = dim(R.dimen.smallTextSize)
                    typeface = getFontAwesome()
                }

                state.value > 0 || (state.value == 0.0 && !state.isTimeOfDay) -> {
                    label = if (state.isDuration) DurationFormat.format(state.value) else state.value.toShortString()
                    typeface = BOLD_TYPEFACE
                    textSize = dim(R.dimen.smallTextSize)
                }

                else -> {
                    label = if (state.isTimeOfDay) "–" else if (state.isDuration) DurationFormat.format(0.0) else "0"
                    typeface = BOLD_TYPEFACE
                    textSize = dim(R.dimen.smallTextSize)
                }
            }

            // Marker at the upper right of the number: cross when a limit is exceeded,
            // check mark when a goal is reached (so it is visible without color)
            val isNumber = !isZz && state.value >= 0 && state.value != Entry.SKIP.toDouble() / 1000
            val marker: String? = when {
                !isNumber -> null
                state.isNegative && !state.completed && state.value > 0.0 -> resources.getString(R.string.fa_times)
                !state.isNegative && state.completed && state.value > 0.0 -> resources.getString(R.string.fa_check)
                else -> null
            }
            val markerPaint = TextPaint(pNumber).apply {
                this.typeface = getFontAwesome()
                this.textSize = 0.75f * dim(R.dimen.smallerTextSize)
                textAlign = Paint.Align.LEFT
            }

            pNumber.textSize = textSize
            pNumber.typeface = typeface
            // The number is centered, so it must fit into half the width together with the marker:
            // shrink it instead of cutting it off
            val markerSpace = if (marker != null) markerPaint.measureText(marker) + 0.15f * em else 0f
            val maxHalfWidth = width * 0.5f - 0.1f * em
            while (pNumber.textSize > 0.6f * textSize &&
                pNumber.measureText(label) / 2f + markerSpace > maxHalfWidth
            ) {
                pNumber.textSize = pNumber.textSize * 0.95f
            }
            pNumber.color = activeColor
            pUnit.color = activeColor

            // A "zz" day shows only the "zz", centered and without the unit
            if (isZz) {
                // Draw the "zz" without units, with a raised second z
                rect.set(0f, 0f, width.toFloat(), height.toFloat())
                rect.offset(0f, 0.5f * em)
                drawZz(canvas, pNumber, rect.centerX(), rect.centerY())
            } else if (state.units.isBlank() || state.isDuration) {
                // Draw number without units
                rect.set(0f, 0f, width.toFloat(), height.toFloat())
                rect.offset(0f, 0.5f * em)
                canvas.drawText(label, rect.centerX(), rect.centerY(), pNumber)
            } else {
                // Draw number
                rect.set(0f, 0f, width.toFloat(), height.toFloat())
                canvas.drawText(label, rect.centerX(), rect.centerY(), pNumber)

                // Draw units
                val maxUnitsWidth = width * 0.9f
                var trimmedUnits = state.units
                while (trimmedUnits.length > 2 && pUnit.measureText(trimmedUnits) > maxUnitsWidth) {
                    trimmedUnits = trimmedUnits.dropLast(2) + "…"
                }
                rect.offset(0f, 1.3f * em)
                canvas.drawText(trimmedUnits, rect.centerX(), rect.centerY(), pUnit)
            }

            if (marker != null) {
                val numberWidth = pNumber.measureText(label)
                markerPaint.color = activeColor
                canvas.drawText(
                    marker,
                    width / 2f + numberWidth / 2f + 0.15f * em,
                    height / 2f - 0.55f * em,
                    markerPaint
                )
            }

            drawNotesIndicator(
                pNotesIndicator = pNotesIndicator,
                canvas = canvas,
                color = state.color,
                size = em,
                notes = state.notes
            )
        }
    }
}

@Inject
class NumberButtonViewFactory(
    @ActivityContext val context: Context,
    val preferences: Preferences
) {
    fun create() = NumberButtonView(context, preferences)
}
