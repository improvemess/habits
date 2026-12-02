/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.core.models

import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Measurable habits that only record values (see #166). */
class RecordOnlyTest : BaseUnitTest() {

    private fun habit(recordOnly: Boolean): Habit {
        val h = modelFactory.buildHabit()
        h.type = HabitType.NUMERICAL
        h.targetValue = 1.0
        h.targetType = NumericalHabitType.AT_LEAST
        h.recordOnly = recordOnly
        for (d in 20..25) h.originalEntries.add(Entry(LocalDate(2015, 1, d), 80_000))
        h.recompute()
        return h
    }

    @Test
    fun testValuesStayButNothingIsCompleted() {
        val h = habit(recordOnly = true)
        assertTrue(h.isRecordOnly)
        assertFalse(h.hasTarget)
        assertEquals(80_000, h.computedEntries.get(LocalDate(2015, 1, 25)).value)
        for (d in 20..25) assertFalse(h.isCompletedOn(LocalDate(2015, 1, d)))
    }

    @Test
    fun testNoScoreAndNoStreak() {
        val h = habit(recordOnly = true)
        assertEquals(0.0, h.scores[LocalDate(2015, 1, 25)].value)
        assertTrue(h.streaks.getBest(5).isEmpty())
        assertNull(h.streaks.getCurrentStreak())
    }

    @Test
    fun testHabitWithTargetIsUnchanged() {
        val h = habit(recordOnly = false)
        assertTrue(h.hasTarget)
        assertTrue(h.isCompletedOn(LocalDate(2015, 1, 25)))
        assertTrue(h.scores[LocalDate(2015, 1, 25)].value > 0.0)
        assertTrue(h.streaks.getBest(5).isNotEmpty())
    }

    @Test
    fun testYesNoHabitIgnoresFlag() {
        val h = modelFactory.buildHabit()
        h.recordOnly = true
        assertFalse(h.isRecordOnly)
        assertTrue(h.hasTarget)
    }

    @Test
    fun testCopyFromKeepsFlag() {
        val h = habit(recordOnly = true)
        val other = modelFactory.buildHabit()
        other.copyFrom(h)
        assertTrue(other.recordOnly)
    }
}
