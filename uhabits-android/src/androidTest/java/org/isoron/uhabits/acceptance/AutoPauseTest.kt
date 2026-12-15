/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it under the terms
 * of the GNU General Public License as published by the Free Software Foundation, either version
 * 3 of the License, or (at your option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See
 * the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If
 * not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.acceptance

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.assertion.ViewAssertions
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.isoron.platform.time.getToday
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.HabitFixtures
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.acceptance.steps.CommonSteps.clickText
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.core.models.AutoPauseSettings
import org.isoron.uhabits.core.models.Habit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** "Pause automatically when outside an area" is off by default and can be turned on and overridden (see #230). */
@RunWith(AndroidJUnit4::class)
@LargeTest
class AutoPauseTest : BaseUserInterfaceTest() {

    private val component
        get() = (ApplicationProvider.getApplicationContext<Context>() as HabitsApplication).component

    private fun createHabit(): Habit {
        val habit = HabitFixtures(component.modelFactory, component.habitList).createEmptyHabit()
        habit.name = "Auto pause habit"
        component.habitList.update(habit)
        return habit
    }

    private fun openSettings() {
        clickText("Auto pause habit")
        Espresso.openActionBarOverflowOrOptionsMenu(ApplicationProvider.getApplicationContext())
        clickText(R.string.auto_pause_menu)
    }

    private fun waitUntil(block: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!block() && System.currentTimeMillis() < deadline) Thread.sleep(100)
    }

    @Test
    fun shouldBeOffByDefaultAndTurnOnWithCountries() {
        val habit = createHabit()
        assertFalse(habit.autoPause.enabled)
        launchApp()
        openSettings()

        // Off by default: the explanation is shown, the area fields are not
        Espresso.onView(ViewMatchers.withId(R.id.autoPauseSwitch))
            .check(ViewAssertions.matches(ViewMatchers.isNotChecked()))
        Espresso.onView(ViewMatchers.withId(R.id.autoPauseCountries))
            .check(ViewAssertions.matches(ViewMatchers.withEffectiveVisibility(ViewMatchers.Visibility.GONE)))

        Espresso.onView(ViewMatchers.withId(R.id.autoPauseSwitch)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withId(R.id.autoPauseCountries))
            .perform(ViewActions.typeText("de, at"), ViewActions.closeSoftKeyboard())
        clickText(android.R.string.ok)

        waitUntil { habit.autoPause.enabled }
        assertEquals(AutoPauseSettings(true, listOf("DE", "AT")), habit.autoPause)
        // Countries work without any permission
        Espresso.onView(ViewMatchers.withId(R.id.autoPauseRow))
            .check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
    }

    @Test
    fun shouldNeedAnAreaBeforeSaving() {
        val habit = createHabit()
        launchApp()
        openSettings()
        Espresso.onView(ViewMatchers.withId(R.id.autoPauseSwitch)).perform(ViewActions.click())
        clickText(android.R.string.ok)
        // The dialog stays open and nothing is saved
        Espresso.onView(ViewMatchers.withId(R.id.autoPauseSwitch))
            .check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
        assertFalse(habit.autoPause.enabled)
    }

    @Test
    fun shouldOverrideAnAutomaticallyPausedDay() {
        val habit = createHabit()
        habit.autoPause = AutoPauseSettings(true, listOf("DE"))
        habit.autoPauseDays.setOutside(getToday())
        habit.recompute()
        component.habitList.update(habit)

        launchApp()
        clickText("Auto pause habit")
        Espresso.onView(ViewMatchers.withId(R.id.autoPauseRow))
            .check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
        clickText(R.string.auto_pause_resume_today)

        waitUntil { habit.autoPauseDays.isOverridden(getToday()) }
        assertTrue(habit.autoPauseDays.isOverridden(getToday()))
        assertFalse(habit.autoPauseDays.isAutoPaused(getToday()))
        // ... and can be taken back
        clickText(R.string.auto_pause_pause_again)
        waitUntil { habit.autoPauseDays.isAutoPaused(getToday()) }
        assertTrue(habit.autoPauseDays.isAutoPaused(getToday()))
    }
}
