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

import org.isoron.uhabits.core.ui.views.DarkTheme
import org.isoron.uhabits.core.ui.views.LightTheme
import org.isoron.uhabits.core.ui.views.WidgetTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class PaletteColorTest {
    @Test
    fun testColorsOfTheCreateMenu() {
        // Appended after the original 20 colors, so stored indices keep their meaning (see #193)
        assertEquals("#09594F", PaletteColor(20).toCsvColor())
        assertEquals("#3E3382", PaletteColor(21).toCsvColor())
        assertEquals("#5C657B", PaletteColor(22).toCsvColor())
        assertEquals("#aaaaaa", PaletteColor(19).toCsvColor())
    }

    @Test
    fun testEveryThemeKnowsTheCreateMenuColors() {
        for (theme in listOf(LightTheme(), DarkTheme(), WidgetTheme())) {
            for (index in 20..22) {
                val c = theme.color(index)
                // Unknown indices fall back to pure black (light) or white (dark)
                assertNotEquals(0.0, c.red + c.green + c.blue, "$theme $index")
                assertNotEquals(3.0, c.red + c.green + c.blue, "$theme $index")
            }
        }
    }
}
