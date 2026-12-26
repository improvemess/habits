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
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.MenuItem.FEEDBACK
import org.isoron.uhabits.acceptance.steps.ListHabitsSteps.clickMenu
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@LargeTest
class FeedbackTest : BaseUserInterfaceTest() {
    @Test
    fun shouldShowLinkAndOnlyAddDeviceInfoWithConsent() {
        launchApp()
        clickMenu(FEEDBACK)
        Espresso.onView(ViewMatchers.withId(R.id.feedbackPreview))
            .check(ViewAssertions.matches(ViewMatchers.withText(org.hamcrest.CoreMatchers.startsWith("https://github.com/improvemess/habits/issues/new"))))
        Espresso.onView(ViewMatchers.withId(R.id.feedbackDeviceInfo))
            .check(ViewAssertions.matches(org.hamcrest.CoreMatchers.not(ViewMatchers.isChecked())))
        Espresso.onView(ViewMatchers.withId(R.id.feedbackText))
            .perform(ViewActions.replaceText("Hello"), ViewActions.closeSoftKeyboard())
        Espresso.onView(ViewMatchers.withId(R.id.feedbackPreview))
            .check(ViewAssertions.matches(ViewMatchers.withText(org.hamcrest.CoreMatchers.containsString("Hello"))))
        Espresso.onView(ViewMatchers.withId(R.id.feedbackPreview))
            .check(ViewAssertions.matches(org.hamcrest.CoreMatchers.not(ViewMatchers.withText(org.hamcrest.CoreMatchers.containsString("Android")))))
    }
}
