package org.isoron.uhabits.core.ui.screens.habits.list

import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.CategoryDay
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitList.Order
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.ui.views.LightTheme
import kotlin.test.Test
import kotlin.test.assertEquals

class ListHabitsPresenterCategoriesTest : BaseUnitTest() {
    @Test
    fun testStateCarriesAllCategoriesOfAHabit() {
        val sport = habitList.categories.getOrCreate("Sport")!!
        val morning = habitList.categories.getOrCreate("Morning")!!
        morning.collapsed = true
        habitList.categories.update(morning)
        val a = fixtures.createEmptyHabit("A", PaletteColor(1), 0)
        a.categories = listOf(sport, morning)
        habitList.add(a)

        val state = ListHabitsPresenter.buildState(habitList, null, Order.BY_POSITION, Order.BY_NAME_ASC, 5, LightTheme())

        assertEquals(listOf(sport.id!!, morning.id!!), state.items.single().categoryIds)
        assertEquals(
            listOf(Triple(sport.id!!, "Sport", false), Triple(morning.id!!, "Morning", true)),
            state.categories.map { Triple(it.id, it.name, it.collapsed) }
        )
    }

    @Test
    fun testHeadersCarryCheckMarkHistoryAndStreakOfTheirHabits() {
        val sport = habitList.categories.getOrCreate("Sport")!!
        val a = fixtures.createEmptyHabit("A", PaletteColor(1), 0)
        a.categories = listOf(sport)
        habitList.add(a)
        val today = getToday()
        listOf(0, 1, 2).forEach { a.originalEntries.add(Entry(today.minus(it), Entry.YES_MANUAL)) }
        a.recompute()

        val state = ListHabitsPresenter.buildState(habitList, null, Order.BY_POSITION, Order.BY_NAME_ASC, 5, LightTheme())

        val progress = state.categories.single().progress
        assertEquals(CategoryDay.DONE, progress.today)
        assertEquals(5, progress.history.size)
        assertEquals(3, progress.streak)
    }
}
