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
import org.isoron.uhabits.core.models.Amount
import org.isoron.uhabits.core.models.DurationFormat
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitTimer
import org.isoron.uhabits.databinding.CheckmarkPopupBinding
import org.isoron.uhabits.timer.HabitTimerController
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
    private var tick: Runnable = Runnable {}

    /** A duration is chosen with the duration picker; a time of day, which is a duration too, with the time picker. */
    private val usesDurationPicker get() = isDuration && !isTimeOfDay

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
        if (usesDurationPicker) {
            view.value.visibility = View.GONE
            // The hours and minutes fields only hold the value; a duration picker chooses it (see #298)
            view.durationInput.visibility = View.GONE
            view.timeValueBtn.visibility = View.VISIBLE
            view.timeBtn.visibility = View.GONE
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
        if (usesDurationPicker) {
            renderDuration()
            view.timeValueBtn.setOnClickListener { pickDuration() }
        }
        view.value.setOnKeyListener { _, keyCode, event ->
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
            if (usesDurationPicker) renderDuration()
            save()
        }

        view.notes.setOnEditorActionListener { v, actionId, event ->
            save()
            true
        }
        // Focus the value right away and let the dialog window open the keyboard together
        // with the dialog, instead of simulating a tap 250 ms later (#66). The delayed tap
        // made the keyboard appear late and could interfere with a fast tap by the user.
        val focused = view.value
        if (!isTimeOfDay && !usesDurationPicker) {
            focused.requestFocus()
            focused.setSelection(focused.length())
        }
        setupTimer()
        val dialog = Dialog(requireContext())
        dialog.setContentView(view.root)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setSoftInputMode(
                if (isTimeOfDay || usesDurationPicker) WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN else WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            )
        }
        return dialog
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        view.timerBtn.removeCallbacks(tick)

        if (!dismissedViaSaveAction) {
            val currentNotes = view.notes.text.toString().trim()
            if (currentNotes != originalNotes || timeRow.result != Entry.TIME_UNCHANGED) {
                onToggle(originalValue, currentNotes, timeRow.result)
            }
        }
        onDismiss()
    }

    /**
     * Lists the single amounts of the day with their times (see #161, #279). The value field stays the day
     * total: raising it adds an amount at the chosen time, lowering it takes off the latest amounts.
     */
    private fun showAmounts() {
        val values = requireArguments().getIntArray("amountValues") ?: return
        val times = requireArguments().getIntArray("amountTimes") ?: return
        val amounts = values.indices.map { Amount(values[it], times[it].takeIf { t -> t >= 0 }) }
        view.amountsList.accentColor = requireArguments().getInt("color")
        view.amountsList.setAmounts(amounts, requireArguments().getString("unit").orEmpty())
    }

    /**
     * A timer for a duration habit: "Start timer", or "Stop timer" with the running time (see #24).
     * Starting or stopping closes the dialog; stopping adds the elapsed time to today's value.
     */
    private fun setupTimer() {
        val habitId = requireArguments().getLong("timerHabitId", -1)
        if (habitId < 0 || !usesDurationPicker) return
        val controller = HabitTimerController(requireContext())
        view.timerBtn.visibility = View.VISIBLE
        // Both timer actions read as actions in the habit color; wrapped labels get the room they need
        arrayOf(view.timerBtn, view.countdownBtn).forEach {
            it.setTextColor(requireArguments().getInt("color"))
        }
        view.timerBtn.setOnClickListener {
            if (controller.runningTimer(habitId) != null) controller.stop(habitId) else controller.start(habitId)
            dismissedViaSaveAction = true
            dismissAllowingStateLoss()
        }
        view.countdownBtn.setOnClickListener {
            // Hours, minutes and seconds like the Android Clock timer (see #490)
            CountdownPickerDialog.show(requireContext(), requireArguments().getInt("color")) { millis ->
                if (isAdded) {
                    controller.start(habitId, millis)
                    dismissedViaSaveAction = true
                    dismissAllowingStateLoss()
                }
            }
        }
        arrayOf(view.timerPauseBtn, view.timerPlusBtn, view.timerResetBtn).forEach {
            it.setTextColor(requireArguments().getInt("color"))
        }
        view.timerTime.setTextColor(requireArguments().getInt("color"))
        fun control(action: () -> Unit) = View.OnClickListener {
            action()
            // Show the new state right away instead of at the next second
            view.timerBtn.removeCallbacks(tick)
            tick.run()
        }
        view.timerPauseBtn.setOnClickListener(
            control {
                val timer = controller.runningTimer(habitId)
                if (timer?.isPaused == true) controller.resume(habitId) else controller.pause(habitId)
            }
        )
        view.timerPlusBtn.setOnClickListener(control { controller.addMinute(habitId) })
        view.timerResetBtn.setOnClickListener(control { controller.reset(habitId) })
        tick = object : Runnable {
            override fun run() {
                // removeCallbacks does not reach a view that is already detached, so the tick can still
                // fire after the dialog is gone: stop on its own then instead of touching a dead fragment
                if (!isAdded) return
                val timer = controller.runningTimer(habitId)
                view.countdownBtn.visibility = if (timer == null) View.VISIBLE else View.GONE
                val now = System.currentTimeMillis()
                view.timerBtn.text = getString(if (timer == null) R.string.timer_start else R.string.timer_stop)
                // The running time is large, with the countdown controls below it
                view.timerTime.visibility = if (timer == null) View.GONE else View.VISIBLE
                view.timerControls.visibility = if (timer?.isCountdown == true) View.VISIBLE else View.GONE
                if (timer != null) {
                    view.timerTime.text = HabitTimer.formatElapsed(
                        if (timer.isCountdown) timer.remainingMillis(now) else timer.elapsedMillis(now)
                    )
                    view.timerPauseBtn.text = getString(if (timer.isPaused) R.string.timer_resume else R.string.timer_pause)
                }
                view.timerBtn.postDelayed(this, 1000)
            }
        }
        tick.run()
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

    /** Shows the chosen duration as h:mm on the picker button; a day without a value reads 0:00. */
    private fun renderDuration() {
        val h = view.hours.text.toString().toIntOrNull()
        val m = view.minutes.text.toString().toIntOrNull()
        view.timeValueBtn.text = DurationFormat.format((h ?: 0) * 60.0 + (m ?: 0))
    }

    private fun pickDuration() {
        val h = view.hours.text.toString().toIntOrNull() ?: 0
        val m = view.minutes.text.toString().toIntOrNull() ?: 0
        DurationPickerDialog.show(requireContext(), h * 60 + m) { total ->
            view.hours.setText((total / 60).toString())
            view.minutes.setText((total % 60).toString())
            renderDuration()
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
