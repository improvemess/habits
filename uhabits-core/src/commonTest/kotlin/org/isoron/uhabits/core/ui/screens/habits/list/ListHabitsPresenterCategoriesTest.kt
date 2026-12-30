package org.isoron.uhabits.core.ui.screens.habits.list

import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.commands.ChangeCategoryStreakDisplayCommand
import org.isoron.uhabits.core.models.CategoryDay
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitList.Order
import org.isoron.uhabits.core.models.OtherCategory
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.ui.views.LightTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
    fun testHabitsWithoutCategoryGetAVirtualHeader() {
        val sport = habitList.categories.getOrCreate("Sport")!!
        val a = fixtures.createEmptyHabit("A", PaletteColor(1), 0)
        a.categories = listOf(sport)
        habitList.add(a)
        habitList.add(fixtures.createEmptyHabit("B", PaletteColor(1), 1))

        val state = ListHabitsPresenter.buildState(habitList, null, Order.BY_POSITION, Order.BY_NAME_ASC, 5, LightTheme(), uncategorizedCollapsed = true)

        val virtual = state.categories.first()
        assertEquals(true, virtual.isUncategorized)
        assertEquals(true, virtual.collapsed)
        assertEquals(listOf("Sport"), state.categories.drop(1).map { it.name })
        // nothing is stored: the habit still has no category
        assertEquals(true, habitList.getByPosition(1).categories.isEmpty())
    }

    @Test
    fun testVirtualHeaderUsesTheNameAndPlaceOfTheOtherCategory() {
        val sport = habitList.categories.getOrCreate("Sport")!!
        habitList.categories.getOrCreate("Work")
        val a = fixtures.createEmptyHabit("A", PaletteColor(1), 0)
        a.categories = listOf(sport)
        habitList.add(a)
        habitList.add(fixtures.createEmptyHabit("B", PaletteColor(1), 1))
        habitList.categories.updateOther(OtherCategory("Misc", 1))

        val state = ListHabitsPresenter.buildState(habitList, null, Order.BY_POSITION, Order.BY_NAME_ASC, 5, LightTheme())

        assertEquals(listOf("Sport", "Misc", "Work"), state.categories.map { it.name })
        assertEquals(true, state.categories[1].isUncategorized)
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

    @Test
    fun testHeaderCarriesTheStreakDisplayAndScoreOfTheCategory() {
        val sport = habitList.categories.getOrCreate("Sport")!!
        val a = fixtures.createEmptyHabit("A", PaletteColor(1), 0)
        a.categories = listOf(sport)
        habitList.add(a)
        val today = getToday()
        listOf(0, 1, 2).forEach { a.originalEntries.add(Entry(today.minus(it), Entry.YES_MANUAL)) }
        a.recompute()

        var header = ListHabitsPresenter.buildState(habitList, null, Order.BY_POSITION, Order.BY_NAME_ASC, 5, LightTheme()).categories.single()
        assertEquals(StreakDisplay.STREAK, header.streakDisplay)
        // The score is only computed when it is shown
        assertEquals(0.0, header.score)

        ChangeCategoryStreakDisplayCommand(habitList, sport, StreakDisplay.SCORE).run()
        header = ListHabitsPresenter.buildState(habitList, null, Order.BY_POSITION, Order.BY_NAME_ASC, 5, LightTheme()).categories.single()
        assertEquals(StreakDisplay.SCORE, header.streakDisplay)
        assertEquals(a.scores[today].value, header.score)
        assertTrue(header.score > 0.0)
    }
}
