/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it under the terms
 * of the GNU General Public License as published by the Free Software Foundation, either version
 * 3 of the License, or (at your option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See
 * the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If
 * not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.core.models

import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.commands.ChangeAutoPauseCommand
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.commands.OverrideAutoPauseCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutoPauseTest : BaseUnitTest() {
    private val today get() = getToday()
    private val berlin = HomePoint(52.52, 13.4)
    private val paris = HomePoint(48.85, 2.35)
    private val germany = AutoPauseSettings(true, listOf("DE"))
    private val homeArea = AutoPauseSettings(true, home = berlin, radiusKm = 50)

    @Test
    fun testOffByDefaultAndWithoutAreaNothingIsDecided() {
        assertFalse(AutoPauseSettings().enabled)
        assertNull(AutoPauseSettings().isOutside(DeviceLocation("FR")))
        assertNull(AutoPauseSettings(enabled = true).isOutside(DeviceLocation("FR")))
        assertNull(AutoPauseSettings(false, listOf("DE")).isOutside(DeviceLocation("FR")))
    }

    @Test
    fun testCountryArea() {
        assertEquals(false, germany.isOutside(DeviceLocation("DE")))
        assertEquals(false, germany.isOutside(DeviceLocation("de")))
        assertEquals(true, germany.isOutside(DeviceLocation("FR")))
        // Without a country (and no point to judge by) nothing can be said
        assertNull(germany.isOutside(DeviceLocation(null, berlin)))
        assertNull(germany.isOutside(DeviceLocation()))
        val both = AutoPauseSettings(true, listOf("DE", "AT"))
        assertEquals(false, both.isOutside(DeviceLocation("AT")))
    }

    @Test
    fun testHomeAreaUsesTheRadius() {
        assertEquals(false, homeArea.isOutside(DeviceLocation(point = berlin)))
        assertEquals(false, homeArea.isOutside(DeviceLocation(point = HomePoint(52.9, 13.5))))
        assertEquals(true, homeArea.isOutside(DeviceLocation(point = paris)))
        assertNull(homeArea.isOutside(DeviceLocation("DE")))
    }

    @Test
    fun testCountriesAndHomeAreAUnion() {
        val both = AutoPauseSettings(true, listOf("DE"), berlin, 50)
        // In Germany but far from home: inside through the country
        assertEquals(false, both.isOutside(DeviceLocation("DE", paris)))
        // Close to home with an unknown country: inside through the point
        assertEquals(false, both.isOutside(DeviceLocation(null, berlin)))
        assertEquals(true, both.isOutside(DeviceLocation("FR", paris)))
        // Outside the country, but the point is unknown: not proven outside
        assertNull(both.isOutside(DeviceLocation("FR")))
    }

    @Test
    fun testDistance() {
        assertEquals(0.0, berlin.distanceKm(berlin), 0.001)
        val km = berlin.distanceKm(paris)
        assertTrue(km in 870.0..890.0, "Berlin to Paris was $km")
    }

    @Test
    fun testPointsAreRoundedToAboutAKilometer() {
        assertEquals(HomePoint(52.52, 13.41), HomePoint.rounded(52.5234, 13.4087))
    }

    @Test
    fun testEncodeAndDecodeRoundTrip() {
        assertEquals("", AutoPauseSettings().encode())
        assertEquals(AutoPauseSettings(), AutoPauseSettings.decode(""))
        assertEquals(AutoPauseSettings(), AutoPauseSettings.decode(null))
        for (settings in listOf(germany, homeArea, AutoPauseSettings(true, listOf("DE", "AT"), berlin, 120), AutoPauseSettings(false, listOf("DE")))) {
            assertEquals(settings, AutoPauseSettings.decode(settings.encode()))
        }
    }

    @Test
    fun testDamagedTextMeansOff() {
        assertEquals(AutoPauseSettings(), AutoPauseSettings.decode("garbage"))
        assertEquals(AutoPauseSettings(), AutoPauseSettings.decode("1;DE"))
        // A bad point is dropped, the radius is kept within its limits
        val decoded = AutoPauseSettings.decode("1;DE;999,5;100000")
        assertNull(decoded.home)
        assertEquals(AutoPauseSettings.MAX_RADIUS_KM, decoded.radiusKm)
    }

    @Test
    fun testCheckerPausesAndResumesOnlyToday() {
        val habit = fixtures.createEmptyHabit().apply { autoPause = germany }
        val yesterday = today.minus(1)
        habit.autoPauseDays.setOutside(yesterday)

        assertEquals(listOf(habit), AutoPauseChecker.apply(listOf(habit), today, DeviceLocation("FR")))
        assertEquals(setOf(yesterday, today), habit.autoPauseDays.getOutsideDays())

        // Back inside: today resumes, the stored past stays as it was
        AutoPauseChecker.apply(listOf(habit), today, DeviceLocation("DE"))
        assertEquals(setOf(yesterday), habit.autoPauseDays.getOutsideDays())
    }

    @Test
    fun testCheckerChangesNothingWithoutLocationOrSetting() {
        val on = fixtures.createEmptyHabit().apply { autoPause = germany }
        val off = fixtures.createEmptyHabit()
        assertTrue(AutoPauseChecker.apply(listOf(on, off), today, null).isEmpty())
        assertTrue(AutoPauseChecker.apply(listOf(on, off), today, DeviceLocation()).isEmpty())
        assertTrue(AutoPauseChecker.apply(listOf(off), today, DeviceLocation("FR")).isEmpty())
        assertTrue(on.autoPauseDays.isEmpty())
        assertTrue(off.autoPauseDays.isEmpty())
    }

    @Test
    fun testAutoPausedDayCountsAsSkipAndKeepsManualYes() {
        val habit = fixtures.createEmptyHabit()
        habit.autoPauseDays.setOutside(today)
        habit.autoPauseDays.setOutside(today.minus(1))
        habit.originalEntries.add(Entry(today.minus(1), Entry.YES_MANUAL))
        habit.recompute()
        assertEquals(Entry.SKIP, habit.computedEntries.get(today).value)
        assertEquals(Entry.YES_MANUAL, habit.computedEntries.get(today.minus(1)).value)
        // The day is not stored as an entry, so the history stays stable
        assertEquals(Entry.UNKNOWN, habit.originalEntries.get(today).value)
    }

    @Test
    fun testAutoPauseKeepsTheStreak() {
        val habit = fixtures.createEmptyHabit()
        for (i in 3..5) habit.originalEntries.add(Entry(today.minus(i), Entry.YES_MANUAL))
        habit.recompute()
        habit.autoPauseDays.setOutside(today.minus(2))
        habit.autoPauseDays.setOutside(today.minus(1))
        habit.autoPauseDays.setOutside(today)
        habit.recompute()
        // The skipped days keep the streak going instead of ending it
        assertEquals(6, habit.streaks.getBest(1).first().length)
        assertEquals(Entry.SKIP, habit.computedEntries.get(today.minus(1)).value)
    }

    @Test
    fun testOverrideResumesTheDayAndSurvivesTheNextCheck() {
        val habit = fixtures.createEmptyHabit().apply { autoPause = germany }
        AutoPauseChecker.apply(listOf(habit), today, DeviceLocation("FR"))
        habit.recompute()
        assertEquals(Entry.SKIP, habit.computedEntries.get(today).value)

        OverrideAutoPauseCommand(habitList, habit, today).run()
        assertFalse(habit.autoPauseDays.isAutoPaused(today))
        assertTrue(habit.autoPauseDays.isOverridden(today))
        assertEquals(Entry.UNKNOWN, habit.computedEntries.get(today).value)

        AutoPauseChecker.apply(listOf(habit), today, DeviceLocation("FR"))
        assertFalse(habit.autoPauseDays.isAutoPaused(today))

        OverrideAutoPauseCommand(habitList, habit, today, override = false).run()
        assertTrue(habit.autoPauseDays.isAutoPaused(today))
        assertFalse(habit.autoPauseDays.isOverridden(today))
    }

    @Test
    fun testNotDoneOnAnAutoPausedDayStaysPaused() {
        val habit = fixtures.createEmptyHabit()
        habit.autoPauseDays.setOutside(today)
        CreateRepetitionCommand(habitList, habit, today, Entry.NO, "").run()
        assertEquals(Entry.UNKNOWN, habit.originalEntries.get(today).value)
        assertEquals(Entry.SKIP, habit.computedEntries.get(today).value)
    }

    @Test
    fun testTurningItOffReleasesTodayButKeepsHistory() {
        val habit = fixtures.createEmptyHabit()
        ChangeAutoPauseCommand(habitList, habit, germany).run()
        assertEquals(germany, habit.autoPause)
        habit.autoPauseDays.setOutside(today.minus(3))
        habit.autoPauseDays.setOutside(today)
        ChangeAutoPauseCommand(habitList, habit, germany.copy(enabled = false)).run()
        assertEquals(setOf(today.minus(3)), habit.autoPauseDays.getOutsideDays())
        assertEquals(Entry.UNKNOWN, habit.computedEntries.get(today).value)
        assertEquals(Entry.SKIP, habit.computedEntries.get(today.minus(3)).value)
    }

    @Test
    fun testChangingTheAreaDoesNotRewriteStoredDays() {
        val habit = fixtures.createEmptyHabit().apply { autoPause = germany }
        habit.autoPauseDays.setOutside(today.minus(5))
        habit.autoPause = AutoPauseSettings(true, listOf("FR"))
        habit.autoPause = AutoPauseSettings()
        assertEquals(setOf(today.minus(5)), habit.autoPauseDays.getOutsideDays())
    }
}
