/*
 * Copyright (C) 2026 Christoph Schmidtmeier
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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StreakDisplayTest {
    @Test
    fun oldYesNoValuesKeepTheirMeaning() {
        assertEquals(StreakDisplay.DEFAULT, StreakDisplay.fromId(1))
        assertEquals(StreakDisplay.NONE, StreakDisplay.fromId(0))
        assertEquals(StreakDisplay.DEFAULT, StreakDisplay.fromId(99))
    }

    @Test
    fun idsRoundTrip() {
        StreakDisplay.entries.forEach { assertEquals(it, StreakDisplay.fromId(it.id)) }
    }

    @Test
    fun listIndicator() {
        assertTrue(StreakDisplay.DEFAULT.showsFlame(true))
        assertTrue(StreakDisplay.DEFAULT.showsRing(false))
        assertTrue(StreakDisplay.STREAK.showsFlame(false))
        assertFalse(StreakDisplay.STREAK.showsRing(false))
        assertTrue(StreakDisplay.SCORE.showsRing(true))
        assertFalse(StreakDisplay.SCORE.showsFlame(true))
        assertFalse(StreakDisplay.NONE.showsFlame(true))
        assertFalse(StreakDisplay.NONE.showsRing(false))
    }

    @Test
    fun onlyStreakAndDefaultHaveAStreak() {
        assertEquals(
            listOf(StreakDisplay.DEFAULT, StreakDisplay.STREAK),
            StreakDisplay.entries.filter { it.hasStreak }
        )
    }
}
