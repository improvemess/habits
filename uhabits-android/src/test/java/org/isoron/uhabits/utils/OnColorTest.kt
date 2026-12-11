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

package org.isoron.uhabits.utils

import org.junit.Assert.assertTrue
import org.junit.Test

class OnColorTest {
    /** Every color of a habit row must keep WCAG contrast: 4.5:1 for text, 3:1 for symbols (see #310). */
    @Test
    fun keepsContrastOnEveryBackground() {
        val steps = listOf(0, 51, 102, 128, 153, 204, 255)
        for (r in steps) {
            for (g in steps) {
                for (b in steps) {
                    val bg = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    val on = OnColor(bg)
                    val label = "background #%06X".format(bg and 0xFFFFFF)
                    assertTrue("primary on $label", OnColor.contrast(on.primary, bg) >= 4.5)
                    assertTrue("text on $label", OnColor.contrast(on.text, bg) >= 4.5)
                    assertTrue("graphic on $label", OnColor.contrast(on.graphic, bg) >= 3.0)
                }
            }
        }
    }
}
