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
package org.isoron.uhabits.acceptance

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.isoron.platform.time.getToday
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.HabitFixtures
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.acceptance.steps.CommonSteps.clickText
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.pressHome
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDoesNotDisplayText
import org.isoron.uhabits.core.models.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@LargeTest
class CheatDayNoticeTest : BaseUserInterfaceTest() {
    private val component = ApplicationProvider.getApplicationContext<HabitsApplication>().component

    private companion object {
        const val TITLE = "A cheat day was used for these habits:"
    }

    @Test
    fun shouldAnnounceAUsedCheatDayExactlyOnce() {
        val today = getToday()
        val habit = HabitFixtures(component.modelFactory, component.habitList).createEmptyHabit()
        habit.name = "Cheat notice habit"
        for (i in 1..9) if (i != 3) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        component.habitList.update(habit)
        // The user last saw the notice a month ago
        component.preferences.cheatDayNotifiedUntil = today.minus(30)

        launchApp()
        assertTrue(device.wait(Until.hasObject(By.text(TITLE)), 5000))
        assertTrue(device.hasObject(By.textContains("Cheat notice habit")))
        clickText("OK")
        verifyDoesNotDisplayText(TITLE)

        // Not announced again after leaving and reopening the app
        pressHome()
        launchApp()
        verifyDoesNotDisplayText(TITLE)
    }

    @Test
    fun shouldLetTheUserRecordAUsedCheatDayAsDoneAfterAll() {
        val today = getToday()
        val habit = HabitFixtures(component.modelFactory, component.habitList).createEmptyHabit()
        habit.name = "Cheat notice habit"
        for (i in 1..9) if (i != 3) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        component.habitList.update(habit)
        component.preferences.cheatDayNotifiedUntil = today.minus(30)

        launchApp()
        assertTrue(device.wait(Until.hasObject(By.text(TITLE)), 5000))
        clickText("I did it after all")
        assertTrue(device.wait(Until.hasObject(By.text("Which one did you do after all?")), 5000))
        device.findObject(By.textContains("Cheat notice habit")).click()
        device.wait(Until.gone(By.text("Which one did you do after all?")), 5000)
        assertEquals(Entry.YES_MANUAL, habit.originalEntries.get(today.minus(3)).value)
    }

    @Test
    fun shouldNotAnnounceAnythingOnTheFirstStart() {
        val today = getToday()
        val habit = HabitFixtures(component.modelFactory, component.habitList).createEmptyHabit()
        habit.name = "Cheat notice habit"
        for (i in 1..9) if (i != 3) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        component.habitList.update(habit)

        launchApp()
        verifyDoesNotDisplayText(TITLE)
    }

    @Test
    fun shouldNotAnnounceWhenTheNoticeIsSwitchedOff() {
        val today = getToday()
        val habit = HabitFixtures(component.modelFactory, component.habitList).createEmptyHabit()
        habit.name = "Cheat notice habit"
        for (i in 1..9) if (i != 3) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        component.habitList.update(habit)
        component.preferences.cheatDayNotifiedUntil = today.minus(30)
        component.preferences.isCheatDayNoticeEnabled = false

        launchApp()
        verifyDoesNotDisplayText(TITLE)
        // Switching it on again does not announce the uses from the time it was off
        assertEquals(today.minus(1), component.preferences.cheatDayNotifiedUntil)
    }
}
