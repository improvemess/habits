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
package org.isoron.uhabits.core.ui.screens.habits.list

import me.tatarka.inject.annotations.Inject
import org.isoron.platform.io.UserFile
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getTimeOfDay
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.commands.ChangeCategoryStreakDisplayCommand
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.commands.DeleteCategoryCommand
import org.isoron.uhabits.core.commands.RenameCategoryCommand
import org.isoron.uhabits.core.commands.RenameOtherCategoryCommand
import org.isoron.uhabits.core.commands.ReorderCategoriesCommand
import org.isoron.uhabits.core.commands.ReorderHabitCommand
import org.isoron.uhabits.core.commands.ReorderTarget
import org.isoron.uhabits.core.commands.ToggleCategoryCollapsedCommand
import org.isoron.uhabits.core.models.Amount
import org.isoron.uhabits.core.models.Category
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.models.timeOfDayForStorage
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.tasks.ExportCSVTask
import org.isoron.uhabits.core.tasks.Task
import org.isoron.uhabits.core.tasks.TaskRunner
import org.isoron.uhabits.core.ui.callbacks.CheckMarkDialogCallback
import org.isoron.uhabits.core.ui.callbacks.NumberPickerCallback
import kotlin.math.roundToInt

@Inject
open class ListHabitsBehavior(
    private val habitList: HabitList,
    private val dirFinder: DirFinder,
    private val taskRunner: TaskRunner,
    private val screen: Screen,
    private val commandRunner: CommandRunner,
    private val prefs: Preferences,
    private val bugReporter: BugReporter
) {
    open fun onClickHabit(habitId: Long) {
        screen.showHabitScreen(habitId)
    }

    open fun onEdit(habitId: Long, date: LocalDate, x: Float, y: Float) {
        val habit = habitList.getById(habitId) ?: return
        val entry = habit.computedEntries.get(date)
        if (habit.isNumerical) {
            // A habit that tracks its progression starts from the last value before this day (see #220)
            val proposal = if (habit.tracksProgression && entry.value == Entry.UNKNOWN) habit.lastValueBefore(date) else null
            val oldValue = proposal ?: (entry.value.toDouble() / 1000)
            screen.showNumberPopup(oldValue, entry.notes, habit.isUnknownAllowedOn(date), entry.timeOfDay, habit.isDuration, habit.isTimeOfDay, habit.unit, entry.amounts, timerHabitId = habit.id.takeIf { habit.supportsTimer && date == getToday() }, color = habit.color) { newValue: Double, newNotes: String, newTime: Int? ->
                var value = (newValue * 1000).roundToInt()
                // Midnight would read as "no time"; store one minute past it instead
                if (habit.isTimeOfDay && value >= 0) value = timeOfDayForStorage(value / 1000, prefs.midnightDelayHours).coerceAtLeast(1) * 1000
                commandRunner.run(CreateRepetitionCommand(habitList, habit, date, value, newNotes, timeOfDay = newTime, captureTime = prefs.saveTimeOfDay))
            }
        } else {
            screen.showCheckmarkPopup(
                entry.value,
                entry.notes,
                habit.color,
                habit.isNegative,
                habit.isUnknownAllowedOn(date),
                entry.timeOfDay
            ) { newValue: Int, newNotes: String, newTime: Int? ->
                commandRunner.run(CreateRepetitionCommand(habitList, habit, date, newValue, newNotes, timeOfDay = newTime, captureTime = prefs.saveTimeOfDay))
            }
        }
    }

    /**
     * Adds one step (see [org.isoron.uhabits.core.models.Habit.stepSize]) to the value of a numerical
     * habit on the given day and offers to undo it.
     */
    open fun onIncrement(habitId: Long, date: LocalDate, x: Float, y: Float) {
        val habit = habitList.getById(habitId) ?: return
        if (habit.isTimeOfDay) {
            incrementTimeOfDay(habit, date, x, y)
            return
        }
        if (habit.type != HabitType.NUMERICAL) return
        val entry = habit.computedEntries.get(date)
        val oldRaw = entry.value
        val oldValue = if (oldRaw < 0 || oldRaw == Entry.SKIP) 0.0 else oldRaw.toDouble() / 1000
        val step = if (habit.stepSize > 0) habit.stepSize else 1.0
        // First tap on a day without value of a habit that tracks its progression: adopt the last value
        val proposal = if (habit.tracksProgression && oldRaw == Entry.UNKNOWN) habit.lastValueBefore(date) else null
        val newValue = proposal ?: (oldValue + step)
        commandRunner.run(
            CreateRepetitionCommand(habitList, habit, date, (newValue * 1000).roundToInt(), entry.notes, captureTime = prefs.saveTimeOfDay)
        )
        screen.showIncrementUndo(newValue, habit.plainUnit) {
            commandRunner.run(CreateRepetitionCommand(habitList, habit, date, oldRaw, entry.notes))
        }
    }

    /**
     * Double tap on a time-of-day habit: enters the current time for today. A day that already has a
     * time, and any other day (the current time says nothing about it), opens the time picker instead,
     * so a time is never replaced by accident and can always be changed afterwards (see #165).
     */
    private fun incrementTimeOfDay(habit: Habit, date: LocalDate, x: Float, y: Float) {
        val entry = habit.computedEntries.get(date)
        if (date != getToday() || entry.value > 0) {
            onEdit(habit.id!!, date, x, y)
            return
        }
        // Midnight would read as "no time"; store one minute past it instead
        val minutes = timeOfDayForStorage(getTimeOfDay(), prefs.midnightDelayHours).coerceAtLeast(1)
        commandRunner.run(CreateRepetitionCommand(habitList, habit, date, minutes * 1000, entry.notes))
    }

    open fun onExportCSV() {
        val selected = habitList.toList()
        val outputDir = dirFinder.getCSVOutputDir()
        taskRunner.execute(
            ExportCSVTask(habitList, selected, outputDir) { filename: String? ->
                if (filename != null) {
                    screen.showSendFileScreen(filename)
                } else {
                    screen.showMessage(Message.COULD_NOT_EXPORT)
                }
            }
        )
    }

    open fun onFirstRun() {
        prefs.isFirstRun = false
        prefs.updateLastHint(-1, getToday())
        screen.showIntroScreen()
    }

    open fun reorderHabit(habitId: Long, refId: Long?, placeBefore: Boolean, targetCategory: String, sourceCategory: String = "") {
        val habit = habitList.getById(habitId) ?: return
        val ref = refId?.let { habitList.getById(it) }
        val target = if (ref != null) {
            if (placeBefore) ReorderTarget.Before(ref) else ReorderTarget.After(ref)
        } else {
            null
        }
        commandRunner.run(ReorderHabitCommand(habitList, habit, target, habitList.categories.getOrCreate(targetCategory), habitList.categories.getByName(sourceCategory)))
    }

    /** The "+" of a category header: starts the create flow with this category preselected (see #197). */
    open fun onCreateHabitInCategory(category: String) {
        screen.showCreateHabitInCategory(category)
    }

    /** Tap on a category header: collapses or expands it (see #198). */
    open fun onToggleCategory(category: String) {
        val existing = habitList.categories.getByName(category) ?: return
        commandRunner.run(ToggleCategoryCollapsedCommand(habitList, existing))
    }

    /** Long press on a header: offers the category settings, moving and deleting (see #198, #489). */
    open fun onCategoryMenu(category: String) {
        val existing = habitList.categories.getByName(category) ?: return
        screen.showCategoryMenu(existing.name) { action ->
            when (action) {
                CategoryAction.SETTINGS -> onCategorySettings(existing.name)
                CategoryAction.MOVE -> screen.startCategoryMove(existing.name)
                CategoryAction.DELETE -> screen.showDeleteCategoryConfirmation(existing.name) {
                    // only the category goes, its habits stay (they just lose this category)
                    commandRunner.run(DeleteCategoryCommand(habitList, existing))
                }
            }
        }
    }

    /** Long press on the "Other" header: its settings and moving, but no deleting (see #547). */
    open fun onOtherCategoryMenu() {
        screen.showOtherCategoryMenu { action ->
            when (action) {
                CategoryAction.SETTINGS -> onOtherCategorySettings()
                CategoryAction.MOVE -> screen.startCategoryMove("")
                CategoryAction.DELETE -> {}
            }
        }
    }

    /** The name of the "Other" category; an empty name brings back the default one (see #547). */
    open fun onOtherCategorySettings() {
        val taken = habitList.categories.getAll().map { it.name }
        screen.showOtherCategorySettingsDialog(habitList.categories.getOther().name, taken) { name ->
            val newName = name.trim()
            if (taken.none { it.equals(newName, ignoreCase = true) }) {
                commandRunner.run(RenameOtherCategoryCommand(habitList, newName))
            }
        }
    }

    /** One dialog for everything that belongs to the category itself: name and streak display (see #489). */
    open fun onCategorySettings(category: String) {
        val existing = habitList.categories.getByName(category) ?: return
        val taken = habitList.categories.getAll().map { it.name }.filter { !it.equals(existing.name, ignoreCase = true) }
        screen.showCategorySettingsDialog(existing.name, existing.streakDisplay, taken) { name, display ->
            if (display != existing.streakDisplay) {
                commandRunner.run(ChangeCategoryStreakDisplayCommand(habitList, existing, display))
            }
            val newName = name.trim()
            // an empty name would delete the category, a taken one would merge it: the dialog does not allow either
            if (newName.isNotEmpty() && newName != existing.name && taken.none { it.equals(newName, ignoreCase = true) }) {
                commandRunner.run(RenameCategoryCommand(habitList, existing, newName))
            }
        }
    }

    /**
     * The user dropped a category somewhere else (see #489). [names] are the categories that are
     * shown in the list, in their new order. Categories without a habit have no row, so they keep
     * their place: the shown ones just swap among the places they occupied.
     */
    open fun onCategoriesReordered(names: List<String>) {
        val categories = habitList.categories
        val real = categories.getAll()
        // null stands for the built-in "Other" category (see #547)
        val full = real.toMutableList<Category?>()
        full.add(categories.getOther().position.coerceIn(0, real.size), null)
        val shown = names.filter { it.isEmpty() || categories.getByName(it) != null }.map { if (it.isEmpty()) null else categories.getByName(it) }
        val shownSet = shown.toSet()
        val remaining = shown.iterator()
        val order = full.map { if (it in shownSet) remaining.next() else it }
        commandRunner.run(ReorderCategoriesCommand(habitList, order.filterNotNull(), order.indexOf(null)))
    }

    /**
     * Starts the two-step confirmation for deleting all data (#68). Nothing is deleted until the
     * user has confirmed both dialogs.
     */
    open fun onDeleteAllData() {
        screen.showDeleteAllDataIntro {
            screen.showDeleteAllDataFinalConfirmation { deleteAllData() }
        }
    }

    /** Irrevocably deletes all habits (with entries, notes, reminders, pauses) and all settings. */
    open fun deleteAllData() {
        habitList.removeAll()
        prefs.clear()
        screen.onAllDataDeleted()
    }

    open fun onRepairDB() {
        taskRunner.execute(object : Task {
            override suspend fun doInBackground() {
                habitList.repair()
            }
            override fun onPostExecute() {
                screen.showMessage(Message.DATABASE_REPAIRED)
            }
        })
    }

    open fun onSendBugReport() {
        bugReporter.dumpBugReportToFile()
        try {
            val log = bugReporter.getBugReport()
            screen.showSendBugReportToDeveloperScreen(log)
        } catch (e: Exception) {
            e.printStackTrace()
            screen.showMessage(Message.COULD_NOT_GENERATE_BUG_REPORT)
        }
    }

    open fun onStartup() {
        prefs.incrementLaunchCount()
        if (prefs.isFirstRun) onFirstRun()
    }

    open fun onToggle(habitId: Long, date: LocalDate, value: Int, notes: String, x: Float, y: Float) {
        val habit = habitList.getById(habitId) ?: return
        commandRunner.run(
            CreateRepetitionCommand(habitList, habit, date, value, notes, captureTime = prefs.saveTimeOfDay)
        )
    }

    enum class Message {
        COULD_NOT_EXPORT,
        IMPORT_SUCCESSFUL,
        IMPORT_FAILED,
        DATABASE_REPAIRED,
        COULD_NOT_GENERATE_BUG_REPORT,
        FILE_NOT_RECOGNIZED
    }

    interface BugReporter {
        fun dumpBugReportToFile()

        fun getBugReport(): String
    }

    interface DirFinder {
        fun getCSVOutputDir(): UserFile
    }

    interface Screen {
        fun showCategoryMenu(name: String, onAction: (CategoryAction) -> Unit)

        /** The menu of the "Other" category: [CategoryAction.SETTINGS] and [CategoryAction.MOVE] (see #547). */
        fun showOtherCategoryMenu(onAction: (CategoryAction) -> Unit)

        /** The name dialog of the "Other" category; [name] is empty for the default. [onSaved] gets the new name (see #547). */
        fun showOtherCategorySettingsDialog(name: String, takenNames: List<String>, onSaved: (String) -> Unit)

        /**
         * One dialog for the name and the streak display of a category (see #489). [takenNames] are
         * the names of the other categories, which the name must not match. [onSaved] gets the name
         * and what the header shows.
         */
        fun showCategorySettingsDialog(
            name: String,
            current: StreakDisplay,
            takenNames: List<String>,
            onSaved: (String, StreakDisplay) -> Unit
        )

        /** Lets the user drag the category to its new place; the result goes to [onCategoriesReordered] (see #489). */
        fun startCategoryMove(name: String)
        fun showDeleteCategoryConfirmation(name: String, onConfirmed: () -> Unit)
        fun showCreateHabitInCategory(category: String)
        fun showDeleteAllDataIntro(onContinue: () -> Unit)
        fun showDeleteAllDataFinalConfirmation(onConfirmed: () -> Unit)
        fun onAllDataDeleted()
        fun showHabitScreen(habitId: Long)
        fun showIntroScreen()
        fun showMessage(m: Message)
        fun showNumberPopup(
            value: Double,
            notes: String,
            allowUnknown: Boolean = true,
            timeOfDay: Int? = null,
            isDuration: Boolean = false,
            isTimeOfDay: Boolean = false,
            unit: String = "",
            amounts: List<Amount> = emptyList(),
            timerHabitId: Long? = null,
            color: PaletteColor,
            callback: NumberPickerCallback
        )
        fun showCheckmarkPopup(
            selectedValue: Int,
            notes: String,
            color: PaletteColor,
            isNegative: Boolean = false,
            allowUnknown: Boolean = true,
            timeOfDay: Int? = null,
            callback: CheckMarkDialogCallback
        )
        fun showSendBugReportToDeveloperScreen(log: String)
        fun showSendFileScreen(filename: String)
        fun showIncrementUndo(newValue: Double, unit: String, onUndo: () -> Unit)
    }
}

/** What the long-press menu of a category header offers (see #198). */
enum class CategoryAction { SETTINGS, MOVE, DELETE }
