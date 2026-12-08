package org.isoron.uhabits.core.models

import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Measurable habits with a target range: done when the value lies between a lower and an upper bound (#224). */
class TargetRangeTest : BaseUnitTest() {

    private fun rangeHabit(lower: Double, upper: Double, days: Int = 1): Habit {
        val h = modelFactory.buildHabit()
        h.type = HabitType.NUMERICAL
        h.targetType = NumericalHabitType.BETWEEN
        h.targetValue = lower
        h.targetValueUpper = upper
        h.frequency = Frequency(1, days)
        return h
    }

    private fun Habit.doneWith(value: Double): Boolean {
        originalEntries.add(Entry(getToday(), (value * 1000).toInt()))
        recompute()
        return isCompletedOn(getToday())
    }

    @Test
    fun testBoundsAreInclusive() {
        assertTrue(rangeHabit(3.0, 5.0).doneWith(3.0))
        assertTrue(rangeHabit(3.0, 5.0).doneWith(5.0))
        assertTrue(rangeHabit(3.0, 5.0).doneWith(4.0))
    }

    @Test
    fun testBelowAndAboveAreNotDone() {
        assertFalse(rangeHabit(3.0, 5.0).doneWith(2.999))
        assertFalse(rangeHabit(3.0, 5.0).doneWith(5.001))
        assertFalse(rangeHabit(3.0, 5.0).doneWith(0.0))
    }

    @Test
    fun testLowerEqualToUpperMeansExactlyThatValue() {
        assertTrue(rangeHabit(4.0, 4.0).doneWith(4.0))
        assertFalse(rangeHabit(4.0, 4.0).doneWith(4.5))
    }

    @Test
    fun testNoEntryIsNotDone() {
        val h = rangeHabit(3.0, 5.0)
        h.recompute()
        assertFalse(h.isCompletedOn(getToday()))
    }

    @Test
    fun testWeeklyRangeJudgesTheSumOfThePeriod() {
        val h = rangeHabit(10.0, 14.0, days = 7)
        h.originalEntries.add(Entry(getToday(), 6000))
        h.originalEntries.add(Entry(getToday().minus(1), 6000))
        h.recompute()
        assertTrue(h.isCompletedOn(getToday()))
        h.originalEntries.add(Entry(getToday().minus(2), 3000))
        h.recompute()
        assertFalse(h.isCompletedOn(getToday()))
    }

    @Test
    fun testCountedDaysUseTheDailyRange() {
        val h = rangeHabit(3.0, 5.0, days = 7)
        h.frequency = Frequency(2, 7)
        h.countDays = true
        h.originalEntries.add(Entry(getToday(), 4000))
        h.originalEntries.add(Entry(getToday().minus(1), 9000))
        h.originalEntries.add(Entry(getToday().minus(2), 5000))
        h.recompute()
        // Two of the three days lie in the range, which is what the weekly goal asks for
        assertTrue(h.isCompletedOn(getToday()))
    }

    @Test
    fun testScoreRisesInsideAndFallsOutsideTheRange() {
        val inside = rangeHabit(3.0, 5.0)
        for (i in 0 until 10) inside.originalEntries.add(Entry(getToday().minus(i), 4000))
        inside.recompute()
        val outside = rangeHabit(3.0, 5.0)
        for (i in 0 until 10) outside.originalEntries.add(Entry(getToday().minus(i), 20000))
        outside.recompute()
        assertTrue(inside.scores[getToday()].value > outside.scores[getToday()].value)
        assertEquals(0.0, outside.scores[getToday()].value, 1e-9)
    }

    @Test
    fun testIsMetOfTheOneSidedTypesIgnoresTheUpperBound() {
        assertTrue(NumericalHabitType.AT_LEAST.isMet(10.0, 3.0, 0.0))
        assertTrue(NumericalHabitType.AT_MOST.isMet(2.0, 3.0, 0.0))
        assertFalse(NumericalHabitType.AT_MOST.isMet(4.0, 3.0, 0.0))
    }
}
