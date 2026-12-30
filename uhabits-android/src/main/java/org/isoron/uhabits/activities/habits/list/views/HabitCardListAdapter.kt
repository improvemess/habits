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
package org.isoron.uhabits.activities.habits.list.views

import android.content.Context
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import me.tatarka.inject.annotations.Inject
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.CategoryDay
import org.isoron.uhabits.core.models.CategoryProgressResult
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitList.Order
import org.isoron.uhabits.core.models.HabitMatcher
import org.isoron.uhabits.core.models.ModelObservable
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.screens.habits.list.CategoryHeader
import org.isoron.uhabits.core.ui.screens.habits.list.HabitCardState
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsMenuBehavior
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsSelectionMenuBehavior
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsState
import org.isoron.uhabits.core.ui.screens.habits.list.ZzState
import org.isoron.uhabits.inject.ActivityScope
import java.util.LinkedList

/**
 * Provides data that backs a [HabitCardListView].
 *
 *
 * The adapter holds the current [ListHabitsState] and renders it via [setState];
 * the Screen builds the state with the pure [ListHabitsPresenter] and pushes it
 * in. The menu behavior and the selection behavior talk to this adapter for the
 * list's data (item at position, item count, is it empty, is it sortable, apply
 * filter/order, remove selected).
 *
 *
 * Selection is tracked by stable identity (habit id), not by position, so a full
 * rebuild after a filter change, delete, or sort change does not scramble which
 * items are selected.
 */
@Inject
@ActivityScope
class HabitCardListAdapter(
    private val allHabits: HabitList,
    private val preferences: Preferences
) : RecyclerView.Adapter<RecyclerView.ViewHolder>(),
    ListHabitsMenuBehavior.Adapter,
    ListHabitsSelectionMenuBehavior.Adapter {
    val observable: ModelObservable = ModelObservable()
    private var listView: HabitCardListView? = null

    val selected = LinkedList<Long>()
    var filter: HabitMatcher? = null
        private set
    private var state: ListHabitsState? = null
    private var currentPrimaryOrder: Order
    private var currentSecondaryOrder: Order

    private var items: MutableList<HabitCardState> = mutableListOf()
    private var rows: MutableList<Row> = mutableListOf()

    companion object {
        const val VIEW_TYPE_HABIT = 0
        const val VIEW_TYPE_CATEGORY = 1
        private const val HISTORY_CARD_ID = -1L
        private const val CATEGORY_ID_BASE = 1L shl 62

        /** Row ids must be unique, also for the copies of a habit under several categories. */
        private const val HABIT_ID_FACTOR = 1_000_003L
    }

    private var isDragging = false

    private var draggedRow: Row.Habit? = null

    private var dragMoved = false

    private var pendingState: ListHabitsState? = null

    /**
     * Category move mode (see #489): only the category headers are shown, collapsed, and a header
     * is moved by pressing and holding it, then dragging it. The mode ends with the drop.
     */
    var categoryMoveMode = false
        private set

    private var movingCategory: String? = null

    private var draggedCategory: Row.Category? = null

    /** Called when the move mode ends, whatever the reason. */
    var onCategoryMoveEnded: () -> Unit = {}

    fun startCategoryMove(name: String) {
        categoryMoveMode = true
        movingCategory = name
        selected.clear()
        observable.notifyListeners()
        rebuildRows()
    }

    fun endCategoryMove() {
        if (!categoryMoveMode) return
        categoryMoveMode = false
        movingCategory = null
        draggedCategory = null
        isDragging = false
        dragMoved = false
        val pending = pendingState
        pendingState = null
        if (pending != null) setState(pending) else rebuildRows()
        onCategoryMoveEnded()
    }

    private fun rebuildRows() {
        val current = state ?: return
        rows = buildRows(items, current.categories).toMutableList()
        notifyDataSetChanged()
    }

    /** Whether the row is a category header that can be dragged, the "Other" one too (see #547). */
    fun isMovableCategoryAt(position: Int): Boolean =
        categoryMoveMode && rows.getOrNull(position) is Row.Category

    /** The new order of the shown categories after a drag, or null if it did not move. */
    fun onCategoryDragEnd(): List<String>? {
        val moved = dragMoved
        isDragging = false
        draggedCategory = null
        dragMoved = false
        if (!moved) return null
        return rows.filterIsInstance<Row.Category>().map { it.title }
    }

    override fun clearSelection() {
        if (selected.isEmpty()) return
        selected.clear()
        notifyDataSetChanged()
        observable.notifyListeners()
    }

    fun setState(state: ListHabitsState) {
        if (isDragging) {
            pendingState = state
            return
        }
        pendingState = null
        this.state = state
        items = state.items.toMutableList()
        val visibleIds = state.items.mapTo(mutableSetOf()) { it.id }
        selected.retainAll(visibleIds)
        rows = buildRows(items, state.categories).toMutableList()
        notifyDataSetChanged()
        observable.notifyListeners()
    }

    /**
     * Habits without a category come first, without a header. Then every category with habits
     * gets a header, followed by its habits unless it is collapsed. A habit with several
     * categories is listed under each of them (see #198); all copies show the same card, and
     * their order follows the order of the habit list.
     */
    private fun buildRows(habits: List<HabitCardState>, headers: List<CategoryHeader>): List<Row> {
        if (habits.isEmpty()) return emptyList()
        val built = mutableListOf<Row>()
        // The virtual "Uncategorized" category (see #411) only gets a header next to real ones
        val hasCategorized = habits.any { it.categoryIds.isNotEmpty() }
        if (!hasCategorized) {
            habits.forEach { built.add(Row.Habit(it, null)) }
            return built
        }
        // Without a virtual header (a state built without one) they stay at the top without a header
        if (headers.none { it.isUncategorized }) {
            habits.filter { it.categoryIds.isEmpty() }.forEach { built.add(Row.Habit(it, null)) }
        }
        headers.forEach { header ->
            val members = if (header.isUncategorized) {
                habits.filter { it.categoryIds.isEmpty() }
            } else {
                habits.filter { header.id in it.categoryIds }
            }
            if (members.isEmpty()) return@forEach
            val title = if (header.isUncategorized) "" else header.name // "Other" is identified by an empty title
            built.add(Row.Category(CATEGORY_ID_BASE + header.id, title, header.collapsed || categoryMoveMode, header.progress, historyCard(header.progress), header.streakDisplay, header.score, header.isUncategorized, if (header.isUncategorized) header.name else ""))
            if (!header.collapsed && !categoryMoveMode) {
                members.forEach { built.add(Row.Habit(it, header.id)) }
            }
        }
        return built
    }

    /** Without a custom name (see #547) the name of the virtual category is looked up in the app language when the row is shown. */
    private fun uncategorizedTitle(context: Context): String = context.getString(R.string.uncategorized)

    /** Whether the row is the header of the virtual "Uncategorized" category (see #411). */
    fun isUncategorizedAt(position: Int): Boolean =
        (rows.getOrNull(position) as? Row.Category)?.uncategorized == true

    /** Collapses or expands the virtual "Uncategorized" category; its state lives in the preferences. */
    fun toggleUncategorized() {
        val collapsed = !preferences.isUncategorizedCollapsed
        preferences.isUncategorizedCollapsed = collapsed
        val current = state ?: return
        setState(
            current.copy(
                categories = current.categories.map { if (it.isUncategorized) it.copy(collapsed = collapsed) else it }
            )
        )
    }

    /**
     * The history row under a category header (see #199): one day per column, shown like the check
     * marks of a habit but read-only. A day without anything due is a gray "zz".
     */
    private fun historyCard(progress: CategoryProgressResult): HabitCardState {
        val days = progress.history
        return HabitCardState(
            id = HISTORY_CARD_ID,
            name = "",
            color = PaletteColor(1),
            unit = "",
            isNumerical = false,
            hasTarget = false,
            hasStreak = false,
            archived = true,
            score = 0.0,
            checkmarks = days.map {
                when (it) {
                    CategoryDay.DONE -> Entry.YES_MANUAL
                    CategoryDay.MISSED -> Entry.NO
                    CategoryDay.NEUTRAL -> Entry.SKIP
                }
            },
            completed = days.map { it == CategoryDay.DONE },
            notes = emptyList(),
            zz = days.map { if (it == CategoryDay.NEUTRAL) ZzState.GRAY else ZzState.NONE },
            category = ""
        )
    }

    fun habitAt(position: Int): HabitCardState? {
        return when (val row = rows.getOrNull(position)) {
            is Row.Habit -> row.card
            is Row.Category, null -> null
        }
    }

    fun categoryAt(position: Int): String? {
        return when (val row = rows.getOrNull(position)) {
            is Row.Category -> row.title
            is Row.Habit, null -> null
        }
    }

    fun hasNoHabit(): Boolean {
        return state?.hasHabits == false
    }

    override fun getSelected(): List<Habit> {
        return selected.mapNotNull { allHabits.getById(it) }
    }

    override fun getItemCount(): Int {
        return rows.size
    }

    override fun getItemId(position: Int): Long {
        return when (val row = rows[position]) {
            is Row.Habit -> row.card.id * HABIT_ID_FACTOR + (row.categoryId ?: 0L)
            is Row.Category -> row.id
        }
    }

    override fun getItemViewType(position: Int): Int {
        return when (rows[position]) {
            is Row.Habit -> VIEW_TYPE_HABIT
            is Row.Category -> VIEW_TYPE_CATEGORY
        }
    }

    /**
     * Returns whether list of selected items is empty.
     *
     * @return true if selection is empty, false otherwise
     */
    val isSelectionEmpty: Boolean
        get() = selected.isEmpty()

    val isSortable: Boolean
        get() = state?.isSortable == true

    /**
     * Where the row sits in the card of its category (see #280): the header is the top, the last
     * habit of the category the bottom. Habits without a category, and a collapsed header, are
     * cards of their own.
     */
    fun shapeAt(position: Int): RowShape {
        val row = rows[position]
        val next = rows.getOrNull(position + 1)
        return when (row) {
            is Row.Category -> if (next is Row.Habit && next.categoryId == row.id - CATEGORY_ID_BASE) RowShape.TOP else RowShape.SINGLE
            is Row.Habit -> when {
                row.categoryId == null -> RowShape.SINGLE
                next is Row.Habit && next.categoryId == row.categoryId -> RowShape.MIDDLE
                else -> RowShape.BOTTOM
            }
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int
    ) {
        if (listView == null) return
        val st = state ?: return
        when (val row = rows[position]) {
            is Row.Habit -> {
                val isSelected = selected.contains(row.card.id)
                listView!!.bindCardView(
                    holder as HabitCardViewHolder,
                    HabitCardViewState(row.card, isSelected, st.checkmarkCount, st.showStreak, shape = shapeAt(position))
                )
            }
            is Row.Category -> {
                val category = CategoryRowState(row.collapsed, row.progress.streak, row.progress.today == CategoryDay.DONE, row.streakDisplay, row.score)
                listView!!.bindCategoryView(
                    holder as HabitCardViewHolder,
                    HabitCardViewState(row.history.copy(name = if (row.uncategorized) row.customName.ifEmpty { uncategorizedTitle((holder as HabitCardViewHolder).itemView.context) } else row.title), categoryMoveMode && row.title == movingCategory, st.checkmarkCount, readOnly = true, category = category, shape = shapeAt(position))
                )
            }
        }
    }

    override fun onViewAttachedToWindow(holder: RecyclerView.ViewHolder) {
        if (holder is HabitCardViewHolder) {
            listView!!.attachCardView(holder)
        }
    }

    override fun onViewDetachedFromWindow(holder: RecyclerView.ViewHolder) {
        if (holder is HabitCardViewHolder) {
            listView!!.detachCardView(holder)
        }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): RecyclerView.ViewHolder {
        return when (viewType) {
            VIEW_TYPE_CATEGORY -> HabitCardViewHolder(listView!!.createHabitCardView())
            else -> HabitCardViewHolder(listView!!.createHabitCardView())
        }
    }

    /**
     * Removes a list of habits from the adapter.
     *
     *
     * Note that this only has effect on the adapter state. The models are not
     * modified, and the change is lost on the next [setState]. This method is
     * useful for making the list more responsive: while we wait for the command to
     * finish, the state can be modified to reflect the changes immediately.
     *
     * @param selected list of habits to be removed
     */
    override fun performRemove(selected: List<Habit>) {
        val current = state ?: return
        val ids = selected.mapNotNull { it.id }.toSet()
        if (ids.isEmpty()) return
        setState(current.copy(items = current.items.filter { it.id !in ids }))
    }

    override fun setFilter(matcher: HabitMatcher) {
        filter = matcher
    }

    /**
     * Sets the HabitCardListView that this adapter will provide data for.
     *
     *
     * This object will be used to generated new HabitCardViews, upon demand.
     *
     * @param listView the HabitCardListView associated with this adapter
     */
    fun setListView(listView: HabitCardListView?) {
        this.listView = listView
    }

    override var primaryOrder: Order
        get() = currentPrimaryOrder
        set(value) {
            currentPrimaryOrder = value
            preferences.defaultPrimaryOrder = value
        }

    override var secondaryOrder: Order
        get() = currentSecondaryOrder
        set(value) {
            currentSecondaryOrder = value
            preferences.defaultSecondaryOrder = value
        }

    /**
     * Selects or deselects the item at a given position.
     *
     * @param position position of the item to be toggled
     */
    fun toggleSelection(position: Int) {
        val id = habitAt(position)?.id ?: return
        if (!selected.remove(id)) selected.add(id)
        notifyDataSetChanged()
    }

    init {
        currentPrimaryOrder = preferences.defaultPrimaryOrder
        currentSecondaryOrder = preferences.defaultSecondaryOrder
        setHasStableIds(true)
    }

    fun onDragStart(position: Int) {
        isDragging = true
        val row = rows.getOrNull(position)
        draggedRow = row as? Row.Habit
        draggedCategory = row as? Row.Category
        dragMoved = false
    }

    fun onDragMove(from: Int, to: Int) {
        if (!isDragging) return
        if (from !in rows.indices || to !in rows.indices) return
        dragMoved = true
        val row = rows.removeAt(from)
        rows.add(to, row)
        notifyItemMoved(from, to)
    }

    /**
     * Where the dragged copy was dropped. A habit has one position in the habit list, shared by
     * all its copies, so the new position is relative to a neighbor in the section it was dropped
     * into. Dropping into a section the habit is not in moves it there (it leaves the section it
     * was dragged out of, its other categories stay); dropping into one it is in only reorders it.
     */
    fun onDragEnd(): ReorderDragResult? {
        val dragged = draggedRow
        val moved = dragMoved
        isDragging = false
        draggedRow = null
        dragMoved = false
        if (dragged == null) return null
        if (!moved) return null
        val id = dragged.card.id
        if (rows.count { it is Row.Habit } < 2) return null
        val k = rows.indexOfFirst { it === dragged }
        if (k < 0) return null
        var targetCategory = ""
        for (i in (k - 1) downTo 0) {
            val row = rows[i]
            if (row is Row.Category) {
                targetCategory = if (row.uncategorized) "" else row.title
                break
            }
        }
        val sourceCategory = state?.categories?.firstOrNull { it.id == dragged.categoryId }?.name ?: ""

        val above = rows.getOrNull(k - 1) as? Row.Habit
        val below = rows.getOrNull(k + 1) as? Row.Habit
        return when {
            above != null -> ReorderDragResult(id, above.card.id, false, targetCategory, sourceCategory)
            below != null -> ReorderDragResult(id, below.card.id, true, targetCategory, sourceCategory)
            else -> ReorderDragResult(id, null, false, targetCategory, sourceCategory)
        }
    }

    fun flushPending() {
        val p = pendingState
        pendingState = null
        if (p != null && !isDragging) setState(p)
    }
}

sealed class Row {
    /** [categoryId]: the category whose section this copy is in; null for habits without one. */
    data class Habit(val card: HabitCardState, val categoryId: Long?) : Row()

    /** [history]: the derived days of the category, shown inline in its row (see #199, #261). */
    data class Category(
        val id: Long,
        val title: String,
        val collapsed: Boolean,
        val progress: CategoryProgressResult,
        val history: HabitCardState,
        val streakDisplay: StreakDisplay = StreakDisplay.STREAK,
        val score: Double = 0.0,
        /** The virtual "Uncategorized" header (see #411): not a real category, so no menu and no name. */
        val uncategorized: Boolean = false,
        /** The name the user gave to the "Other" header; empty for the default, which is localized (see #547). */
        val customName: String = ""
    ) : Row()
}

data class ReorderDragResult(
    val habitId: Long,
    val refId: Long?,
    val placeBefore: Boolean,
    val targetCategory: String,
    /** The category the dragged copy was in; "" for a habit without one. */
    val sourceCategory: String = ""
)
