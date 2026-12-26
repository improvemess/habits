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
package org.isoron.uhabits.healthconnect

import kotlinx.coroutines.test.runTest
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.BaseAndroidJVMTest
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HealthConnectAggregation
import org.isoron.uhabits.core.models.HealthConnectDataType
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.UnitKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalDate as JavaLocalDate

/** A fake [HealthConnectValueReader] with per-day values set by the test. */
private class FakeHealthConnectValueReader : HealthConnectValueReader {
    var available = true
    val grantedPermissions = mutableSetOf<HealthConnectDataType>()
    val values = mutableMapOf<Pair<HealthConnectDataType, LocalDate>, Double>()

    override suspend fun isAvailable() = available

    override suspend fun hasPermission(type: HealthConnectDataType) = type in grantedPermissions

    override suspend fun read(type: HealthConnectDataType, date: LocalDate) = values[type to date]
}

class HealthConnectSyncTest : BaseAndroidJVMTest() {
    private lateinit var reader: FakeHealthConnectValueReader
    private lateinit var habit: Habit

    override fun setUp() {
        super.setUp()
        reader = FakeHealthConnectValueReader()
        habit = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST).also(habitList::add)
        habit.healthConnectDataType = HealthConnectDataType.STEPS
        reader.grantedPermissions.add(HealthConnectDataType.STEPS)
    }

    /** Device-local time of the sync run: today at [hour]:00 unless a test says otherwise. */
    private var hour = 20

    private fun at(date: LocalDate, hour: Int): LocalDateTime =
        JavaLocalDate.of(date.year, date.month, date.day).atTime(hour, 0)

    private fun sync(backfillDays: Int = 7) =
        HealthConnectSync(habitList, commandRunner, reader, backfillDays) { at(getToday(), hour) }

    private fun Habit.valueOn(date: LocalDate) = originalEntries.get(date).value

    @Test
    fun fillsInBlankDaysWithinTheBackfillWindow() = runTest {
        val today = getToday()
        reader.values[HealthConnectDataType.STEPS to today.minus(1)] = 8000.0
        reader.values[HealthConnectDataType.STEPS to today.minus(2)] = 5000.0

        sync().sync()

        assertEquals(8_000_000, habit.valueOn(today.minus(1)))
        assertEquals(5_000_000, habit.valueOn(today.minus(2)))
    }

    @Test
    fun neverOverwritesADayThatAlreadyHasAnEntry() = runTest {
        val yesterday = getToday().minus(1)
        habit.originalEntries.add(Entry(yesterday, 1_000_000, "manual steps"))
        reader.values[HealthConnectDataType.STEPS to yesterday] = 9000.0

        sync().sync()

        assertEquals(1_000_000, habit.valueOn(yesterday))
        assertEquals("manual steps", habit.originalEntries.get(yesterday).notes)
    }

    @Test
    fun onlySyncsWithinTheBackfillWindow() = runTest {
        val today = getToday()
        val outsideWindow = today.minus(10)
        reader.values[HealthConnectDataType.STEPS to outsideWindow] = 3000.0

        sync(backfillDays = 7).sync()

        assertEquals(Entry.UNKNOWN, habit.valueOn(outsideWindow))
    }

    @Test
    fun isIdempotentOnceADayHasBeenSynced() = runTest {
        val today = getToday()
        val yesterday = today.minus(1)
        reader.values[HealthConnectDataType.STEPS to yesterday] = 8000.0

        sync().sync()
        reader.values[HealthConnectDataType.STEPS to yesterday] = 9000.0
        sync().sync()

        assertEquals(8_000_000, habit.valueOn(yesterday))
    }

    @Test
    fun leavesTheDayBlankWhenHealthConnectHasNoData() = runTest {
        sync().sync()

        assertEquals(Entry.UNKNOWN, habit.valueOn(getToday().minus(1)))
    }

    @Test
    fun skipsHabitsWithoutAHealthConnectLink() = runTest {
        habit.healthConnectDataType = null
        reader.values[HealthConnectDataType.STEPS to getToday().minus(1)] = 8000.0

        sync().sync()

        assertEquals(Entry.UNKNOWN, habit.valueOn(getToday().minus(1)))
    }

    @Test
    fun skipsWhenThePermissionIsNotGranted() = runTest {
        reader.grantedPermissions.clear()
        reader.values[HealthConnectDataType.STEPS to getToday().minus(1)] = 8000.0

        sync().sync()

        assertEquals(Entry.UNKNOWN, habit.valueOn(getToday().minus(1)))
    }

    @Test
    fun skipsEverythingWhenHealthConnectIsUnavailable() = runTest {
        reader.available = false
        reader.values[HealthConnectDataType.STEPS to getToday().minus(1)] = 8000.0

        sync().sync()

        assertFalse(reader.grantedPermissions.isEmpty())
        assertEquals(Entry.UNKNOWN, habit.valueOn(getToday().minus(1)))
    }

    @Test
    fun convertsSleepDurationMinutesToThousandths() = runTest {
        habit.healthConnectDataType = HealthConnectDataType.SLEEP_DURATION
        reader.grantedPermissions.add(HealthConnectDataType.SLEEP_DURATION)
        reader.values[HealthConnectDataType.SLEEP_DURATION to getToday()] = 445.0

        sync().sync()

        assertEquals(445_000, habit.valueOn(getToday()))
    }

    @Test
    fun switchesSleepDurationHabitsToTheDurationUnit() = runTest {
        habit.healthConnectDataType = HealthConnectDataType.SLEEP_DURATION
        habit.unit = "min"
        reader.grantedPermissions.add(HealthConnectDataType.SLEEP_DURATION)

        sync().sync()

        assertEquals(UnitKind.DURATION, habit.unitKind)
        assertEquals("", habit.unit)
    }

    @Test
    fun leavesStepsHabitsOnTheirOwnUnit() = runTest {
        sync().sync()

        assertEquals(UnitKind.OWN, habit.unitKind)
    }

    @Test
    fun waitsWithTodaysStepsUntilTheDayIsOver() = runTest {
        val today = getToday()
        reader.values[HealthConnectDataType.STEPS to today] = 500.0

        hour = 23
        sync().sync()
        assertEquals(Entry.UNKNOWN, habit.valueOn(today))

        // The next day, the full count is written, not the 500 steps from the morning.
        reader.values[HealthConnectDataType.STEPS to today] = 12000.0
        HealthConnectSync(habitList, commandRunner, reader) { at(today.plus(1), 0) }.sync()
        assertEquals(12_000_000, habit.valueOn(today))
    }

    @Test
    fun writesLastNightsSleepOnceTheSleepDayIsOver() = runTest {
        val today = getToday()
        habit.healthConnectDataType = HealthConnectDataType.SLEEP_DURATION
        reader.grantedPermissions.add(HealthConnectDataType.SLEEP_DURATION)
        reader.values[HealthConnectDataType.SLEEP_DURATION to today] = 445.0

        hour = SLEEP_DAY_START_HOUR - 1
        sync().sync()
        assertEquals(Entry.UNKNOWN, habit.valueOn(today))

        hour = SLEEP_DAY_START_HOUR
        sync().sync()
        assertEquals(445_000, habit.valueOn(today))
    }

    @Test
    fun switchesEveryDurationTypeToTheDurationUnit() = runTest {
        for (type in listOf(HealthConnectDataType.EXERCISE_DURATION, HealthConnectDataType.SLEEP_DURATION)) {
            habit.unitKind = UnitKind.OWN
            habit.healthConnectDataType = type
            reader.grantedPermissions.add(type)

            sync().sync()

            assertEquals(type.id, UnitKind.DURATION, habit.unitKind)
        }
    }

    @Test
    fun writesTheValueOfAnyNewDataType() = runTest {
        habit.healthConnectDataType = HealthConnectDataType.DISTANCE
        reader.grantedPermissions.add(HealthConnectDataType.DISTANCE)
        reader.values[HealthConnectDataType.DISTANCE to getToday().minus(1)] = 5.25

        sync().sync()

        assertEquals(5250, habit.valueOn(getToday().minus(1)))
    }

    @Test
    fun combinesTheValuesOfADay() {
        val values = listOf(2.0, 8.0, 5.0)
        assertEquals(15.0, combine(HealthConnectAggregation.SUM, values)!!, 0.0)
        assertEquals(5.0, combine(HealthConnectAggregation.AVERAGE, values)!!, 0.0)
        assertEquals(2.0, combine(HealthConnectAggregation.MIN, values)!!, 0.0)
        assertEquals(8.0, combine(HealthConnectAggregation.MAX, values)!!, 0.0)
        assertEquals(5.0, combine(HealthConnectAggregation.LAST, values)!!, 0.0)
        assertEquals(3.0, combine(HealthConnectAggregation.COUNT, values)!!, 0.0)
        assertNull(combine(HealthConnectAggregation.SUM, emptyList()))
    }

    @Test
    fun usesTheCalendarDayForTypesOtherThanSleep() {
        val window = HealthConnectDataType.DISTANCE.window(getToday())
        assertEquals(window.start.plusDays(1), window.end)
        assertEquals(0, window.start.hour)
    }
}
