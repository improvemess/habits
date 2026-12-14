/*
 * Copyright (C) 2016-2021 Álinson Santos Xavier <contact@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not,
 * see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.core.models

import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsPresenter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PrivateModeTest : BaseUnitTest() {
    @Test
    fun testOnlyMarkedHabitsAreHiddenInPrivateMode() {
        val marked = fixtures.createEmptyHabit().apply { privateBlur = true }
        val plain = fixtures.createEmptyHabit()

        assertEquals(PRIVATE_HABIT_NAME, marked.shownName(true))
        assertEquals(marked.name, marked.shownName(false))
        assertEquals(plain.name, plain.shownName(true))
    }

    @Test
    fun testCardIsBlurredOnlyInPrivateModeForMarkedHabits() {
        val marked = fixtures.createEmptyHabit().apply { privateBlur = true }
        val plain = fixtures.createEmptyHabit()

        assertTrue(ListHabitsPresenter.cardState(marked, 1, 5, privateMode = true).blurred)
        assertFalse(ListHabitsPresenter.cardState(marked, 1, 5, privateMode = false).blurred)
        assertFalse(ListHabitsPresenter.cardState(plain, 1, 5, privateMode = true).blurred)
    }
}
