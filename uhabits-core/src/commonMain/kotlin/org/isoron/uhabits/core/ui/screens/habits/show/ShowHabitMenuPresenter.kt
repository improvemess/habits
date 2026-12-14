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
package org.isoron.uhabits.core.ui.screens.habits.show

import org.isoron.platform.io.UserFile
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.commands.AddPauseCommand
import org.isoron.uhabits.core.commands.ArchiveHabitsCommand
import org.isoron.uhabits.core.commands.ChangePauseEndCommand
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.DeleteHabitsCommand
import org.isoron.uhabits.core.commands.RemovePauseCommand
import org.isoron.uhabits.core.commands.UnarchiveHabitsCommand
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.Pause
import org.isoron.uhabits.core.sharing.JointHabitExit
import org.isoron.uhabits.core.tasks.ExportCSVTask
import org.isoron.uhabits.core.tasks.TaskRunner
import org.isoron.uhabits.core.ui.callbacks.OnConfirmedCallback
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class ShowHabitMenuPresenter(
    private val commandRunner: CommandRunner,
    private val habit: Habit,
    private val habitList: HabitList,
    private val screen: Screen,
    private val system: System,
    private val taskRunner: TaskRunner,
    private val joint: JointHabitExit
) {

    fun canArchive(): Boolean {
        return !(habit.isArchived)
    }

    fun canUnarchive(): Boolean {
        return habit.isArchived
    }

    fun onEditHabit() {
        screen.showEditHabitScreen(habit)
    }

    fun onArchiveHabits() {
        // Archiving a joint habit leaves it
        if (joint.mustLeave(habit)) {
            screen.showLeaveJointDialog(habit, false) { continueAlone ->
                joint.leave(listOf(habit), false, continueAlone)
                screen.close()
            }
            return
        }
        commandRunner.run(ArchiveHabitsCommand(habitList, listOf(habit)))
        screen.showMessage(Message.HABIT_ARCHIVED)
    }

    fun onPauseHabit() {
        screen.showPauseDialog { from, to, title ->
            if (habit.pauses.overlaps(from, to)) {
                screen.showMessage(Message.PAUSE_OVERLAPS)
                return@showPauseDialog
            }
            commandRunner.run(AddPauseCommand(habitList, habit, from, to, title))
            screen.showMessage(Message.HABIT_PAUSED)
            screen.refresh()
        }
    }

    fun onEditPauseEnd(pause: Pause) {
        val range = habit.pauses.allowedEndRange(pause)
        screen.showEditPauseEndDialog(pause, range.start, range.endInclusive) { newEnd ->
            commandRunner.run(ChangePauseEndCommand(habitList, habit, pause, newEnd))
            screen.refresh()
        }
    }

    fun onRemovePause(pause: Pause) {
        commandRunner.run(RemovePauseCommand(habitList, habit, pause))
        screen.showMessage(Message.PAUSE_REMOVED)
        screen.refresh()
    }

    fun onExportCSV() {
        val outputDir = system.getCSVOutputDir()
        taskRunner.execute(
            ExportCSVTask(habitList, listOf(habit), outputDir) { filename: String? ->
                if (filename != null) {
                    screen.showSendFileScreen(filename)
                } else {
                    screen.showMessage(Message.COULD_NOT_EXPORT)
                }
            }
        )
    }

    fun onDeleteHabit() {
        if (joint.mustLeave(habit)) {
            screen.showLeaveJointDialog(habit, true) { delete() }
        } else {
            screen.showDeleteConfirmationScreen { delete() }
        }
    }

    private fun delete() {
        // The others have to hear that the user left before the habit goes
        if (joint.mustLeave(habit) || joint.deletesLater(habit)) {
            joint.leave(listOf(habit), delete = true, continueAlone = false)
        } else {
            commandRunner.run(DeleteHabitsCommand(habitList, listOf(habit)))
        }
        screen.close()
    }

    fun onUnarchiveHabits() {
        commandRunner.run(UnarchiveHabitsCommand(habitList, listOf(habit)))
        screen.showMessage(Message.HABIT_UNARCHIVED)
    }

    fun onRandomize() {
        habit.originalEntries.clear()
        var strength = 50.0
        for (i in 0 until 365 * 5) {
            if (i % 7 == 0) strength = max(0.0, min(100.0, strength + 10 * nextGaussian()))
            if (kotlin.random.Random.nextInt(100) > strength) continue
            var value = Entry.YES_MANUAL
            if (habit.isNumerical) {
                value =
                    (1000 + 250 * nextGaussian() * strength / 100).toInt() * 1000
            }
            habit.originalEntries.add(Entry(getToday().minus(i), value))
        }
        habit.recompute()
        screen.refresh()
    }

    private fun nextGaussian(): Double {
        val u1 = kotlin.random.Random.nextDouble()
        val u2 = kotlin.random.Random.nextDouble()
        return sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
    }

    enum class Message {
        COULD_NOT_EXPORT,
        HABIT_ARCHIVED,
        HABIT_UNARCHIVED,
        HABIT_PAUSED,
        PAUSE_REMOVED,
        PAUSE_OVERLAPS
    }

    interface Screen {
        fun showEditHabitScreen(habit: Habit)
        fun showMessage(m: Message?)
        fun showSendFileScreen(filename: String)
        fun showDeleteConfirmationScreen(callback: OnConfirmedCallback)
        fun showLeaveJointDialog(habit: Habit, delete: Boolean, onConfirmed: (continueAlone: Boolean) -> Unit)
        fun showEditPauseEndDialog(
            pause: Pause,
            earliest: LocalDate,
            latest: LocalDate,
            onPicked: (newEnd: LocalDate) -> Unit
        )

        fun showPauseDialog(onPicked: (from: LocalDate, to: LocalDate, title: String) -> Unit)
        fun close()
        fun refresh()
    }

    interface System {
        fun getCSVOutputDir(): UserFile
    }
}
