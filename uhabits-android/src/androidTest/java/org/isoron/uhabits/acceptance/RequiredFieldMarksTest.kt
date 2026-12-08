package org.isoron.uhabits.acceptance

import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.assertion.ViewAssertions
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.hamcrest.Matchers.endsWith
import org.hamcrest.Matchers.not
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.R
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.EDIT_HABIT
import org.isoron.uhabits.acceptance.steps.CommonSteps.chooseYesOrNoHabitToBuild
import org.isoron.uhabits.acceptance.steps.CommonSteps.clickText
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyShowsScreen
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.applyFrequency
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.openFrequencySheet
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.ADD
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.clickMenu
import org.junit.Test
import org.junit.runner.RunWith

/** Required fields of the editor carry an asterisk that follows the rules of the validation (see #270). */
@RunWith(AndroidJUnit4::class)
@LargeTest
class RequiredFieldMarksTest : BaseUserInterfaceTest() {
    private fun labelEndsWithMark(id: Int, marked: Boolean) {
        val matcher = endsWith(" *")
        Espresso.onView(ViewMatchers.withId(id))
            .check(ViewAssertions.matches(ViewMatchers.withText(if (marked) matcher else not(matcher))))
    }

    @Test
    fun shouldMarkOnlyTheNameOfAYesNoHabit() {
        launchApp()
        clickMenu(ADD)
        chooseYesOrNoHabitToBuild()
        verifyShowsScreen(EDIT_HABIT)
        labelEndsWithMark(R.id.nameLabel, true)
        labelEndsWithMark(R.id.targetLabel, false)
    }

    @Test
    fun shouldDropTheTargetMarkForARecordOnlyHabit() {
        launchApp()
        clickMenu(ADD)
        clickText(R.string.editor_direction_build)
        device.waitForIdle()
        clickText(R.string.measurable)
        device.waitForIdle()
        verifyShowsScreen(EDIT_HABIT)
        labelEndsWithMark(R.id.nameLabel, true)
        labelEndsWithMark(R.id.targetLabel, true)

        openFrequencySheet()
        Espresso.onView(ViewMatchers.withId(R.id.scheduleOptionRecordOnly)).perform(ViewActions.click())
        applyFrequency()
        labelEndsWithMark(R.id.targetLabel, false)
    }
}
