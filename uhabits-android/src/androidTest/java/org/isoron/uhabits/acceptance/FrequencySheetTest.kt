package org.isoron.uhabits.acceptance

import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.assertion.ViewAssertions
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.R
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.EDIT_HABIT
import org.isoron.uhabits.acceptance.steps.CommonSteps.chooseYesOrNoHabitToBuild
import org.isoron.uhabits.acceptance.steps.CommonSteps.clickText
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyShowsScreen
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.applyFrequency
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.clickSave
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.openFrequencySheet
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.pickOwnUnit
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeTarget
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.ADD
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.clickMenu
import org.junit.Test
import org.junit.runner.RunWith

/** The frequency sheet offers the options that fit the kind of the habit and shows the choice in the editor (see #171). */
@RunWith(AndroidJUnit4::class)
@LargeTest
class FrequencySheetTest : BaseUserInterfaceTest() {
    private fun exists(id: Int) {
        Espresso.onView(ViewMatchers.withId(id)).check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
    }

    private fun missing(id: Int) {
        Espresso.onView(ViewMatchers.withId(id)).check(ViewAssertions.doesNotExist())
    }

    private fun startYesNo() {
        launchApp()
        clickMenu(ADD)
        chooseYesOrNoHabitToBuild()
        verifyShowsScreen(EDIT_HABIT)
    }

    private fun startRecordOnly() {
        launchApp()
        clickMenu(ADD)
        clickText(R.string.create_goal_record_title)
        device.waitForIdle()
        verifyShowsScreen(EDIT_HABIT)
    }

    private fun startMeasurable() {
        launchApp()
        clickMenu(ADD)
        clickText(R.string.editor_direction_build)
        device.waitForIdle()
        clickText(R.string.measurable)
        device.waitForIdle()
        verifyShowsScreen(EDIT_HABIT)
        pickOwnUnit()
    }

    @Test
    fun shouldOfferTheOptionsOfAYesNoHabit() {
        startYesNo()
        openFrequencySheet()
        exists(R.id.scheduleOptionDaily)
        exists(R.id.scheduleOptionDays)
        exists(R.id.scheduleOptionInterval)
        exists(R.id.scheduleOptionWeekdays)
        missing(R.id.scheduleOptionSum)
        missing(R.id.scheduleOptionRecordOnly)
    }

    @Test
    fun shouldOfferTheOptionsOfAMeasurableHabit() {
        startMeasurable()
        openFrequencySheet()
        exists(R.id.scheduleOptionSum)
        exists(R.id.scheduleOptionTargetDays)
        exists(R.id.scheduleOptionInterval)
        exists(R.id.scheduleOptionWeekdays)
        missing(R.id.scheduleOptionRecordOnly)
        missing(R.id.scheduleOptionDaily)
    }

    @Test
    fun shouldShowTheChosenIntervalInTheEditor() {
        startYesNo()
        openFrequencySheet()
        Espresso.onView(ViewMatchers.withId(R.id.scheduleOptionInterval)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withId(R.id.schedulePeriodCount))
            .perform(ViewActions.replaceText("3"), ViewActions.closeSoftKeyboard())
        applyFrequency()
        Espresso.onView(ViewMatchers.withId(R.id.frequencyPicker))
            .check(ViewAssertions.matches(ViewMatchers.withText("Every 3 days")))

        // The sheet starts with what was chosen
        openFrequencySheet()
        Espresso.onView(ViewMatchers.withId(R.id.schedulePeriodCount))
            .check(ViewAssertions.matches(ViewMatchers.withText("3")))
    }

    @Test
    fun shouldKeepAWeeklyPlanInTheWeekdaysStep() {
        startMeasurable()
        openFrequencySheet()
        Espresso.onView(ViewMatchers.withId(R.id.scheduleOptionWeekdays)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withId(R.id.schedulePlanWeekly)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withId(R.id.schedulePlanMonday)).perform(ViewActions.replaceText("5"), ViewActions.closeSoftKeyboard())
        applyFrequency()
        Espresso.onView(ViewMatchers.withId(R.id.frequencyPicker))
            .check(ViewAssertions.matches(ViewMatchers.withText(org.hamcrest.Matchers.containsString("5"))))
    }

    @Test
    fun shouldEditTheTargetInTheFrequencySheet() {
        startMeasurable()
        typeTarget("5")
        openFrequencySheet()
        Espresso.onView(ViewMatchers.withId(R.id.scheduleOptionSum)).perform(ViewActions.click())
        // The sheet starts with the target of the editor
        Espresso.onView(ViewMatchers.withId(R.id.scheduleTarget))
            .check(ViewAssertions.matches(ViewMatchers.withText("5")))
        Espresso.onView(ViewMatchers.withId(R.id.scheduleTarget))
            .perform(ViewActions.replaceText("8"), ViewActions.closeSoftKeyboard())
        applyFrequency()
        Espresso.onView(ViewMatchers.withId(R.id.frequencyPicker))
            .check(ViewAssertions.matches(ViewMatchers.withText(org.hamcrest.Matchers.startsWith("8"))))
    }

    @Test
    fun shouldAskForTheTargetOfAMeasurableHabit() {
        startMeasurable()
        // No target is preselected, the row is required and has no separate field
        Espresso.onView(ViewMatchers.withId(R.id.frequencyPicker))
            .check(ViewAssertions.matches(ViewMatchers.withText(R.string.target_choose)))
        Espresso.onView(ViewMatchers.withId(R.id.frequencyLabel))
            .check(ViewAssertions.matches(ViewMatchers.withText(org.hamcrest.Matchers.startsWith("Target"))))
        Espresso.onView(ViewMatchers.withId(R.id.nameInput)).perform(ViewActions.replaceText("Pages"))
        clickSave()
        verifyShowsScreen(EDIT_HABIT)
        Espresso.onView(ViewMatchers.withId(R.id.frequencyPicker))
            .check { view, _ -> org.junit.Assert.assertEquals("Cannot be blank", (view as android.widget.TextView).error?.toString()) }
    }

    @Test
    fun shouldPreselectDailyForAYesNoHabit() {
        startYesNo()
        Espresso.onView(ViewMatchers.withId(R.id.frequencyLabel))
            .check(ViewAssertions.matches(ViewMatchers.withText("Target")))
        Espresso.onView(ViewMatchers.withId(R.id.frequencyPicker))
            .check(ViewAssertions.matches(org.hamcrest.Matchers.not(ViewMatchers.withText(R.string.target_choose))))
        // A yes/no habit starts with a schedule (daily); the sheet offers it
        openFrequencySheet()
        exists(R.id.scheduleOptionDaily)
    }

    @Test
    fun shouldNotOfferTheTargetWithoutOne() {
        startRecordOnly()
        openFrequencySheet()
        exists(R.id.scheduleOptionRecordOnly)
        missing(R.id.scheduleTarget)
        Espresso.onView(ViewMatchers.withId(R.id.scheduleOptionWeekdays)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withId(R.id.schedulePlanWeekly)).perform(ViewActions.click())
        missing(R.id.scheduleTarget)
        Espresso.onView(ViewMatchers.withId(R.id.schedulePlanSame)).perform(ViewActions.click())
        exists(R.id.scheduleTarget)
    }

    @Test
    fun shouldNotOfferTheTargetToAYesNoHabit() {
        startYesNo()
        openFrequencySheet()
        Espresso.onView(ViewMatchers.withId(R.id.scheduleOptionDays)).perform(ViewActions.click())
        missing(R.id.scheduleTarget)
    }
}
