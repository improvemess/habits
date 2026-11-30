package org.isoron.uhabits.core.models

import kotlin.test.Test
import kotlin.test.assertEquals

class TimeFormatTest {
    @Test
    fun format24Hour() {
        assertEquals("00:00", formatTimeOfDay(0, true))
        assertEquals("06:45", formatTimeOfDay(6 * 60 + 45, true))
        assertEquals("14:30", formatTimeOfDay(14 * 60 + 30, true))
        assertEquals("23:59", formatTimeOfDay(23 * 60 + 59, true))
    }

    @Test
    fun format12Hour() {
        assertEquals("12:00 AM", formatTimeOfDay(0, false))
        assertEquals("12:05 AM", formatTimeOfDay(5, false))
        assertEquals("6:45 AM", formatTimeOfDay(6 * 60 + 45, false))
        assertEquals("12:00 PM", formatTimeOfDay(12 * 60, false))
        assertEquals("2:30 PM", formatTimeOfDay(14 * 60 + 30, false))
        assertEquals("11:59 PM", formatTimeOfDay(23 * 60 + 59, false))
    }

    @Test
    fun wrapsAroundMidnight() {
        assertEquals("00:30", formatTimeOfDay(1440 + 30, true))
        assertEquals("23:30", formatTimeOfDay(-30, true))
    }

    @Test
    fun systemFormatFollowsSystem() {
        assertEquals(true, TimeFormat.SYSTEM.is24Hour(true))
        assertEquals(false, TimeFormat.SYSTEM.is24Hour(false))
        assertEquals(true, TimeFormat.HOUR_24.is24Hour(false))
        assertEquals(false, TimeFormat.HOUR_12.is24Hour(true))
    }

    @Test
    fun fromValueFallsBackToSystem() {
        assertEquals(TimeFormat.HOUR_12, TimeFormat.fromValue(2))
        assertEquals(TimeFormat.SYSTEM, TimeFormat.fromValue(99))
    }
}
