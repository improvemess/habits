package org.isoron.uhabits.core.models

import org.isoron.platform.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScheduleChoiceTest {
    private fun roundTrip(choice: ScheduleChoice, numerical: Boolean, quit: Boolean = false): ScheduleChoice {
        val fields = choice.toFields()
        val description = ScheduleDescription.of(
            frequency = fields.frequency,
            calendarPeriod = fields.calendarPeriod,
            countDays = fields.countDays,
            intervalMode = fields.intervalMode,
            hasFixedWeekdays = fields.fixedWeekdays != 0,
            isNumerical = numerical,
            recordOnly = fields.recordOnly,
            isNegative = quit
        )
        return ScheduleChoice.of(description, fields.fixedWeekdays)
    }

    @Test
    fun testEveryKindOffersOnlyOptionsThatMakeSense() {
        assertEquals(
            listOf(ScheduleOption.DAILY, ScheduleOption.DAYS_PER_PERIOD, ScheduleOption.EVERY_INTERVAL, ScheduleOption.WEEKDAYS),
            ScheduleOptions.allowed(HabitType.YES_NO, quit = false)
        )
        assertEquals(
            listOf(ScheduleOption.DAILY),
            ScheduleOptions.allowed(HabitType.YES_NO, quit = true)
        )
        assertFalse(ScheduleOptions.supportsWeekdaySelection(quit = true))
        assertTrue(ScheduleOptions.supportsWeekdaySelection(quit = false))
        assertEquals(
            listOf(
                ScheduleOption.SUM_PER_PERIOD,
                ScheduleOption.TARGET_DAYS_PER_PERIOD,
                ScheduleOption.EVERY_INTERVAL,
                ScheduleOption.WEEKDAYS,
                ScheduleOption.RECORD_ONLY
            ),
            ScheduleOptions.allowed(HabitType.NUMERICAL, quit = false)
        )
        assertEquals(
            listOf(ScheduleOption.SUM_PER_PERIOD, ScheduleOption.TARGET_DAYS_PER_PERIOD, ScheduleOption.WEEKDAYS),
            ScheduleOptions.allowed(HabitType.NUMERICAL, quit = true)
        )
        assertEquals(
            listOf(ScheduleOption.DAILY, ScheduleOption.DAYS_PER_PERIOD, ScheduleOption.WEEKDAYS),
            ScheduleOptions.allowed(HabitType.TIME_OF_DAY, quit = false)
        )
    }

    @Test
    fun testHabitsToQuitNeverGetAnIntervalOrRecordOnly() {
        for (type in HabitType.entries) {
            val options = ScheduleOptions.allowed(type, quit = true)
            assertFalse(ScheduleOption.EVERY_INTERVAL in options)
            assertFalse(ScheduleOption.RECORD_ONLY in options)
        }
    }

    @Test
    fun testTimeOfDayHasNoSumAndNoInterval() {
        val options = ScheduleOptions.allowed(HabitType.TIME_OF_DAY, quit = false)
        assertFalse(ScheduleOption.SUM_PER_PERIOD in options)
        assertFalse(ScheduleOption.EVERY_INTERVAL in options)
    }

    @Test
    fun testDefaultIsAllowed() {
        for (type in HabitType.entries) {
            for (quit in listOf(false, true)) {
                if (type == HabitType.TIME_OF_DAY && quit) continue
                assertTrue(ScheduleOptions.default(type, quit).isAllowedFor(type, quit), "$type quit=$quit")
            }
        }
    }

    @Test
    fun testWeeklyPlanOnlyForMeasurableAndTimeOfDay() {
        assertFalse(ScheduleOptions.supportsWeeklyPlan(HabitType.YES_NO))
        assertTrue(ScheduleOptions.supportsWeeklyPlan(HabitType.NUMERICAL))
        assertTrue(ScheduleOptions.supportsWeeklyPlan(HabitType.TIME_OF_DAY))
    }

    @Test
    fun testDailyIsTheDefaultFrequency() {
        val fields = ScheduleChoice(ScheduleOption.DAILY).toFields()
        assertEquals(Frequency.DAILY, fields.frequency)
        assertEquals(IntervalMode.NONE, fields.intervalMode)
        assertEquals(0, fields.fixedWeekdays)
        assertFalse(fields.recordOnly)
    }

    @Test
    fun testDaysPerPeriodStoreNumeratorAndDenominator() {
        val weekly = ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 3, unit = PeriodUnit.WEEK, calendar = true).toFields()
        assertEquals(Frequency(3, 7), weekly.frequency)
        assertTrue(weekly.calendarPeriod)
        assertFalse(weekly.countDays)

        val fortnight = ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 5, periodCount = 2, unit = PeriodUnit.WEEK).toFields()
        assertEquals(Frequency(5, 14, PeriodUnit.WEEK), fortnight.frequency)
        assertFalse(fortnight.calendarPeriod)

        val months = ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 6, periodCount = 2, unit = PeriodUnit.MONTH, calendar = true).toFields()
        assertEquals(Frequency(6, 60, PeriodUnit.MONTH), months.frequency)
    }

    @Test
    fun testTargetDaysCountDays() {
        val fields = ScheduleChoice(ScheduleOption.TARGET_DAYS_PER_PERIOD, count = 3, unit = PeriodUnit.WEEK).toFields()
        assertEquals(Frequency(3, 7), fields.frequency)
        assertTrue(fields.countDays)
    }

    @Test
    fun testSumPerPeriodHasOneRepetition() {
        val fields = ScheduleChoice(ScheduleOption.SUM_PER_PERIOD, count = 4, periodCount = 2, unit = PeriodUnit.WEEK, calendar = true).toFields()
        assertEquals(Frequency(1, 14, PeriodUnit.WEEK), fields.frequency)
        assertTrue(fields.calendarPeriod)
        assertFalse(fields.countDays)
    }

    @Test
    fun testIntervalModeFollowsTheSwitch() {
        val fixed = ScheduleChoice(ScheduleOption.EVERY_INTERVAL, periodCount = 3).toFields()
        assertEquals(Frequency(1, 3), fixed.frequency)
        assertEquals(IntervalMode.FIXED, fixed.intervalMode)

        val fromLast = ScheduleChoice(ScheduleOption.EVERY_INTERVAL, periodCount = 2, unit = PeriodUnit.WEEK, fromLast = true).toFields()
        assertEquals(Frequency(1, 14, PeriodUnit.WEEK), fromLast.frequency)
        assertEquals(IntervalMode.FROM_LAST, fromLast.intervalMode)
        assertFalse(fromLast.calendarPeriod)
    }

    @Test
    fun testNonsenseValuesAreCorrected() {
        // Fewer days than the period has, at least one
        assertEquals(Frequency(6, 7), ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 9, unit = PeriodUnit.WEEK).toFields().frequency)
        assertEquals(Frequency(1, 7), ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 0, unit = PeriodUnit.WEEK).toFields().frequency)
        // A period of one day is every day, and days have no calendar mode
        assertEquals(Frequency.DAILY, ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 3, periodCount = 1).toFields().frequency)
        assertFalse(ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 2, periodCount = 5, calendar = true).toFields().calendarPeriod)
        assertEquals(Frequency.DAILY, ScheduleChoice(ScheduleOption.EVERY_INTERVAL, periodCount = 1).toFields().frequency)
        assertEquals(IntervalMode.NONE, ScheduleChoice(ScheduleOption.EVERY_INTERVAL, periodCount = 1, fromLast = true).toFields().intervalMode)
        assertEquals(Frequency.DAILY, ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 2, periodCount = 0).toFields().frequency)
        // Weekdays without a weekday are every day
        assertEquals(0, ScheduleChoice(ScheduleOption.WEEKDAYS).toFields().fixedWeekdays)
    }

    @Test
    fun testWeekdaysAndRecordOnly() {
        val weekdays = ScheduleChoice(ScheduleOption.WEEKDAYS, weekdays = 0b0101010).toFields()
        assertEquals(0b0101010, weekdays.fixedWeekdays)
        assertEquals(Frequency.DAILY, weekdays.frequency)

        assertTrue(ScheduleChoice(ScheduleOption.RECORD_ONLY).toFields().recordOnly)
    }

    @Test
    fun testEveryChoiceSurvivesTheStoredForm() {
        val yesNo = listOf(
            ScheduleChoice(ScheduleOption.DAILY),
            ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 3, unit = PeriodUnit.WEEK, calendar = true),
            ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 3, unit = PeriodUnit.WEEK),
            ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 5, periodCount = 2, unit = PeriodUnit.WEEK, calendar = true),
            ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 2, periodCount = 14),
            ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 6, periodCount = 2, unit = PeriodUnit.MONTH, calendar = true),
            ScheduleChoice(ScheduleOption.DAYS_PER_PERIOD, count = 30, unit = PeriodUnit.YEAR),
            ScheduleChoice(ScheduleOption.EVERY_INTERVAL, periodCount = 3),
            ScheduleChoice(ScheduleOption.EVERY_INTERVAL, periodCount = 2, unit = PeriodUnit.WEEK, fromLast = true),
            ScheduleChoice(ScheduleOption.EVERY_INTERVAL, periodCount = 1, unit = PeriodUnit.MONTH),
            ScheduleChoice(ScheduleOption.EVERY_INTERVAL, periodCount = 2, unit = PeriodUnit.YEAR, fromLast = true),
            ScheduleChoice(ScheduleOption.WEEKDAYS, weekdays = 0b0101010)
        )
        for (choice in yesNo) assertEquals(choice, roundTrip(choice, numerical = false), choice.toString())

        val measurable = listOf(
            ScheduleChoice(ScheduleOption.SUM_PER_PERIOD),
            ScheduleChoice(ScheduleOption.SUM_PER_PERIOD, unit = PeriodUnit.WEEK, calendar = true),
            ScheduleChoice(ScheduleOption.SUM_PER_PERIOD, periodCount = 2, unit = PeriodUnit.WEEK),
            ScheduleChoice(ScheduleOption.TARGET_DAYS_PER_PERIOD, count = 3, unit = PeriodUnit.WEEK),
            ScheduleChoice(ScheduleOption.TARGET_DAYS_PER_PERIOD, count = 10, unit = PeriodUnit.MONTH, calendar = true),
            ScheduleChoice(ScheduleOption.EVERY_INTERVAL, periodCount = 3, fromLast = true),
            ScheduleChoice(ScheduleOption.WEEKDAYS, weekdays = 0b1000001),
            ScheduleChoice(ScheduleOption.RECORD_ONLY)
        )
        for (choice in measurable) assertEquals(choice, roundTrip(choice, numerical = true), choice.toString())
    }

    @Test
    fun testAHabitGivesItsChoiceBack() {
        val habit = Habit(
            frequency = Frequency(1, 14, PeriodUnit.WEEK),
            intervalMode = IntervalMode.FROM_LAST,
            computedEntries = EntryList(),
            originalEntries = EntryList(),
            scores = ScoreList(),
            streaks = StreakList()
        )
        assertEquals(
            ScheduleChoice(ScheduleOption.EVERY_INTERVAL, periodCount = 2, unit = PeriodUnit.WEEK, fromLast = true),
            ScheduleChoice.of(habit)
        )
    }

    @Test
    fun testAWeeklyPlanIsTheWeekdaysOptionWithoutFixedWeekdays() {
        val plan = ScheduleChoice(ScheduleOption.WEEKDAYS, weekdays = 0b0000110, plan = true)
        // The plan carries the weekdays, so the stored form has no fixed weekdays
        assertEquals(0, plan.toFields().fixedWeekdays)
        assertEquals(0b0000110, ScheduleChoice(ScheduleOption.WEEKDAYS, weekdays = 0b0000110).toFields().fixedWeekdays)

        val habit = Habit(
            weeklyPlan = WeeklyPlan().changedFrom(LocalDate(0), listOf(null, 5.0, 5.0, null, null, null, null)),
            computedEntries = EntryList(),
            originalEntries = EntryList(),
            scores = ScoreList(),
            streaks = StreakList()
        )
        assertEquals(ScheduleChoice(ScheduleOption.WEEKDAYS, plan = true), ScheduleChoice.of(habit))
    }
}
