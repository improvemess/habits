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

package org.isoron.uhabits.core.feedback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedbackUrlBuilderTest {
    @Test
    fun testEncode() {
        assertEquals("a%20b%26c%3Dd%0A", FeedbackUrlBuilder.encode("a b&c=d\n"))
        assertEquals("%C3%A4%E2%82%AC", FeedbackUrlBuilder.encode("ä€"))
        assertEquals("AZaz09-._~", FeedbackUrlBuilder.encode("AZaz09-._~"))
    }

    @Test
    fun testBuildWithoutDeviceInfo() {
        val url = FeedbackUrlBuilder.build(FeedbackType.BUG, "It crashes\nwhen I tap", null)
        assertEquals(
            "https://github.com/improvemess/habits/issues/new" +
                "?title=%5BBug%5D%20It%20crashes&body=It%20crashes%0Awhen%20I%20tap",
            url,
        )
    }

    @Test
    fun testDeviceInfoOnlyWhenGiven() {
        val without = FeedbackUrlBuilder.body("Hi", null)
        assertFalse(without.contains("Device"))
        val with = FeedbackUrlBuilder.body("Hi", "App version: 1.0")
        assertTrue(with.startsWith("Hi"))
        assertTrue(with.endsWith("App version: 1.0"))
    }

    @Test
    fun testTitleIsTruncated() {
        val title = FeedbackUrlBuilder.title(FeedbackType.FEATURE, "x".repeat(300))
        assertTrue(title.length < 130)
        assertTrue(title.startsWith("[Feature request] xxx"))
    }

    @Test
    fun testBodyIsTruncated() {
        val body = FeedbackUrlBuilder.body("y".repeat(10000), null)
        assertEquals(FeedbackUrlBuilder.MAX_BODY_LENGTH, body.length)
    }
}
