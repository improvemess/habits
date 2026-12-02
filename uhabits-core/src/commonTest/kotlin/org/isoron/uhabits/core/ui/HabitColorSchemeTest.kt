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

package org.isoron.uhabits.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HabitColorSchemeTest {
    private val lightCard = 0xFFFFFF
    private val darkCard = 0x212121

    // Dark, mid and very bright colors, as they occur in the light and dark palettes
    private val colors = listOf(0x0B7F70, 0xE23673, 0x1565C0, 0xFFEB3B, 0xFFFFFF, 0x000000, 0x80CBC4, 0xFFC107)

    @Test
    fun accentTextIsReadableInLightTheme() {
        for (c in colors) {
            val s = HabitColorScheme.of(c, lightCard, dark = false)
            assertTrue(HabitColorScheme.contrast(s.ink, lightCard) >= HabitColorScheme.MIN_CONTRAST, "ink of $c")
        }
    }

    @Test
    fun accentTextIsReadableInDarkTheme() {
        for (c in colors) {
            val s = HabitColorScheme.of(c, darkCard, dark = true)
            assertTrue(HabitColorScheme.contrast(s.ink, darkCard) >= HabitColorScheme.MIN_CONTRAST, "ink of $c")
        }
    }

    @Test
    fun textOnTheFillIsReadable() {
        for (c in colors) {
            for (dark in listOf(false, true)) {
                val s = HabitColorScheme.of(c, if (dark) darkCard else lightCard, dark)
                assertTrue(HabitColorScheme.contrast(s.onMain, s.main) >= HabitColorScheme.MIN_CONTRAST, "onMain of $c")
            }
        }
    }

    @Test
    fun brightColorGetsBlackTextAndDarkColorGetsWhiteText() {
        assertEquals(0x000000, HabitColorScheme.of(0xFFEB3B, lightCard, false).onMain)
        assertEquals(0xFFFFFF, HabitColorScheme.of(0x1565C0, lightCard, false).onMain)
    }

    @Test
    fun colorThatIsReadableAlreadyIsKept() {
        val s = HabitColorScheme.of(0x1565C0, lightCard, false)
        assertEquals(0x1565C0, s.ink)
        assertEquals(0x1565C0, s.main)
    }

    @Test
    fun softTintStaysCloseToTheCardColor() {
        val light = HabitColorScheme.of(0xE23673, lightCard, false)
        assertTrue(HabitColorScheme.contrast(light.soft, lightCard) < 1.3)
        val dark = HabitColorScheme.of(0xE23673, darkCard, true)
        assertTrue(HabitColorScheme.contrast(dark.soft, darkCard) < 1.6)
    }

    @Test
    fun alphaBitsAreIgnored() {
        val s = HabitColorScheme.of(0xFF0B7F70.toInt(), 0xFFFFFFFF.toInt(), false)
        assertEquals(0x0B7F70, s.main)
    }
}
