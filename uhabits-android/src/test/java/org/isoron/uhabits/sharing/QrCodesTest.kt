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
package org.isoron.uhabits.sharing

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Camera frames are rows of luminance bytes, often padded to a longer stride (#348). */
class QrCodesTest {
    private val size = 300
    private val stride = 320

    private fun frame(text: String): ByteArray {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        return ByteArray(stride * size) { i ->
            val x = i % stride
            if (x < size && matrix[x, i / stride]) 0 else -1
        }
    }

    @Test
    fun readsTheCodeOfAPaddedFrame() {
        val link = "https://habits.example.com/friend/Zq3v1mT0cX8yWb2nA5rK4g#v=1"
        assertEquals(link, readQrFrame(frame(link), stride, size, size))
    }

    @Test
    fun aFrameWithoutCodeGivesNothing() {
        assertNull(readQrFrame(ByteArray(stride * size) { -1 }, stride, size, size))
    }
}
