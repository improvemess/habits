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

import android.content.ContentUris
import android.os.Bundle
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.CompositeDateValidator
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.AndroidDirFinder
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.activities.HabitsDirFinder
import org.isoron.uhabits.activities.common.dialogs.CheckmarkDialog
import org.isoron.uhabits.activities.common.dialogs.ConfirmDeleteDialog
import org.isoron.uhabits.activities.common.dialogs.HistoryEditorDialog
import org.isoron.uhabits.activities.common.dialogs.NumberDialog
import org.isoron.uhabits.autopause.AutoPauseDialog
import org.isoron.uhabits.autopause.AutoPauseWork
import org.isoron.uhabits.core.commands.ChangeAutoPauseCommand
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.OverrideAutoPauseCommand
import org.isoron.uhabits.core.models.Amount
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.Pause
import org.isoron.uhabits.core.models.PauseList
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.callbacks.CheckMarkDialogCallback
import org.isoron.uhabits.core.ui.callbacks.NumberPickerCallback
import org.isoron.uhabits.core.ui.callbacks.OnConfirmedCallback
import org.isoron.uhabits.core.ui.screens.habits.show.ShowHabitMenuPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.ShowHabitPresenter
import org.isoron.uhabits.core.ui.views.DarkTheme
import org.isoron.uhabits.core.ui.views.OnDateClickedListener
import org.isoron.uhabits.intents.IntentFactory
import org.isoron.uhabits.sharing.WriteNotifications
import org.isoron.uhabits.sharing.leaveJointDialog
import org.isoron.uhabits.sharing.recordedRows
import org.isoron.uhabits.sharing.refreshAudience
import org.isoron.uhabits.sharing.sharingIntent
import org.isoron.uhabits.sharing.sharingSummary
import org.isoron.uhabits.sharing.togetherCard
import org.isoron.uhabits.utils.applyRootViewInsets
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.dismissCurrentAndShow
import org.isoron.uhabits.utils.dismissCurrentDialog
import org.isoron.uhabits.utils.showMessage
import org.isoron.uhabits.utils.showSendFileScreen
import org.isoron.uhabits.widgets.WidgetUpdater

class ShowHabitActivity : AppCompatActivity(), CommandRunner.Listener {

    private lateinit var commandRunner: CommandRunner
    private lateinit var menu: ShowHabitMenu
    private lateinit var view: ShowHabitView
    private lateinit var habit: Habit
    private lateinit var preferences: Preferences
    private lateinit var themeSwitcher: AndroidThemeSwitcher
    private lateinit var widgetUpdater: WidgetUpdater

    private val scope = CoroutineScope(Dispatchers.Main)
    private lateinit var presenter: ShowHabitPresenter
    private val screen = Screen()

    /** What to do with the answer of the system dialog for the approximate location (see #230). */
    private var onLocationPermission: ((Boolean) -> Unit)? = null
    private val locationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            onLocationPermission?.invoke(granted)
            onLocationPermission = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val appComponent = (applicationContext as HabitsApplication).component
        val habitList = appComponent.habitList
        // Ohne gültige Habit-URI (z. B. gelöschte Gewohnheit, oder neu erzeugt durch
        // "Nach oben" aus einer Kind-Activity) schließen statt abzustürzen.
        val found = intent.data?.let { habitList.getById(ContentUris.parseId(it)) }
        if (found == null) {
            finish()
            return
        }
        habit = found
        preferences = appComponent.preferences
        commandRunner = appComponent.commandRunner
        widgetUpdater = appComponent.widgetUpdater

        themeSwitcher = AndroidThemeSwitcher(this, preferences)
        themeSwitcher.apply()

        presenter = ShowHabitPresenter(
            commandRunner = commandRunner,
            habit = habit,
            habitList = habitList,
            preferences = preferences,
            screen = screen
        )

        view = ShowHabitView(this)

        val menuPresenter = ShowHabitMenuPresenter(
            commandRunner = commandRunner,
            habit = habit,
            habitList = habitList,
            screen = screen,
            system = HabitsDirFinder(AndroidDirFinder(this)),
            taskRunner = appComponent.taskRunner,
            joint = appComponent.jointUpdates
        )

        menu = ShowHabitMenu(
            activity = this,
            presenter = menuPresenter,
            preferences = preferences
        )

        view.setListener(presenter)
        view.setOnEditPauseListener { pause -> menuPresenter.onEditPauseEnd(pause) }
        view.setOnRemovePauseListener { pause ->
            // A pause that has not started yet only needs a plain confirmation. For a running
            // pause, also explain that its past days become normal days again.
            val message = if (pause.start.isNewerThan(getToday())) {
                R.string.pause_remove_message_future
            } else {
                R.string.pause_remove_message
            }
            MaterialAlertDialogBuilder(this, dialogTheme())
                .setTitle(R.string.pause_remove_title)
                .setMessage(message)
                .setPositiveButton(R.string.pause_remove_confirm) { _, _ ->
                    menuPresenter.onRemovePause(pause)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
        view.applyRootViewInsets()
        setContentView(view)
    }

    private fun dialogTheme(): Int =
        if (themeSwitcher.currentTheme is DarkTheme) R.style.PauseDialogDark else 0

    /** Asks for an optional reason for a new pause. An empty title is fine. */
    private fun askForPauseTitle(onConfirmed: (String) -> Unit) {
        val input = EditText(this).apply {
            setSingleLine()
            hint = getString(R.string.pause_title_hint)
        }
        val padding = (20 * resources.displayMetrics.density).toInt()
        val container = FrameLayout(this).apply {
            setPadding(padding, padding / 2, padding, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this, dialogTheme())
            .setTitle(R.string.pause_title_dialog)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ -> onConfirmed(input.text.toString().trim()) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onCreateOptionsMenu(m: Menu): Boolean {
        return menu.onCreateOptionsMenu(m)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return menu.onOptionsItemSelected(item)
    }

    override fun onResume() {
        super.onResume()
        commandRunner.addListener(this)
        supportFragmentManager.findFragmentByTag("historyEditor")?.let {
            (it as HistoryEditorDialog).setOnDateClickedListener(presenter.historyCardPresenter)
        }
        screen.refresh()
        showSharing()
        scope.launch {
            refreshAudience(this@ShowHabitActivity, habit)
            showSharing()
        }
    }

    /** "Pause automatically when outside an area" (#230): off by default, asks for permission only when needed. */
    fun showAutoPauseDialog() {
        AutoPauseDialog(
            activity = this,
            current = habit.autoPause,
            dialogTheme = dialogTheme(),
            requestPermission = { onResult ->
                onLocationPermission = onResult
                locationPermission.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
            },
            onSaved = { settings ->
                commandRunner.run(
                    ChangeAutoPauseCommand((applicationContext as HabitsApplication).component.habitList, habit, settings)
                )
                val any = (applicationContext as HabitsApplication).component.habitList.any { it.autoPause.isActive }
                AutoPauseWork.update(this, any)
                if (settings.isActive) AutoPauseWork.checkNow(this)
            }
        ).show()
    }

    /** The row of the automatic pause (#230): today's state and the way to override it. */
    private fun showAutoPause() {
        val settings = habit.autoPause
        if (!settings.isActive) {
            view.setAutoPause(null, null, {}, {})
            return
        }
        val today = getToday()
        val habitList = (applicationContext as HabitsApplication).component.habitList
        val open = { showAutoPauseDialog() }
        when {
            habit.autoPauseDays.isAutoPaused(today) -> view.setAutoPause(
                getString(R.string.auto_pause_status_paused),
                getString(R.string.auto_pause_resume_today),
                open
            ) { commandRunner.run(OverrideAutoPauseCommand(habitList, habit, today)) }
            habit.autoPauseDays.isOverridden(today) -> view.setAutoPause(
                getString(R.string.auto_pause_status_overridden),
                getString(R.string.auto_pause_pause_again),
                open
            ) { commandRunner.run(OverrideAutoPauseCommand(habitList, habit, today, override = false)) }
            else -> view.setAutoPause(getString(R.string.auto_pause_status_on), null, open, {})
        }
    }

    /** The row "Sharing" (#352): who sees the habit, leading to the access or the share screen. */
    private fun showSharing() {
        val open = { intent.data?.let { startActivity(sharingIntent(this, it)) } ?: Unit }
        view.setSharing(sharingSummary(this, habit), open)
        val component = (applicationContext as HabitsApplication).component
        view.setTogether(
            togetherCard(this, component, habit),
            themeSwitcher.currentTheme.color(habit.color).toInt(),
            open
        )
    }

    /** "Recorded by friends" (#373): the entries of friends that still stand, each with "Undo". */
    private fun showRecorded() {
        val component = (applicationContext as HabitsApplication).component
        view.setRecorded(
            recordedRows(component, habit),
            themeSwitcher.currentTheme.color(habit.color).toInt()
        ) { requestId ->
            scope.launch {
                try {
                    component.writeInbox.undo(requestId)
                    WriteNotifications.cancel(this@ShowHabitActivity, requestId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A failed answer is sent by the next sync; the card shows what stands.
                    Log.w("ShowHabitActivity", "Undo failed", e)
                }
                screen.refresh()
            }
        }
    }

    override fun onPause() {
        dismissCurrentDialog()
        commandRunner.removeListener(this)
        super.onPause()
    }

    override fun onCommandFinished(command: Command) {
        screen.refresh()
    }

    inner class Screen : ShowHabitMenuPresenter.Screen, ShowHabitPresenter.Screen {
        override fun updateWidgets() {
            widgetUpdater.updateWidgets()
        }

        override fun refresh() {
            scope.launch {
                (applicationContext as HabitsApplication).component.jointProgress.attach()
                view.setState(
                    ShowHabitPresenter.buildState(
                        habit = habit,
                        preferences = preferences,
                        theme = themeSwitcher.currentTheme
                    )
                )
                showSharing()
                showAutoPause()
                showRecorded()
            }
        }

        override fun showHistoryEditorDialog(listener: OnDateClickedListener) {
            val dialog = HistoryEditorDialog()
            dialog.arguments = Bundle().apply {
                putLong("habit", habit.id!!)
            }
            dialog.setOnDateClickedListener(listener)
            dialog.show(supportFragmentManager, "historyEditor")
        }

        override fun showFeedback() {
            window.decorView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }

        override fun showNumberPopup(
            value: Double,
            notes: String,
            allowUnknown: Boolean,
            timeOfDay: Int?,
            isDuration: Boolean,
            isTimeOfDay: Boolean,
            unit: String,
            amounts: List<Amount>,
            timerHabitId: Long?,
            color: PaletteColor,
            callback: NumberPickerCallback
        ) {
            val theme = view.currentTheme()
            val dialog = NumberDialog()
            dialog.arguments = Bundle().apply {
                putDouble("value", value)
                putString("notes", notes)
                putBoolean("allowUnknown", allowUnknown)
                putInt("timeOfDay", timeOfDay ?: -1)
                putBoolean("isDuration", isDuration)
                putBoolean("isTimeOfDay", isTimeOfDay)
                putString("unit", unit)
                putIntArray("amountValues", amounts.map { it.value }.toIntArray())
                putIntArray("amountTimes", amounts.map { it.timeOfDay ?: -1 }.toIntArray())
                putLong("timerHabitId", timerHabitId ?: -1)
                putInt("color", theme.color(color).toInt())
            }
            dialog.onToggle = { v, n, t -> callback.onNumberPicked(v, n, t) }
            dialog.dismissCurrentAndShow(supportFragmentManager, "numberDialog")
        }

        override fun showCheckmarkPopup(
            selectedValue: Int,
            notes: String,
            color: PaletteColor,
            isNegative: Boolean,
            allowUnknown: Boolean,
            timeOfDay: Int?,
            callback: CheckMarkDialogCallback
        ) {
            val theme = view.currentTheme()
            val dialog = CheckmarkDialog()
            dialog.arguments = Bundle().apply {
                putInt("color", theme.color(color).toInt())
                putInt("value", selectedValue)
                putString("notes", notes)
                putBoolean("negative", isNegative)
                putBoolean("allowUnknown", allowUnknown)
                putInt("timeOfDay", timeOfDay ?: -1)
            }
            dialog.onToggle = { v, n, t -> callback.onNotesSaved(v, n, t) }
            dialog.dismissCurrentAndShow(supportFragmentManager, "checkmarkDialog")
        }

        private fun getPopupAnchor(): View? {
            val dialog =
                supportFragmentManager.findFragmentByTag("historyEditor") as HistoryEditorDialog?
            return dialog?.dataView
        }

        override fun showEditHabitScreen(habit: Habit) {
            startActivity(IntentFactory().startEditActivity(this@ShowHabitActivity, habit))
        }

        override fun showMessage(m: ShowHabitMenuPresenter.Message?) {
            when (m) {
                ShowHabitMenuPresenter.Message.COULD_NOT_EXPORT -> {
                    showMessage(resources.getString(R.string.could_not_export))
                }

                ShowHabitMenuPresenter.Message.HABIT_ARCHIVED -> {
                    showMessage(
                        resources.getQuantityString(
                            R.plurals.toast_habits_archived,
                            1
                        )
                    )
                }

                ShowHabitMenuPresenter.Message.HABIT_UNARCHIVED -> {
                    showMessage(
                        resources.getQuantityString(
                            R.plurals.toast_habits_unarchived,
                            1
                        )
                    )
                }

                ShowHabitMenuPresenter.Message.HABIT_PAUSED ->
                    showMessage(resources.getString(R.string.toast_habit_paused))

                ShowHabitMenuPresenter.Message.PAUSE_OVERLAPS ->
                    showMessage(resources.getString(R.string.toast_pause_overlaps))

                ShowHabitMenuPresenter.Message.PAUSE_REMOVED ->
                    showMessage(resources.getString(R.string.toast_pause_removed))

                else -> {}
            }
        }

        override fun showEditPauseEndDialog(
            pause: Pause,
            earliest: LocalDate,
            latest: LocalDate,
            onPicked: (LocalDate) -> Unit
        ) {
            val validator = CompositeDateValidator.allOf(
                listOf(
                    DateValidatorPointForward.from(earliest.unixTime),
                    DateValidatorPointBackward.before(latest.unixTime)
                )
            )
            val builder = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.pause_edit_end_title)
                .setSelection(pause.end.unixTime)
                .setCalendarConstraints(CalendarConstraints.Builder().setValidator(validator).build())
            if (themeSwitcher.currentTheme is DarkTheme) {
                builder.setTheme(R.style.PauseDatePickerDark)
            }
            val picker = builder.build()
            picker.addOnPositiveButtonClickListener { selection ->
                // The picker returns UTC midnight timestamps in milliseconds.
                onPicked(LocalDate((selection / 86_400_000L).toInt() - 10957))
            }
            picker.show(supportFragmentManager, "pauseEndPicker")
        }

        override fun showPauseDialog(onPicked: (LocalDate, LocalDate, String) -> Unit) {
            // Pauses can only start today or later.
            // Days that already belong to a pause are disabled, so pauses cannot overlap.
            val pausedRanges = habit.pauses.getAll()
                .flatMap { listOf(it.start.unixTime, it.end.unixTime) }
                .toLongArray()
            // ... and pauses can only be planned about a month ahead.
            val latest = getToday().plus(PauseList.MAX_DAYS_AHEAD).unixTime
            val validator = CompositeDateValidator.allOf(
                listOf(
                    DateValidatorPointForward.now(),
                    DateValidatorPointBackward.before(latest),
                    PausedDaysValidator(pausedRanges)
                )
            )
            val constraints = CalendarConstraints.Builder()
                .setValidator(validator)
                .build()
            val builder = MaterialDatePicker.Builder.dateRangePicker()
                .setTitleText(R.string.pause)
                .setCalendarConstraints(constraints)
            if (themeSwitcher.currentTheme is DarkTheme) {
                builder.setTheme(R.style.PauseDatePickerDark)
            }
            val picker = builder.build()
            picker.addOnPositiveButtonClickListener { range ->
                val first = range.first ?: return@addOnPositiveButtonClickListener
                val second = range.second ?: first
                // The picker returns UTC midnight timestamps in milliseconds.
                val from = LocalDate((first / 86_400_000L).toInt() - 10957)
                val to = LocalDate((second / 86_400_000L).toInt() - 10957)
                askForPauseTitle { title -> onPicked(from, to, title) }
            }
            picker.show(supportFragmentManager, "pausePicker")
        }

        override fun showSendFileScreen(filename: String) {
            this@ShowHabitActivity.showSendFileScreen(filename)
        }

        override fun showDeleteConfirmationScreen(callback: OnConfirmedCallback) {
            ConfirmDeleteDialog(this@ShowHabitActivity, callback, 1).dismissCurrentAndShow()
        }

        override fun showLeaveJointDialog(
            habit: Habit,
            delete: Boolean,
            onConfirmed: (continueAlone: Boolean) -> Unit
        ) {
            leaveJointDialog(
                this@ShowHabitActivity,
                listOf(habit),
                (applicationContext as HabitsApplication).component.jointUpdates::mustLeave,
                preferences.isPrivateMode,
                delete,
                onConfirmed
            ).dismissCurrentAndShow()
        }

        override fun close() {
            this@ShowHabitActivity.finish()
        }
    }
}
