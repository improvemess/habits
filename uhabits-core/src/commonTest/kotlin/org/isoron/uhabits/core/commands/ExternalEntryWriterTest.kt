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
package org.isoron.uhabits.core.commands

import dev.mokkery.matcher.any
import dev.mokkery.mock
import dev.mokkery.verify
import dev.mokkery.verify.VerifyMode.Companion.not
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.commands.ExternalEntryWriter.Result
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.ui.NotificationTray
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ExternalEntryWriterTest : BaseUnitTest() {
    private lateinit var writer: ExternalEntryWriter
    private lateinit var notificationTray: NotificationTray
    private lateinit var yesNo: Habit
    private lateinit var numerical: Habit
    private lateinit var today: LocalDate

    @BeforeTest
    override fun setUp() {
        super.setUp()
        notificationTray = mock()
        writer = ExternalEntryWriter(habitList, commandRunner, notificationTray)
        yesNo = fixtures.createEmptyHabit().also(habitList::add)
        numerical = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
            .also(habitList::add)
        today = getToday()
    }

    private fun write(
        habit: Habit,
        value: String?,
        date: String? = null,
        policy: WritePolicy = WritePolicy()
    ): Result = writer.write(habit, date, value, EntrySource.EXTERNAL, policy)

    @Test
    fun testWritesTodayByDefaultKeepingNotes() {
        yesNo.originalEntries.add(Entry(today, Entry.NO, "felt tired"))
        assertEquals(Result.Ok(today, Entry.YES_MANUAL), write(yesNo, " Yes "))
        val entry = yesNo.originalEntries.get(today)
        assertEquals(Entry.YES_MANUAL, entry.value)
        assertEquals("felt tired", entry.notes)
        verify { notificationTray.cancel(yesNo) }
    }

    @Test
    fun testWritesPastDayWithoutCancellingTheReminder() {
        val date = today.minus(3)
        assertEquals(Result.Ok(date, 2500), write(numerical, "2.5", date.toCSVString()))
        assertEquals(2500, numerical.originalEntries.get(date).value)
        verify(not) { notificationTray.cancel(any()) }
    }

    @Test
    fun testRejectsInvalidValues() {
        for (value in listOf(null, "", "maybe", "2")) {
            assertEquals(Result.InvalidValue, write(yesNo, value))
        }
        for (value in listOf(null, "yes", "-1", "NaN", "1000001")) {
            assertEquals(Result.InvalidValue, write(numerical, value))
        }
        assertEquals(Entry.UNKNOWN, yesNo.originalEntries.get(today).value)
        assertEquals(Entry.UNKNOWN, numerical.originalEntries.get(today).value)
    }

    @Test
    fun testRejectsInvalidAndFutureDates() {
        for (date in listOf("2015-02-30", "2015-1-5", today.plus(1).toCSVString())) {
            assertEquals(Result.InvalidDate, write(yesNo, "yes", date))
        }
    }

    @Test
    fun testPolicyLimitsTheAllowedValues() {
        val policy = WritePolicy(yesNoValues = setOf(Entry.YES_MANUAL, Entry.NO))
        assertEquals(Result.InvalidValue, write(yesNo, "skip", policy = policy))
        assertEquals(Result.Ok(today, Entry.NO), write(yesNo, "no", policy = policy))
    }

    @Test
    fun testClearingANumericalEntryNeedsThePolicy() {
        numerical.originalEntries.add(Entry(today, 1000))
        assertEquals(Result.InvalidValue, write(numerical, "unknown"))
        assertEquals(
            Result.Ok(today, Entry.UNKNOWN),
            write(numerical, "unknown", policy = WritePolicy(numericalUnknown = true))
        )
    }

    @Test
    fun testPreparingWritesNothing() {
        val prepared = writer.prepare(yesNo, null, "yes", EntrySource.FRIEND, timeOfDay = 420)
        assertEquals(Result.Ok(today, Entry.YES_MANUAL), prepared.result)
        assertEquals(420, prepared.command?.timeOfDay)
        assertEquals(Entry.UNKNOWN, yesNo.originalEntries.get(today).value)
    }

    @Test
    fun testPolicyLimitsTheDateRange() {
        val earliest = today.minus(1)
        val policy = WritePolicy(earliestDate = earliest)
        assertEquals(
            Result.InvalidDate,
            write(yesNo, "yes", today.minus(2).toCSVString(), policy)
        )
        assertEquals(
            Result.Ok(earliest, Entry.YES_MANUAL),
            write(yesNo, "yes", earliest.toCSVString(), policy)
        )
    }
}
