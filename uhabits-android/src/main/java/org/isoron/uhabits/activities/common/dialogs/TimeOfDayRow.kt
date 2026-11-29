package org.isoron.uhabits.activities.common.dialogs

import android.app.TimePickerDialog
import android.content.Context
import android.content.DialogInterface
import android.text.format.DateFormat
import android.widget.TextView
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Entry
import java.util.Calendar

/**
 * The "time of day" row of the check mark and number dialogs. Shows the stored time (or a hint)
 * and lets the user change or clear it with a time picker.
 */
class TimeOfDayRow(
    private val context: Context,
    private val label: TextView,
    private val original: Int?
) {
    private var current: Int? = original
    private var touched = false

    init {
        render()
        label.setOnClickListener { pick() }
    }

    /** The value to save: [Entry.TIME_UNCHANGED] unless the user touched the row. */
    val result: Int?
        get() = if (touched) current else Entry.TIME_UNCHANGED

    private fun pick() {
        val start = current ?: (Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) })
        val dialog = TimePickerDialog(
            context,
            { _, hour, minute -> set(hour * 60 + minute) },
            start / 60,
            start % 60,
            DateFormat.is24HourFormat(context)
        )
        if (current != null) {
            dialog.setButton(DialogInterface.BUTTON_NEUTRAL, context.getString(R.string.time_of_day_clear)) { _, _ -> set(null) }
        }
        dialog.show()
    }

    private fun set(minutes: Int?) {
        current = minutes
        touched = true
        render()
    }

    private fun render() {
        val minutes = current
        label.text = if (minutes == null) {
            context.getString(R.string.time_of_day_add)
        } else {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, minutes / 60)
                set(Calendar.MINUTE, minutes % 60)
            }
            context.getString(R.string.time_of_day_format, DateFormat.getTimeFormat(context).format(cal.time))
        }
    }
}
