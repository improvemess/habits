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
package org.isoron.uhabits.acceptance.steps

import android.widget.EditText
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.assertion.ViewAssertions
import androidx.test.espresso.matcher.RootMatchers
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.uiautomator.By
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.R

object EditHabitSteps {
    fun clickSave() {
        Espresso.onView(ViewMatchers.withId(R.id.buttonSave)).perform(ViewActions.click())
    }

    fun pickFrequency() {
        Espresso.onView(ViewMatchers.withId(R.id.boolean_frequency_picker))
            .perform(ViewActions.closeSoftKeyboard(), ViewActions.scrollTo(), ViewActions.click())
        Espresso.onView(ViewMatchers.withText("SAVE")).perform(ViewActions.click())
    }

    fun pickMonthFrequency() {
        Espresso.onView(ViewMatchers.withId(R.id.boolean_frequency_picker))
            .perform(ViewActions.closeSoftKeyboard(), ViewActions.scrollTo(), ViewActions.click())
        Espresso.onView(ViewMatchers.withId(R.id.xTimesPerMonthRadioButton))
            .perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withId(R.id.xTimesPerMonthTextView))
            .perform(ViewActions.replaceText("1"))
        Espresso.onView(ViewMatchers.withText("SAVE")).perform(ViewActions.click())
    }

    fun pickDailyFrequency() {
        Espresso.onView(ViewMatchers.withId(R.id.boolean_frequency_picker))
            .perform(ViewActions.closeSoftKeyboard(), ViewActions.scrollTo(), ViewActions.click())
        Espresso.onView(ViewMatchers.withId(R.id.everyDayRadioButton))
            .perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withText("SAVE")).perform(ViewActions.click())
    }

    fun pickColor(color: Int) {
        // The editor is longer than the screen: scroll to the button first (see #227)
        Espresso.onView(ViewMatchers.withId(R.id.colorButton))
            .perform(ViewActions.scrollTo(), ViewActions.click())
        BaseUserInterfaceTest.device.findObject(By.descStartsWith(String.format("Color %d", color)))
            .click()
    }

    /** Opens the collapsed "More" group of the editor (notes, category, streak settings, see #172) unless it is open already. */
    fun openMore() {
        val open = try {
            Espresso.onView(ViewMatchers.withId(R.id.moreContent))
                .check(ViewAssertions.matches(ViewMatchers.withEffectiveVisibility(ViewMatchers.Visibility.VISIBLE)))
            true
        } catch (e: AssertionError) {
            false
        }
        if (!open) {
            Espresso.onView(ViewMatchers.withId(R.id.moreHeader))
                .perform(ViewActions.closeSoftKeyboard(), ViewActions.scrollTo(), ViewActions.click())
        }
    }

    /** Flips the "Show streak" option of the editor (see #227). */
    fun toggleShowStreak() {
        openMore()
        Espresso.onView(ViewMatchers.withId(R.id.showStreakPicker))
            .perform(ViewActions.closeSoftKeyboard(), ViewActions.scrollTo(), ViewActions.click())
    }

    /** Opens the "Cheat days" option of the editor, to pick a level of its own (see #228). */
    fun openCheatDaysPicker() {
        openMore()
        Espresso.onView(ViewMatchers.withId(R.id.cheatDaysPicker))
            .perform(ViewActions.closeSoftKeyboard(), ViewActions.scrollTo(), ViewActions.click())
    }

    fun typeName(name: String) {
        typeTextWithId(R.id.nameInput, name)
    }

    fun typeDescription(description: String) {
        openMore()
        typeTextWithId(R.id.notesInput, description)
    }

    fun setReminder() {
        Espresso.onView(ViewMatchers.withId(R.id.reminderTimePicker)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withId(R.id.done_button)).perform(ViewActions.click())
    }

    fun clickReminderDays() {
        Espresso.onView(ViewMatchers.withId(R.id.reminderDatePicker)).perform(ViewActions.click())
    }

    fun unselectAllDays() {
        Espresso.onView(ViewMatchers.withText("Saturday")).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withText("Sunday")).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withText("Monday")).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withText("Tuesday")).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withText("Wednesday")).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withText("Thursday")).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withText("Friday")).perform(ViewActions.click())
    }

    /** Opens the category multi-select, ticks existing categories and confirms (see #197). */
    fun chooseCategories(vararg names: String) {
        openMore()
        Espresso.onView(ViewMatchers.withId(R.id.categoryPicker)).perform(ViewActions.closeSoftKeyboard(), ViewActions.scrollTo(), ViewActions.click())
        for (name in names) Espresso.onView(ViewMatchers.withText(name)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withText(android.R.string.ok)).perform(ViewActions.click())
    }

    /** Creates a category inline with "New category" and keeps it chosen. */
    fun createCategory(name: String) {
        openMore()
        Espresso.onView(ViewMatchers.withId(R.id.categoryPicker)).perform(ViewActions.closeSoftKeyboard(), ViewActions.scrollTo(), ViewActions.click())
        Espresso.onView(ViewMatchers.withText(R.string.category_new)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.isAssignableFrom(EditText::class.java))
            .inRoot(RootMatchers.isDialog())
            .perform(ViewActions.typeText(name), ViewActions.closeSoftKeyboard())
        // Back in the multi-select with the new category chosen
        Espresso.onView(ViewMatchers.withText(android.R.string.ok)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withText(android.R.string.ok)).perform(ViewActions.click())
    }

    private fun typeTextWithId(id: Int, name: String) {
        Espresso.onView(ViewMatchers.withId(id)).perform(
            ViewActions.scrollTo(),
            ViewActions.clearText(),
            ViewActions.typeText(name),
            ViewActions.closeSoftKeyboard()
        )
    }
}
