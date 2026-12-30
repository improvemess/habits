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
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.LIST_HABITS
import org.isoron.uhabits.acceptance.steps.CommonSteps.chooseYesOrNoHabitToBuild
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyShowsScreen
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.clickSave
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.openMore
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.ADD
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.EDIT
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.clickMenu
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.longClickText
import org.junit.Test
import org.junit.runner.RunWith

/** Notes, category, streak settings and the private mode switch sit in a collapsed "More" group of the editor (see #172). */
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
        moreStateIs(R.string.more_collapsed)
        // Private mode is not offered on the main page (#518)
        visibility(R.id.privateBlurSwitch, ViewMatchers.Visibility.GONE)

        Espresso.onView(ViewMatchers.withId(R.id.moreHeader))
            .perform(ViewActions.closeSoftKeyboard(), ViewActions.scrollTo(), ViewActions.click())
        visibility(R.id.moreContent, ViewMatchers.Visibility.VISIBLE)
        moreStateIs(R.string.more_expanded)
        Espresso.onView(ViewMatchers.withId(R.id.categoryPicker)).perform(ViewActions.scrollTo())
        Espresso.onView(ViewMatchers.withId(R.id.streakUnitPicker)).perform(ViewActions.scrollTo())
        Espresso.onView(ViewMatchers.withId(R.id.privateBlurSwitch)).perform(ViewActions.scrollTo())
            .check(ViewAssertions.matches(ViewMatchers.isDisplayed()))

        // The helper does not toggle a group that is open already
        openMore()
        visibility(R.id.moreContent, ViewMatchers.Visibility.VISIBLE)

        Espresso.onView(ViewMatchers.withId(R.id.moreHeader))
            .perform(ViewActions.scrollTo(), ViewActions.click())
        visibility(R.id.moreContent, ViewMatchers.Visibility.GONE)
    }

    @Test
    fun shouldKeepMoreCollapsedWhenEditingHabitWithNotes() {
        launchApp()
        longClickText("Track time")
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)
        openMore()
        Espresso.onView(ViewMatchers.withId(R.id.notesInput))
            .perform(ViewActions.scrollTo(), ViewActions.replaceText("Some notes"), ViewActions.closeSoftKeyboard())
        clickSave()
        verifyShowsScreen(LIST_HABITS)

        // Reopening the editor does not expand the group, although notes are set (#551)
        longClickText("Track time")
        clickMenu(EDIT)
        verifyShowsScreen(EDIT_HABIT)
        visibility(R.id.moreContent, ViewMatchers.Visibility.GONE)
        moreStateIs(R.string.more_collapsed)
    }

    private fun moreStateIs(resId: Int) {
        Espresso.onView(ViewMatchers.withId(R.id.moreHeader)).check { view, error ->
            val expected = view.context.getString(resId)
            if (view.stateDescription?.toString() != expected) {
                throw error ?: AssertionError("Expected state '$expected' but was '${view.stateDescription}'")
            }
        }
    }
}
