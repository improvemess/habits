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

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.dialogs.CategoryDialog
import org.isoron.uhabits.core.models.HabitCollection
import org.isoron.uhabits.core.models.HabitCollectionManager
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.utils.dismissCurrentAndShow

/**
 * The picker behind the title of the main screen: switches between the habit lists and creates,
 * renames and deletes them (see #290). [onChanged] runs after the selected list or the habits in it
 * changed, so the screen can reload.
 */
class HabitListSwitcher(
    private val activity: AppCompatActivity,
    private val habitList: HabitList,
    private val preferences: Preferences,
    private val onChanged: () -> Unit
) {
    private val manager = HabitCollectionManager(habitList)

    /** The list that is shown; falls back to the first one when the remembered list is gone. */
    fun current(): HabitCollection? {
        val list = habitList.collections.getOrDefault(preferences.selectedListId)
        if (list != null && list.id != preferences.selectedListId) preferences.selectedListId = list.id!!
        return list
    }

    fun show() {
        val current = current() ?: return
        val lists = manager.lists
        val items = lists.map { if (it == current) "✓ ${it.name}" else it.name } +
            activity.getString(R.string.list_new) +
            activity.getString(R.string.list_rename) +
            activity.getString(R.string.list_delete)
        AlertDialog.Builder(activity)
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    in lists.indices -> select(lists[which])
                    lists.size -> askName(R.string.list_new, "") { name ->
                        manager.create(name)?.let { select(it) }
                    }
                    lists.size + 1 -> askName(R.string.list_rename, current.name) { name ->
                        if (manager.rename(current, name)) {
                            onChanged()
                        } else {
                            toast(R.string.list_name_taken)
                        }
                    }
                    else -> askDelete(current)
                }
            }
            .show()
    }

    private fun select(list: HabitCollection) {
        preferences.selectedListId = list.id!!
        onChanged()
    }

    private fun askName(title: Int, current: String, onConfirmed: (String) -> Unit) {
        val dialog = CategoryDialog()
        dialog.arguments = Bundle().apply {
            putString("category", current)
            putString(CategoryDialog.ARG_TITLE, activity.getString(title))
        }
        dialog.onConfirmed = { if (it.isNotBlank()) onConfirmed(it) }
        dialog.dismissCurrentAndShow(activity.supportFragmentManager, "listNameDialog")
    }

    private fun askDelete(list: HabitCollection) {
        val others = manager.lists.filter { it != list }
        if (others.isEmpty()) {
            toast(R.string.list_last_cannot_delete)
            return
        }
        val items = others.map { activity.getString(R.string.list_delete_move_to, it.name) } +
            activity.getString(R.string.list_delete_habits)
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.list_delete_title, list.name))
            .setItems(items.toTypedArray()) { _, which ->
                val moveTo = others.getOrNull(which)
                val target = moveTo ?: others.first()
                if (manager.delete(list, moveTo)) {
                    if (preferences.selectedListId == list.id) preferences.selectedListId = target.id!!
                    onChanged()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Lets the user choose the list the selected habits move to, or name a new one. */
    fun showMove(
        lists: List<HabitCollection>,
        current: Long?,
        onPicked: (listId: Long?, newName: String?) -> Unit
    ) {
        val items = lists.map { if (it.id == current) "✓ ${it.name}" else it.name } +
            activity.getString(R.string.list_new)
        AlertDialog.Builder(activity)
            .setTitle(R.string.list_move_to)
            .setItems(items.toTypedArray()) { _, which ->
                if (which in lists.indices) {
                    onPicked(lists[which].id, null)
                } else {
                    askName(R.string.list_new, "") { onPicked(null, it) }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun toast(text: Int) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()
}
