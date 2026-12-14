package org.isoron.uhabits.core.commands

import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.PaletteColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CategoryHeaderCommandsTest : BaseUnitTest() {

    private fun names(habit: org.isoron.uhabits.core.models.Habit) = habit.categories.map { it.name }

    @Test
    fun testToggleCollapsed() {
        val sport = habitList.categories.getOrCreate("Sport")!!
        ToggleCategoryCollapsedCommand(habitList, sport).run()
        assertTrue(sport.collapsed)
        ToggleCategoryCollapsedCommand(habitList, sport).run()
        assertEquals(false, sport.collapsed)
    }

    @Test
    fun testMoveCategory() {
        val a = habitList.categories.getOrCreate("A")!!
        val b = habitList.categories.getOrCreate("B")!!
        val c = habitList.categories.getOrCreate("C")!!

        MoveCategoryCommand(habitList, c, -1).run()
        assertEquals(listOf("A", "C", "B"), habitList.categories.getAll().map { it.name })

        MoveCategoryCommand(habitList, a, -1).run() // already first: nothing happens
        MoveCategoryCommand(habitList, a, 1).run()
        assertEquals(listOf("C", "A", "B"), habitList.categories.getAll().map { it.name })
        assertEquals(listOf(0, 1, 2), habitList.categories.getAll().map { it.position })
        assertEquals(b, habitList.categories.getAll().last())
    }

    @Test
    fun testReorderCategoriesAppliesTheDraggedOrder() {
        val a = habitList.categories.getOrCreate("A")!!
        val b = habitList.categories.getOrCreate("B")!!
        val c = habitList.categories.getOrCreate("C")!!
        val d = habitList.categories.getOrCreate("D")!!

        ReorderCategoriesCommand(habitList, listOf(c, a, d, b)).run()
        assertEquals(listOf("C", "A", "D", "B"), habitList.categories.getAll().map { it.name })
        assertEquals(listOf(0, 1, 2, 3), habitList.categories.getAll().map { it.position })

        // categories that are not listed keep their order behind the listed ones
        ReorderCategoriesCommand(habitList, listOf(b)).run()
        assertEquals(listOf("B", "C", "A", "D"), habitList.categories.getAll().map { it.name })
    }

    @Test
    fun testDeleteCategoryKeepsHabits() {
        val habit = fixtures.createEmptyHabit("H", PaletteColor(1), 0, "Sport")
        habitList.add(habit)
        DeleteCategoryCommand(habitList, habitList.categories.getByName("Sport")!!).run()
        assertEquals(emptyList<String>(), names(habit))
        assertEquals(habit, habitList.getByPosition(0))
        assertEquals(emptyList(), habitList.categories.getAll())
    }

    @Test
    fun testReorderCopyIntoOtherCategoryKeepsTheRest() {
        val sport = habitList.categories.getOrCreate("Sport")!!
        val morning = habitList.categories.getOrCreate("Morning")!!
        val work = habitList.categories.getOrCreate("Work")!!
        val a = fixtures.createEmptyHabit("A", PaletteColor(1), 0)
        val b = fixtures.createEmptyHabit("B", PaletteColor(1), 1)
        a.categories = listOf(sport, morning)
        habitList.add(a)
        habitList.add(b)

        // the copy under Sport is dragged under Work: only Sport is replaced
        ReorderHabitCommand(habitList, a, ReorderTarget.After(b), work, sport).run()
        assertEquals(listOf("Work", "Morning"), names(a))
        assertEquals(b, habitList.getByPosition(0))
        assertEquals(a, habitList.getByPosition(1))

        // dropped into a category it is in already: only the position changes
        ReorderHabitCommand(habitList, a, ReorderTarget.Before(b), morning, work).run()
        assertEquals(listOf("Work", "Morning"), names(a))
        assertEquals(a, habitList.getByPosition(0))

        // dropped among the habits without a category: leaves the category it was dragged out of
        ReorderHabitCommand(habitList, a, null, null, work).run()
        assertEquals(listOf("Morning"), names(a))
    }

    @Test
    fun testReorderWithoutSourceReplacesAll() {
        val sport = habitList.categories.getOrCreate("Sport")!!
        val morning = habitList.categories.getOrCreate("Morning")!!
        val a = fixtures.createEmptyHabit("A", PaletteColor(1), 0)
        a.categories = listOf(sport, morning)
        habitList.add(a)
        ReorderHabitCommand(habitList, a, null, null).run()
        assertEquals(emptyList<String>(), names(a))
    }
}
