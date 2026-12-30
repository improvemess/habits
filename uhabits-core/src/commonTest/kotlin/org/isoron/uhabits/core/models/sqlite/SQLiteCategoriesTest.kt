package org.isoron.uhabits.core.models.sqlite

import kotlinx.coroutines.test.runTest
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.commands.ChangeCategoryStreakDisplayCommand
import org.isoron.uhabits.core.commands.DeleteCategoryCommand
import org.isoron.uhabits.core.commands.RenameCategoryCommand
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.OtherCategory
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.test.HabitFixtures
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame

class SQLiteCategoriesTest : BaseUnitTest() {
    private suspend fun initDb() {
        val db = buildMemoryDatabase()
        modelFactory = SQLModelFactory(db)
        habitList = SQLiteHabitList(modelFactory)
        fixtures = HabitFixtures(modelFactory, habitList)
    }

    /** A second list on the same database, i.e. what the app sees after a restart. */
    private fun reloaded() = SQLiteHabitList(modelFactory)

    private fun names(h: Habit) = h.categories.map { it.name }

    @Test
    fun testHabitKeepsSeveralCategoriesInOrderAfterReload() = runTest {
        initDb()
        val habit = fixtures.createEmptyHabit("A", categories = listOf("Sport", "Morning", "Health"))
        fixtures.createEmptyHabit("B", categories = listOf("Health"))

        val list = reloaded()
        val loaded = list.getByUUID(habit.uuid)!!
        assertEquals(listOf("Sport", "Morning", "Health"), names(loaded))
        assertEquals(listOf("Sport", "Morning", "Health"), list.categories.getAll().map { it.name })
        // The categories of the habits are the instances of the list, so a rename reaches every habit.
        assertSame(list.categories.getByName("Health"), loaded.categories.last())
    }

    @Test
    fun testRenamePersistsAndMergesWithExistingCategory() = runTest {
        initDb()
        val a = fixtures.createEmptyHabit("A", categories = listOf("Work"))
        val b = fixtures.createEmptyHabit("B", categories = listOf("Job", "Work"))

        RenameCategoryCommand(habitList, habitList.categories.getByName("Work")!!, "Job").run()

        val list = reloaded()
        assertEquals(listOf("Job"), names(list.getByUUID(a.uuid)!!))
        assertEquals(listOf("Job"), names(list.getByUUID(b.uuid)!!))
        assertEquals(listOf("Job"), list.categories.getAll().map { it.name })
    }

    @Test
    fun testStreakDisplayDefaultsToStreakAndPersists() = runTest {
        initDb()
        fixtures.createEmptyHabit("A", categories = listOf("Work", "Home"))
        assertEquals(StreakDisplay.STREAK, habitList.categories.getByName("Work")!!.streakDisplay)

        ChangeCategoryStreakDisplayCommand(habitList, habitList.categories.getByName("Work")!!, StreakDisplay.SCORE).run()
        ChangeCategoryStreakDisplayCommand(habitList, habitList.categories.getByName("Home")!!, StreakDisplay.NONE).run()

        val list = reloaded()
        assertEquals(StreakDisplay.SCORE, list.categories.getByName("Work")!!.streakDisplay)
        assertEquals(StreakDisplay.NONE, list.categories.getByName("Home")!!.streakDisplay)
    }

    @Test
    fun testDeleteCategoryKeepsHabits() = runTest {
        initDb()
        val a = fixtures.createEmptyHabit("A", categories = listOf("Work", "Home"))

        DeleteCategoryCommand(habitList, habitList.categories.getByName("Work")!!).run()

        val list = reloaded()
        assertNotNull(list.getByUUID(a.uuid))
        assertEquals(listOf("Home"), names(list.getByUUID(a.uuid)!!))
        assertEquals(listOf("Home"), list.categories.getAll().map { it.name })
    }

    @Test
    fun testOtherCategoryIsPersistedAndResetByRemoveAll() = runTest {
        initDb()
        assertEquals(OtherCategory(), habitList.categories.getOther())
        habitList.categories.updateOther(OtherCategory("Misc", 3))
        assertEquals(OtherCategory("Misc", 3), reloaded().categories.getOther())
        habitList.removeAll()
        assertEquals(OtherCategory(), reloaded().categories.getOther())
    }

    @Test
    fun testRemoveAllClearsCategories() = runTest {
        initDb()
        fixtures.createEmptyHabit("A", categories = listOf("Work"))
        habitList.removeAll()
        assertEquals(emptyList(), reloaded().categories.getAll())
    }
}
