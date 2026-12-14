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

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.MatcherAssert.assertThat
import org.isoron.uhabits.BaseAndroidTest
import org.isoron.uhabits.core.models.CategoryDay
import org.isoron.uhabits.core.models.CategoryProgressResult
import org.isoron.uhabits.core.models.HabitList.Order
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.ui.screens.habits.list.CategoryHeader
import org.isoron.uhabits.core.ui.screens.habits.list.HabitCardState
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsState
import org.isoron.uhabits.core.ui.views.LightTheme
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@MediumTest
class HabitCardListAdapterTest : BaseAndroidTest() {

    private fun card(id: Long, vararg categoryIds: Long) = HabitCardState(
        id = id, name = "Habit $id", color = PaletteColor(7), unit = "",
        isNumerical = false, archived = false, score = 0.0,
        checkmarks = emptyList(), completed = emptyList(), notes = emptyList(),
        category = "", categoryIds = categoryIds.toList()
    )

    private fun state(items: List<HabitCardState>, categories: List<CategoryHeader> = emptyList()) = ListHabitsState(
        items = items,
        hasHabits = true,
        primaryOrder = Order.BY_POSITION,
        secondaryOrder = Order.BY_NAME_ASC,
        isSortable = true,
        checkmarkCount = 0,
        theme = LightTheme(),
        categories = categories
    )

    private val health = CategoryHeader(1L, "Health", false)
    private val work = CategoryHeader(2L, "Work", false)

    @Test
    fun testSetState_buildsRowsWithCategoryHeaders() {
        val adapter = HabitCardListAdapter(habitList, prefs)

        adapter.setState(state(emptyList()))
        assertThat(adapter.itemCount, equalTo(0))

        adapter.setState(state(listOf(card(1L, 1L), card(2L), card(3L, 1L), card(4L, 2L)), listOf(health, work)))

        // habits without a category come first, without a header
        assertThat(adapter.itemCount, equalTo(6))
        assertThat(adapter.getItemViewType(0), equalTo(HabitCardListAdapter.VIEW_TYPE_HABIT))
        assertThat(adapter.habitAt(0)?.id, equalTo(2L))
        assertThat(adapter.getItemViewType(1), equalTo(HabitCardListAdapter.VIEW_TYPE_CATEGORY))
        assertThat(adapter.getItemId(1), equalTo((1L shl 62) + 1))
        assertThat(adapter.habitAt(2)?.id, equalTo(1L))
        assertThat(adapter.habitAt(3)?.id, equalTo(3L))
        assertThat(adapter.getItemViewType(4), equalTo(HabitCardListAdapter.VIEW_TYPE_CATEGORY))
        assertThat(adapter.getItemId(4), equalTo((1L shl 62) + 2))
        assertThat(adapter.habitAt(5)?.id, equalTo(4L))
    }

    /** Habits without a category get the virtual "Uncategorized" header, which collapses like any other (see #411). */
    @Test
    fun testSetState_uncategorizedHeaderCollapses() {
        val adapter = HabitCardListAdapter(habitList, prefs)
        val virtual = CategoryHeader(CategoryHeader.UNCATEGORIZED_ID, "", false)
        val items = listOf(card(1L, 1L), card(2L), card(3L))

        adapter.setState(state(items, listOf(virtual, health)))
        assertThat(adapter.itemCount, equalTo(5))
        assertThat(adapter.isUncategorizedAt(0), equalTo(true))
        assertThat(adapter.isUncategorizedAt(3), equalTo(false))

        adapter.setState(state(items, listOf(virtual.copy(collapsed = true), health)))
        assertThat(adapter.itemCount, equalTo(3))
    }

    /** A category is one card: header on top, habits below; a collapsed header and habits without a category stand alone (see #280). */
    @Test
    fun testShapeAt_groupsCategoryRowsIntoOneCard() {
        val adapter = HabitCardListAdapter(habitList, prefs)
        adapter.setState(state(listOf(card(1L, 1L), card(2L), card(3L, 1L), card(4L, 1L), card(5L, 2L)), listOf(health, work.copy(collapsed = true))))

        assertThat(adapter.shapeAt(0), equalTo(RowShape.SINGLE)) // habit without category
        assertThat(adapter.shapeAt(1), equalTo(RowShape.TOP)) // Health header
        assertThat(adapter.shapeAt(2), equalTo(RowShape.MIDDLE))
        assertThat(adapter.shapeAt(3), equalTo(RowShape.MIDDLE))
        assertThat(adapter.shapeAt(4), equalTo(RowShape.BOTTOM))
        assertThat(adapter.shapeAt(5), equalTo(RowShape.SINGLE)) // collapsed Work header
    }

    @Test
    fun testSetState_collapsedCategoryHidesItsHabits() {
        val adapter = HabitCardListAdapter(habitList, prefs)
        adapter.setState(state(listOf(card(1L, 1L), card(2L, 2L)), listOf(health.copy(collapsed = true), work)))

        assertThat(adapter.itemCount, equalTo(3))
        assertThat(adapter.categoryAt(0), equalTo("Health"))
        assertThat(adapter.categoryAt(1), equalTo("Work"))
        assertThat(adapter.habitAt(2)?.id, equalTo(2L))
    }

    /** The days of a category are shown inline in its own row, there is no separate history row (see #261). */
    @Test
    fun testSetState_categoryShowsItsHistoryInItsOwnRow() {
        val adapter = HabitCardListAdapter(habitList, prefs)
        val days = listOf(CategoryDay.DONE, CategoryDay.MISSED, CategoryDay.NEUTRAL)
        val withHistory = health.copy(progress = CategoryProgressResult(days, 1))
        adapter.setState(state(listOf(card(1L, 1L), card(2L, 2L)), listOf(withHistory, work.copy(collapsed = true))))

        // Health header / habit 1 / Work header (collapsed)
        assertThat(adapter.itemCount, equalTo(3))
        assertThat(adapter.getItemViewType(0), equalTo(HabitCardListAdapter.VIEW_TYPE_CATEGORY))
        assertThat(adapter.getItemViewType(1), equalTo(HabitCardListAdapter.VIEW_TYPE_HABIT))
        assertThat(adapter.getItemViewType(2), equalTo(HabitCardListAdapter.VIEW_TYPE_CATEGORY))
        assertThat(adapter.habitAt(1)?.id, equalTo(1L))
        val ids = (0 until adapter.itemCount).map { adapter.getItemId(it) }
        assertThat(ids.toSet().size, equalTo(ids.size))
    }

    @Test
    fun testSetState_habitUnderSeveralCategoriesAppearsUnderEach() {
        val adapter = HabitCardListAdapter(habitList, prefs)
        adapter.setState(state(listOf(card(1L, 1L, 2L), card(2L, 2L)), listOf(health, work)))

        // Health: 1 / Work: 1, 2
        assertThat(adapter.itemCount, equalTo(5))
        assertThat(adapter.habitAt(1)?.id, equalTo(1L))
        assertThat(adapter.habitAt(3)?.id, equalTo(1L))
        // every row needs its own stable id, also the copies of one habit
        val ids = (0 until adapter.itemCount).map { adapter.getItemId(it) }
        assertThat(ids.toSet().size, equalTo(ids.size))

        // selecting one copy highlights both, and the action applies to the habit once
        adapter.toggleSelection(1)
        assertThat(adapter.selected.toList(), equalTo(listOf(1L)))
        adapter.toggleSelection(3)
        assertThat(adapter.isSelectionEmpty, equalTo(true))
    }

    @Test
    fun testDrag_reordersRowsAndReportsTarget() {
        val adapter = HabitCardListAdapter(habitList, prefs)

        adapter.setState(state(listOf(card(1L, 1L), card(2L, 1L), card(3L, 2L)), listOf(health, work)))
        adapter.onDragStart(0)
        assertThat(adapter.onDragEnd(), nullValue())

        adapter.onDragStart(1)
        adapter.onDragMove(1, 2)
        assertThat(adapter.onDragEnd(), equalTo(ReorderDragResult(1L, 2L, false, "Health", "Health")))

        adapter.onDragStart(2)
        adapter.onDragMove(2, 3)
        assertThat(adapter.itemCount, equalTo(5))
        assertThat(adapter.getItemViewType(0), equalTo(HabitCardListAdapter.VIEW_TYPE_CATEGORY))
        assertThat(adapter.getItemId(0), equalTo((1L shl 62) + 1))
        assertThat(adapter.getItemViewType(2), equalTo(HabitCardListAdapter.VIEW_TYPE_CATEGORY))
        assertThat(adapter.getItemId(2), equalTo((1L shl 62) + 2))
        assertThat(adapter.habitAt(3)?.id, equalTo(1L))
        assertThat(adapter.onDragEnd(), equalTo(ReorderDragResult(1L, 3L, true, "Work", "Health")))

        adapter.onDragStart(3)
        adapter.onDragMove(3, 4)
        assertThat(adapter.onDragEnd(), equalTo(ReorderDragResult(1L, 3L, false, "Work", "Health")))
    }
}
