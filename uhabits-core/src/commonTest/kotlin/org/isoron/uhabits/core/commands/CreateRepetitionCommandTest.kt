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
import org.isoron.uhabits.core.models.Amount
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.NumericalHabitType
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
    fun testDoesNotCaptureWhenDisabledOrForPastDays() {
        setTimeOfDay(600)
        CreateRepetitionCommand(habitList, habit, today, Entry.YES_MANUAL, "").run()
        assertNull(habit.originalEntries.get(today).timeOfDay)
        val yesterday = today.minus(1)
        CreateRepetitionCommand(habitList, habit, yesterday, Entry.YES_MANUAL, "", captureTime = true).run()
        assertNull(habit.originalEntries.get(yesterday).timeOfDay)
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

    private fun addAmount(measurable: Habit, total: Int, time: Int? = Entry.TIME_UNCHANGED) {
        CreateRepetitionCommand(habitList, measurable, today, total, "", timeOfDay = time, captureTime = true).run()
    }

    @Test
    fun testMeasurableHabitKeepsEveryAmountWithItsTime() {
        val water = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habitList.add(water)
        setTimeOfDay(9 * 60 + 10)
        addAmount(water, 250)
        setTimeOfDay(13 * 60 + 40)
        addAmount(water, 750)
        addAmount(water, 1000, time = 18 * 60 + 5)

        val entry = water.originalEntries.get(today)
        assertEquals(1000, entry.value)
        assertEquals(listOf(Amount(250, 550), Amount(500, 820), Amount(250, 1085)), entry.amounts)
        assertEquals(1085, entry.timeOfDay)
    }

    @Test
    fun testFirstAmountNeedsNoList() {
        val water = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habitList.add(water)
        setTimeOfDay(600)
        addAmount(water, 250)
        val entry = water.originalEntries.get(today)
        assertEquals(emptyList(), entry.amounts)
        assertEquals(600, entry.timeOfDay)
    }

    @Test
    fun testUndoRestoresTheAmountsBeforeTheAddition() {
        val water = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habitList.add(water)
        setTimeOfDay(600)
        addAmount(water, 250)
        setTimeOfDay(700)
        addAmount(water, 500)
        assertEquals(2, water.originalEntries.get(today).amounts.size)
        addAmount(water, 250)
        val entry = water.originalEntries.get(today)
        assertEquals(250, entry.value)
        assertEquals(emptyList(), entry.amounts)
        assertEquals(600, entry.timeOfDay)
    }

    @Test
    fun testNotesOnlyEditKeepsTheAmounts() {
        val water = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habitList.add(water)
        setTimeOfDay(600)
        addAmount(water, 250)
        setTimeOfDay(700)
        addAmount(water, 500)
        CreateRepetitionCommand(habitList, water, today, 500, "cold").run()
        val entry = water.originalEntries.get(today)
        assertEquals("cold", entry.notes)
        assertEquals(listOf(Amount(250, 600), Amount(250, 700)), entry.amounts)
    }

    @Test
    fun testDurationsAndYesNoHabitsHaveNoAmounts() {
        setTimeOfDay(600)
        addAmount(habit, Entry.YES_MANUAL)
        assertEquals(emptyList(), habit.originalEntries.get(today).amounts)
    }

    @Test
    fun testChangingOnlyTheTimeCorrectsTheLatestAmount() {
        val water = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habitList.add(water)
        setTimeOfDay(600)
        addAmount(water, 250)
        setTimeOfDay(700)
        addAmount(water, 500)
        addAmount(water, 500, time = 725)
        val entry = water.originalEntries.get(today)
        assertEquals(listOf(Amount(250, 600), Amount(250, 725)), entry.amounts)
        assertEquals(725, entry.timeOfDay)
    }
}
