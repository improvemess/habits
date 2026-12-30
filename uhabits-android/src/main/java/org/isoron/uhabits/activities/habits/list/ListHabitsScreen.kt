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

package org.isoron.uhabits.activities.habits.list

import android.app.Activity
import android.app.NotificationManager
import android.app.backup.BackupManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.snackbar.Snackbar
import me.tatarka.inject.annotations.Inject
import org.isoron.platform.gui.toInt
import org.isoron.platform.io.JavaUserFile
import org.isoron.platform.time.getFirstWeekday
import org.isoron.platform.time.getToday
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.dialogs.CheckmarkDialog
import org.isoron.uhabits.activities.common.dialogs.ColorPickerDialogFactory
import org.isoron.uhabits.activities.common.dialogs.ConfirmDeleteDialog
import org.isoron.uhabits.activities.common.dialogs.NumberDialog
import org.isoron.uhabits.activities.common.dialogs.showCategoryChooserDialog
import org.isoron.uhabits.activities.common.dialogs.showCategorySettingsDialog
import org.isoron.uhabits.activities.common.dialogs.showOtherCategorySettingsDialog
import org.isoron.uhabits.activities.habits.edit.HabitTypeDialog
import org.isoron.uhabits.activities.habits.list.views.HabitCardListAdapter
import org.isoron.uhabits.activities.habits.list.views.toShortString
import org.isoron.uhabits.core.commands.ArchiveHabitsCommand
import org.isoron.uhabits.core.commands.ChangeHabitColorCommand
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.commands.DeleteHabitsCommand
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.commands.UnarchiveHabitsCommand
import org.isoron.uhabits.core.models.Amount
import org.isoron.uhabits.core.models.BridgedUnit
import org.isoron.uhabits.core.models.CheatDayNotices
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitCollection
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.sharing.JointProgressService
import org.isoron.uhabits.core.sharing.ShareStore
import org.isoron.uhabits.core.tasks.TaskRunner
import org.isoron.uhabits.core.ui.ThemeSwitcher
import org.isoron.uhabits.core.ui.callbacks.CheckMarkDialogCallback
import org.isoron.uhabits.core.ui.callbacks.NumberPickerCallback
import org.isoron.uhabits.core.ui.callbacks.OnColorPickedCallback
import org.isoron.uhabits.core.ui.callbacks.OnConfirmedCallback
import org.isoron.uhabits.core.ui.screens.habits.list.CategoryAction
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.COULD_NOT_EXPORT
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.COULD_NOT_GENERATE_BUG_REPORT
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.DATABASE_REPAIRED
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.FILE_NOT_RECOGNIZED
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.IMPORT_FAILED
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsBehavior.Message.IMPORT_SUCCESSFUL
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsMenuBehavior
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsPresenter
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsSelectionMenuBehavior
import org.isoron.uhabits.core.utils.MidnightTimer
import org.isoron.uhabits.healthconnect.HealthConnectSyncWork
import org.isoron.uhabits.homeassistant.HomeAssistantPreferences
import org.isoron.uhabits.inject.ActivityContext
import org.isoron.uhabits.inject.ActivityScope
import org.isoron.uhabits.intents.IntentFactory
import org.isoron.uhabits.sharing.FriendsStatus
import org.isoron.uhabits.sharing.JointUpdates
import org.isoron.uhabits.sharing.SharedPreferencesDeviceIdStorage
import org.isoron.uhabits.sharing.SharedPreferencesDeviceTokenStore
import org.isoron.uhabits.sharing.leaveJointDialog
import org.isoron.uhabits.tasks.ExportDBTaskFactory
import org.isoron.uhabits.tasks.ImportDataTask
import org.isoron.uhabits.tasks.ImportDataTaskFactory
import org.isoron.uhabits.utils.copyTo
import org.isoron.uhabits.utils.currentTheme
import org.isoron.uhabits.utils.dismissCurrentAndShow
import org.isoron.uhabits.utils.restartWithFade
import org.isoron.uhabits.utils.showMessage
import org.isoron.uhabits.utils.showSendEmailScreen
import org.isoron.uhabits.utils.showSendFileScreen
import java.io.File
import java.io.IOException

const val RESULT_IMPORT_DATA = 101
const val RESULT_EXPORT_CSV = 102
const val RESULT_EXPORT_DB = 103
const val RESULT_BUG_REPORT = 104
const val RESULT_REPAIR_DB = 105
const val REQUEST_OPEN_DOCUMENT = 106
const val REQUEST_SETTINGS = 107
const val RESULT_DELETE_ALL_DATA = 108

@Inject
@ActivityScope
class ListHabitsScreen(
    @ActivityContext val context: Context,
    private val commandRunner: CommandRunner,
    private val midnightTimer: MidnightTimer,
    private val intentFactory: IntentFactory,
    private val themeSwitcher: ThemeSwitcher,
    private val adapter: HabitCardListAdapter,
    private val allHabits: HabitList,
    private val taskRunner: TaskRunner,
    private val exportDBFactory: ExportDBTaskFactory,
    private val importTaskFactory: ImportDataTaskFactory,
    private val colorPickerFactory: ColorPickerDialogFactory,
    private val behavior: Lazy<ListHabitsBehavior>,
    private val preferences: Preferences,
    private val rootView: Lazy<ListHabitsRootView>,
    private val shareStore: ShareStore,
    private val jointProgress: JointProgressService,
    private val jointUpdates: JointUpdates
) : CommandRunner.Listener,
    JointUpdates.Listener,
    MidnightTimer.MidnightListener,
    ListHabitsBehavior.Screen,
    ListHabitsMenuBehavior.Screen,
    ListHabitsSelectionMenuBehavior.Screen {

    val activity = (context as AppCompatActivity)
    private var cheatDayNotice: AlertDialog? = null
    private val listSwitcher by lazy {
        HabitListSwitcher(activity, allHabits, preferences, jointUpdates) { onListChanged() }
    }

    /** Applies the selected list to the filter and the title and reloads the habits. */
    fun onListChanged() {
        val list = listSwitcher.current()
        adapter.filter?.let { adapter.setFilter(it.copy(listId = list?.id)) }
        activity.supportActionBar?.title = (list?.name ?: activity.getString(R.string.main_activity_title)) + " ▾"
        refresh()
    }

    fun onAttached() {
        commandRunner.addListener(this)
        midnightTimer.addListener(this)
        jointUpdates.addListener(this)
        rootView.value.onLoadedDaysChanged = { refresh() }
        rootView.value.tbar.setOnClickListener { listSwitcher.show() }
        onListChanged()
    }

    fun onDetached() {
        cheatDayNotice?.setOnDismissListener(null)
        cheatDayNotice?.dismiss()
        cheatDayNotice = null
        commandRunner.removeListener(this)
        midnightTimer.removeListener(this)
        jointUpdates.removeListener(this)
    }

    override fun onJointHabitsUpdated() = refresh()

    override fun refresh() {
        jointProgress.attach()
        adapter.setState(
            ListHabitsPresenter.buildState(
                allHabits = allHabits,
                filter = adapter.filter,
                primaryOrder = adapter.primaryOrder,
                secondaryOrder = adapter.secondaryOrder,
                checkmarkCount = if (rootView.isInitialized()) {
                    rootView.value.loadedDays
                } else {
                    INITIAL_CHECKMARK_COUNT
                },
                theme = themeSwitcher.currentTheme!!,
                showStreak = preferences.isStreakFlameEnabled,
                sharedHabits = if (preferences.isSharedIconEnabled) {
                    shareStore.sharedHabitUuids() - FriendsStatus(activity).seenByNobody
                } else {
                    emptySet()
                },
                cheatDayHistory = preferences.cheatDayHistory,
                uncategorizedCollapsed = preferences.isUncategorizedCollapsed,
                privateMode = preferences.isPrivateMode
            )
        )
    }

    override fun atMidnight() {
        activity.runOnUiThread { refresh() }
    }

    override fun onCommandFinished(command: Command) {
        val msg = getExecuteString(command)
        if (msg != null) activity.showMessage(msg)
        refresh()
    }

    fun onResult(requestCode: Int, resultCode: Int, data: Intent?) {
        when (requestCode) {
            REQUEST_OPEN_DOCUMENT -> onOpenDocumentResult(resultCode, data)
            REQUEST_SETTINGS -> onSettingsResult(resultCode)
        }
    }

    private fun onOpenDocumentResult(resultCode: Int, data: Intent?) {
        if (data == null) return
        if (resultCode != Activity.RESULT_OK) return
        try {
            val inStream = activity.contentResolver.openInputStream(data.data!!)!!
            val cacheDir = activity.externalCacheDir
            val tempFile = File.createTempFile("import", "", cacheDir)
            inStream.copyTo(tempFile)
            onImportData(JavaUserFile(tempFile.toPath())) { tempFile.delete() }
        } catch (e: IOException) {
            activity.showMessage(activity.resources.getString(R.string.could_not_import))
            e.printStackTrace()
        }
    }

    private fun onSettingsResult(resultCode: Int) {
        when (resultCode) {
            RESULT_IMPORT_DATA -> showImportScreen()
            RESULT_EXPORT_CSV -> behavior.value.onExportCSV()
            RESULT_EXPORT_DB -> onExportDB()
            RESULT_BUG_REPORT -> behavior.value.onSendBugReport()
            RESULT_REPAIR_DB -> behavior.value.onRepairDB()
            RESULT_DELETE_ALL_DATA -> behavior.value.onDeleteAllData()
        }
    }

    override fun applyTheme() {
        themeSwitcher.apply()
        activity.restartWithFade(ListHabitsActivity::class.java)
    }

    override fun showAboutScreen() {
        val intent = intentFactory.startAboutActivity(activity)
        activity.startActivity(intent)
    }

    override fun showCreateHabitInCategory(category: String) {
        val dialog = HabitTypeDialog()
        dialog.arguments = Bundle().apply { putString("category", category) }
        dialog.show(activity.supportFragmentManager, "habitType")
    }

    override fun showSelectHabitTypeDialog() {
        val dialog = HabitTypeDialog()
        dialog.show(activity.supportFragmentManager, "habitType")
    }

    override fun showDeleteConfirmationScreen(callback: OnConfirmedCallback, quantity: Int) {
        ConfirmDeleteDialog(activity, callback, quantity).dismissCurrentAndShow()
    }

    override fun showLeaveJointDialog(habits: List<Habit>, delete: Boolean, onConfirmed: (continueAlone: Boolean) -> Unit) {
        leaveJointDialog(activity, habits, jointUpdates::mustLeave, preferences.isPrivateMode, delete, onConfirmed)
            .dismissCurrentAndShow()
    }

    override fun showEditHabitsScreen(selected: List<Habit>) {
        val intent = intentFactory.startEditActivity(activity, selected[0])
        activity.startActivity(intent)
    }

    override fun showFAQScreen() {
        val intent = intentFactory.viewFAQ(activity)
        activity.startActivity(intent)
    }

    override fun showHabitScreen(habitId: Long) {
        val intent = intentFactory.startShowHabitActivity(activity, habitId)
        activity.startActivity(intent)
    }

    fun showImportScreen() {
        val intent = intentFactory.openDocument()
        activity.startActivityForResult(intent, REQUEST_OPEN_DOCUMENT)
    }

    override fun showIntroScreen() {
        val intent = intentFactory.startIntroActivity(activity)
        activity.startActivity(intent)
    }

    override fun showMessage(m: ListHabitsBehavior.Message) {
        activity.showMessage(
            activity.resources.getString(
                when (m) {
                    COULD_NOT_EXPORT -> R.string.could_not_export
                    IMPORT_SUCCESSFUL -> R.string.habits_imported
                    IMPORT_FAILED -> R.string.could_not_import
                    DATABASE_REPAIRED -> R.string.database_repaired
                    COULD_NOT_GENERATE_BUG_REPORT -> R.string.bug_report_failed
                    FILE_NOT_RECOGNIZED -> R.string.file_not_recognized
                }
            )
        )
    }

    override fun showSendBugReportToDeveloperScreen(log: String) {
        val to = R.string.bugReportTo
        val subject = R.string.bugReportSubject
        activity.showSendEmailScreen(to, subject, log)
    }

    override fun showSendFileScreen(filename: String) {
        activity.showSendFileScreen(filename)
    }

    override fun showSettingsScreen() {
        val intent = intentFactory.startSettingsActivity(activity)
        activity.startActivityForResult(intent, REQUEST_SETTINGS)
    }

    override fun showColorPicker(defaultColor: PaletteColor, callback: OnColorPickedCallback) {
        val picker = colorPickerFactory.create(defaultColor, themeSwitcher.currentTheme!!)
        picker.setListener(callback)
        picker.dismissCurrentAndShow(activity.supportFragmentManager, "picker")
    }

    override fun showDeleteAllDataIntro(onContinue: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.delete_all_data_intro_title)
            .setMessage(R.string.delete_all_data_intro_message)
            .setPositiveButton(R.string.delete_all_data_continue) { _, _ -> onContinue() }
            .setNeutralButton(R.string.delete_all_data_export_first) { _, _ -> onExportDB() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun showDeleteAllDataFinalConfirmation(onConfirmed: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.delete_all_data_final_title)
            .setMessage(R.string.delete_all_data_final_message)
            .setPositiveButton(R.string.delete_all_data_confirm) { _, _ -> onConfirmed() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onAllDataDeleted() {
        // Data kept outside of the default preferences: Home Assistant and sharing credentials.
        listOf(
            HomeAssistantPreferences.FILE_NAME,
            SharedPreferencesDeviceIdStorage.FILE_NAME,
            SharedPreferencesDeviceTokenStore.FILE_NAME,
            FriendsStatus.FILE_NAME
        ).forEach { activity.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().apply() }
        // The device identity for link-less sharing (its keys; habits-server lets the identity expire).
        (activity.applicationContext as? HabitsApplication)?.component?.identityService?.deleteIdentity()
        (activity.applicationContext as? HabitsApplication)?.component?.friendConnections?.clear()
        (activity.applicationContext as? HabitsApplication)?.component?.shareWriterStore?.clear()
        (activity.applicationContext as? HabitsApplication)?.component?.inboundWriteStore?.clear()
        (activity.applicationContext as? HabitsApplication)?.component?.outboundWriteStore?.clear()
        (activity.applicationContext as? HabitsApplication)?.component?.jointHabitStore?.clear()
        (activity.applicationContext as? HabitsApplication)?.component?.shareStore?.clear()
        (activity.applicationContext as? HabitsApplication)?.component?.friendStore?.clear()
        (activity.applicationContext as? HabitsApplication)?.component?.ownerIdentityStore?.clear()
        // Reminder alarms of deleted habits are ignored by ReminderReceiver; remove shown notifications.
        activity.getSystemService(NotificationManager::class.java)?.cancelAll()
        (activity.applicationContext as? HabitsApplication)?.component?.widgetUpdater?.updateWidgets()
        // Replaces the cloud backup with the now empty state (delayed, only with Google backup enabled).
        BackupManager.dataChanged(activity.packageName)
        // Preferences were reset, so the intro screen is shown again on startup.
        activity.restartWithFade(ListHabitsActivity::class.java)
    }

    override fun showCategoryMenu(name: String, onAction: (CategoryAction) -> Unit) {
        val entries = listOf(
            R.string.settings to CategoryAction.SETTINGS,
            R.string.move_category to CategoryAction.MOVE,
            R.string.delete to CategoryAction.DELETE
        )
        AlertDialog.Builder(activity)
            .setTitle(name)
            .setItems(entries.map { activity.getString(it.first) }.toTypedArray()) { _, which ->
                onAction(entries[which].second)
            }
            .show()
    }

    override fun showOtherCategoryMenu(onAction: (CategoryAction) -> Unit) {
        val entries = listOf(
            R.string.settings to CategoryAction.SETTINGS,
            R.string.move_category to CategoryAction.MOVE
        )
        AlertDialog.Builder(activity)
            .setTitle(R.string.uncategorized)
            .setItems(entries.map { activity.getString(it.first) }.toTypedArray()) { _, which ->
                onAction(entries[which].second)
            }
            .show()
    }

    override fun showOtherCategorySettingsDialog(name: String, takenNames: List<String>, onSaved: (String) -> Unit) =
        showOtherCategorySettingsDialog(activity, name, takenNames, onSaved)

    override fun showCategorySettingsDialog(
        name: String,
        current: StreakDisplay,
        takenNames: List<String>,
        onSaved: (String, StreakDisplay) -> Unit
    ) = showCategorySettingsDialog(activity, name, current, takenNames, onSaved)

    private var categoryMoveHint: Snackbar? = null

    override fun startCategoryMove(name: String) {
        adapter.onCategoryMoveEnded = { categoryMoveHint?.dismiss() }
        adapter.startCategoryMove(name)
        categoryMoveHint = Snackbar.make(
            activity.findViewById(android.R.id.content),
            R.string.move_category_hint,
            Snackbar.LENGTH_INDEFINITE
        ).setAction(R.string.move_category_done) { adapter.endCategoryMove() }
        categoryMoveHint?.show()
    }

    override fun showDeleteCategoryConfirmation(name: String, onConfirmed: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.delete_category_title, name))
            .setMessage(R.string.delete_category_message)
            .setPositiveButton(R.string.delete) { _, _ -> onConfirmed() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun showMoveToListDialog(
        lists: List<HabitCollection>,
        current: Long?,
        onPicked: (listId: Long?, newName: String?) -> Unit
    ) = listSwitcher.showMove(lists, current, onPicked)

    override fun showCategoryChooser(all: List<String>, checked: List<String>, onConfirmed: (List<String>) -> Unit) =
        showCategoryChooserDialog(activity, all, checked, onConfirmed)

    override fun showIncrementUndo(newValue: Double, unit: String, onUndo: () -> Unit) {
        val text = "${newValue.toShortString()} $unit".trim()
        try {
            Snackbar.make(
                activity.findViewById(android.R.id.content),
                activity.getString(R.string.counter_now_at, text),
                Snackbar.LENGTH_LONG
            ).setAction(R.string.undo) { onUndo() }.show()
        } catch (e: IllegalArgumentException) {
            return
        }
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
        val fm = (context as AppCompatActivity).supportFragmentManager
        val theme = rootView.value.currentTheme()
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
        dialog.dismissCurrentAndShow(fm, "numberDialog")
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
        val theme = rootView.value.currentTheme()
        val fm = (context as AppCompatActivity).supportFragmentManager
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
        dialog.dismissCurrentAndShow(fm, "checkmarkDialog")
    }

    private fun getExecuteString(command: Command): String? {
        when (command) {
            is ArchiveHabitsCommand -> {
                return activity.resources.getQuantityString(
                    R.plurals.toast_habits_archived,
                    command.selected.size
                )
            }

            is ChangeHabitColorCommand -> {
                return activity.resources.getQuantityString(
                    R.plurals.toast_habits_changed,
                    command.selected.size
                )
            }

            is CreateHabitCommand -> {
                return activity.resources.getString(R.string.toast_habit_created)
            }

            is DeleteHabitsCommand -> {
                return activity.resources.getQuantityString(
                    R.plurals.toast_habits_deleted,
                    command.selected.size
                )
            }

            is EditHabitCommand -> {
                return activity.resources.getQuantityString(R.plurals.toast_habits_changed, 1)
            }

            is UnarchiveHabitsCommand -> {
                return activity.resources.getQuantityString(
                    R.plurals.toast_habits_unarchived,
                    command.selected.size
                )
            }

            else -> return null
        }
    }

    /**
     * Tells the user once which habits used a cheat day since the last notice (see #210). On the first
     * start nothing is announced: everything up to yesterday counts as seen. The same holds while the
     * notice is switched off in the settings, so that switching it on does not announce old uses.
     */
    fun showCheatDayNoticeIfNeeded() {
        val yesterday = getToday().minus(1)
        val notified = preferences.cheatDayNotifiedUntil
        if (notified == null || !preferences.isCheatDayNoticeEnabled) {
            preferences.cheatDayNotifiedUntil = yesterday
            return
        }
        val uses = CheatDayNotices.newUses(
            allHabits.filter { !it.isArchived },
            preferences.cheatDayHistory,
            getToday(),
            getFirstWeekday(),
            notified
        )
        if (uses.isEmpty()) {
            preferences.cheatDayNotifiedUntil = yesterday
            return
        }
        val text = uses.joinToString("\n") { use ->
            "${use.habit.name} – ${use.units.joinToString(", ") { formatUnit(it) }}"
        }
        cheatDayNotice?.setOnDismissListener(null)
        cheatDayNotice?.dismiss()
        cheatDayNotice = AlertDialog.Builder(activity)
            .setTitle(R.string.cheat_day_notice_title)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .apply {
                val markable = uses.flatMap { use -> if (CheatDayNotices.canMarkDone(use.habit)) use.units.map { use.habit to it } else emptyList() }
                if (markable.isNotEmpty()) setNeutralButton(R.string.cheat_day_did_it) { _, _ -> showCheatDayUndo(markable) }
            }
            .setOnDismissListener { preferences.cheatDayNotifiedUntil = yesterday }
            .show()
    }

    /** Lets the user record a day that a cheat day replaced as done after all; the streak and the stock follow from the history (see #530). */
    private fun showCheatDayUndo(markable: List<Pair<Habit, BridgedUnit>>) {
        val labels = markable.map { (habit, unit) -> "${habit.name} – ${formatUnit(unit)}" }.toTypedArray()
        AlertDialog.Builder(activity)
            .setTitle(R.string.cheat_day_did_it_title)
            .setItems(labels) { _, which ->
                val (habit, unit) = markable[which]
                val date = unit.dayToMark
                val notes = habit.originalEntries.get(date).notes
                commandRunner.run(CreateRepetitionCommand(allHabits, habit, date, Entry.YES_MANUAL, notes))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun formatUnit(unit: BridgedUnit): String {
        val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL or DateUtils.FORMAT_SHOW_WEEKDAY
        val start = unit.start.unixTime
        val end = unit.end.unixTime
        return if (start == end) {
            DateUtils.formatDateTime(activity, start, flags or DateUtils.FORMAT_UTC)
        } else {
            DateUtils.formatDateRange(activity, java.util.Formatter(), start, end, flags or DateUtils.FORMAT_UTC, "UTC").toString()
        }
    }

    private fun onImportData(file: org.isoron.platform.io.UserFile, onFinished: () -> Unit) {
        taskRunner.execute(
            importTaskFactory.create(file) { result ->
                when (result) {
                    ImportDataTask.SUCCESS -> {
                        // Old cheat day uses are not announced after an import or restore (see #210)
                        preferences.cheatDayNotifiedUntil = getToday().minus(1)
                        // A restored backup can carry Health Connect links (see #237): start their sync now,
                        // not only at the next app start. The sync never overwrites an existing entry.
                        if (allHabits.any { it.healthConnectDataType != null }) {
                            HealthConnectSyncWork.schedulePeriodicSync(activity)
                            HealthConnectSyncWork.syncNow(activity)
                        }
                        refresh()
                        activity.showMessage(activity.resources.getString(R.string.habits_imported))
                    }

                    ImportDataTask.NOT_RECOGNIZED -> {
                        activity.showMessage(activity.resources.getString(R.string.file_not_recognized))
                    }

                    else -> {
                        activity.showMessage(activity.resources.getString(R.string.could_not_import))
                    }
                }
                onFinished()
            }
        )
    }

    private fun onExportDB() {
        taskRunner.execute(
            exportDBFactory.create { filename ->
                if (filename != null) {
                    activity.showSendFileScreen(filename)
                } else {
                    activity.showMessage(activity.resources.getString(R.string.could_not_export))
                }
            }
        )
    }
}
