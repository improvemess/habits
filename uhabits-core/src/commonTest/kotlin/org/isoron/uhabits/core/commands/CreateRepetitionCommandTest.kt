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

import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.platform.time.setTimeOfDay
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CreateRepetitionCommandTest : BaseUnitTest() {
    private lateinit var command: CreateRepetitionCommand
    private lateinit var habit: Habit
    private lateinit var today: LocalDate

    @BeforeTest
    override fun setUp() {
        super.setUp()
        habit = fixtures.createShortHabit()
        habitList.add(habit)
        today = getToday()
        command = CreateRepetitionCommand(habitList, habit, today, 100, "")
    }

    @Test
    fun testExecute() {
        val entries = habit.originalEntries
        var entry = entries.get(today)
        assertEquals(Entry.YES_MANUAL, entry.value)
        command.run()
        entry = entries.get(today)
        assertEquals(100, entry.value.toLong())
    }

    @Test
    fun testDefaultSource() {
        assertEquals(EntrySource.APP, command.source)
    }

    @Test
    fun testCapturesCurrentTimeForToday() {
        setTimeOfDay(14 * 60 + 30)
        CreateRepetitionCommand(habitList, habit, today, Entry.YES_MANUAL, "", captureTime = true).run()
        assertEquals(14 * 60 + 30, habit.originalEntries.get(today).timeOfDay)
    }

    @Test
    fun testCapturesCurrentTimeAlsoForPastDaysButNotWhenDisabled() {
        setTimeOfDay(600)
        CreateRepetitionCommand(habitList, habit, today, Entry.YES_MANUAL, "").run()
        assertNull(habit.originalEntries.get(today).timeOfDay)
        val yesterday = today.minus(1)
        CreateRepetitionCommand(habitList, habit, yesterday, Entry.YES_MANUAL, "", captureTime = true).run()
        assertEquals(600, habit.originalEntries.get(yesterday).timeOfDay)
    }

    @Test
    fun testExplicitTimeWinsAndSurvivesNoteEdits() {
        setTimeOfDay(600)
        CreateRepetitionCommand(habitList, habit, today, Entry.YES_MANUAL, "", timeOfDay = 75).run()
        assertEquals(75, habit.originalEntries.get(today).timeOfDay)
        CreateRepetitionCommand(habitList, habit, today, Entry.YES_MANUAL, "note", captureTime = true).run()
        assertEquals(75, habit.originalEntries.get(today).timeOfDay)
    }

    @Test
    fun testTimeIsClearedWhenNoLongerPerformed() {
        setTimeOfDay(600)
        CreateRepetitionCommand(habitList, habit, today, Entry.YES_MANUAL, "", captureTime = true).run()
        CreateRepetitionCommand(habitList, habit, today, Entry.NO, "", captureTime = true).run()
        assertNull(habit.originalEntries.get(today).timeOfDay)
    }

    @AfterTest
    fun resetTime() {
        setTimeOfDay(null)
    }
}
