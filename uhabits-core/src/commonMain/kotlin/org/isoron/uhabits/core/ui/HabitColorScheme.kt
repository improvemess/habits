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

import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Colors derived from the color of a habit, for the editor (see #170).
 *
 * All values are opaque RGB integers (0xRRGGBB). Text on a fill and the accent text on a card always reach
 * [MIN_CONTRAST], so a bright palette color never makes a label unreadable. Color is only an accent: the
 * meaning of a control never depends on it alone.
 */
data class HabitColorScheme(
    /** The habit color itself, for fills (buttons, the color dot). */
    val main: Int,
    /** Black or white, whichever is more readable on [main]. */
    val onMain: Int,
    /** A light (or, in dark themes, dim) tint of the color for selected rows and pills. */
    val soft: Int,
    /** The color made readable as text on [surface], for numbers and the text of pills. */
    val ink: Int,
    /** The card color [ink] was checked against. */
    val surface: Int
) {
    companion object {
        const val MIN_CONTRAST = 4.5
        private const val WHITE = 0xFFFFFF
        private const val BLACK = 0x000000

        /**
         * @param habitColor color of the habit in the current theme
         * @param surface background of the cards the text is drawn on
         * @param dark dark themes lighten the accent text instead of darkening it
         */
        fun of(habitColor: Int, surface: Int, dark: Boolean): HabitColorScheme {
            val main = habitColor and 0xFFFFFF
            val card = surface and 0xFFFFFF
            val onMain = if (contrast(main, WHITE) >= contrast(main, BLACK)) WHITE else BLACK
            val toward = if (dark) WHITE else BLACK
            var ink = main
            var weight = 0.0
            while (contrast(ink, card) < MIN_CONTRAST && weight < 1.0) {
                weight = (weight + 0.05).coerceAtMost(1.0)
                ink = mix(main, toward, weight)
            }
            val soft = if (dark) mix(card, main, 0.28) else mix(main, WHITE, 0.86)
            return HabitColorScheme(main, onMain, soft, ink, card)
        }

        /** WCAG contrast ratio of two RGB colors, from 1 to 21. */
        fun contrast(a: Int, b: Int): Double {
            val la = luminance(a)
            val lb = luminance(b)
            return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
        }

        private fun luminance(rgb: Int): Double {
            fun channel(shift: Int): Double {
                val v = ((rgb shr shift) and 0xFF) / 255.0
                return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }

        private fun mix(from: Int, to: Int, weight: Double): Int {
            fun channel(shift: Int): Int {
                val a = (from shr shift) and 0xFF
                val b = (to shr shift) and 0xFF
                return (a * (1 - weight) + b * weight).roundToInt().coerceIn(0, 255)
            }
            return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
    }
}
