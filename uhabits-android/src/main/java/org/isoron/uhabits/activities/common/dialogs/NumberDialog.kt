package org.isoron.uhabits.activities.common.dialogs

import android.app.Dialog
import android.app.TimePickerDialog
import android.content.DialogInterface
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.text.method.DigitsKeyListener
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AppCompatDialogFragment
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.databinding.CheckmarkPopupBinding
import org.isoron.uhabits.utils.InterfaceUtils
import org.isoron.uhabits.utils.formatTime
import org.isoron.uhabits.utils.getCenter
import org.isoron.uhabits.utils.sres
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.text.ParseException
import kotlin.math.roundToInt

class NumberDialog : AppCompatDialogFragment() {

    var onToggle: (Double, String, Int?) -> Unit = { _, _, _ -> }
    var onDismiss: () -> Unit = {}

    private var dismissedViaSaveAction = false
    private var originalNotes: String = ""
    private var originalValue: Double = 0.0
    private lateinit var view: CheckmarkPopupBinding
    private lateinit var timeRow: TimeOfDayRow
    private var isDuration = false
    private var isTimeOfDay = false

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val appComponent = (requireActivity().application as HabitsApplication).component
        val prefs = appComponent.preferences
        view = CheckmarkPopupBinding.inflate(LayoutInflater.from(context))
        arrayOf(view.yesBtn).forEach {
            it.setTextColor(requireArguments().getInt("color"))
        }
        arrayOf(view.noBtn, view.unknownBtnNumber).forEach {
            it.setTextColor(view.root.sres.getColor(R.attr.contrast60))
        }
        arrayOf(view.yesBtn, view.noBtn, view.unknownBtnNumber).forEach {
            it.typeface = InterfaceUtils.getFontAwesome(requireContext())
        }
        if (!requireArguments().getBoolean("allowUnknown", true)) {
            view.unknownBtnNumber.visibility = View.GONE
        }
        view.numberButtons.visibility = View.VISIBLE
        isDuration = requireArguments().getBoolean("isDuration", false)
        if (isDuration) {
            view.value.visibility = View.GONE
            view.durationInput.visibility = View.VISIBLE
        }
        isTimeOfDay = requireArguments().getBoolean("isTimeOfDay", false)
        if (isTimeOfDay) {
            // The hours and minutes fields only hold the value; the time is chosen with a time picker (see #165)
            view.durationInput.visibility = View.GONE
            view.timeValueBtn.visibility = View.VISIBLE
            view.timeBtn.visibility = View.GONE
        }
        fixDecimalSeparator(view)
        originalNotes = requireArguments().getString("notes")!!
        originalValue = requireArguments().getDouble("value")
        view.notes.setText(originalNotes)
        showAmounts()
        timeRow = TimeOfDayRow(requireContext(), view.timeBtn, requireArguments().getInt("timeOfDay", -1).takeIf { it >= 0 })
        view.value.setText(
            when {
                originalValue < 0.01 -> "0"
                else -> DecimalFormat("#.##").format(originalValue)
            }
        )
        if (isDuration && originalValue >= 0.5) {
            val total = originalValue.roundToInt()
            view.hours.setText((total / 60).toString())
            view.minutes.setText((total % 60).toString())
        }
        if (isTimeOfDay) {
            renderTime()
            view.timeValueBtn.setOnClickListener { pickTime() }
        }
        (if (isDuration) view.minutes else view.value).setOnKeyListener { _, keyCode, event ->
            if (event.action == MotionEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_ENTER) {
                save()
                return@setOnKeyListener true
            }
            return@setOnKeyListener false
        }
        view.saveBtn.setOnClickListener {
            save()
        }

        view.unknownBtnNumber.setOnClickListener {
            view.value.setText(DecimalFormat("#.###").format((Entry.UNKNOWN.toDouble() / 1000)))
            view.hours.text?.clear()
            view.minutes.text?.clear()
            if (isTimeOfDay) renderTime()
            save()
        }

        view.notes.setOnEditorActionListener { v, actionId, event ->
            save()
            true
        }
        // Focus the value right away and let the dialog window open the keyboard together
        // with the dialog, instead of simulating a tap 250 ms later (#66). The delayed tap
        // made the keyboard appear late and could interfere with a fast tap by the user.
        val focused = if (isDuration) view.hours else view.value
        if (!isTimeOfDay) {
            focused.requestFocus()
            focused.setSelection(focused.length())
        }
        val dialog = Dialog(requireContext())
        dialog.setContentView(view.root)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setSoftInputMode(
                if (isTimeOfDay) WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN else WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            )
        }
        return dialog
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)

        if (!dismissedViaSaveAction) {
            val currentNotes = view.notes.text.toString().trim()
            if (currentNotes != originalNotes || timeRow.result != Entry.TIME_UNCHANGED) {
                onToggle(originalValue, currentNotes, timeRow.result)
            }
        }
        onDismiss()
    }

    /**
     * Lists the single amounts of the day with their times (see #161). The value field stays the day
     * total: raising it adds an amount at the chosen time, lowering it takes off the latest amounts.
     */
    private fun showAmounts() {
        val values = requireArguments().getIntArray("amountValues") ?: return
        val times = requireArguments().getIntArray("amountTimes") ?: return
        if (values.size < 2) return
        val format = DecimalFormat("#.##")
        val lines = values.indices.map { i ->
            val time = times[i].takeIf { it >= 0 }?.let { formatTime(requireContext(), it / 60, it % 60) }
                ?: getString(R.string.amount_without_time)
            "$time   +${format.format(values[i] / 1000.0)}"
        }
        view.amountsText.text = getString(R.string.amounts_logged) + "\n" + lines.joinToString("\n")
        view.amountsText.visibility = View.VISIBLE
    }

    /** Shows the chosen time on the time button, or asks for it while there is none. */
    private fun renderTime() {
        val h = view.hours.text.toString().toIntOrNull()
        val m = view.minutes.text.toString().toIntOrNull()
        view.timeValueBtn.text = if (h == null && m == null) {
            getString(R.string.time_of_day_pick)
        } else {
            formatTime(requireContext(), h ?: 0, m ?: 0)
        }
    }

    private fun pickTime() {
        // A stored time after midnight is above 24:00 (see #173); the picker works on the clock
        val h = (view.hours.text.toString().toIntOrNull() ?: 6) % 24
        val m = view.minutes.text.toString().toIntOrNull() ?: 0
        TimePickerDialog(
            requireContext(),
            { _, hour, minute ->
                view.hours.setText(hour.toString())
                view.minutes.setText(minute.toString())
                renderTime()
            },
            h,
            m,
            DateFormat.is24HourFormat(requireContext())
        ).show()
    }

    private fun fixDecimalSeparator(view: CheckmarkPopupBinding) {
        // https://stackoverflow.com/a/34256139
        val separator = DecimalFormatSymbols.getInstance().decimalSeparator
        view.value.keyListener = DigitsKeyListener.getInstance("0123456789$separator")

        // https://github.com/flutter/flutter/issues/61175
        val currKeyboard = Settings.Secure.getString(
            requireContext().contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        )
        if (currKeyboard.contains("swiftkey") || currKeyboard.contains("samsung")) {
            view.value.inputType = EditorInfo.TYPE_CLASS_TEXT
        }
    }

    fun save() {
        dismissedViaSaveAction = true
        var value = originalValue
        try {
            if (isDuration) {
                val h = view.hours.text.toString().toIntOrNull()
                val m = view.minutes.text.toString().toIntOrNull()
                value = if (h == null && m == null) Entry.UNKNOWN.toDouble() / 1000 else (h ?: 0) * 60.0 + (m ?: 0)
            } else {
                val numberFormat = NumberFormat.getInstance()
                val valueStr = view.value.text.toString()
                value = if (valueStr.isNotEmpty()) {
                    numberFormat.parse(valueStr)!!.toDouble()
                } else {
                    Entry.UNKNOWN.toDouble() / 1000
                }
            }
        } catch (e: ParseException) {
            // NOP
        }
        val notes = view.notes.text.toString().trim()
        val location = view.saveBtn.getCenter()
        onToggle(value, notes, timeRow.result)
        requireDialog().dismiss()
    }
}
