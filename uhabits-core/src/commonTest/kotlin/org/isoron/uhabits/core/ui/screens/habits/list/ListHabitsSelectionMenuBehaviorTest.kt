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

import dev.mokkery.answering.calls
import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import dev.mokkery.verify
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.sharing.FakeJointHabitExit
import org.isoron.uhabits.core.ui.callbacks.OnColorPickedCallback
import org.isoron.uhabits.core.ui.callbacks.OnConfirmedCallback
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ListHabitsSelectionMenuBehaviorTest : BaseUnitTest() {
    private val screen: ListHabitsSelectionMenuBehavior.Screen = mock()

    private val adapter: ListHabitsSelectionMenuBehavior.Adapter = mock()
    private val joint = FakeJointHabitExit()
    private lateinit var behavior: ListHabitsSelectionMenuBehavior
    private lateinit var habit1: Habit
    private lateinit var habit2: Habit
    private lateinit var habit3: Habit

    @Test
    @Throws(Exception::class)
    fun canArchive() {
        every { adapter.getSelected() } returns listOf(habit1, habit2)
        assertFalse(behavior.canArchive())
        every { adapter.getSelected() } returns listOf(habit2, habit3)
        assertTrue(behavior.canArchive())
    }

    @Test
    @Throws(Exception::class)
    fun canEdit() {
        every { adapter.getSelected() } returns listOf(habit1)
        assertTrue(behavior.canEdit())
        every { adapter.getSelected() } returns listOf(habit1, habit2)
        assertFalse(behavior.canEdit())
    }

    @Test
    @Throws(Exception::class)
    fun canUnarchive() {
        every { adapter.getSelected() } returns listOf(habit1, habit2)
        assertFalse(behavior.canUnarchive())
        every { adapter.getSelected() } returns listOf(habit1)
        assertTrue(behavior.canUnarchive())
    }

    @Test
    @Throws(Exception::class)
    fun onArchiveHabits() {
        assertFalse(habit2.isArchived)
        every { adapter.getSelected() } returns listOf(habit2)
        behavior.onArchiveHabits()
        assertTrue(habit2.isArchived)
    }

    @Test
    @Throws(Exception::class)
    fun onChangeColor() {
        assertEquals(PaletteColor(8), habit1.color)
        assertEquals(PaletteColor(8), habit2.color)
        every { adapter.getSelected() } returns listOf(habit1, habit2)
        every {
            screen.showColorPicker(any(), any())
        } calls { args ->
            val callback = args.arg<OnColorPickedCallback>(1)
            callback.onColorPicked(PaletteColor(30))
        }
        behavior.onChangeColor()
        assertEquals(PaletteColor(30), habit1.color)
    }

    private fun names(h: Habit) = h.categories.map { it.name }

    /** Categorize offers all categories, checks the ones every selected habit is in, and adds to the picked ones (see #418). */
    @Test
    fun onChangeCategory_addsToPickedCategoriesAndKeepsTheOthers() {
        val health = habitList.categories.getOrCreate("Health")!!
        val work = habitList.categories.getOrCreate("Work")!!
        habitList.categories.getOrCreate("Other")
        habit1.categories = listOf(health, work)
        habit2.categories = listOf(health)
        every { adapter.getSelected() } returns listOf(habit1, habit2)
        every { screen.showCategoryChooser(any(), any(), any()) } calls { args ->
            assertEquals(listOf("Health", "Work", "Other"), args.arg<List<String>>(0))
            assertEquals(listOf("Health"), args.arg<List<String>>(1))
            args.arg<(List<String>) -> Unit>(2)(listOf("Health", "Other"))
        }
        behavior.onChangeCategory()
        assertEquals(listOf("Health", "Work", "Other"), names(habit1))
        assertEquals(listOf("Health", "Other"), names(habit2))
        verify { adapter.clearSelection() }
    }

    @Test
    fun onChangeCategory_uncheckingACommonCategoryRemovesIt() {
        val health = habitList.categories.getOrCreate("Health")!!
        habit1.categories = listOf(health)
        habit2.categories = listOf(health)
        every { adapter.getSelected() } returns listOf(habit1, habit2)
        every { screen.showCategoryChooser(any(), any(), any()) } calls { args ->
            args.arg<(List<String>) -> Unit>(2)(emptyList())
        }
        behavior.onChangeCategory()
        assertEquals(emptyList<String>(), names(habit1))
        assertEquals(emptyList<String>(), names(habit2))
    }

    @Test
    fun onChangeCategory_createsNewCategories() {
        habit1.categories = emptyList()
        habit2.categories = emptyList()
        every { adapter.getSelected() } returns listOf(habit1, habit2)
        every { screen.showCategoryChooser(any(), any(), any()) } calls { args ->
            assertEquals(emptyList<String>(), args.arg<List<String>>(1))
            args.arg<(List<String>) -> Unit>(2)(listOf("Gym"))
        }
        behavior.onChangeCategory()
        assertEquals(listOf("Gym"), names(habit1))
        assertEquals(listOf("Gym"), names(habit2))
        assertEquals(listOf("Gym"), habitList.categories.getAll().map { it.name })
    }

    @Test
    @Throws(Exception::class)
    fun onDeleteHabits() {
        val id = habit1.id!!
        habitList.getById(id)!!
        every { adapter.getSelected() } returns listOf(habit1)
        every {
            screen.showDeleteConfirmationScreen(any(), any())
        } calls { args ->
            val callback = args.arg<OnConfirmedCallback>(0)
            callback.onConfirmed()
        }
        behavior.onDeleteHabits()
        assertNull(habitList.getById(id))
    }

    @Test
    fun archivingAJointHabitAsksAndLeaves() {
        joint.members.add(habit2)
        every { adapter.getSelected() } returns listOf(habit2, habit3)
        every { screen.showLeaveJointDialog(any(), any(), any()) } calls { args ->
            args.arg<(Boolean) -> Unit>(2)(true)
        }
        behavior.onArchiveHabits()
        assertTrue(habit3.isArchived)
        assertFalse(habit2.isArchived)
        assertEquals(listOf(Triple(listOf(habit2), false, true)), joint.left)
    }

    @Test
    fun deletingAJointHabitLeavesItFirst() {
        joint.members.add(habit2)
        val ids = listOf(habit2.id!!, habit3.id!!)
        every { adapter.getSelected() } returns listOf(habit2, habit3)
        every { adapter.performRemove(any()) } returns Unit
        every { screen.showLeaveJointDialog(any(), any(), any()) } calls { args ->
            args.arg<(Boolean) -> Unit>(2)(false)
        }
        behavior.onDeleteHabits()
        assertEquals(listOf(Triple(listOf(habit2), true, false)), joint.left)
        assertEquals(habit2, habitList.getById(ids[0]))
        assertNull(habitList.getById(ids[1]))
    }

    @Test
    @Throws(Exception::class)
    fun onEditHabits() {
        val selected: List<Habit> = listOf(habit1, habit2)
        every { adapter.getSelected() } returns selected
        behavior.onEditHabits()
        verify { screen.showEditHabitsScreen(selected) }
    }

    @Test
    @Throws(Exception::class)
    fun onUnarchiveHabits() {
        assertTrue(habit1.isArchived)
        every { adapter.getSelected() } returns listOf(habit1)
        behavior.onUnarchiveHabits()
        assertFalse(habit1.isArchived)
    }

    @BeforeTest
    override fun setUp() {
        super.setUp()
        habit1 = fixtures.createShortHabit()
        habit1.isArchived = true
        habit2 = fixtures.createShortHabit()
        habit3 = fixtures.createShortHabit()
        habitList.add(habit1)
        habitList.add(habit2)
        habitList.add(habit3)
        behavior = ListHabitsSelectionMenuBehavior(
            habitList,
            screen,
            adapter,
            commandRunner,
            joint
        )
    }
}
