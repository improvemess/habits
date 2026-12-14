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
import org.isoron.uhabits.core.commands.AddHabitCategoriesCommand
import org.isoron.uhabits.core.commands.ArchiveHabitsCommand
import org.isoron.uhabits.core.commands.ChangeHabitColorCommand
import org.isoron.uhabits.core.commands.ChangeHabitListCommand
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.DeleteHabitsCommand
import org.isoron.uhabits.core.commands.UnarchiveHabitsCommand
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitCollection
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.sharing.JointHabitExit
import org.isoron.uhabits.core.ui.callbacks.OnColorPickedCallback
import org.isoron.uhabits.core.ui.callbacks.OnConfirmedCallback

@Inject
class ListHabitsSelectionMenuBehavior(
    private val habitList: HabitList,
    private val screen: Screen,
    private val adapter: Adapter,
    var commandRunner: CommandRunner,
    private val joint: JointHabitExit
) {
    fun canArchive(): Boolean {
        for (habit in adapter.getSelected()) if (habit.isArchived) return false
        return true
    }

    fun canEdit(): Boolean {
        return adapter.getSelected().size == 1
    }

    fun canUnarchive(): Boolean {
        for (habit in adapter.getSelected()) if (!habit.isArchived) return false
        return true
    }

    fun onArchiveHabits() {
        val (members, others) = adapter.getSelected().partition { joint.mustLeave(it) }
        if (others.isNotEmpty()) commandRunner.run(ArchiveHabitsCommand(habitList, others))
        adapter.clearSelection()
        // Archiving a joint habit leaves it
        if (members.isNotEmpty()) {
            screen.showLeaveJointDialog(members, false) { continueAlone -> joint.leave(members, false, continueAlone) }
        }
    }

    fun onChangeCategory() {
        val selected = adapter.getSelected()
        // Checked: the categories all selected habits are in. Checking more adds the habits to them,
        // unchecking one takes them out of it; categories only some habits have are left alone (see #418).
        val common = habitList.categories.getAll().filter { c -> selected.isNotEmpty() && selected.all { c in it.categories } }
        screen.showCategoryChooser(habitList.categories.getAll().map { it.name }, common.map { it.name }) { names ->
            val picked = names.mapNotNull { habitList.categories.getOrCreate(it) }.distinct()
            commandRunner.run(AddHabitCategoriesCommand(habitList, selected, picked, common.filter { it !in picked }))
            adapter.clearSelection()
        }
    }

    /** Moves the selected habits to the list [listId], or to a new list called [newName]. */
    fun onMoveToList(listId: Long?, newName: String?) {
        val target = if (listId != null) habitList.collections.getById(listId) else newName?.let { habitList.collections.getOrCreate(it) }
        if (target == null) return
        commandRunner.run(ChangeHabitListCommand(habitList, adapter.getSelected(), target.id!!))
        adapter.clearSelection()
    }

    fun onChooseListToMoveTo() {
        val current = adapter.getSelected().map { it.listId }.distinct().singleOrNull()
        screen.showMoveToListDialog(habitList.collections.getAll(), current, ::onMoveToList)
    }

    fun onChangeColor() {
        val color = adapter.getSelected()[0].color
        screen.showColorPicker(color) { selectedColor: PaletteColor ->
            commandRunner.run(ChangeHabitColorCommand(habitList, adapter.getSelected(), selectedColor))
            adapter.clearSelection()
        }
    }

    fun onDeleteHabits() {
        val members = adapter.getSelected().filter { joint.mustLeave(it) }
        if (members.isEmpty()) {
            screen.showDeleteConfirmationScreen({ deleteSelected() }, adapter.getSelected().size)
        } else {
            screen.showLeaveJointDialog(adapter.getSelected().toList(), true) { deleteSelected() }
        }
    }

    private fun deleteSelected() {
        // Joint habits the others have to hear about first are deleted later
        val (later, now) = adapter.getSelected().partition { joint.mustLeave(it) || joint.deletesLater(it) }
        if (later.isNotEmpty()) joint.leave(later, delete = true, continueAlone = false)
        if (now.isNotEmpty()) {
            adapter.performRemove(now)
            commandRunner.run(DeleteHabitsCommand(habitList, now))
        }
        adapter.clearSelection()
    }

    fun onEditHabits() {
        val selected = adapter.getSelected()
        if (selected.isNotEmpty()) screen.showEditHabitsScreen(selected)
        adapter.clearSelection()
    }

    fun onUnarchiveHabits() {
        commandRunner.run(UnarchiveHabitsCommand(habitList, adapter.getSelected()))
        adapter.clearSelection()
    }

    interface Adapter {
        fun clearSelection()
        fun getSelected(): List<Habit>
        fun performRemove(selected: List<Habit>)
    }

    interface Screen {
        fun showColorPicker(
            defaultColor: PaletteColor,
            callback: OnColorPickedCallback
        )

        fun showDeleteConfirmationScreen(
            callback: OnConfirmedCallback,
            quantity: Int
        )

        fun showEditHabitsScreen(selected: List<Habit>)

        /**
         * Asks before joint habits among [habits] are left, to archive them or
         * to [delete] all of [habits]; [onConfirmed] gets whether to continue
         * alone, which is not offered when deleting.
         */
        fun showLeaveJointDialog(habits: List<Habit>, delete: Boolean, onConfirmed: (continueAlone: Boolean) -> Unit)

        /**
         * Multi-select of the existing category names ([checked] are pre-checked) with a "New category"
         * entry; [onConfirmed] gets the checked names, including newly typed ones (see #418).
         */
        fun showCategoryChooser(all: List<String>, checked: List<String>, onConfirmed: (List<String>) -> Unit)

        /** Lets the user pick one of [lists] or name a new one; [current] is the list all selected habits are in, if any. */
        fun showMoveToListDialog(
            lists: List<HabitCollection>,
            current: Long?,
            onPicked: (listId: Long?, newName: String?) -> Unit
        )
    }
}
