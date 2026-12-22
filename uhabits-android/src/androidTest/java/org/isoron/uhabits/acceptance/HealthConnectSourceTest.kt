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
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.assertion.ViewAssertions
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.acceptance.steps.CommonSteps.chooseMeasurableHabitToBuild
import org.isoron.uhabits.acceptance.steps.CommonSteps.clickText
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDisplaysText
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.clickSave
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.pickHealthConnectData
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.pickHealthConnectSource
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.pickOwnUnit
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeName
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeTarget
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.HealthConnectDataType
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.healthconnect.HealthConnectAvailability
import org.isoron.uhabits.healthconnect.healthConnectAvailability
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The "Source" picker of the habit editor (see #236). Linking itself needs a real Health Connect
 * permission grant, which an emulator cannot give interactively, so these tests cover what does
 * not depend on that: unlinking (always possible, even while Health Connect is unavailable) and
 * the editor's reaction to Health Connect's actual availability on the test device.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class HealthConnectSourceTest : BaseUserInterfaceTest() {
    private val component = ApplicationProvider.getApplicationContext<HabitsApplication>().component

    private fun openEditor(habitName: String) {
        clickText(habitName)
        Espresso.onView(ViewMatchers.withId(R.id.action_edit_habit)).perform(ViewActions.click())
    }

    @Test
    fun shouldUnlinkAHabitAlreadyLinkedToHealthConnect() {
        val habit = component.modelFactory.buildHabit().apply {
            name = "Walk"
            type = HabitType.NUMERICAL
            targetType = NumericalHabitType.AT_LEAST
            targetValue = 5.0
            healthConnectDataType = HealthConnectDataType.STEPS
        }
        component.habitList.add(habit)

        launchApp()
        openEditor("Walk")
        Espresso.onView(ViewMatchers.withId(R.id.healthConnectSourcePicker))
            .check(ViewAssertions.matches(ViewMatchers.withText(R.string.source_health_connect_steps)))

        // Unlinking never needs a permission or a Health Connect provider, so it always works
        pickHealthConnectSource(R.string.source_manual)
        Espresso.onView(ViewMatchers.withId(R.id.healthConnectSourcePicker))
            .check(ViewAssertions.matches(ViewMatchers.withText(R.string.source_manual)))
        clickSave()

        // Saving runs in the background (see EditHabitActivity.save()); waiting for the list to
        // show the habit again means the command has finished before the habit is looked up below.
        verifyDisplaysText("Walk")
        assertNull(component.habitList.getById(habit.id!!)!!.healthConnectDataType)
    }

    @Test
    fun shouldReactToHealthConnectsActualAvailability() {
        launchApp()
        ListHabitsSteps.clickMenu(ListHabitsSteps.MenuItem.ADD)
        chooseMeasurableHabitToBuild()
        typeName("Run")
        pickOwnUnit()
        typeTarget("5")
        Espresso.onView(ViewMatchers.withId(R.id.healthConnectSourcePicker))
            .check(ViewAssertions.matches(ViewMatchers.withText(R.string.source_manual)))

        pickHealthConnectData(R.string.hc_type_steps)
        val availability = healthConnectAvailability(component.context)
        if (availability == HealthConnectAvailability.AVAILABLE) {
            // A real permission grant cannot happen without a user on the device; cancel the request.
            Espresso.onView(ViewMatchers.withText(R.string.health_connect_permission_continue))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
            Espresso.onView(ViewMatchers.withText(android.R.string.cancel)).perform(ViewActions.click())
        } else {
            Espresso.onView(ViewMatchers.withText(R.string.health_connect_unavailable_title))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
            Espresso.onView(ViewMatchers.withText(android.R.string.ok)).perform(ViewActions.click())
        }

        // Either way, nothing got linked: cancelling, or Health Connect not being usable, both leave it manual
        Espresso.onView(ViewMatchers.withId(R.id.healthConnectSourcePicker))
            .check(ViewAssertions.matches(ViewMatchers.withText(R.string.source_manual)))
        clickSave()

        // Saving runs in the background (see EditHabitActivity.save()); waiting for the list to
        // show the habit again means the command has finished before the habit is looked up below.
        verifyDisplaysText("Run")
        val habit = component.habitList.first { it.name == "Run" }
        assertNull(habit.healthConnectDataType)
    }

    @Test
    fun shouldOfferTheDataOfHealthConnectInASecondStep() {
        launchApp()
        ListHabitsSteps.clickMenu(ListHabitsSteps.MenuItem.ADD)
        chooseMeasurableHabitToBuild()
        typeName("Cycle")
        pickOwnUnit()
        typeTarget("5")

        // Step 1 offers the sources only, not the single data types
        Espresso.onView(ViewMatchers.withId(R.id.healthConnectSourcePicker)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withText(R.string.hc_type_distance)).check(ViewAssertions.doesNotExist())
        Espresso.onView(ViewMatchers.withText(R.string.source_health_connect)).perform(ViewActions.click())

        // Step 2 lists what can be imported; leaving it keeps the habit manual
        Espresso.onView(ViewMatchers.withText(R.string.hc_type_distance)).check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
        Espresso.onView(ViewMatchers.withText(R.string.hc_type_steps)).check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
        Espresso.pressBack()
        Espresso.onView(ViewMatchers.withId(R.id.healthConnectSourcePicker))
            .check(ViewAssertions.matches(ViewMatchers.withText(R.string.source_manual)))
    }
}
