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

import android.graphics.Canvas
import android.graphics.Paint

/**
 * Draws the sleeping marker "zz" centered on [centerX] with its baseline at [baseline]: a normal
 * "z" and a smaller, raised "z" to its upper right (like the comic "Zᶻ"). Uses the size, color and
 * typeface of [paint], and leaves it unchanged.
 */
fun drawZz(canvas: Canvas, paint: Paint, centerX: Float, baseline: Float) {
    val oldSize = paint.textSize
    val oldAlign = paint.textAlign
    val em = paint.measureText("m")
    val gap = 0.35f * em
    paint.textAlign = Paint.Align.CENTER
    canvas.drawText("z", centerX - gap, baseline + 0.1f * em, paint)
    paint.textSize = 0.7f * oldSize
    canvas.drawText("z", centerX + gap, baseline - 0.5f * em, paint)
    paint.textSize = oldSize
    paint.textAlign = oldAlign
}
