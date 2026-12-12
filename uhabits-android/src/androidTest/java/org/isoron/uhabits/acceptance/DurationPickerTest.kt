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
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.LIST_HABITS
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyShowsScreen
import org.isoron.uhabits.acceptance.steps.DurationPickerSteps.pickDuration
import org.isoron.uhabits.activities.habits.list.views.HabitCardView
import org.isoron.uhabits.activities.habits.list.views.NumberButtonView
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.UnitKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The number dialog of a duration habit picks the value with a duration picker (see #298). */
@RunWith(AndroidJUnit4::class)
@LargeTest
class DurationPickerTest : BaseUserInterfaceTest() {

    private val component
        get() = (ApplicationProvider.getApplicationContext<Context>() as HabitsApplication).component

    @Test
    fun shouldPickADurationInTheNumberDialog() {
        val habit = component.modelFactory.buildHabit().apply {
            name = "Reading"
            type = HabitType.NUMERICAL
            unitKind = UnitKind.DURATION
            targetValue = 90.0
        }
        component.habitList.add(habit)
        launchApp()
        verifyShowsScreen(LIST_HABITS)

        Espresso.onView(todayButtonOf("Reading")).perform(ViewActions.longClick())
        // A day without an entry reads 0:00 in the dialog
        Espresso.onView(ViewMatchers.withId(R.id.timeValueBtn))
            .check(ViewAssertions.matches(ViewMatchers.withText("0:00")))
            .perform(ViewActions.click())
        pickDuration(1, 30)
        Espresso.onView(ViewMatchers.withId(R.id.timeValueBtn))
            .check(ViewAssertions.matches(ViewMatchers.withText("1:30")))
        Espresso.onView(ViewMatchers.withId(R.id.saveBtn)).perform(ViewActions.click())
        waitForTodayValue(habit, 90_000)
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

    private fun waitForTodayValue(habit: Habit, expected: Int) {
        val deadline = System.currentTimeMillis() + 5_000
        while (habit.computedEntries.get(getToday()).value != expected && System.currentTimeMillis() < deadline) {
            Thread.sleep(100)
        }
        assertEquals(expected, habit.computedEntries.get(getToday()).value)
    }
}
