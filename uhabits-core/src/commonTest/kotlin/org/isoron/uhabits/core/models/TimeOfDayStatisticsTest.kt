package org.isoron.uhabits.core.models

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.resetFirstWeekday
import org.isoron.platform.time.setFirstWeekday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.commands.EntrySource
import org.isoron.uhabits.core.events.HabitEventFactory
import org.isoron.uhabits.core.ui.screens.habits.show.views.BarCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.OverviewCardPresenter
import org.isoron.uhabits.core.ui.views.LightTheme
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The statistics and events of a time-of-day habit never sum or shift its times (see #174). */
class TimeOfDayStatisticsTest : BaseUnitTest() {
    // Fixed "today" is Sunday, 2015-01-25; weeks start on Monday
    private fun day(d: Int) = LocalDate(2015, 1, d)

    private fun at(hour: Int, minute: Int) = (hour * 60 + minute) * 1000

    @BeforeTest
    override fun setUp() {
        super.setUp()
        setFirstWeekday(DayOfWeek.MONDAY)
    }

    @AfterTest
    fun tearDown() {
        resetFirstWeekday()
    }

    private fun habit(vararg values: Pair<Int, Int>): Habit {
        val h = modelFactory.buildHabit()
        h.type = HabitType.TIME_OF_DAY
        h.targetType = NumericalHabitType.AT_MOST
        h.targetValue = 7 * 60.0
        values.forEach { (d, v) -> h.originalEntries.add(Entry(day(d), v)) }
        h.recompute()
        return h
    }

    @Test
    fun testOverviewCountsDaysWithATime() {
        val h = habit(20 to at(6, 30), 21 to at(7, 10), 22 to at(6, 50))
        val state = OverviewCardPresenter.buildState(h, LightTheme())
        assertEquals(3L, state.totalCount)
    }

    @Test
    fun testBarsAreTheMeanTimeNotTheSum() {
        // Monday and Tuesday of the same week: 6:30 and 7:30 give 7:00, not 14:00
        val h = habit(19 to at(6, 30), 20 to at(7, 30))
        val state = BarCardPresenter.buildState(h, 1, 1, 0, LightTheme())
        assertEquals(listOf(at(7, 0)), state.entries.map { it.value })
    }

    @Test
    fun testBarsShowTheClockAfterMidnight() {
        // 00:30 is stored as 24:30 so that "at the latest" compares correctly, but it is shown as 00:30
        val h = habit(20 to timeOfDayForStorage(30, 3) * 1000)
        val state = BarCardPresenter.buildState(h, 1, 0, 0, LightTheme())
        assertEquals(listOf(at(0, 30)), state.entries.map { it.value })
    }

    @Test
    fun testEventsCarryTheClockTime() {
        val h = habit(25 to timeOfDayForStorage(30, 3) * 1000)
        val event = HabitEventFactory.entryChanged(h, day(25), EntrySource.APP)
        assertEquals(30.0, event.value)
        assertEquals(7 * 60.0, event.target)
    }

    @Test
    fun testBarsKeepOneEmptyBarWithoutAnyTime() {
        // The chart cannot draw an empty list
        val h = habit()
        val state = BarCardPresenter.buildState(h, 1, 0, 0, LightTheme())
        assertEquals(1, state.entries.size)
    }
}
