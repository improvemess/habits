package org.isoron.uhabits.acceptance.steps

import android.view.View
import android.widget.NumberPicker
import androidx.test.espresso.Espresso
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.matcher.RootMatchers
import androidx.test.espresso.matcher.ViewMatchers
import org.hamcrest.Matcher
import org.isoron.uhabits.R

/** Drives the duration picker dialog (see #298). */
object DurationPickerSteps {
    /** Sets both wheels of the open picker and confirms it. */
    fun pickDuration(hours: Int, minutes: Int) {
        setWheel(R.string.duration_hours_hint, hours)
        setWheel(R.string.duration_minutes_hint, minutes)
        Espresso.onView(ViewMatchers.withId(android.R.id.button1))
            .inRoot(RootMatchers.isDialog())
            .perform(ViewActions.click())
    }

    private fun setWheel(description: Int, value: Int) {
        Espresso.onView(ViewMatchers.withContentDescription(description))
            .inRoot(RootMatchers.isDialog())
            .perform(setValue(value))
    }

    private fun setValue(value: Int) = object : ViewAction {
        override fun getConstraints(): Matcher<View> = ViewMatchers.isAssignableFrom(NumberPicker::class.java)

        override fun getDescription() = "set the number picker to $value"

        override fun perform(uiController: UiController, view: View) {
            (view as NumberPicker).value = value
        }
    }
}
