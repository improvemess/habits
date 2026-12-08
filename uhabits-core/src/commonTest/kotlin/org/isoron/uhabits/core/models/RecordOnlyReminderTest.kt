package org.isoron.uhabits.core.models

import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A reminder of a habit that only records values is done once today has a value (see #174). */
class RecordOnlyReminderTest : BaseUnitTest() {
    private fun recordOnlyHabit(): Habit {
        val h = modelFactory.buildHabit()
        h.type = HabitType.NUMERICAL
        h.recordOnly = true
        h.recompute()
        return h
    }

    @Test
    fun testAnyValueOfTodayIsEnough() {
        val h = recordOnlyHabit()
        assertFalse(h.isDoneForReminder())
        h.originalEntries.add(Entry(getToday(), 1000))
        h.recompute()
        assertTrue(h.isDoneForReminder())
    }

    @Test
    fun testOtherKindsStillNeedTheirTarget() {
        val h = modelFactory.buildHabit()
        h.type = HabitType.NUMERICAL
        h.targetValue = 10.0
        h.originalEntries.add(Entry(getToday(), 1000))
        h.recompute()
        assertFalse(h.isDoneForReminder())
    }
}
