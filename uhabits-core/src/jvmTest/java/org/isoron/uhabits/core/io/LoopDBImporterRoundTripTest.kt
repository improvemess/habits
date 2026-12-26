/*
 * Copyright (C) 2016-2021 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.core.io

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.io.UserFile
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.run
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.DATABASE_VERSION
import org.isoron.uhabits.core.database.EntryData
import org.isoron.uhabits.core.database.EntryRepository
import org.isoron.uhabits.core.database.HabitData
import org.isoron.uhabits.core.database.HabitRepository
import org.isoron.uhabits.core.models.AutoPauseSettings
import org.isoron.uhabits.core.models.CheatDayChange
import org.isoron.uhabits.core.models.CheatDayOverrides
import org.isoron.uhabits.core.models.CustomCheatDays
import org.isoron.uhabits.core.models.DueDays
import org.isoron.uhabits.core.models.DueDaysChange
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.HealthConnectDataType
import org.isoron.uhabits.core.models.HomePoint
import org.isoron.uhabits.core.models.IntervalMode
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.Pause
import org.isoron.uhabits.core.models.PeriodUnit
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.models.UnitKind
import org.isoron.uhabits.core.models.WeeklyPlan
import org.isoron.uhabits.core.models.WeeklyPlanChange
import org.isoron.uhabits.core.sharing.InboundWriteStore
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.OwnerIdentityStore
import org.isoron.uhabits.core.sharing.ShareStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Round trip of the database backup (see #175): a database file written the way the app writes it,
 * with habits that use every setting added for the new editor, is imported into an empty app and
 * must come out identical. The backup is a plain copy of the database file (`ExportDBTask`), so
 * writing a file with the repositories is the same as exporting. JVM only, see
 * [LoopDBImporterOwnerIdentityTest].
 */
class LoopDBImporterRoundTripTest : BaseUnitTest() {

    private val created = LocalDate(5000)
    private val pauseStart = LocalDate(9000)
    private val pauseEnd = LocalDate(9004)
    private val awayDay = LocalDate(5400)
    private val awaySettings = AutoPauseSettings(true, listOf("DE", "AT"), HomePoint(52.52, 13.4), 80)
    private val cheatDayOverrides = CheatDayOverrides(
        listOf(
            CheatDayChange(LocalDate(9100), CustomCheatDays(0, 7).id),
            CheatDayChange(LocalDate(9200), CheatDayOverrides.FOLLOW_GLOBAL_ID),
            CheatDayChange(LocalDate(9300), CustomCheatDays(3, 14).id)
        )
    )

    @Test
    fun testBackupWithEverySettingRoundTrips() = runTest {
        val userFile = writeBackup()
        importBackup(userFile)

        val duration = habitList.getByUUID("uuid-duration")!!
        assertEquals(HabitType.NUMERICAL, duration.type)
        assertEquals(UnitKind.DURATION, duration.unitKind)
        assertEquals("min", duration.unit)
        assertEquals(NumericalHabitType.AT_LEAST, duration.targetType)
        assertEquals(90.0, duration.targetValue)
        assertEquals(15.0, duration.stepSize)
        assertEquals(Frequency(3, 14, PeriodUnit.WEEK), duration.frequency)
        assertTrue(duration.calendarPeriod)
        assertTrue(duration.countDays)
        assertEquals(StreakUnit.WEEKS, duration.streakUnit)
        assertEquals(created, duration.createdOn)
        assertEquals(6, duration.reminder?.hour)
        assertEquals(45, duration.reminder?.minute)
        assertEquals(listOf(Pause(pauseStart, pauseEnd, "Vacation")), duration.pauses.getAll())
        assertEquals(60000, duration.originalEntries.get(created).value)
        assertEquals(HealthConnectDataType.STEPS, duration.healthConnectDataType)

        val timeOfDay = habitList.getByUUID("uuid-time")!!
        assertEquals(HabitType.TIME_OF_DAY, timeOfDay.type)
        assertEquals(NumericalHabitType.AT_MOST, timeOfDay.targetType)
        assertEquals(420.0, timeOfDay.targetValue)
        val entry = timeOfDay.originalEntries.get(created)
        assertEquals(405000, entry.value)
        assertEquals("woke up", entry.notes)
        assertEquals(405, entry.timeOfDay)

        val recordOnly = habitList.getByUUID("uuid-record")!!
        assertTrue(recordOnly.recordOnly)
        assertTrue(recordOnly.isRecordOnly)
        assertEquals(StreakUnit.DAYS, recordOnly.streakUnit)

        val interval = habitList.getByUUID("uuid-interval")!!
        assertEquals(IntervalMode.FROM_LAST, interval.intervalMode)
        assertEquals(Frequency(1, 3, PeriodUnit.DAY), interval.frequency)

        val weekdays = habitList.getByUUID("uuid-weekdays")!!
        assertEquals(DueDays(listOf(DueDaysChange(created, 42))), weekdays.dueDays)
        assertEquals(StreakUnit.DAYS, weekdays.streakUnit)
        assertEquals(StreakDisplay.NONE, weekdays.streakDisplay)
        assertFalse(weekdays.hasStreak)
        assertEquals(StreakDisplay.DEFAULT, duration.streakDisplay)
        assertEquals(StreakDisplay.SCORE, interval.streakDisplay)
        assertFalse(interval.hasStreak)
        assertEquals(StreakDisplay.STREAK, timeOfDay.streakDisplay)

        // The cheat day level of a habit comes back with its history, all other habits follow the global level (see #228)
        assertEquals(cheatDayOverrides, duration.cheatDayOverrides)
        assertEquals(CustomCheatDays(0, 7), duration.cheatDayOverrides.overrideOn(LocalDate(9150)))
        assertNull(duration.cheatDayOverrides.overrideOn(LocalDate(9250)))
        assertEquals(CustomCheatDays(3, 14), duration.cheatDayOverrides.current)
        assertEquals(CheatDayOverrides(), weekdays.cheatDayOverrides)
        assertEquals(CheatDayOverrides(), habitList.getByUUID("uuid-plain")!!.cheatDayOverrides)

        // Track progression survives the backup, and is off for every other habit (see #220)
        assertTrue(habitList.getByUUID("uuid-progression")!!.trackProgression)
        assertFalse(habitList.getByUUID("uuid-plain")!!.trackProgression)
        assertFalse(duration.trackProgression)

        // The private mode flag survives the backup, and is off for every other habit (see #241)
        assertTrue(habitList.getByUUID("uuid-progression")!!.privateBlur)
        assertFalse(habitList.getByUUID("uuid-plain")!!.privateBlur)
        assertFalse(duration.privateBlur)

        // The automatic pause (see #230) comes back with its area and its stored days; it is off for every other habit
        val away = habitList.getByUUID("uuid-away")!!
        assertEquals(awaySettings, away.autoPause)
        assertEquals(setOf(awayDay), away.autoPauseDays.getOutsideDays())
        assertEquals(setOf(awayDay.plus(1)), away.autoPauseDays.getOverriddenDays())
        assertEquals(Entry.SKIP, away.computedEntries.get(awayDay).value)
        assertEquals(Entry.UNKNOWN, away.computedEntries.get(awayDay.plus(1)).value)
        assertEquals(AutoPauseSettings(), habitList.getByUUID("uuid-plain")!!.autoPause)
        assertTrue(habitList.getByUUID("uuid-plain")!!.autoPauseDays.isEmpty())
        assertEquals(AutoPauseSettings(), duration.autoPause)

        val plan = habitList.getByUUID("uuid-plan")!!
        assertEquals(
            WeeklyPlan(listOf(WeeklyPlanChange(created, listOf(10.0, 5.0, 5.0, 5.0, 5.0, 5.0, null)))),
            plan.weeklyPlan
        )
        assertEquals(10.0, plan.targetOn(created.plus(7 - created.dayOfWeek.daysSinceSunday)))
        assertNull(plan.targetOn(created.plus(6 - created.dayOfWeek.daysSinceSunday)))
        // A target range keeps both bounds, and every other habit keeps its one-sided target (see #224)
        val range = habitList.getByUUID("uuid-range")!!
        assertEquals(NumericalHabitType.BETWEEN, range.targetType)
        assertEquals(7.0, range.targetValue)
        assertEquals(9.0, range.targetValueUpper)
        assertEquals(NumericalHabitType.AT_LEAST, habitList.getByUUID("uuid-progression")!!.targetType)
        assertEquals(0.0, habitList.getByUUID("uuid-progression")!!.targetValueUpper)

        val quit = habitList.getByUUID("uuid-quit")!!
        assertEquals(created, quit.negativeSince)
        assertTrue(quit.isNegative)

        val plain = habitList.getByUUID("uuid-plain")!!
        assertNull(plain.negativeSince)
        assertNull(plain.reminder)
        assertNull(plain.createdOn)
        assertNull(plain.healthConnectDataType)
        assertFalse(plain.weeklyPlan.isEverPlanned)
        assertEquals(IntervalMode.NONE, plain.intervalMode)
        assertEquals(UnitKind.OWN, plain.unitKind)
        assertEquals(Frequency.DAILY, plain.frequency)
        assertEquals(StreakUnit.AUTO_ID, plain.streakUnit?.id ?: StreakUnit.AUTO_ID)
    }

    @Test
    fun testCategoriesKeepOrderCollapsedStateAndAssignment() = runTest {
        importBackup(writeBackup())

        val categories = habitList.categories.getAll()
        assertEquals(listOf("Zeta", "Alpha"), categories.map { it.name })
        assertEquals(listOf(false, true), categories.map { it.collapsed })
        assertEquals(listOf(StreakDisplay.STREAK, StreakDisplay.SCORE), categories.map { it.streakDisplay })
        assertEquals(
            listOf("Alpha", "Zeta"),
            habitList.getByUUID("uuid-duration")!!.categories.map { it.name }
        )
        assertEquals(
            listOf("Zeta"),
            habitList.getByUUID("uuid-plain")!!.categories.map { it.name }
        )
        assertTrue(habitList.getByUUID("uuid-quit")!!.categories.isEmpty())
    }

    @Test
    fun testImportKeepsCollapsedStateOfExistingCategories() = runTest {
        val alpha = habitList.categories.getOrCreate("Alpha")!!
        alpha.collapsed = false
        habitList.categories.update(alpha)

        importBackup(writeBackup())

        assertEquals(listOf("Alpha", "Zeta"), habitList.categories.getAll().map { it.name })
        assertEquals(false, habitList.categories.getByName("Alpha")!!.collapsed)
    }

    @Test
    fun testImportingTheSameBackupTwiceKeepsTheSettings() = runTest {
        val userFile = writeBackup()
        importBackup(userFile)
        val size = habitList.size()
        importBackup(userFile)
        assertEquals(size, habitList.size())
        val duration = habitList.getByUUID("uuid-duration")!!
        assertEquals(UnitKind.DURATION, duration.unitKind)
        assertEquals(1, duration.pauses.getAll().size)
        assertEquals(Frequency(3, 14, PeriodUnit.WEEK), duration.frequency)
        assertEquals(HealthConnectDataType.STEPS, duration.healthConnectDataType)
    }

    @Test
    fun testOlderBackupWithPerWeekAndPerMonthCheatDaysStillImports() = runTest {
        // Before #303 a habit stored "x per day/week/month" as 1000 + x * 10 + period (1, 2, 3), plus presets
        val older = "9100:${1000 + 3 * 10 + 2},9200:${1000 + 2 * 10 + 3},9300:2"
        importBackup(writeBackup(older))
        val duration = habitList.getByUUID("uuid-duration")!!
        assertEquals(CustomCheatDays(3, 7), duration.cheatDayOverrides.overrideOn(LocalDate(9150)))
        assertEquals(CustomCheatDays(2, 30), duration.cheatDayOverrides.overrideOn(LocalDate(9250)))
        assertEquals(CustomCheatDays(4, 30), duration.cheatDayOverrides.current)
    }

    private suspend fun writeBackup(storedCheatDays: String = cheatDayOverrides.encode()): UserFile {
        val userFile = copyResourceToTempFile("loop.db")
        val db = databaseOpener().open(userFile.pathString)
        db.migrateTo(DATABASE_VERSION) { TestDatabaseHelper.loadMigrationSQL(it) }
        db.run("DELETE FROM Repetitions")
        db.run("DELETE FROM Habits")
        db.run("DELETE FROM categories")
        val habits = HabitRepository(db)
        val entries = EntryRepository(db)

        val duration = habits.insert(
            HabitData(
                name = "Study",
                uuid = "uuid-duration",
                type = HabitType.NUMERICAL.value,
                unit = "min",
                unitKind = UnitKind.DURATION.id,
                targetType = NumericalHabitType.AT_LEAST.value,
                targetValue = 90.0,
                stepSize = 15.0,
                freqNum = 3,
                freqDen = 14,
                freqUnit = PeriodUnit.WEEK.id,
                calendarPeriod = 1,
                countDays = 1,
                streakUnit = StreakUnit.WEEKS.id,
                createdOn = created.unixTime,
                reminderHour = 6,
                reminderMin = 45,
                reminderDays = 127,
                position = 0,
                healthConnectDataType = HealthConnectDataType.STEPS.id,
                cheatDayLevels = storedCheatDays
            )
        )
        entries.insert(EntryData(habitId = duration, timestamp = created.unixTime, value = 60000))
        insertPause(db, duration)

        val time = habits.insert(
            HabitData(
                name = "Get up",
                uuid = "uuid-time",
                showStreak = StreakDisplay.STREAK.id,
                type = HabitType.TIME_OF_DAY.value,
                targetType = NumericalHabitType.AT_MOST.value,
                targetValue = 420.0,
                position = 1
            )
        )
        entries.insert(
            EntryData(
                habitId = time,
                timestamp = created.unixTime,
                value = 405000,
                notes = "woke up",
                timeOfDay = 405
            )
        )

        habits.insert(
            HabitData(
                name = "Mood",
                uuid = "uuid-record",
                type = HabitType.NUMERICAL.value,
                recordOnly = 1,
                streakUnit = StreakUnit.DAYS.id,
                position = 2
            )
        )
        habits.insert(
            HabitData(
                name = "Water plants",
                uuid = "uuid-interval",
                showStreak = StreakDisplay.SCORE.id,
                freqNum = 1,
                freqDen = 3,
                freqUnit = PeriodUnit.DAY.id,
                intervalMode = IntervalMode.FROM_LAST.id,
                position = 3
            )
        )
        habits.insert(
            HabitData(
                name = "Gym",
                uuid = "uuid-weekdays",
                dueDays = DueDays(listOf(DueDaysChange(created, 42))).encode(),
                showStreak = StreakDisplay.NONE.id,
                streakUnit = StreakUnit.DAYS.id,
                position = 4
            )
        )
        habits.insert(
            HabitData(
                name = "No sugar",
                uuid = "uuid-quit",
                negativeSince = created.unixTime,
                position = 5
            )
        )
        habits.insert(
            HabitData(
                name = "Cigarettes",
                uuid = "uuid-plan",
                type = HabitType.NUMERICAL.value,
                targetType = NumericalHabitType.AT_MOST.value,
                targetValue = 5.0,
                weeklyPlan = WeeklyPlan(
                    listOf(WeeklyPlanChange(created, listOf(10.0, 5.0, 5.0, 5.0, 5.0, 5.0, null)))
                ).encode(),
                position = 7
            )
        )
        val plain = habits.insert(HabitData(name = "Plain", uuid = "uuid-plain", position = 6))
        habits.insert(
            HabitData(
                name = "Weight",
                uuid = "uuid-progression",
                type = HabitType.NUMERICAL.value,
                unit = "kg",
                trackProgression = 1,
                privateBlur = 1,
                position = 7
            )
        )
        habits.insert(
            HabitData(
                name = "Sleep",
                uuid = "uuid-range",
                type = HabitType.NUMERICAL.value,
                unit = "h",
                targetType = NumericalHabitType.BETWEEN.value,
                targetValue = 7.0,
                targetValueUpper = 9.0,
                position = 8
            )
        )
        val away = habits.insert(
            HabitData(name = "Piano", uuid = "uuid-away", autoPause = awaySettings.encode(), position = 9)
        )
        db.run("INSERT INTO HabitAutoPauseDays(habit, day, overridden) VALUES ($away, ${awayDay.daysSince2000}, 0)")
        db.run("INSERT INTO HabitAutoPauseDays(habit, day, overridden) VALUES ($away, ${awayDay.daysSince2000 + 1}, 1)")
        // "Zeta" comes before "Alpha" on purpose: the order is the backup's, not alphabetical.
        db.run("INSERT INTO categories(id, name, position, collapsed, show_streak) VALUES (1, 'Zeta', 0, 0, 2)")
        db.run("INSERT INTO categories(id, name, position, collapsed, show_streak) VALUES (2, 'Alpha', 1, 1, 3)")
        db.run("INSERT INTO habit_categories(habit, category, position) VALUES ($duration, 2, 0)")
        db.run("INSERT INTO habit_categories(habit, category, position) VALUES ($duration, 1, 1)")
        db.run("INSERT INTO habit_categories(habit, category, position) VALUES ($plain, 1, 0)")
        db.close()
        return userFile
    }

    private fun insertPause(db: Database, habitId: Long) {
        db.run(
            "INSERT INTO HabitPauses(habit, startTimestamp, endTimestamp, title) " +
                "VALUES ($habitId, ${pauseStart.unixTime}, ${pauseEnd.unixTime}, 'Vacation')"
        )
    }

    private suspend fun importBackup(userFile: UserFile) {
        LoopDBImporter(
            habitList,
            modelFactory,
            databaseOpener(),
            commandRunner,
            StandardLogging(),
            fileOpener,
            OwnerIdentityStore(buildMemoryDatabase()),
            ShareStore(buildMemoryDatabase()),
            InboundWriteStore(buildMemoryDatabase()),
            JointHabitStore(buildMemoryDatabase())
        ).importHabitsFromFile(userFile)
    }
}
