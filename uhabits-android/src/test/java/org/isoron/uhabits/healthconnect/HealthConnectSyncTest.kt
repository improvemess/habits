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
import org.isoron.uhabits.core.models.HealthConnectDataType
import org.isoron.uhabits.core.models.NumericalHabitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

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

    private fun sync(backfillDays: Int = 7) =
        HealthConnectSync(habitList, commandRunner, reader, backfillDays)

    private fun Habit.valueOn(date: LocalDate) = originalEntries.get(date).value

    @Test
    fun fillsInBlankDaysWithinTheBackfillWindow() = runTest {
        val today = getToday()
        reader.values[HealthConnectDataType.STEPS to today] = 8000.0
        reader.values[HealthConnectDataType.STEPS to today.minus(2)] = 5000.0

        sync().sync()

        assertEquals(8_000_000, habit.valueOn(today))
        assertEquals(5_000_000, habit.valueOn(today.minus(2)))
    }

    @Test
    fun neverOverwritesADayThatAlreadyHasAnEntry() = runTest {
        val today = getToday()
        habit.originalEntries.add(Entry(today, 1_000_000, "manual steps"))
        reader.values[HealthConnectDataType.STEPS to today] = 9000.0

        sync().sync()

        assertEquals(1_000_000, habit.valueOn(today))
        assertEquals("manual steps", habit.originalEntries.get(today).notes)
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
        reader.values[HealthConnectDataType.STEPS to today] = 8000.0

        sync().sync()
        reader.values[HealthConnectDataType.STEPS to today] = 9000.0
        sync().sync()

        assertEquals(8_000_000, habit.valueOn(today))
    }

    @Test
    fun leavesTheDayBlankWhenHealthConnectHasNoData() = runTest {
        sync().sync()

        assertEquals(Entry.UNKNOWN, habit.valueOn(getToday()))
    }

    @Test
    fun skipsHabitsWithoutAHealthConnectLink() = runTest {
        habit.healthConnectDataType = null
        reader.values[HealthConnectDataType.STEPS to getToday()] = 8000.0

        sync().sync()

        assertEquals(Entry.UNKNOWN, habit.valueOn(getToday()))
    }

    @Test
    fun skipsWhenThePermissionIsNotGranted() = runTest {
        reader.grantedPermissions.clear()
        reader.values[HealthConnectDataType.STEPS to getToday()] = 8000.0

        sync().sync()

        assertEquals(Entry.UNKNOWN, habit.valueOn(getToday()))
    }

    @Test
    fun skipsEverythingWhenHealthConnectIsUnavailable() = runTest {
        reader.available = false
        reader.values[HealthConnectDataType.STEPS to getToday()] = 8000.0

        sync().sync()

        assertFalse(reader.grantedPermissions.isEmpty())
        assertEquals(Entry.UNKNOWN, habit.valueOn(getToday()))
    }

    @Test
    fun convertsSleepDurationMinutesToThousandths() = runTest {
        habit.healthConnectDataType = HealthConnectDataType.SLEEP_DURATION
        reader.grantedPermissions.add(HealthConnectDataType.SLEEP_DURATION)
        reader.values[HealthConnectDataType.SLEEP_DURATION to getToday()] = 445.0

        sync().sync()

        assertEquals(445_000, habit.valueOn(getToday()))
    }
}
