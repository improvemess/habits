/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3 of
 * the License, or (at your option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If
 * not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.utils

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.isoron.uhabits.core.models.PeriodUnit
import org.isoron.uhabits.core.models.ScheduleDescription
import org.isoron.uhabits.core.models.ScheduleKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Wording of counts and periods: singular for 1, "per" for one unit, "in" for several (see #525). */
@RunWith(AndroidJUnit4::class)
class ScheduleTextTest {
    private val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources

    private fun days(count: Int, periods: Int, unit: PeriodUnit, quit: Boolean = false, kind: ScheduleKind = ScheduleKind.DAYS_PER_PERIOD) =
        ScheduleDescription(kind, count, periods, unit, calendar = true, quit = quit).toText(resources)

    @Test
    fun onePeriodUsesPer() {
        assertEquals("On 3 days per calendar week", days(3, 1, PeriodUnit.WEEK))
        assertEquals("On 1 day per calendar month", days(1, 1, PeriodUnit.MONTH))
        assertEquals("Each on 1 day per calendar week", days(1, 1, PeriodUnit.WEEK, kind = ScheduleKind.TARGET_DAYS_PER_PERIOD))
    }

    @Test
    fun severalPeriodsUseIn() {
        assertEquals("On 3 days in 2 calendar weeks", days(3, 2, PeriodUnit.WEEK))
        assertEquals("On 1 day in 6 calendar months", days(1, 6, PeriodUnit.MONTH))
        assertEquals("Abstain on 2 days in 2 calendar years", days(2, 2, PeriodUnit.YEAR, quit = true))
        assertEquals("Each on 2 days in 3 calendar months", days(2, 3, PeriodUnit.MONTH, kind = ScheduleKind.TARGET_DAYS_PER_PERIOD))
    }

    @Test
    fun sumUsesPerOrIn() {
        assertEquals("In sum per calendar week", days(1, 1, PeriodUnit.WEEK, kind = ScheduleKind.SUM_PER_PERIOD))
        assertEquals("In sum in 2 calendar weeks", days(1, 2, PeriodUnit.WEEK, kind = ScheduleKind.SUM_PER_PERIOD))
    }

    @Test
    fun everyIntervalIsSingularForOne() {
        val every = { n: Int -> ScheduleDescription(ScheduleKind.EVERY_INTERVAL, 1, n, PeriodUnit.WEEK).toText(resources) }
        assertEquals("Every week", every(1))
        assertEquals("Every 3 weeks", every(3))
    }
}
