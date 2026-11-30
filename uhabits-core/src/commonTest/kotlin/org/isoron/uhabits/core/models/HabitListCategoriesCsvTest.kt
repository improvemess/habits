package org.isoron.uhabits.core.models

import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertEquals

class HabitListCategoriesCsvTest : BaseUnitTest() {
    private fun lastColumns(csv: String): List<String> =
        csv.trim().lines().map { it.substringAfterLast(",false,") }

    @Test
    fun testCsvWritesAllCategoriesOfAHabit() {
        habitList.add(fixtures.createEmptyHabit("A", categories = listOf("Sport", "Morning")))
        habitList.add(fixtures.createEmptyHabit("B", categories = listOf("Sport")))
        habitList.add(fixtures.createEmptyHabit("C"))

        val csv = habitList.writeCSV()

        // Habits without a category come first; several categories are written comma-separated in one quoted cell.
        assertEquals(listOf("", "\"Sport, Morning\"", "Sport"), lastColumns(csv).drop(1))
    }
}
