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

import android.graphics.Color
import kotlin.math.max

object ColorUtils {
    private const val ALPHA_CHANNEL = 24
    private const val RED_CHANNEL = 16
    private const val GREEN_CHANNEL = 8
    private const val BLUE_CHANNEL = 0

    @JvmStatic
    fun mixColors(color1: Int, color2: Int, amount: Float): Int {
        val a = mixColorChannel(color1, color2, amount, ALPHA_CHANNEL)
        val r = mixColorChannel(color1, color2, amount, RED_CHANNEL)
        val g = mixColorChannel(color1, color2, amount, GREEN_CHANNEL)
        val b = mixColorChannel(color1, color2, amount, BLUE_CHANNEL)
        return a or r or g or b
    }

    fun changeHue(color: Int, delta: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[0] = (hsv[0] + delta).mod(360f)
        return Color.HSVToColor(hsv)
    }

    @JvmStatic
    fun setAlpha(color: Int, newAlpha: Float): Int {
        val intAlpha = (newAlpha * 255).toInt()
        return Color.argb(intAlpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    @JvmStatic
    fun setMinValue(color: Int, newValue: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[2] = max(hsv[2], newValue)
        return Color.HSVToColor(hsv)
    }

    private fun mixColorChannel(color1: Int, color2: Int, amount: Float, channel: Int): Int {
        val fl = (color1 shr channel and 0xff).toFloat() * amount
        val f2 = (color2 shr channel and 0xff).toFloat() * (1.0f - amount)
        return (fl + f2).toInt() and 0xff shl channel
    }
}

/**
 * Colors for content that is drawn on a habit-colored row (WCAG 2.x contrast, see #310).
 * [primary] is black or white, whichever contrasts more with the background (at least 4.58:1 for any color);
 * [text] and [graphic] are faded toward the background, but still meet 4.5:1 (text) and 3:1 (graphics).
 */
class OnColor(val background: Int) {
    val primary: Int = if (contrast(WHITE, background) >= contrast(BLACK, background)) WHITE else BLACK
    val text: Int = faded(4.5)
    val graphic: Int = faded(3.0)

    /** Ripple and the ring track: the primary color, translucent. */
    val overlay: Int = (0x33 shl 24) or (primary and 0xFFFFFF)

    private fun faded(minContrast: Double): Int {
        var best = primary
        var t = 0.0
        while (t <= 1.0) {
            val candidate = mix(background, primary, t)
            if (contrast(candidate, background) >= minContrast) best = candidate else break
            t += 0.05
        }
        return best or OPAQUE
    }

    /** [amount] of [a] and the rest of [b], channel by channel. */
    private fun mix(a: Int, b: Int, amount: Double): Int {
        fun channel(shift: Int) = (((a shr shift and 0xFF) * amount + (b shr shift and 0xFF) * (1 - amount)).toInt() and 0xFF) shl shift
        return OPAQUE or channel(16) or channel(8) or channel(0)
    }

    companion object {
        private const val OPAQUE = -0x1000000
        private const val WHITE = -0x1
        private const val BLACK = OPAQUE

        private fun luminance(color: Int): Double {
            fun linear(shift: Int): Double {
                val c = (color shr shift and 0xFF) / 255.0
                return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
        }

        /** WCAG 2.x contrast ratio, from 1 to 21. */
        fun contrast(foreground: Int, background: Int): Double {
            val a = luminance(foreground) + 0.05
            val b = luminance(background) + 0.05
            return maxOf(a, b) / minOf(a, b)
        }
    }
}
