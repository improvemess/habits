package org.isoron.uhabits.core.models

import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Creating, renaming and deleting habit lists (see #290). */
class HabitCollectionManagerTest : BaseUnitTest() {
    private lateinit var manager: HabitCollectionManager
    private lateinit var home: HabitCollection

    @BeforeTest
    override fun setUp() {
        super.setUp()
        home = HabitCollection(name = "Habits")
        habitList.collections.add(home)
        manager = HabitCollectionManager(habitList)
    }

    private fun habitIn(list: HabitCollection, name: String): Habit {
        val h = fixtures.createEmptyHabit()
        h.name = name
        h.listId = list.id!!
        habitList.add(h)
        return h
    }

    @Test
    fun testCreateReusesNamesAndRejectsBlank() {
        val work = manager.create(" Work ")!!
        assertEquals("Work", work.name)
        assertEquals(work, manager.create("work"))
        assertNull(manager.create("  "))
        assertEquals(2, manager.lists.size)
    }

    @Test
    fun testRenameRejectsBlankAndDuplicates() {
        val work = manager.create("Work")!!
        assertFalse(manager.rename(work, ""))
        assertFalse(manager.rename(work, "habits"))
        assertTrue(manager.rename(work, "Office"))
        assertEquals("Office", habitList.collections.getById(work.id!!)!!.name)
    }

    @Test
    fun testDeleteMovesHabitsToTheOtherList() {
        val work = manager.create("Work")!!
        val h = habitIn(work, "Report")
        assertTrue(manager.delete(work, home))
        assertEquals(home.id, h.listId)
        assertEquals(listOf(home), manager.lists)
        assertNotNull(habitList.getById(h.id!!))
    }

    @Test
    fun testDeleteCanDeleteTheHabits() {
        val work = manager.create("Work")!!
        val h = habitIn(work, "Report")
        val keep = habitIn(home, "Keep")
        assertTrue(manager.delete(work, null))
        assertNull(habitList.getById(h.id!!))
        assertNotNull(habitList.getById(keep.id!!))
    }

    @Test
    fun testLastListCannotBeDeleted() {
        assertFalse(manager.delete(home, null))
        assertEquals(1, manager.lists.size)
    }

    @Test
    fun testMatcherFiltersByList() {
        val work = manager.create("Work")!!
        val a = habitIn(home, "A")
        val b = habitIn(work, "B")
        assertTrue(HabitMatcher(listId = work.id).matches(b))
        assertFalse(HabitMatcher(listId = work.id).matches(a))
        assertTrue(HabitMatcher().matches(a))
    }
}
