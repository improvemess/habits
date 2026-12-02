/*
 * Copyright (C) 2016-2021 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.core.models

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DurationFormatTest {
    @Test
    fun testFormat() {
        assertEquals("0:00", DurationFormat.format(0.0))
        assertEquals("0:05", DurationFormat.format(5.0))
        assertEquals("1:30", DurationFormat.format(90.0))
        assertEquals("7:30", DurationFormat.format(450.0))
        assertEquals("1:00", DurationFormat.format(59.6))
    }

    @Test
    fun testFormatAbove24Hours() {
        assertEquals("25:00", DurationFormat.format(1500.0))
        assertEquals("100:01", DurationFormat.format(6001.0))
    }

    @Test
    fun testFormatNegative() {
        assertEquals("-0:30", DurationFormat.format(-30.0))
    }

    @Test
    fun testParse() {
        assertEquals(90.0, DurationFormat.parse("1:30"))
        assertEquals(1500.0, DurationFormat.parse("25:00"))
        assertEquals(45.0, DurationFormat.parse("45"))
        assertEquals(5.0, DurationFormat.parse(" 0:05 "))
        assertNull(DurationFormat.parse(""))
        assertNull(DurationFormat.parse("a:b"))
        assertNull(DurationFormat.parse("1:2:3"))
        assertNull(DurationFormat.parse("-1:00"))
    }

    @Test
    fun testRoundTrip() {
        for (minutes in listOf(0.0, 1.0, 59.0, 60.0, 61.0, 1440.0, 6001.0)) {
            assertEquals(minutes, DurationFormat.parse(DurationFormat.format(minutes)))
        }
    }
}
