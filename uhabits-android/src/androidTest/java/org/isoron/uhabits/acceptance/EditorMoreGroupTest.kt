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
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyShowsScreen
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.openMore
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.ADD
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.clickMenu
import org.junit.Test
import org.junit.runner.RunWith

/** Notes, category and streak settings sit in a collapsed "More" group of the editor (see #172). */
@RunWith(AndroidJUnit4::class)
@LargeTest
class EditorMoreGroupTest : BaseUserInterfaceTest() {
    private fun visibility(id: Int, visibility: ViewMatchers.Visibility) {
        Espresso.onView(ViewMatchers.withId(id))
            .check(ViewAssertions.matches(ViewMatchers.withEffectiveVisibility(visibility)))
    }

    @Test
    fun shouldKeepMoreCollapsedUntilOpened() {
        launchApp()
        clickMenu(ADD)
        chooseYesOrNoHabitToBuild()
        verifyShowsScreen(EDIT_HABIT)

        visibility(R.id.moreContent, ViewMatchers.Visibility.GONE)

        Espresso.onView(ViewMatchers.withId(R.id.moreHeader))
            .perform(ViewActions.closeSoftKeyboard(), ViewActions.scrollTo(), ViewActions.click())
        visibility(R.id.moreContent, ViewMatchers.Visibility.VISIBLE)
        Espresso.onView(ViewMatchers.withId(R.id.notesInput)).perform(ViewActions.scrollTo())
        Espresso.onView(ViewMatchers.withId(R.id.categoryPicker)).perform(ViewActions.scrollTo())
        Espresso.onView(ViewMatchers.withId(R.id.streakUnitPicker)).perform(ViewActions.scrollTo())

        // The helper does not toggle a group that is open already
        openMore()
        visibility(R.id.moreContent, ViewMatchers.Visibility.VISIBLE)

        Espresso.onView(ViewMatchers.withId(R.id.moreHeader))
            .perform(ViewActions.scrollTo(), ViewActions.click())
        visibility(R.id.moreContent, ViewMatchers.Visibility.GONE)
    }
}
