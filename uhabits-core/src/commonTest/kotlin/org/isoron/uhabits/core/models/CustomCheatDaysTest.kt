/*
 * Copyright (C) 2026 Christoph Schmidtmeier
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

package org.isoron.uhabits.core.models

import org.isoron.platform.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CustomCheatDaysTest {
    private fun units(pattern: String) = pattern.mapIndexed { i, c ->
        UnitOutcome(LocalDate(i), c == 'x', c == 'x')
    }

    private fun run(pattern: String, rule: CustomCheatDays, unit: StreakUnit = StreakUnit.DAYS) =
        CheatDayEvaluator.evaluate(units(pattern), unit, LocalDate(0)) { rule }

    @Test
    fun idsRoundTrip() {
        for (period in CheatDayPeriod.entries) {
            for (count in 0..period.maxCount) {
                val rule = CustomCheatDays(count, period)
                assertEquals(rule, CustomCheatDays.fromId(rule.id))
                assertEquals(rule, cheatDayRuleFromId(rule.id))
            }
        }
        assertNull(CustomCheatDays.fromId(CheatDayLevel.BALANCED.id))
        assertNull(CustomCheatDays.fromId(1000 + 5 * 10 + 1))
        assertNull(CustomCheatDays.fromId(1000 + 10 + 7))
        assertEquals(CheatDayLevel.RELAXED, cheatDayRuleFromId(CheatDayLevel.RELAXED.id))
    }

    @Test
    fun startsWithTheCountAndHoldsAtMostTheCount() {
        val rule = CustomCheatDays(2, CheatDayPeriod.MONTH)
        // Two misses in a row use the two cheat days it started with, the third breaks the streak
        assertTrue(run("x..", rule).alive)
        assertEquals(0, run("x..", rule).cheatDays)
        assertFalse(run("x...", rule).alive)
        // Long done streaks never hold more than the count
        assertEquals(2, run("x".repeat(100), rule).cheatDays)
    }

    @Test
    fun earnsTheRateOverTheDaysOfThePeriod() {
        val rule = CustomCheatDays(1, CheatDayPeriod.WEEK)
        // Use the one cheat day, then it takes 7 done days to earn the next one
        val spent = run("x.", rule)
        assertEquals(0, spent.cheatDays)
        assertEquals(6, run("x.x", rule).untilNext)
        assertEquals(1, run("x." + "x".repeat(7), rule).cheatDays)
        assertEquals(0, run("x." + "x".repeat(6), rule).cheatDays)
    }

    @Test
    fun twoPerMonthEarnsOneEveryFifteenDays() {
        val rule = CustomCheatDays(2, CheatDayPeriod.MONTH)
        val spent = run("x.." + "x".repeat(14), rule)
        assertEquals(0, spent.cheatDays)
        assertEquals(1, run("x.." + "x".repeat(15), rule).cheatDays)
    }

    @Test
    fun zeroMeansNoCheatDays() {
        val rule = CustomCheatDays(0, CheatDayPeriod.WEEK)
        assertEquals(0, rule.cap)
        assertFalse(run("x.", rule).alive)
        assertNull(run("xxx", rule).untilNext)
        assertFalse(run("xxx", rule).atRisk)
    }

    @Test
    fun weeklyStreakUnitEarnsPerDoneWeek() {
        // 1 per week: every done week earns one, up to the cap of 1
        val rule = CustomCheatDays(1, CheatDayPeriod.WEEK)
        val r = run("x.x", rule, StreakUnit.WEEKS)
        assertTrue(r.alive)
        assertEquals(1, r.cheatDays)
        // 1 per month with weekly units: 7 of 30 points per week
        val monthly = run("x.xxxxx", CustomCheatDays(1, CheatDayPeriod.MONTH), StreakUnit.WEEKS)
        assertEquals(0, run("x.", CustomCheatDays(1, CheatDayPeriod.MONTH), StreakUnit.WEEKS).cheatDays)
        assertEquals(1, monthly.cheatDays)
    }

    @Test
    fun presetsBecomeCustomRulesWhenLoaded() {
        val stored = CheatDayOverrides(
            listOf(
                CheatDayChange(LocalDate(10), CheatDayLevel.STRICT.id),
                CheatDayChange(LocalDate(20), CheatDayLevel.BALANCED.id),
                CheatDayChange(LocalDate(30), CheatDayLevel.RELAXED.id),
                CheatDayChange(LocalDate(40), CheatDayOverrides.FOLLOW_GLOBAL_ID)
            )
        )
        val loaded = CheatDayOverrides.decode(stored.encode())
        assertEquals(CustomCheatDays(0, CheatDayPeriod.WEEK), loaded.overrideOn(LocalDate(10)))
        assertEquals(CustomCheatDays(2, CheatDayPeriod.MONTH), loaded.overrideOn(LocalDate(25)))
        assertEquals(CustomCheatDays(4, CheatDayPeriod.MONTH), loaded.overrideOn(LocalDate(35)))
        assertNull(loaded.overrideOn(LocalDate(45)))
        assertNull(loaded.overrideOn(LocalDate(5)))
    }

    @Test
    fun customOverridesEncodeAndDecode() {
        val rule = CustomCheatDays(3, CheatDayPeriod.WEEK)
        val overrides = CheatDayOverrides().changedFrom(LocalDate(100), rule).changedFrom(LocalDate(200), null)
        val back = CheatDayOverrides.decode(overrides.encode())
        assertEquals(overrides, back)
        assertEquals(rule, back.overrideOn(LocalDate(150)))
        assertNull(back.overrideOn(LocalDate(250)))
        assertEquals(CheatDayLevel.BALANCED, back.levelOn(LocalDate(250), CheatDayHistory()))
        assertEquals(rule, back.levelOn(LocalDate(150), CheatDayHistory()))
    }
}
