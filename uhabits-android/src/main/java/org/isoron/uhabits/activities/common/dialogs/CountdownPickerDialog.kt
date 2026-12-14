package org.isoron.uhabits.activities.common.dialogs

import android.content.Context
import android.content.DialogInterface
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.isoron.uhabits.R

/**
 * Sets the length of a countdown like the timer of the Android Clock app: wheels for hours, minutes
 * and seconds (see #490). The buttons use the habit color.
 */
object CountdownPickerDialog {
    /** Opens the picker; [onStart] gets the chosen length in milliseconds, always above zero. */
    fun show(context: Context, color: Int, onStart: (Long) -> Unit) {
        fun wheel(max: Int, start: Int, hint: Int) = NumberPicker(context).apply {
            minValue = 0
            maxValue = max
            value = start
            setFormatter { String.format("%02d", it) }
            contentDescription = context.getString(hint)
        }
        val hours = wheel(23, 0, R.string.duration_hours_hint)
        val minutes = wheel(59, 5, R.string.duration_minutes_hint)
        val seconds = wheel(59, 0, R.string.timer_seconds_hint)
        fun colon() = TextView(context).apply {
            text = ":"
            textSize = 24f
            gravity = Gravity.CENTER
            setPadding(24, 0, 24, 0)
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 0)
            addView(hours)
            addView(colon())
            addView(minutes)
            addView(colon())
            addView(seconds)
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.timer_countdown)
            .setView(row)
            .setPositiveButton(R.string.timer_countdown_start) { _, _ ->
                // Takes over a value that was typed into a wheel without leaving it
                listOf(hours, minutes, seconds).forEach { it.clearFocus() }
                val total = (hours.value * 3600L + minutes.value * 60L + seconds.value) * 1000
                if (total > 0) onStart(total)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        val start = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
        listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE).forEach {
            dialog.getButton(it).setTextColor(color)
        }
        // Nothing to start while all wheels read zero
        fun update() {
            start.isEnabled = hours.value + minutes.value + seconds.value > 0
            start.alpha = if (start.isEnabled) 1f else 0.4f
        }
        listOf(hours, minutes, seconds).forEach { it.setOnValueChangedListener { _, _, _ -> update() } }
        update()
    }
}
