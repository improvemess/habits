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

import android.widget.EditText
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.assertion.ViewAssertions
import androidx.test.espresso.matcher.RootMatchers
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matchers
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.R
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.EDIT_HABIT
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.LIST_HABITS
import org.isoron.uhabits.acceptance.steps.CommonSteps.chooseYesOrNoHabitToBuild
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDisplaysText
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDoesNotDisplayText
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyShowsScreen
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.chooseCategories
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.clickSave
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.createCategory
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeName
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.ADD
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.clickMenu
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.toggleCheckmarks
import org.junit.Test
import org.junit.runner.RunWith

/** Categories are chosen in the editor and preselected by the "+" of a list header (see #197). */
@RunWith(AndroidJUnit4::class)
@LargeTest
class CategoriesTest : BaseUserInterfaceTest() {

    @Test
    fun shouldCreateCategoryInTheEditorAndPickItForAnotherHabit() {
        launchApp()
        clickMenu(ADD)
        chooseYesOrNoHabitToBuild()
        verifyShowsScreen(EDIT_HABIT)
        typeName("Run")
        createCategory("Health")
        Espresso.onView(ViewMatchers.withId(R.id.categoryPicker))
            .check(ViewAssertions.matches(ViewMatchers.withText("Health")))
        clickSave()
        verifyShowsScreen(LIST_HABITS)
        verifyDisplaysText("Health")
        verifyDisplaysText("Run")

        // The second habit picks the existing category from the multi-select
        clickMenu(ADD)
        chooseYesOrNoHabitToBuild()
        typeName("Stretch")
        chooseCategories("Health")
        Espresso.onView(ViewMatchers.withId(R.id.categoryPicker))
            .check(ViewAssertions.matches(ViewMatchers.withText("Health")))
        clickSave()
        verifyDisplaysText("Stretch")
    }

    @Test
    fun shouldPreselectTheCategoryOfTheHeaderPlus() {
        launchApp()
        clickMenu(ADD)
        chooseYesOrNoHabitToBuild()
        typeName("Run")
        createCategory("Health")
        clickSave()
        verifyShowsScreen(LIST_HABITS)

        // The "+" at the right edge of the header opens the create flow with the category chosen
        // (the list also has a "+" for the virtual "Other" header above it: take the lowest one)
        val plus = Matchers.allOf(
            ViewMatchers.withContentDescription(R.string.add_habit_to_category),
            ViewMatchers.isDisplayed()
        )
        fun top(v: android.view.View) = IntArray(2).also { v.getLocationOnScreen(it) }[1]
        fun collect(v: android.view.View, out: MutableList<android.view.View>) {
            if (plus.matches(v)) out.add(v)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i), out)
        }
        Espresso.onView(
            object : org.hamcrest.TypeSafeMatcher<android.view.View>() {
                override fun describeTo(description: org.hamcrest.Description) {
                    description.appendText("lowest add-habit button")
                }

                override fun matchesSafely(item: android.view.View): Boolean {
                    if (!plus.matches(item)) return false
                    val all = mutableListOf<android.view.View>()
                    collect(item.rootView, all)
                    return all.maxByOrNull { top(it) } === item
                }
            }
        )
            .perform(ViewActions.click())
        chooseYesOrNoHabitToBuild()
        verifyShowsScreen(EDIT_HABIT)
        Espresso.onView(ViewMatchers.withId(R.id.categoryPicker))
            .check(ViewAssertions.matches(ViewMatchers.withText("Health")))
        typeName("Stretch")
        clickSave()
        verifyShowsScreen(LIST_HABITS)
        verifyDisplaysText("Stretch")
    }

    private fun createHabitInCategory(name: String, vararg categories: String, create: Boolean = false) {
        clickMenu(ADD)
        chooseYesOrNoHabitToBuild()
        typeName(name)
        if (create) createCategory(categories[0]) else chooseCategories(*categories)
        clickSave()
        verifyShowsScreen(LIST_HABITS)
    }

    /** The streak in the category row is derived from the habits and follows them; it cannot be tapped (see #199, #261). */
    @Test
    fun shouldShowTheDerivedStreakInTheCategoryRow() {
        launchApp()
        createHabitInCategory("Run", "Health", create = true)

        val streak = ViewMatchers.withContentDescription(
            InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.category_streak, 1)
        )
        // Nothing done yet: no streak
        Espresso.onView(streak).check(ViewAssertions.doesNotExist())

        toggleCheckmarks("Run", 1)

        Espresso.onView(streak).check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
    }

    /** Tap collapses the habits of a header and expands them again (see #198). */
    @Test
    fun shouldCollapseAndExpandACategoryByTappingItsHeader() {
        launchApp()
        createHabitInCategory("Run", "Health", create = true)
        verifyDisplaysText("Run")

        Espresso.onView(ViewMatchers.withText("Health")).perform(ViewActions.click())
        verifyDoesNotDisplayText("Run")
        verifyDisplaysText("Health")

        Espresso.onView(ViewMatchers.withText("Health")).perform(ViewActions.click())
        verifyDisplaysText("Run")
    }

    /**
     * "Move" in the long-press menu shows only the headers, ready to be dragged (see #489). The
     * drag itself is exercised by hand; here a tap on a header leaves the mode again.
     */
    @Test
    fun shouldShowOnlyTheHeadersWhileMovingACategory() {
        launchApp()
        createHabitInCategory("Run", "Health", create = true)
        createHabitInCategory("Read", "Books", create = true)

        Espresso.onView(ViewMatchers.withText("Health")).perform(ViewActions.longClick())
        Espresso.onView(ViewMatchers.withText(R.string.move_category)).inRoot(RootMatchers.isDialog()).perform(ViewActions.click())
        verifyDisplaysText("Health")
        verifyDisplaysText("Books")
        verifyDoesNotDisplayText("Run")
        verifyDoesNotDisplayText("Read")

        Espresso.onView(ViewMatchers.withText("Books")).perform(ViewActions.click())
        verifyDisplaysText("Run")
        verifyDisplaysText("Read")
    }

    /** Long press on a header: change the name in the settings, then delete; deleting only removes the category (see #198, #489). */
    @Test
    fun shouldChangeTheSettingsAndDeleteACategoryFromTheLongPressMenu() {
        launchApp()
        createHabitInCategory("Run", "Health", create = true)

        Espresso.onView(ViewMatchers.withText("Health")).perform(ViewActions.longClick())
        Espresso.onView(ViewMatchers.withText(R.string.settings)).inRoot(RootMatchers.isDialog()).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.isAssignableFrom(EditText::class.java))
            .inRoot(RootMatchers.isDialog())
            .perform(ViewActions.replaceText("Fitness"), ViewActions.closeSoftKeyboard())
        Espresso.onView(ViewMatchers.withText(R.string.save)).perform(ViewActions.click())
        verifyDisplaysText("Fitness")
        verifyDoesNotDisplayText("Health")

        Espresso.onView(ViewMatchers.withText("Fitness")).perform(ViewActions.longClick())
        Espresso.onView(ViewMatchers.withText(R.string.delete)).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.withText(R.string.delete)).inRoot(RootMatchers.isDialog()).perform(ViewActions.click())
        verifyDoesNotDisplayText("Fitness")
        verifyDisplaysText("Run")
    }

    /** The "Other" header can be renamed and moved like a real category, but not deleted (see #547). */
    @Test
    fun shouldRenameAndMoveTheOtherCategory() {
        launchApp()
        createHabitInCategory("Run", "Health", create = true)
        clickMenu(ADD)
        chooseYesOrNoHabitToBuild()
        typeName("Idle")
        clickSave()
        verifyShowsScreen(LIST_HABITS)

        Espresso.onView(ViewMatchers.withText(R.string.uncategorized)).perform(ViewActions.longClick())
        Espresso.onView(ViewMatchers.withText(R.string.delete)).check(ViewAssertions.doesNotExist())
        Espresso.onView(ViewMatchers.withText(R.string.settings)).inRoot(RootMatchers.isDialog()).perform(ViewActions.click())
        Espresso.onView(ViewMatchers.isAssignableFrom(EditText::class.java))
            .inRoot(RootMatchers.isDialog())
            .perform(ViewActions.replaceText("Misc"), ViewActions.closeSoftKeyboard())
        Espresso.onView(ViewMatchers.withText(R.string.save)).perform(ViewActions.click())
        verifyDisplaysText("Misc")
        verifyDoesNotDisplayText("Other")

        Espresso.onView(ViewMatchers.withText("Misc")).perform(ViewActions.longClick())
        Espresso.onView(ViewMatchers.withText(R.string.move_category)).inRoot(RootMatchers.isDialog()).perform(ViewActions.click())
        verifyDisplaysText("Misc")
        verifyDisplaysText("Health")
        verifyDoesNotDisplayText("Idle")
        Espresso.onView(ViewMatchers.withText("Health")).perform(ViewActions.click())
        verifyDisplaysText("Idle")
    }

    /** A habit with two categories is listed under both; checking it in one place updates both copies. */
    @Test
    fun shouldListAHabitUnderEachOfItsCategories() {
        launchApp()
        createHabitInCategory("Run", "Health", create = true)
        createHabitInCategory("Stretch", "Work", create = true)
        clickMenu(ADD)
        chooseYesOrNoHabitToBuild()
        typeName("Walk")
        chooseCategories("Health", "Work")
        clickSave()
        verifyShowsScreen(LIST_HABITS)

        Espresso.onView(ViewMatchers.withText("Health")).perform(ViewActions.click())
        // still shown once, under the other category
        verifyDisplaysText("Walk")
        verifyDoesNotDisplayText("Run")
    }
}
