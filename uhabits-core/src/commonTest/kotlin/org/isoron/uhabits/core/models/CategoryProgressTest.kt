package org.isoron.uhabits.core.models

import org.isoron.platform.time.getFirstWeekday
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CategoryProgressTest : BaseUnitTest() {
    private val today get() = getToday()
    private val history = CheatDayHistory()

    private fun habit(name: String, vararg doneDaysAgo: Int): Habit {
        val habit = fixtures.createEmptyHabit(name, PaletteColor(1), 0, "Sport")
        habitList.add(habit)
        doneDaysAgo.forEach { habit.originalEntries.add(Entry(today.minus(it), Entry.YES_MANUAL)) }
        habit.recompute()
        return habit
    }

    private fun progress(vararg habits: Habit, days: Int = 7): CategoryProgressResult {
        val perHabit = habits.map { CategoryProgress.habitDays(it, today, history, getFirstWeekday(), days) }
        return CategoryProgress.combine(perHabit, days)
    }

    @Test
    fun testDoneWhenAllDueHabitsAreDone() {
        val result = progress(habit("A", 0, 1), habit("B", 0))
        assertEquals(CategoryDay.DONE, result.today)
    }

    @Test
    fun testMissedWhenOneDueHabitIsNotDone() {
        val result = progress(habit("A", 0), habit("B", 1))
        assertEquals(CategoryDay.MISSED, result.today)
    }

    @Test
    fun testNeutralWithoutHabits() {
        val result = progress()
        assertEquals(CategoryDay.NEUTRAL, result.today)
        assertEquals(List(7) { CategoryDay.NEUTRAL }, result.history)
        assertEquals(0, result.streak)
    }

    @Test
    fun testPausedHabitDoesNotBlock() {
        val a = habit("A", 0)
        val b = habit("B")
        b.pauses.add(Pause(today.minus(2), today.plus(2)))
        b.recompute()
        assertEquals(CategoryDay.DONE, progress(a, b).today)
        // Alone and paused, nothing is due
        assertEquals(CategoryDay.NEUTRAL, progress(b).today)
    }

    @Test
    fun testSkippedDayIsNeutral() {
        val a = habit("A", 0)
        val b = habit("B")
        b.originalEntries.add(Entry(today, Entry.SKIP))
        b.recompute()
        assertEquals(CategoryDay.DONE, progress(a, b).today)
    }

    @Test
    fun testRecordOnlyHabitHasNoTarget() {
        val a = habit("A", 0)
        val b = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        b.recordOnly = true
        b.recompute()
        assertEquals(CategoryDay.DONE, progress(a, b).today)
        assertEquals(CategoryDay.NEUTRAL, progress(b).today)
    }

    @Test
    fun testNumericalHabitFollowsItsTarget() {
        val a = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        a.originalEntries.add(Entry(today, 1000))
        a.recompute()
        assertEquals(CategoryDay.MISSED, progress(a).today)
        a.originalEntries.add(Entry(today, 2500))
        a.recompute()
        assertEquals(CategoryDay.DONE, progress(a).today)
    }

    @Test
    fun testBreakHabitIsDoneUntilRelapse() {
        val a = habit("A", 0)
        val quit = fixtures.createEmptyHabit("Quit", PaletteColor(1), 1, "Sport")
        quit.negativeSince = today.minus(5)
        habitList.add(quit)
        quit.recompute()
        assertEquals(CategoryDay.DONE, progress(a, quit).today)
        quit.originalEntries.add(Entry(today, Entry.NO))
        quit.recompute()
        assertEquals(CategoryDay.MISSED, progress(a, quit).today)
    }

    @Test
    fun testHabitNotRequiredByItsFrequencyDoesNotBlock() {
        val a = habit("A", 0)
        // 3 times per week, already done 3 times this week: today is not asked for
        val weekly = habit("W", 1, 2, 3)
        weekly.frequency = Frequency(3, 7)
        weekly.recompute()
        assertEquals(CategoryDay.DONE, progress(a, weekly).today)
    }

    @Test
    fun testArchivedHabitDoesNotTakePart() {
        val a = habit("A", 0)
        val b = habit("B")
        b.isArchived = true
        assertEquals(CategoryDay.DONE, progress(a, b).today)
    }

    @Test
    fun testStreakCountsDoneDaysAndSkipsNeutralDays() {
        val a = habit("A", 0, 1, 3, 4)
        a.originalEntries.add(Entry(today.minus(2), Entry.SKIP))
        a.recompute()
        val result = progress(a)
        assertEquals(
            listOf(CategoryDay.DONE, CategoryDay.DONE, CategoryDay.NEUTRAL, CategoryDay.DONE, CategoryDay.DONE),
            result.history.take(5)
        )
        assertEquals(4, result.streak)
    }

    @Test
    fun testMissedDayBreaksTheStreak() {
        val a = habit("A", 0, 1, 2, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20)
        // Strict: no cheat day may bridge day 3
        val strict = CheatDayHistory(listOf(CheatDayChange(today.minus(400), CheatDayLevel.STRICT.id)))
        val perHabit = listOf(CategoryProgress.habitDays(a, today, strict, getFirstWeekday(), 7))
        val result = CategoryProgress.combine(perHabit, 7)
        assertEquals(CategoryDay.MISSED, result.history[3])
        assertEquals(3, result.streak)
    }

    @Test
    fun testOpenTodayDoesNotBreakTheStreak() {
        val a = habit("A", 1, 2, 3)
        val result = progress(a)
        assertEquals(CategoryDay.MISSED, result.today)
        assertEquals(3, result.streak)
    }

    @Test
    fun testCheatDayBridgesAMissedDay() {
        val a = habit("A", 0, 1, 3, 4, 5, 6, 7, 8)
        val result = progress(a)
        assertEquals(CategoryDay.NEUTRAL, result.history[2])
        assertEquals(CategoryDay.DONE, result.today)
    }

    @Test
    fun testBackdatedEditChangesTheStreak() {
        val a = habit("A", 0, 1, 3, 4, 5)
        val strict = CheatDayHistory(listOf(CheatDayChange(today.minus(400), CheatDayLevel.STRICT.id)))
        fun streak() = CategoryProgress.combine(
            listOf(CategoryProgress.habitDays(a, today, strict, getFirstWeekday(), 7)),
            7
        ).streak
        assertEquals(2, streak())
        a.originalEntries.add(Entry(today.minus(2), Entry.YES_MANUAL))
        a.recompute()
        assertEquals(6, streak())
    }

    @Test
    fun testLongHistoryWithManyHabits() {
        val habits = (1..150).map { i ->
            habit("H$i", *IntArray(1000) { it }.filter { (it + i) % 7 != 0 }.toIntArray())
        }
        val start = kotlin.time.TimeSource.Monotonic.markNow()
        val perHabit = habits.map { CategoryProgress.habitDays(it, today, history, getFirstWeekday(), 7) }
        val result = CategoryProgress.combine(perHabit, 7)
        val elapsed = start.elapsedNow()
        assertEquals(7, result.history.size)
        assertTrue(elapsed.inWholeSeconds < 30, "took $elapsed")
    }
}
