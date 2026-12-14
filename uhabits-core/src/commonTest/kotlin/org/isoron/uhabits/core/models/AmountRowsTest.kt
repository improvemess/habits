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
import kotlin.test.assertTrue

class AmountRowsTest {
    private fun amounts(n: Int) = (1..n).map { Amount(it * 1000, 8 * 60 + it) }

    @Test
    fun aSingleRowIsVisibleWithoutHiddenOnes() {
        assertEquals(AmountRows(emptyList(), emptyList()), AmountRows.of(emptyList()))
        val rows = AmountRows.of(amounts(1))
        assertEquals(1, rows.visible.size)
        assertTrue(rows.hidden.isEmpty())
    }

    @Test
    fun newestComeFirstAndTheRestIsHidden() {
        val all = amounts(5)
        val rows = AmountRows.of(all)
        assertEquals(listOf(all[4]), rows.visible)
        assertEquals(listOf(all[3], all[2], all[1], all[0]), rows.hidden)
    }
}
