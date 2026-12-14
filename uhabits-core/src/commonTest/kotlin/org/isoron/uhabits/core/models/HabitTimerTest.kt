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

import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.preferences.MemoryStorage
import org.isoron.uhabits.core.preferences.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HabitTimerTest {
    private val date = LocalDate(9000)

    @Test
    fun testElapsedValueIsThousandthsOfMinutes() {
        val timer = HabitTimer(1, 1_000_000, date)
        assertEquals(0, timer.elapsedValue(1_000_000))
        assertEquals(1000, timer.elapsedValue(1_060_000))
        assertEquals(30_000, timer.elapsedValue(1_000_000 + 30 * 60_000))
        // A clock set back never gives a negative time
        assertEquals(0, timer.elapsedValue(900_000))
    }

    @Test
    fun testFormatElapsed() {
        assertEquals("0:00:00", HabitTimer.formatElapsed(0))
        assertEquals("0:01:05", HabitTimer.formatElapsed(65_000))
        assertEquals("1:00:00", HabitTimer.formatElapsed(3_600_000))
    }

    @Test
    fun testSerializeRoundTrip() {
        val timers = listOf(HabitTimer(1, 1000, date), HabitTimer(7, 2000, LocalDate(9001)))
        assertEquals(timers, HabitTimer.deserialize(HabitTimer.serialize(timers)))
        assertEquals(emptyList(), HabitTimer.deserialize(""))
        assertEquals(emptyList(), HabitTimer.deserialize("garbage;1,2"))
    }

    @Test
    fun testCountdown() {
        val timer = HabitTimer(1, 1_000_000, date, 10 * 60_000)
        assertEquals(true, timer.isCountdown)
        assertEquals(1_000_000 + 600_000, timer.endMillis)
        assertEquals(540_000, timer.remainingMillis(1_060_000))
        assertEquals(0, timer.remainingMillis(1_000_000 + 700_000))
        // Stopped early records what has elapsed, stopped late records at most the duration
        assertEquals(1000, timer.elapsedValue(1_060_000))
        assertEquals(10_000, timer.elapsedValue(1_000_000 + 700_000))
    }

    @Test
    fun testSerializeRoundTripWithCountdownAndOldFormat() {
        val timers = listOf(HabitTimer(1, 1000, date, 60_000), HabitTimer(7, 2000, date))
        assertEquals(timers, HabitTimer.deserialize(HabitTimer.serialize(timers)))
        // Timers saved before countdowns existed have three fields
        assertEquals(listOf(HabitTimer(3, 5, LocalDate(9000))), HabitTimer.deserialize("3,5,9000"))
    }

    @Test
    fun testPreferencesKeepOneTimerPerHabit() {
        val prefs = Preferences(MemoryStorage())
        prefs.startTimer(HabitTimer(1, 1000, date))
        prefs.startTimer(HabitTimer(1, 5000, date))
        prefs.startTimer(HabitTimer(2, 3000, date))
        assertEquals(1000, prefs.getRunningTimer(1)!!.startMillis)
        assertEquals(2, prefs.getRunningTimers().size)
        assertEquals(1000, prefs.stopTimer(1)!!.startMillis)
        assertNull(prefs.getRunningTimer(1))
        assertNull(prefs.stopTimer(1))
        assertEquals(3000, prefs.getRunningTimer(2)!!.startMillis)
    }

    @Test
    fun testPauseResumeAndExtend() {
        val timer = HabitTimer(1, 1_000_000, date, 10 * 60_000)
        val paused = timer.paused(1_060_000)
        assertEquals(true, paused.isPaused)
        // Time passes while paused, but the remaining time stays
        assertEquals(540_000, paused.remainingMillis(5_000_000))
        val resumed = paused.resumed(1_160_000)
        assertEquals(false, resumed.isPaused)
        assertEquals(540_000, resumed.remainingMillis(1_160_000))
        assertEquals(480_000, resumed.remainingMillis(1_220_000))
        assertEquals(660_000, timer.extended(60_000).durationMillis)
        assertEquals(1000, paused.elapsedValue(9_000_000))
    }

    @Test
    fun testSerializeRoundTripWhenPaused() {
        val timers = listOf(HabitTimer(1, 1000, date, 60_000, 4000))
        assertEquals(timers, HabitTimer.deserialize(HabitTimer.serialize(timers)))
        val prefs = Preferences(MemoryStorage())
        prefs.startTimer(HabitTimer(1, 1000, date, 60_000))
        prefs.updateTimer(HabitTimer(1, 1000, date, 120_000, 4000))
        assertEquals(120_000, prefs.getRunningTimer(1)!!.durationMillis)
        assertEquals(true, prefs.getRunningTimer(1)!!.isPaused)
    }
}
