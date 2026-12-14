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

import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.dialogs.CategoryDialog
import org.isoron.uhabits.core.models.HabitCollection
import org.isoron.uhabits.core.models.HabitCollectionManager
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.sharing.JointHabitExit
import org.isoron.uhabits.sharing.leaveJointDialog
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
    private val joint: JointHabitExit,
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
        val rows = mutableListOf<Row>()
        rows += Row.Header(R.string.list_menu_lists)
        lists.forEach { list ->
            rows += Row.Item(list.name, if (list == current) R.drawable.ic_list_check else 0) { select(list) }
        }
        rows += Row.Header(R.string.list_menu_actions)
        rows += Row.Item(activity.getString(R.string.list_new), R.drawable.ic_list_add) {
            askName(R.string.list_new, "") { name -> manager.create(name)?.let { select(it) } }
        }
        rows += Row.Item(activity.getString(R.string.list_rename), R.drawable.ic_list_edit) {
            askName(R.string.list_rename, current.name) { name ->
                if (manager.rename(current, name)) onChanged() else toast(R.string.list_name_taken)
            }
        }
        rows += Row.Item(activity.getString(R.string.list_delete), R.drawable.ic_list_delete) {
            askDelete(current)
        }
        val dialog = AlertDialog.Builder(activity)
            .setAdapter(MenuAdapter(rows), null)
            .create()
        dialog.listView.setOnItemClickListener { _, _, position, _ ->
            val row = rows[position] as? Row.Item ?: return@setOnItemClickListener
            dialog.dismiss()
            row.onClick()
        }
        dialog.show()
    }

    private sealed class Row {
        class Header(val title: Int) : Row()
        class Item(val text: String, val icon: Int, val onClick: () -> Unit) : Row()
    }

    /**
     * Section headers ("Lists", "Actions") with a divider above the second one; the selected list
     * has a check mark, the actions carry an icon, so the two groups cannot be mistaken (see #306).
     */
    private inner class MenuAdapter(private val rows: List<Row>) : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (rows[position] is Row.Header) 0 else 1
        override fun isEnabled(position: Int) = rows[position] is Row.Item

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val density = activity.resources.displayMetrics.density
            fun dp(value: Int) = (value * density).toInt()
            return when (val row = rows[position]) {
                is Row.Header -> LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    if (position > 0) {
                        addView(
                            View(activity).apply {
                                setBackgroundColor(activity.themeColor(android.R.attr.textColorSecondary))
                                alpha = 0.3f
                            },
                            LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { topMargin = dp(8) }
                        )
                    }
                    addView(
                        TextView(activity).apply {
                            setText(row.title)
                            textSize = 12f
                            isAllCaps = true
                            setTypeface(typeface, Typeface.BOLD)
                            setTextColor(activity.themeColor(android.R.attr.textColorSecondary))
                            setPadding(dp(24), dp(12), dp(24), dp(4))
                        }
                    )
                }
                is Row.Item -> {
                    val tint = activity.themeColor(android.R.attr.textColorPrimary)
                    LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = dp(48)
                        setPadding(dp(24), 0, dp(24), 0)
                        addView(
                            ImageView(activity).apply {
                                if (row.icon != 0) {
                                    setImageResource(row.icon)
                                    setColorFilter(tint)
                                }
                            },
                            LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(16) }
                        )
                        addView(
                            TextView(activity).apply {
                                text = row.text
                                textSize = 16f
                                setTextColor(tint)
                            }
                        )
                    }
                }
            }
        }
    }

    private fun Context.themeColor(attr: Int): Int {
        val value = TypedValue()
        theme.resolveAttribute(attr, value, true)
        return if (value.resourceId != 0) ContextCompat.getColor(this, value.resourceId) else value.data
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
                if (moveTo == null) {
                    deleteWithHabits(list, target)
                } else {
                    delete(list, moveTo, target)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Joint habits are left first; asks before that. */
    private fun deleteWithHabits(list: HabitCollection, target: HabitCollection) {
        val inList = habitList.filter { it.listId == list.id }
        val later = inList.filter { joint.mustLeave(it) || joint.deletesLater(it) }
        val confirmed = {
            // They are deleted once the others know, so they wait in another list
            later.forEach { it.listId = target.id!! }
            if (later.isNotEmpty()) habitList.update(later)
            delete(list, null, target)
            if (later.isNotEmpty()) joint.leave(later, delete = true, continueAlone = false)
        }
        if (later.none { joint.mustLeave(it) }) {
            confirmed()
            return
        }
        leaveJointDialog(activity, inList, joint::mustLeave, preferences.isPrivateMode, true) { confirmed() }.show()
    }

    private fun delete(list: HabitCollection, moveTo: HabitCollection?, target: HabitCollection) {
        if (!manager.delete(list, moveTo)) return
        if (preferences.selectedListId == list.id) preferences.selectedListId = target.id!!
        onChanged()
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
