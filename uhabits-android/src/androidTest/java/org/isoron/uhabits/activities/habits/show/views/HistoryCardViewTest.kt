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
package org.isoron.uhabits.activities.habits.show.views

import android.view.LayoutInflater
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import org.isoron.platform.time.DayOfWeek.SUNDAY
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.BaseViewTest
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.CheatDayHistory
import org.isoron.uhabits.core.models.CheatDayLevel
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardPresenter
import org.isoron.uhabits.core.ui.views.LightTheme
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@MediumTest
class HistoryCardViewTest : BaseViewTest() {
    private lateinit var view: HistoryCardView
    private lateinit var habit: Habit
    val PATH = "habits/show/HistoryCard/"

    @Before
    override fun setUp() {
        super.setUp()
        habit = fixtures.createLongHabit()
        view = LayoutInflater
            .from(targetContext)
            .inflate(R.layout.show_habit, null)
            .findViewById<View>(R.id.historyCard) as HistoryCardView
        view.setState(
            HistoryCardPresenter.buildState(
                habit = habit,
                firstWeekday = SUNDAY,
                theme = LightTheme(),
                // Without cheat days, so that the reference image shows the plain calendar
                cheatDayHistory = CheatDayHistory().changedFrom(LocalDate(0), CheatDayLevel.STRICT)
            )
        )
        measureView(view, 800f, 600f)
    }

    @Test
    fun testRender() {
        assertRenders(view, PATH + "render.png")
    }

    @Test
    fun testRender_bridgedByCheatDays() {
        // Days that a cheat day bridged show the outlined check (see #180)
        view.setState(
            HistoryCardPresenter.buildState(
                habit = habit,
                firstWeekday = SUNDAY,
                theme = LightTheme()
            )
        )
        measureView(view, 800f, 600f)
        assertRenders(view, PATH + "render_bridged.png")
    }
}
