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
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.R
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.EDIT_HABIT
import org.isoron.uhabits.acceptance.steps.CommonSteps.Screen.LIST_HABITS
import org.isoron.uhabits.acceptance.steps.CommonSteps.chooseYesOrNoHabitToBuild
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDisplaysText
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyShowsScreen
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.chooseCategories
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.clickSave
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.createCategory
import org.isoron.uhabits.acceptance.steps.EditHabitSteps.typeName
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.ADD
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.clickMenu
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
        Espresso.onView(ViewMatchers.withContentDescription(R.string.add_habit_to_category))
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
}
