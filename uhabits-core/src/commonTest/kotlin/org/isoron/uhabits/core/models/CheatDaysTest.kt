package org.isoron.uhabits.core.models

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.ui.screens.habits.list.ListHabitsPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.CheatDaysCardPresenter
import org.isoron.uhabits.core.ui.screens.habits.show.views.HistoryCardPresenter
import org.isoron.uhabits.core.ui.views.HistoryChart
import org.isoron.uhabits.core.ui.views.LightTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Cheat days (see #20). */
class CheatDaysTest : BaseUnitTest() {
    /** "xx.x" pattern: x = done (counts), . = missed. */
    private fun units(pattern: String, from: Int = 0): List<UnitOutcome> =
        pattern.mapIndexed { i, c -> UnitOutcome(LocalDate(from + i), c == 'x', c == 'x') }

    private fun eval(pattern: String, level: CheatDayLevel, unit: StreakUnit = StreakUnit.DAYS) =
        CheatDayEvaluator.evaluate(units(pattern), unit) { level }

    @Test
    fun testStrictBreaksOnFirstMiss() {
        val r = eval("xxx.", CheatDayLevel.STRICT)
        assertFalse(r.alive)
        assertEquals(0, r.count)
        // Strict has no cheatDays, so there is nothing to warn about
        assertFalse(eval("xxx", CheatDayLevel.STRICT).atRisk)
    }

    @Test
    fun testStartCheatDayBridgesOneMiss() {
        val r = eval("x.", CheatDayLevel.BALANCED)
        assertTrue(r.alive)
        assertTrue(r.used)
        assertEquals(1, r.count) // a cheat day keeps the number
        assertEquals(0, r.cheatDays)
        assertTrue(r.atRisk)
    }

    @Test
    fun testCheatDaysCanBeUsedInARow() {
        assertTrue(eval("x..", CheatDayLevel.RELAXED).alive) // 2 start cheatDays
        val r = eval("x...", CheatDayLevel.RELAXED)
        assertFalse(r.alive)
        assertEquals(0, r.count)
        // Balanced has only one at the start
        assertFalse(eval("x..", CheatDayLevel.BALANCED).alive)
    }

    @Test
    fun testDoneUnitClearsFrozenState() {
        val r = eval("x.x", CheatDayLevel.BALANCED)
        assertTrue(r.alive)
        assertFalse(r.used)
        assertEquals(2, r.count)
    }

    @Test
    fun testCheatDaysAreEarnedByDoneUnitsUpToTheCap() {
        // Balanced, days: 1 at the start, +1 after 14 done days, cap 2
        assertEquals(1, eval("x".repeat(13), CheatDayLevel.BALANCED).cheatDays)
        assertEquals(2, eval("x".repeat(14), CheatDayLevel.BALANCED).cheatDays)
        assertEquals(2, eval("x".repeat(60), CheatDayLevel.BALANCED).cheatDays)
        // Relaxed: 2 at the start, +1 after 7, cap 3
        assertEquals(3, eval("x".repeat(7), CheatDayLevel.RELAXED).cheatDays)
        assertEquals(3, eval("x".repeat(30), CheatDayLevel.RELAXED).cheatDays)
    }

    @Test
    fun testEarningDependsOnTheUnit() {
        assertEquals(2, eval("xxxx", CheatDayLevel.BALANCED, StreakUnit.WEEKS).cheatDays)
        assertEquals(1, eval("xxx", CheatDayLevel.BALANCED, StreakUnit.WEEKS).cheatDays)
        assertEquals(2, eval("xxx", CheatDayLevel.BALANCED, StreakUnit.MONTHS).cheatDays)
        assertEquals(3, eval("xx", CheatDayLevel.RELAXED, StreakUnit.MONTHS).cheatDays)
    }

    @Test
    fun testUntilNextCountsDownToTheNextCheatDay() {
        assertEquals(14, eval("x", CheatDayLevel.BALANCED).untilNext?.plus(1))
        assertEquals(9, eval("xxxxx", CheatDayLevel.BALANCED).untilNext)
        // At the cap nothing more can be earned, and a level without cheat days never earns
        assertEquals(null, eval("x".repeat(30), CheatDayLevel.BALANCED).untilNext)
        assertEquals(null, eval("xxx", CheatDayLevel.STRICT).untilNext)
    }

    @Test
    fun testProgressIsKeptWhenACheatDayIsUsed() {
        // 13 done, a miss (uses the start cheat day), the 14th done day earns one again
        val r = eval("x".repeat(13) + "." + "x", CheatDayLevel.BALANCED)
        assertTrue(r.alive)
        assertEquals(1, r.cheatDays)
        assertEquals(14, r.count)
    }

    @Test
    fun testNewStreakStartsWithStartCheatDaysAfterBreak() {
        val r = eval("xx..x.", CheatDayLevel.BALANCED)
        // x x (used) . breaks; new streak x gets a start cheat day for the last miss
        assertTrue(r.alive)
        assertTrue(r.used)
        assertEquals(1, r.count)
    }

    @Test
    fun testAutoDaysKeepTheStreakWithoutCounting() {
        val list = listOf(
            UnitOutcome(LocalDate(0), true, true),
            UnitOutcome(LocalDate(1), true, false),
            UnitOutcome(LocalDate(2), true, true)
        )
        assertEquals(2, CheatDayEvaluator.evaluate(list, StreakUnit.DAYS) { CheatDayLevel.STRICT }.count)
    }

    @Test
    fun testLevelChangeNeverGrantsCheatDays() {
        // Strict until day 6, balanced from day 7: the stock starts at zero, the miss breaks the streak
        val list = units("xxxxxxx", 0) + units(".", 7)
        val r = CheatDayEvaluator.evaluate(list, StreakUnit.DAYS) {
            if (it.daysSince2000 < 7) CheatDayLevel.STRICT else CheatDayLevel.BALANCED
        }
        assertFalse(r.alive)
    }

    @Test
    fun testLooseningNeverRevivesABrokenStreak() {
        val r = CheatDayEvaluator.evaluate(units("xxx.xx", 0), StreakUnit.DAYS) {
            if (it.daysSince2000 < 4) CheatDayLevel.STRICT else CheatDayLevel.BALANCED
        }
        assertEquals(2, r.count)
    }

    @Test
    fun testTighteningDoesNotBreakTheRunningStreak() {
        val r = CheatDayEvaluator.evaluate(units("xx.x", 0) + units("xx", 4), StreakUnit.DAYS) {
            if (it.daysSince2000 < 4) CheatDayLevel.BALANCED else CheatDayLevel.STRICT
        }
        assertTrue(r.alive)
        assertEquals(5, r.count)
    }

    @Test
    fun testHistoryNeverAppliesToThePast() {
        val h = CheatDayHistory().changedFrom(LocalDate(100), CheatDayLevel.RELAXED)
        assertEquals(CheatDayLevel.DEFAULT, h.levelOn(LocalDate(99)))
        assertEquals(CheatDayLevel.RELAXED, h.levelOn(LocalDate(100)))
        val back = h.changedFrom(LocalDate(200), CheatDayLevel.STRICT)
        assertEquals(CheatDayLevel.RELAXED, back.levelOn(LocalDate(150)))
        assertEquals(CheatDayLevel.STRICT, back.levelOn(LocalDate(200)))
        assertEquals(CheatDayLevel.STRICT, back.current)
        assertEquals(back, CheatDayHistory.decode(back.encode()))
        assertEquals("100:2,200:0", back.encode())
        // Choosing the level that already applies adds nothing
        assertEquals(back, back.changedFrom(LocalDate(300), CheatDayLevel.STRICT))
    }

    @Test
    fun testCardShowsStreakAndCheatDaysThroughUsedMiss() {
        val habit = fixtures.createEmptyHabit()
        val today = getToday()
        for (i in 0..9) if (i != 3) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        val state = ListHabitsPresenter.cardState(habit, 1, 5)
        assertEquals(9, state.streak)
        assertTrue(state.streakDoneToday)
        val card = CheatDaysCardPresenter.buildState(habit, CheatDayHistory(), DayOfWeek.MONDAY, LightTheme())
        assertTrue(card.visible)
        assertEquals(0, card.cheatDays)
        assertEquals(2, card.cap)
        assertTrue(card.atRisk)
        assertEquals(5, card.untilNext) // 14 done days earn the next one, 9 are done
        // Without cheat days the same miss breaks the streak
        val strict = CheatDayHistory().changedFrom(today.minus(30), CheatDayLevel.STRICT)
        assertEquals(3, ListHabitsPresenter.cardState(habit, 1, 5, cheatDayHistory = strict).streak)
    }

    @Test
    fun testCardIsHiddenForStrict() {
        val habit = fixtures.createEmptyHabit()
        habit.recompute()
        val strict = CheatDayHistory().changedFrom(getToday().minus(30), CheatDayLevel.STRICT)
        assertFalse(CheatDaysCardPresenter.buildState(habit, strict, DayOfWeek.MONDAY, LightTheme()).visible)
    }

    @Test
    fun testGlobalChangeAppliesFromItsDayOnly() {
        val habit = fixtures.createEmptyHabit()
        val today = getToday()
        for (i in 0..9) if (i != 3) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        // Strict until yesterday, balanced from today: the old miss stays a break
        val history = CheatDayHistory()
            .changedFrom(today.minus(30), CheatDayLevel.STRICT)
            .changedFrom(today, CheatDayLevel.BALANCED)
        assertEquals(3, ListHabitsPresenter.cardState(habit, 1, 5, cheatDayHistory = history).streak)
    }

    @Test
    fun testBridgedUnitsListEveryUsedCheatDay() {
        // Relaxed has two start cheat days: both misses in a row are bridged, the done day is not
        val r = eval("x..x", CheatDayLevel.RELAXED)
        assertEquals(listOf(BridgedUnit(LocalDate(1), LocalDate(1)), BridgedUnit(LocalDate(2), LocalDate(2))), r.bridged)
        assertTrue(LocalDate(2) in r.bridged[1])
        assertFalse(LocalDate(3) in r.bridged[1])
        // Display only: the number and the stock are the same as without the marker
        assertEquals(2, r.count)
        assertEquals(0, r.cheatDays)
    }

    @Test
    fun testBridgedUnitsKeepEarlierUsesWhenTheStreakBreaksLater() {
        // The miss on day 1 was bridged and a done day followed; the one on day 3 breaks the streak
        val r = eval("x.x.", CheatDayLevel.BALANCED)
        assertEquals(listOf(BridgedUnit(LocalDate(1), LocalDate(1))), r.bridged)
    }

    @Test
    fun testBridgedUnitsAfterTheLastDoneUnitAreDroppedWhenTheStreakBreaks() {
        // The start cheat day went to day 1, day 2 broke the streak: nothing was saved, nothing is marked
        val broken = eval("x..", CheatDayLevel.BALANCED)
        assertFalse(broken.alive)
        assertTrue(broken.bridged.isEmpty())
        // Still alive: the cheat day on day 1 stays marked
        assertEquals(1, eval("x.", CheatDayLevel.BALANCED).bridged.size)
    }

    @Test
    fun testStartCheatDayIsGrantedAtCreation() {
        // Created on day 0, nothing done yet: the start cheat day is already there
        val fresh = CheatDayEvaluator.evaluate(emptyList(), StreakUnit.DAYS, LocalDate(0)) { CheatDayLevel.BALANCED }
        assertTrue(fresh.alive)
        assertEquals(1, fresh.cheatDays)
        assertEquals(0, fresh.count)
        // Day 0 is missed and uses it; ticking later does not grant a second one
        val r = CheatDayEvaluator.evaluate(units(".x"), StreakUnit.DAYS, LocalDate(0)) { CheatDayLevel.BALANCED }
        assertEquals(1, r.count)
        assertEquals(0, r.cheatDays)
        assertEquals(listOf(BridgedUnit(LocalDate(0), LocalDate(0))), r.bridged)
        // Two misses after creation break the streak, a later tick starts a new one with a start cheat day
        val again = CheatDayEvaluator.evaluate(units("..x"), StreakUnit.DAYS, LocalDate(0)) { CheatDayLevel.BALANCED }
        assertEquals(1, again.count)
        assertEquals(1, again.cheatDays)
        assertTrue(again.bridged.isEmpty())
    }

    @Test
    fun testHabitStreakStartsAtItsCreationDay() {
        val habit = fixtures.createEmptyHabit()
        val today = getToday()
        habit.createdOn = today.minus(3)
        habit.originalEntries.add(Entry(today.minus(3), Entry.YES_MANUAL))
        habit.recompute()
        // Done 3 days ago, missed 2 days ago and yesterday: the streak is broken, no cheat day, no marker
        val r = CheatDayEvaluator.forHabit(habit, CheatDayHistory(), today, DayOfWeek.MONDAY)
        assertFalse(r.alive)
        assertEquals(0, r.cheatDays)
        assertTrue(r.bridged.isEmpty())
        // A habit without any entry yet already holds its start cheat day
        val fresh = fixtures.createEmptyHabit()
        fresh.createdOn = today
        fresh.recompute()
        assertEquals(1, CheatDayEvaluator.forHabit(fresh, CheatDayHistory(), today, DayOfWeek.MONDAY).cheatDays)
    }

    @Test
    fun testNothingIsBridgedWithoutCheatDaysOrBeforeAStreak() {
        assertTrue(eval("x.x", CheatDayLevel.STRICT).bridged.isEmpty())
        assertTrue(eval("..x", CheatDayLevel.BALANCED).bridged.isEmpty())
        assertTrue(eval("xxx", CheatDayLevel.BALANCED).bridged.isEmpty())
    }

    @Test
    fun testBridgedWeekCoversTheWholeUnit() {
        val units = listOf(
            UnitOutcome(LocalDate(6), true, true, LocalDate(0)),
            UnitOutcome(LocalDate(13), false, false, LocalDate(7)),
            UnitOutcome(LocalDate(20), true, true, LocalDate(14))
        )
        val r = CheatDayEvaluator.evaluate(units, StreakUnit.WEEKS) { CheatDayLevel.BALANCED }
        assertEquals(listOf(BridgedUnit(LocalDate(7), LocalDate(13))), r.bridged)
        assertTrue(LocalDate(7) in r.bridged[0])
        assertTrue(LocalDate(13) in r.bridged[0])
        assertFalse(LocalDate(14) in r.bridged[0])
    }

    private fun weeks(missing: Int, level: CheatDayLevel = CheatDayLevel.RELAXED): CheatDayResult {
        val empty = (7..13).map { LocalDate(it) }
        val units = listOf(
            UnitOutcome(LocalDate(6), true, true, LocalDate(0)),
            UnitOutcome(LocalDate(13), false, false, LocalDate(7), missing, empty),
            UnitOutcome(LocalDate(20), true, true, LocalDate(14))
        )
        return CheatDayEvaluator.evaluate(units, StreakUnit.WEEKS) { level }
    }

    @Test
    fun testMissingRepetitionsNeedOneCheatDayEach() {
        // Relaxed starts with 2 cheat days: 2 missing repetitions use both, the streak survives
        val r = weeks(missing = 2)
        assertTrue(r.alive)
        assertEquals(2, r.count)
        // Only the replaced days are marked, not every empty day of the week
        assertEquals(listOf(LocalDate(7), LocalDate(8)), r.bridged[0].days)
        assertTrue(LocalDate(8) in r.bridged[0])
        assertFalse(LocalDate(9) in r.bridged[0])
    }

    @Test
    fun testNotEnoughCheatDaysBreakTheStreakAndUseNone() {
        // Balanced has 1 cheat day, 2 repetitions are missing: the week counts as missed
        val r = weeks(missing = 2, level = CheatDayLevel.BALANCED)
        assertTrue(r.alive) // the later done week starts a new streak
        assertEquals(1, r.count)
        assertTrue(r.bridged.isEmpty())
        // The cheat day of the new streak is untouched
        assertEquals(1, r.cheatDays)
    }

    @Test
    fun testBridgedWeekFromAHabit() {
        val habit = fixtures.createEmptyHabit()
        habit.frequency = Frequency(1, 7)
        habit.streakUnit = StreakUnit.WEEKS
        val today = getToday()
        val firstWeekday = DayOfWeek.MONDAY
        // A done week, a week without entries inside the streak, then a done week
        habit.originalEntries.add(Entry(today.minus(21), Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(7), Entry.YES_MANUAL))
        habit.recompute()
        val result = CheatDayEvaluator.forHabit(habit, CheatDayHistory(), today, firstWeekday)
        assertEquals(1, result.bridged.size)
        // The whole unit is marked, not only its last day
        assertEquals(6, result.bridged[0].start.daysUntil(result.bridged[0].end))
    }

    @Test
    fun testLevelChangeNeverChangesPastMarkers() {
        val units = units("x.x.x")
        val strictLater = CheatDayEvaluator.evaluate(units, StreakUnit.DAYS) {
            if (it.isNewerThan(LocalDate(2))) CheatDayLevel.STRICT else CheatDayLevel.BALANCED
        }
        // The miss on day 1 was judged by BALANCED and stays marked after the later change
        assertEquals(listOf(BridgedUnit(LocalDate(1), LocalDate(1))), strictLater.bridged)
    }

    @Test
    fun testCardMarksBridgedDaysWithoutChangingTheStreak() {
        val habit = fixtures.createEmptyHabit()
        val today = getToday()
        for (i in 0..9) if (i != 3) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        val state = ListHabitsPresenter.cardState(habit, 1, 6)
        // Newest day first: today ... today - 5
        assertEquals(listOf(false, false, false, true, false, false), state.bridged)
        assertEquals(9, state.streak)
        // The marker is not a "zz" day
        assertTrue(state.zz.isEmpty())
        // Without cheat days nothing is bridged
        val strict = CheatDayHistory().changedFrom(today.minus(30), CheatDayLevel.STRICT)
        assertTrue(ListHabitsPresenter.cardState(habit, 1, 6, cheatDayHistory = strict).bridged.isEmpty())
    }

    @Test
    fun testCalendarShowsBridgedDays() {
        val habit = fixtures.createEmptyHabit()
        val today = getToday()
        for (i in 0..9) if (i != 3) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        val series = HistoryCardPresenter.buildState(habit, DayOfWeek.MONDAY, LightTheme()).series
        // Without a history the default level applies and the miss is bridged
        assertEquals(1, series.count { it == HistoryChart.Square.BRIDGED })
        assertEquals(HistoryChart.Square.BRIDGED, series[3])
        val strict = CheatDayHistory().changedFrom(today.minus(30), CheatDayLevel.STRICT)
        val plain = HistoryCardPresenter.buildState(habit, DayOfWeek.MONDAY, LightTheme(), strict).series
        assertEquals(0, plain.count { it == HistoryChart.Square.BRIDGED })
    }

    private fun habitWithMiss(missedDaysAgo: Int): Habit {
        val habit = fixtures.createEmptyHabit()
        val today = getToday()
        for (i in 0..9) if (i != missedDaysAgo) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        return habit
    }

    @Test
    fun testNoticeListsOnlyUsesAfterTheNotifiedDay() {
        val today = getToday()
        val habit = habitWithMiss(3)
        val all = CheatDayNotices.newUses(listOf(habit), CheatDayHistory(), today, DayOfWeek.MONDAY, today.minus(30))
        assertEquals(1, all.size)
        assertEquals(listOf(BridgedUnit(today.minus(3), today.minus(3))), all[0].units)
        // Already announced up to the day of the miss: nothing new
        assertTrue(CheatDayNotices.newUses(listOf(habit), CheatDayHistory(), today, DayOfWeek.MONDAY, today.minus(3)).isEmpty())
        // Announced up to the day before: still new
        assertEquals(1, CheatDayNotices.newUses(listOf(habit), CheatDayHistory(), today, DayOfWeek.MONDAY, today.minus(4)).size)
    }

    @Test
    fun testNoticeNeverIncludesTodayAndSkipsStrict() {
        val today = getToday()
        val habit = fixtures.createEmptyHabit()
        for (i in 1..9) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        // Today is still pending, so it is never bridged
        assertTrue(CheatDayNotices.newUses(listOf(habit), CheatDayHistory(), today, DayOfWeek.MONDAY, today.minus(30)).isEmpty())
        val strict = CheatDayHistory().changedFrom(today.minus(30), CheatDayLevel.STRICT)
        assertTrue(CheatDayNotices.newUses(listOf(habitWithMiss(3)), strict, today, DayOfWeek.MONDAY, today.minus(30)).isEmpty())
    }

    @Test
    fun testNoticeGroupsSeveralHabits() {
        val today = getToday()
        val uses = CheatDayNotices.newUses(
            listOf(habitWithMiss(3), habitWithMiss(5)),
            CheatDayHistory(),
            today,
            DayOfWeek.MONDAY,
            today.minus(30)
        )
        assertEquals(2, uses.size)
    }

    @Test
    fun testNoticeForAWeekCoversTheWholeUnit() {
        val habit = fixtures.createEmptyHabit()
        habit.frequency = Frequency(1, 7)
        habit.streakUnit = StreakUnit.WEEKS
        val today = getToday()
        habit.originalEntries.add(Entry(today.minus(21), Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(7), Entry.YES_MANUAL))
        habit.recompute()
        val uses = CheatDayNotices.newUses(listOf(habit), CheatDayHistory(), today, DayOfWeek.MONDAY, today.minus(30))
        assertEquals(1, uses.size)
        assertEquals(6, uses[0].units[0].start.daysUntil(uses[0].units[0].end))
    }

    /** A measurable habit that only records values has no streak (see #166, #226). */
    private fun recordOnlyHabit(): Habit {
        val habit = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habit.recordOnly = true
        val today = getToday()
        for (i in 0..9) if (i != 3) habit.originalEntries.add(Entry(today.minus(i), 5_000))
        habit.recompute()
        return habit
    }

    @Test
    fun testHabitWithoutStreakNeverUsesCheatDays() {
        val habit = recordOnlyHabit()
        assertFalse(habit.hasStreak)
        val result = CheatDayEvaluator.forHabit(habit, CheatDayHistory(), getToday(), DayOfWeek.MONDAY)
        assertTrue(result.bridged.isEmpty())
        assertFalse(result.used)
        assertEquals(0, result.cheatDays)
        assertFalse(result.atRisk)
    }

    @Test
    fun testHabitWithStreakHiddenHasNoStreakAndNoCheatDays() {
        val habit = fixtures.createEmptyHabit()
        assertTrue(habit.hasStreak)
        habit.streakDisplay = StreakDisplay.NONE
        assertFalse(habit.hasStreak)
        assertTrue(habit.hasTarget)
        assertFalse(ListHabitsPresenter.cardState(habit, 1, 6).hasStreak)
        assertFalse(CheatDaysCardPresenter.buildState(habit, CheatDayHistory(), DayOfWeek.MONDAY, LightTheme()).visible)
    }

    @Test
    fun testHabitWithoutStreakHasNoCardMarkersOrNotice() {
        val habit = recordOnlyHabit()
        val today = getToday()
        assertFalse(CheatDaysCardPresenter.buildState(habit, CheatDayHistory(), DayOfWeek.MONDAY, LightTheme()).visible)
        assertTrue(ListHabitsPresenter.cardState(habit, 1, 6).bridged.isEmpty())
        val series = HistoryCardPresenter.buildState(habit, DayOfWeek.MONDAY, LightTheme()).series
        assertEquals(0, series.count { it == HistoryChart.Square.BRIDGED })
        assertTrue(CheatDayNotices.newUses(listOf(recordOnlyHabit()), CheatDayHistory(), today, DayOfWeek.MONDAY, today.minus(30)).isEmpty())
    }

    @Test
    fun testStrictHidesEvenOlderMarkers() {
        val today = getToday()
        val habit = habitWithMiss(3)
        // Balanced back then (the miss was bridged), Strict since yesterday
        val history = CheatDayHistory().changedFrom(today.minus(1), CheatDayLevel.STRICT)
        assertEquals(1, CheatDayEvaluator.forHabit(habit, CheatDayHistory(), today, DayOfWeek.MONDAY).bridged.size)
        val result = CheatDayEvaluator.forHabit(habit, history, today, DayOfWeek.MONDAY)
        assertTrue(result.bridged.isEmpty())
        assertFalse(result.used)
        assertTrue(ListHabitsPresenter.cardState(habit, 1, 6, cheatDayHistory = history).bridged.isEmpty())
        val series = HistoryCardPresenter.buildState(habit, DayOfWeek.MONDAY, LightTheme(), history).series
        assertEquals(0, series.count { it == HistoryChart.Square.BRIDGED })
        assertTrue(CheatDayNotices.newUses(listOf(habit), history, today, DayOfWeek.MONDAY, today.minus(30)).isEmpty())
    }

    @Test
    fun testHabitLevelOverridesTheGlobalLevel() {
        val today = getToday()
        val habit = habitWithMiss(3)
        // Global Balanced bridges the miss, the habit's own Strict does not and hides the card
        assertEquals(1, CheatDayEvaluator.forHabit(habit, CheatDayHistory(), today, DayOfWeek.MONDAY).bridged.size)
        habit.cheatDayOverrides = CheatDayOverrides().changedFrom(today.minus(100), CheatDayLevel.STRICT)
        val result = CheatDayEvaluator.forHabit(habit, CheatDayHistory(), today, DayOfWeek.MONDAY)
        assertTrue(result.bridged.isEmpty())
        assertFalse(CheatDaysCardPresenter.buildState(habit, CheatDayHistory(), DayOfWeek.MONDAY, LightTheme()).visible)
        assertTrue(CheatDayNotices.newUses(listOf(habit), CheatDayHistory(), today, DayOfWeek.MONDAY, today.minus(30)).isEmpty())
    }

    @Test
    fun testHabitCanBeRelaxedWhileGlobalIsStrict() {
        val today = getToday()
        val habit = habitWithMiss(3)
        val global = CheatDayHistory().changedFrom(today.minus(100), CheatDayLevel.STRICT)
        assertTrue(CheatDayEvaluator.forHabit(habit, global, today, DayOfWeek.MONDAY).bridged.isEmpty())
        habit.cheatDayOverrides = CheatDayOverrides().changedFrom(today.minus(100), CheatDayLevel.RELAXED)
        assertEquals(1, CheatDayEvaluator.forHabit(habit, global, today, DayOfWeek.MONDAY).bridged.size)
        val card = CheatDaysCardPresenter.buildState(habit, global, DayOfWeek.MONDAY, LightTheme())
        assertTrue(card.visible)
        assertEquals(CheatDayLevel.RELAXED.cap, card.cap)
    }

    @Test
    fun testOverrideChangeIsNeverRetroactive() {
        val today = getToday()
        val habit = habitWithMiss(3)
        // Relaxed only from yesterday on: the miss three days ago was still judged by the global Balanced level
        habit.cheatDayOverrides = CheatDayOverrides().changedFrom(today.minus(1), CheatDayLevel.RELAXED)
        assertEquals(1, CheatDayEvaluator.forHabit(habit, CheatDayHistory(), today, DayOfWeek.MONDAY).bridged.size)
        val overrides = habit.cheatDayOverrides
        assertEquals(null, overrides.overrideOn(today.minus(2)))
        assertEquals(CheatDayLevel.RELAXED, overrides.overrideOn(today))
    }

    @Test
    fun testOverridesFollowGlobalAgain() {
        val today = getToday()
        val strict = CheatDayOverrides().changedFrom(today.minus(10), CheatDayLevel.STRICT)
        val following = strict.changedFrom(today.minus(5), null)
        assertEquals(CheatDayLevel.STRICT, following.overrideOn(today.minus(7)))
        assertEquals(null, following.overrideOn(today))
        assertEquals(null, following.current)
        // Choosing the same as before records no change, and following from the start records nothing
        assertEquals(strict, strict.changedFrom(today.minus(2), CheatDayLevel.STRICT))
        assertEquals(CheatDayOverrides(), CheatDayOverrides().changedFrom(today, null))
    }

    @Test
    fun testOverridesEncodeAndDecode() {
        val overrides = CheatDayOverrides(
            listOf(CheatDayChange(LocalDate(9000), CustomCheatDays(4, 30).id), CheatDayChange(LocalDate(9010), CheatDayOverrides.FOLLOW_GLOBAL_ID))
        )
        assertEquals(overrides, CheatDayOverrides.decode(overrides.encode()))
        assertEquals(CheatDayOverrides(), CheatDayOverrides.decode(""))
        assertEquals(CheatDayOverrides(), CheatDayOverrides.decode(null))
        assertEquals("", CheatDayOverrides().encode())
    }

    /** "I did it after all" (see #530): a done day instead of a used cheat day returns it and extends the streak. */
    @Test
    fun testMarkingAUsedCheatDayAsDoneGivesItBack() {
        // Balanced: 1 at the start; "x.x" uses it, the day done after all makes "xxx"
        val used = eval("x.x", CheatDayLevel.BALANCED)
        assertEquals(2, used.count)
        assertEquals(0, used.cheatDays)
        val done = eval("xxx", CheatDayLevel.BALANCED)
        assertEquals(3, done.count)
        assertEquals(1, done.cheatDays)
        // Cheat days earned later follow: 13 done days after the miss earn the second one only with the 14th done day
        assertEquals(1, eval("x." + "x".repeat(13), CheatDayLevel.BALANCED).cheatDays)
        assertEquals(2, eval("x" + "x".repeat(14), CheatDayLevel.BALANCED).cheatDays)
    }

    @Test
    fun testMarkingTheBridgedDayOfAHabitRecalculatesStreakAndBudget() {
        val habit = fixtures.createEmptyHabit()
        val today = getToday()
        for (i in 0..9) if (i != 3) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        val before = CheatDayEvaluator.forHabit(habit, CheatDayHistory(), today, DayOfWeek.MONDAY)
        assertEquals(1, before.bridged.size)
        assertEquals(today.minus(3), before.bridged[0].dayToMark)
        assertEquals(0, before.cheatDays)
        assertEquals(9, before.count)
        assertTrue(CheatDayNotices.canMarkDone(habit))

        habit.originalEntries.add(Entry(before.bridged[0].dayToMark, Entry.YES_MANUAL))
        habit.recompute()
        val after = CheatDayEvaluator.forHabit(habit, CheatDayHistory(), today, DayOfWeek.MONDAY)
        assertTrue(after.bridged.isEmpty())
        assertEquals(10, after.count)
        assertEquals(1, after.cheatDays)
    }
}
