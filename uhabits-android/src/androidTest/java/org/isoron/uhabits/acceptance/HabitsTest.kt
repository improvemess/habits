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

import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.assertion.ViewAssertions
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.hamcrest.CoreMatchers
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.R
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.EDIT_HABIT
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.LIST_HABITS
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.SELECT_HABIT_TYPE
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.SHOW_HABIT
import org.isoron.uhabits.acceptance.steps.CommonSteps.chooseYesOrNoHabitToBuild
import org.isoron.uhabits.acceptance.steps.CommonSteps.clickText
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.longClickText
import org.isoron.uhabits.acceptance.steps.CommonSteps.pressBack
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDisplayGraphs
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDisplaysText
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDisplaysTextInSequence
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDoesNotDisplayText
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyShowsScreen
import org.isoron.uhabits.acceptance.steps.DurationPickerSteps.pickDuration
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.applyFrequency
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.clickSave
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.openCheatDaysPicker
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.openFrequencySheet
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.openMore
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.openShowStreakPicker
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.pickColor
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.pickFrequency
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.pickOwnUnit
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeDescription
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeName
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeTarget
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.ADD
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.ARCHIVE
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.DELETE
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.EDIT
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.TOGGLE_ARCHIVED
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.TOGGLE_COMPLETED
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.UNARCHIVE
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.clickMenu
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.toggleCheckmarks
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@LargeTest
class HabitsTest : BaseUserInterfaceTest() {

    @Test
    @Throws(Exception::class)
    fun shouldCreateHabit() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        clickMenu(ADD)
        verifyShowsScreen(SELECT_HABIT_TYPE)
        chooseYesOrNoHabitToBuild()
        verifyShowsScreen(EDIT_HABIT)
        // The notes field is not offered while creating a habit (see #498)
        openMore()
        Espresso.onView(ViewMatchers.withId(R.id.notesRow))
            .check(ViewAssertions.matches(ViewMatchers.withEffectiveVisibility(ViewMatchers.Visibility.GONE)))
        val testName = "Hello world"
        typeName(testName)
        pickFrequency()
        pickColor(5)
        clickSave()
        verifyShowsScreen(LIST_HABITS)
        verifyDisplaysText(testName)
        verifyDoesNotDisplayText("Build")
    }

    @Test
    @Throws(Exception::class)
    fun shouldNotAcceptLineBreaksInTextFields() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        longClickText("Track time")
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)

        // Pasted text: line breaks become spaces
        Espresso.onView(ViewMatchers.withId(R.id.nameInput))
            .perform(ViewActions.replaceText("Line\nbreak"), ViewActions.closeSoftKeyboard())
        openMore()
        Espresso.onView(ViewMatchers.withId(R.id.notesInput))
            .perform(ViewActions.scrollTo(), ViewActions.replaceText("First\r\nSecond"), ViewActions.closeSoftKeyboard())
        Espresso.onView(ViewMatchers.withId(R.id.nameInput))
            .check(ViewAssertions.matches(ViewMatchers.withText("Line break")))
        Espresso.onView(ViewMatchers.withId(R.id.notesInput))
            .check(ViewAssertions.matches(ViewMatchers.withText("First Second")))

        // Typing Enter does not insert a line break
        Espresso.onView(ViewMatchers.withId(R.id.nameInput))
            .perform(ViewActions.scrollTo(), ViewActions.clearText(), ViewActions.typeText("Typed\n"), ViewActions.closeSoftKeyboard())
        Espresso.onView(ViewMatchers.withId(R.id.nameInput))
            .check(ViewAssertions.matches(ViewMatchers.withText("Typed")))
    }

    @Test
    @Throws(Exception::class)
    fun shouldGoBackOneStepInCreateFlow() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        clickMenu(ADD)
        verifyShowsScreen(SELECT_HABIT_TYPE)
        clickText("Build")
        clickText("Yes or No")
        verifyShowsScreen(EDIT_HABIT)

        // Editor -> choice between yes/no and measurable
        pressBack()
        // The dialog window takes a moment to regain focus; Espresso fails otherwise (flaky).
        device.waitForIdle()
        Espresso.onView(ViewMatchers.withText("Yes or No"))
            .check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
        // The step 1 cards are hidden; "Build" itself stays on screen as the pill
        verifyNotShown("Break")

        // Choice between yes/no and measurable -> choice between build and quit
        pressBack()
        // The dialog window takes a moment to regain focus; Espresso fails otherwise (flaky).
        device.waitForIdle()
        verifyShowsScreen(SELECT_HABIT_TYPE)
        verifyNotShown("Yes or No")

        // First choice -> leaves the flow
        pressBack()
        // The dialog window takes a moment to regain focus; Espresso fails otherwise (flaky).
        device.waitForIdle()
        verifyShowsScreen(LIST_HABITS)
        verifyDoesNotDisplayText("Build")
    }

    /** The two steps in the card design (#169): direction first, then the kind named in the pill. */
    @Test
    @Throws(Exception::class)
    fun shouldOfferDirectionAndKindInCreateFlow() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        clickMenu(ADD)
        verifyShowsScreen(SELECT_HABIT_TYPE)
        verifyDisplaysText("Build")
        verifyDisplaysText("Break")
        verifyDisplaysText("Record values")

        // Break: yes/no or measurable, the pill names the direction, back returns to step 1
        clickText("Break")
        verifyDisplaysText("Yes or No")
        verifyDisplaysText("Measurable")
        // A habit to break has no time of day (the card is hidden, not removed)
        verifyNotShown("Time of day")
        Espresso.onView(ViewMatchers.withId(R.id.pill))
            .check(ViewAssertions.matches(ViewMatchers.withText("Break")))
        Espresso.onView(ViewMatchers.withId(R.id.buttonBack)).perform(ViewActions.click())
        device.waitForIdle()
        verifyShowsScreen(SELECT_HABIT_TYPE)
        verifyNotShown("Yes or No")

        // Build and measurable: the editor header shows both
        clickText("Build")
        clickText("Measurable")
        verifyShowsScreen(EDIT_HABIT)
        Espresso.onView(ViewMatchers.withId(R.id.headerPill))
            .check(ViewAssertions.matches(ViewMatchers.withText("Build · Measurable")))
    }

    @Test
    @Throws(Exception::class)
    fun shouldCreateDurationHabit() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        clickMenu(ADD)
        verifyShowsScreen(SELECT_HABIT_TYPE)
        clickText("Build")
        clickText("Measurable")
        verifyShowsScreen(EDIT_HABIT)
        typeName("Reading")
        clickText("Choose unit type")
        clickText("Duration")
        Espresso.onView(ViewMatchers.withId(R.id.targetDurationPicker))
            .perform(ViewActions.closeSoftKeyboard(), ViewActions.scrollTo(), ViewActions.click())
        pickDuration(1, 30)
        clickSave()
        verifyShowsScreen(LIST_HABITS)

        // The detail view shows the target as h:mm
        clickText("Reading")
        verifyShowsScreen(SHOW_HABIT)
        verifyDisplaysText("1:30")
    }

    /** The optional upper value of the target makes it a range, and survives saving and editing (#470). */
    @Test
    @Throws(Exception::class)
    fun shouldCreateAndEditRangeTarget() {
        launchApp()
        clickMenu(ADD)
        clickText("Build")
        clickText("Measurable")
        verifyShowsScreen(EDIT_HABIT)
        typeName("Running")
        pickOwnUnit()
        Espresso.onView(ViewMatchers.withId(R.id.unitInput))
            .perform(ViewActions.scrollTo(), ViewActions.replaceText("km"), ViewActions.closeSoftKeyboard())
        typeTarget("5")
        // The upper value is set in the target sheet, next to the target (#523)
        openFrequencySheet()
        Espresso.onView(ViewMatchers.withId(R.id.scheduleUpperToggle)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withId(R.id.scheduleUpper))
            .perform(ViewActions.replaceText("8"), ViewActions.closeSoftKeyboard())
        applyFrequency()
        clickSave()
        verifyShowsScreen(LIST_HABITS)

        clickText("Running")
        verifyShowsScreen(SHOW_HABIT)
        verifyDisplaysText("5–8 km")
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)
        openFrequencySheet()
        Espresso.onView(ViewMatchers.withId(R.id.scheduleUpper))
            .check(ViewAssertions.matches(ViewMatchers.withText("8.0")))
        // Removing the upper value turns it back into a plain target
        Espresso.onView(ViewMatchers.withId(R.id.scheduleUpperToggle)).perform(ViewActions.click())
        applyFrequency()
        clickSave()
        verifyDisplaysText("5 km")
    }

    /** A habit that only records can get a target and be switched back to "Just record" (#545). */
    @Test
    @Throws(Exception::class)
    fun shouldSwitchBackToJustRecord() {
        launchApp()
        clickMenu(ADD)
        clickText(R.string.create_goal_record_title)
        verifyShowsScreen(EDIT_HABIT)
        typeName("Weight")
        pickOwnUnit()
        clickSave()
        verifyShowsScreen(LIST_HABITS)

        clickText("Weight")
        verifyShowsScreen(SHOW_HABIT)
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)
        openFrequencySheet()
        Espresso.onView(ViewMatchers.withId(R.id.scheduleOptionSum)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withId(R.id.scheduleTarget))
            .perform(ViewActions.replaceText("5"), ViewActions.closeSoftKeyboard())
        applyFrequency()
        clickSave()

        // The option stays available after the habit got a target
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)
        openFrequencySheet()
        Espresso.onView(ViewMatchers.withId(R.id.scheduleOptionRecordOnly)).perform(ViewActions.scrollTo(), ViewActions.click())
        applyFrequency()
        clickSave()
        clickMenu(EDIT)
        openFrequencySheet()
        Espresso.onView(ViewMatchers.withId(R.id.scheduleOptionRecordOnly)).check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
    }

    /** A new measurable habit has no unit type preselected; saving waits for the choice (#266). */
    @Test
    @Throws(Exception::class)
    fun shouldRequireAUnitTypeForMeasurableHabits() {
        launchApp()
        clickMenu(ADD)
        clickText("Build")
        clickText("Measurable")
        verifyShowsScreen(EDIT_HABIT)
        typeName("Pages")
        typeTarget("20")
        Espresso.onView(ViewMatchers.withId(R.id.unitKindPicker))
            .perform(ViewActions.scrollTo())
            .check(ViewAssertions.matches(ViewMatchers.withText(R.string.unit_kind_choose)))
        // The label carries the asterisk of a required field (see #308)
        Espresso.onView(ViewMatchers.withId(R.id.unitKindLabel))
            .check(ViewAssertions.matches(ViewMatchers.withText(org.hamcrest.Matchers.endsWith(" *"))))
        clickSave()
        // Still in the editor, with the error on the picker
        verifyShowsScreen(EDIT_HABIT)
        Espresso.onView(ViewMatchers.withId(R.id.unitKindPicker))
            .check { view, _ -> org.junit.Assert.assertEquals("Cannot be blank", (view as android.widget.TextView).error?.toString()) }
        pickOwnUnit()
        clickSave()
        verifyShowsScreen(LIST_HABITS)
    }

    /** Third kind next to yes/no and measurable, for habits to build only (#165). */
    @Test
    @Throws(Exception::class)
    fun shouldCreateTimeOfDayHabit() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        clickMenu(ADD)
        verifyShowsScreen(SELECT_HABIT_TYPE)
        clickText("Build")
        clickText("Time of day")
        verifyShowsScreen(EDIT_HABIT)
        Espresso.onView(ViewMatchers.withId(R.id.headerPill))
            .check(ViewAssertions.matches(ViewMatchers.withText("Build · Time of day")))
        typeName("Get up")
        // New habits start as "at the latest"
        verifyDisplaysText("At the latest")
        // The time is chosen with a time picker, which starts at 6:00
        clickText("Set time")
        clickText("Done")
        clickSave()
        verifyShowsScreen(LIST_HABITS)

        // The detail view shows the target time as h:mm
        clickText("Get up")
        verifyShowsScreen(SHOW_HABIT)
        verifyDisplaysText("6:00")
    }

    /** Hidden (GONE) views stay in the hierarchy, so doesNotExist() does not apply. */
    private fun verifyNotShown(text: String) {
        Espresso.onView(ViewMatchers.withText(text))
            .check(ViewAssertions.matches(CoreMatchers.not(ViewMatchers.isDisplayed())))
    }

    @Test
    @Throws(Exception::class)
    fun shouldShowHabitStatistics() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        clickText("Track time")
        verifyShowsScreen(SHOW_HABIT)
        verifyDisplayGraphs()
    }

    @Test
    @Throws(Exception::class)
    fun shouldHideStreakCardWhenStreakIsTurnedOffForHabit() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        clickText("Track time")
        verifyShowsScreen(SHOW_HABIT)
        // The card sits below the fold, so check its visibility state, not what is on screen
        Espresso.onView(ViewMatchers.withId(R.id.streakCard))
            .check(ViewAssertions.matches(ViewMatchers.withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE)))
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)
        typeName("Take a walk")
        // Dismissing the dialog changes nothing (see #272)
        openShowStreakPicker()
        verifyDisplaysText("Streak")
        verifyDisplaysText("Score")
        verifyDisplaysText("Neither")
        Espresso.pressBack()
        Espresso.onView(ViewMatchers.withId(R.id.showStreakPicker))
            .check(ViewAssertions.matches(ViewMatchers.withText("Streak (Default)")))
        // Picking a value and resetting goes back to following the list setting (see #305)
        openShowStreakPicker()
        clickText("Neither")
        Espresso.onView(ViewMatchers.withId(R.id.showStreakPicker))
            .check(ViewAssertions.matches(ViewMatchers.withText("Neither")))
        openShowStreakPicker()
        clickText("Reset")
        Espresso.onView(ViewMatchers.withId(R.id.showStreakPicker))
            .check(ViewAssertions.matches(ViewMatchers.withText("Streak (Default)")))
        // The score replaces the streak
        openShowStreakPicker()
        clickText("Score")
        clickSave()
        Espresso.onView(ViewMatchers.withId(R.id.streakCard))
            .check(ViewAssertions.matches(ViewMatchers.withEffectiveVisibility(ViewMatchers.Visibility.GONE)))
        Espresso.onView(ViewMatchers.withId(R.id.scoreCard))
            .check(ViewAssertions.matches(ViewMatchers.withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE)))
        // Neither hides the score as well
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)
        openShowStreakPicker()
        clickText("Neither")
        clickSave()
        Espresso.onView(ViewMatchers.withId(R.id.scoreCard))
            .check(ViewAssertions.matches(ViewMatchers.withEffectiveVisibility(ViewMatchers.Visibility.GONE)))
    }

    @Test
    @Throws(Exception::class)
    fun shouldHideCheatDaysCardWhenHabitHasNoCheatDays() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        clickText("Track time")
        verifyShowsScreen(SHOW_HABIT)
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)
        typeName("Take a walk")
        openCheatDaysPicker()
        // The sheet only offers "x cheat days per y completed days": no global setting, no per day/week/month (see #303)
        verifyDisplaysText("cheat days per")
        verifyDisplaysText("completed days")
        Espresso.onView(ViewMatchers.withText("Reset to default")).check(ViewAssertions.doesNotExist())
        Espresso.onView(ViewMatchers.withText(CoreMatchers.containsString("Follow global"))).check(ViewAssertions.doesNotExist())
        Espresso.onView(ViewMatchers.withText("Cheat days per week")).check(ViewAssertions.doesNotExist())
        // Cancelling changes nothing
        clickText("Cancel")
        openCheatDaysPicker()
        Espresso.onView(ViewMatchers.withId(R.id.cheatDaysCount)).perform(ViewActions.replaceText("0"))
        Espresso.onView(ViewMatchers.withId(R.id.cheatDaysPerDays)).perform(ViewActions.replaceText("7"), ViewActions.closeSoftKeyboard())
        clickText("Apply")
        clickSave()
        // The card sits below the fold, so check its visibility state, not what is on screen
        Espresso.onView(ViewMatchers.withId(R.id.cheatDaysCard))
            .check(ViewAssertions.matches(ViewMatchers.withEffectiveVisibility(ViewMatchers.Visibility.GONE)))
        // The choice is kept when the editor is opened again
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)
        verifyDisplaysText("0 per 7 completed days")
        // Reset goes back to the global setting, whose name replaces the rule (see #462)
        openCheatDaysPicker()
        clickText("Reset")
        verifyDoesNotDisplayText("0 per 7 completed days")
    }

    @Test
    @Throws(Exception::class)
    fun shouldDeleteHabit() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        longClickText("Track time")
        clickMenu(DELETE)
        clickText("Yes")
        verifyDoesNotDisplayText("Track time")
    }

    @Test
    @Throws(Exception::class)
    fun shouldEditHabit() {
        shouldEditHabit("this is a test description")
    }

    @Test
    @Ignore("flaky: input race drops the first typed character")
    @Throws(Exception::class)
    fun shouldEditHabitBlankDescription() {
        shouldEditHabit("")
    }

    @Throws(Exception::class)
    private fun shouldEditHabit(description: String) {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        longClickText("Track time")
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)
        typeName("Take a walk")
        typeDescription(description)
        clickSave()
        verifyShowsScreen(LIST_HABITS)
        verifyDisplaysTextInSequence("Wake up early", "Take a walk", "Meditate")
        verifyDoesNotDisplayText("Track time")
    }

    @Test
    @Throws(Exception::class)
    fun shouldEditHabit_fromStatisticsScreen() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        clickText("Track time")
        verifyShowsScreen(SHOW_HABIT)
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)
        typeName("Take a walk")
        pickColor(10)
        clickSave()
        verifyShowsScreen(SHOW_HABIT)
        verifyDisplaysText("Take a walk")
        pressBack()
        verifyShowsScreen(LIST_HABITS)
        verifyDisplaysText("Take a walk")
        verifyDoesNotDisplayText("Track time")
    }

    @Test
    @Throws(Exception::class)
    fun shouldArchiveAndUnarchiveHabits() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        longClickText("Track time")
        clickMenu(ARCHIVE)
        verifyDoesNotDisplayText("Track time")
        clickMenu(TOGGLE_ARCHIVED)
        verifyDisplaysText("Track time")
        longClickText("Track time")
        clickMenu(UNARCHIVE)
        clickMenu(TOGGLE_ARCHIVED)
        verifyDisplaysText("Track time")
    }

    @Test
    @Throws(Exception::class)
    fun shouldToggleCheckmarksAndUpdateScore() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        toggleCheckmarks("Wake up early", count = 2)
        clickText("Wake up early")
        verifyShowsScreen(SHOW_HABIT)
        // TODO: find a better way than sleeping in tests
        Thread.sleep(2001L)
        verifyDisplaysText("10%")
    }

    @Test
    @Throws(Exception::class)
    fun shouldHideCompleted() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        verifyDisplaysText("Track time")
        verifyDisplaysText("Wake up early")
        clickMenu(TOGGLE_COMPLETED)
        verifyDoesNotDisplayText("Track time")
        verifyDisplaysText("Wake up early")
        toggleCheckmarks("Wake up early", count = 1)
        // TODO: find a better way than sleeping in tests
        Thread.sleep(2001L)
        verifyDoesNotDisplayText("Wake up early")
        clickMenu(TOGGLE_COMPLETED)
        verifyDisplaysText("Track time")
        verifyDisplaysText("Wake up early")
    }

    @Test
    @Throws(Exception::class)
    fun shouldAllowMultipleSelection() {
        launchApp()
        verifyShowsScreen(LIST_HABITS)
        verifyDisplaysText("Track time")
        longClickText("Wake up early")
        longClickText("Track time")
        verifyDisplaysText("2")
    }
}
