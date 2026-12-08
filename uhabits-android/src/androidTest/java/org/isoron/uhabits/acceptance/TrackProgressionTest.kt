/*
 * Copyright (C) 2016-2021 Álinson Santos Xavier <git@axavier.org>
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

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.assertion.ViewAssertions
import androidx.test.espresso.matcher.BoundedMatcher
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.hamcrest.CoreMatchers.allOf
import org.hamcrest.CoreMatchers.instanceOf
import org.hamcrest.Description
import org.isoron.platform.time.getToday
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.EDIT_HABIT
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.LIST_HABITS
import org.isoron.uhabits.acceptance.steps.CommonSteps.clickText
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyShowsScreen
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.clickSave
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.pickOwnUnit
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeName
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.ADD
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.clickMenu
import org.isoron.uhabits.activities.habits.list.views.HabitCardView
import org.isoron.uhabits.activities.habits.list.views.NumberButtonView
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A measurable habit that tracks its progression proposes its last value: the first double tap adopts
 * it, further double taps add a step (see #220).
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class TrackProgressionTest : BaseUserInterfaceTest() {

    private val component
        get() = (ApplicationProvider.getApplicationContext<Context>() as HabitsApplication).component

    private val habitList
        get() = component.habitList

    @Test
    fun shouldAdoptTheLastValueWithTheFirstDoubleTap() {
        val habit = createWeightHabit(trackProgression = true)
        launchApp()
        verifyShowsScreen(LIST_HABITS)

        doubleTapToday("Weight")
        waitForTodayValue(habit, 79_000)

        // Every further double tap adds one step
        doubleTapToday("Weight")
        waitForTodayValue(habit, 79_500)
    }

    @Test
    fun shouldStartFromZeroWithoutTheOption() {
        val habit = createWeightHabit(trackProgression = false)
        launchApp()
        verifyShowsScreen(LIST_HABITS)

        doubleTapToday("Weight")
        waitForTodayValue(habit, 500)
    }

    @Test
    fun shouldSetTheOptionInTheEditorAndKeepIt() {
        launchApp()
        clickMenu(ADD)
        clickText("Build")
        clickText("Measurable")
        verifyShowsScreen(EDIT_HABIT)
        typeName("Resting heart rate")
        pickOwnUnit()
        // Off by default
        Espresso.onView(ViewMatchers.withId(R.id.progressionSwitch))
            .perform(ViewActions.scrollTo())
            .check(ViewAssertions.matches(ViewMatchers.isNotChecked()))
            .perform(ViewActions.click())
            .check(ViewAssertions.matches(ViewMatchers.isChecked()))
        Espresso.onView(ViewMatchers.withId(R.id.targetInput))
            .perform(ViewActions.scrollTo(), ViewActions.replaceText("60"), ViewActions.closeSoftKeyboard())
        clickSave()
        verifyShowsScreen(LIST_HABITS)
        assertTrue(habitList.getByPosition(habitList.size() - 1).trackProgression)
    }

    /** "Weight" has recorded 79 kg three days ago and a step size of 0.5. */
    private fun createWeightHabit(trackProgression: Boolean): Habit {
        val habit = component.modelFactory.buildHabit().apply {
            name = "Weight"
            type = HabitType.NUMERICAL
            unit = "kg"
            targetValue = 70.0
            stepSize = 0.5
            this.trackProgression = trackProgression
        }
        habitList.add(habit)
        habit.originalEntries.add(Entry(getToday().minus(3), 79_000))
        habit.recompute()
        habitList.update(habit)
        return habit
    }

    /** Today is the first button of the card of the habit. */
    private fun doubleTapToday(name: String) {
        Espresso.onView(todayButtonOf(name)).perform(ViewActions.doubleClick())
    }

    private fun todayButtonOf(name: String) = allOf(
        instanceOf(NumberButtonView::class.java),
        ViewMatchers.isDescendantOfA(
            allOf(instanceOf(HabitCardView::class.java), ViewMatchers.hasDescendant(ViewMatchers.withText(name)))
        ),
        isFirstChild()
    )

    private fun isFirstChild() = object : BoundedMatcher<View, View>(View::class.java) {
        override fun describeTo(description: Description) {
            description.appendText("is the first child of its parent")
        }

        override fun matchesSafely(view: View) = (view.parent as? ViewGroup)?.getChildAt(0) === view
    }

    /** Entries are written by the command runner, so the model changes a moment after the tap. */
    private fun waitForTodayValue(habit: Habit, expected: Int) {
        val deadline = System.currentTimeMillis() + 5_000
        while (habit.computedEntries.get(getToday()).value != expected && System.currentTimeMillis() < deadline) {
            Thread.sleep(100)
        }
        assertEquals(expected, habit.computedEntries.get(getToday()).value)
        assertFalse(habit.computedEntries.get(getToday()).value == Entry.UNKNOWN)
    }
}
