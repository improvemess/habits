package org.isoron.uhabits.activities.common.dialogs

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.isoron.uhabits.R
import kotlin.math.max

/**
 * Picks a duration with two number wheels, hours and minutes (see #298). Unlike the Material time picker,
 * which is made for a time of day, the hours are not limited to 23.
 */
object DurationPickerDialog {
    private const val MIN_MAX_HOURS = 99

    /** Opens the picker at [totalMinutes]; [onPicked] gets the chosen duration in minutes. */
    fun show(context: Context, totalMinutes: Int, onPicked: (Int) -> Unit) {
        val minutes = max(0, totalMinutes)
        val hoursPicker = NumberPicker(context).apply {
            minValue = 0
            maxValue = max(MIN_MAX_HOURS, minutes / 60)
            value = minutes / 60
            contentDescription = context.getString(R.string.duration_hours_hint)
        }
        val minutesPicker = NumberPicker(context).apply {
            minValue = 0
            maxValue = 59
            value = minutes % 60
            setFormatter { String.format("%02d", it) }
            contentDescription = context.getString(R.string.duration_minutes_hint)
        }
        val colon = TextView(context).apply {
            text = ":"
            textSize = 24f
            gravity = Gravity.CENTER
            setPadding(24, 0, 24, 0)
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 0)
            addView(hoursPicker)
            addView(colon)
            addView(minutesPicker)
        }
        AlertDialog.Builder(context)
            .setTitle(R.string.duration_pick)
            .setView(row)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                // Takes over a value that was typed into a wheel without leaving it
                hoursPicker.clearFocus()
                minutesPicker.clearFocus()
                onPicked(hoursPicker.value * 60 + minutesPicker.value)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
