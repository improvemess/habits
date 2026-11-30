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

import kotlin.test.Test
import kotlin.test.assertEquals

class PaletteColorTest {
    @Test
    fun testColorsOfTheCreateMenu() {
        // Appended after the original 20 colors, so stored indices keep their meaning (see #193)
        assertEquals("#09594F", PaletteColor(20).toCsvColor())
        assertEquals("#3E3382", PaletteColor(21).toCsvColor())
        assertEquals("#5C657B", PaletteColor(22).toCsvColor())
        assertEquals("#aaaaaa", PaletteColor(19).toCsvColor())
    }
}
