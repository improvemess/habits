package org.isoron.uhabits.core.ui.screens.habits.list

import org.isoron.uhabits.core.BaseUnitTest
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
            listOf(CategoryHeader(sport.id!!, "Sport", false), CategoryHeader(morning.id!!, "Morning", true)),
            state.categories
        )
    }
}
