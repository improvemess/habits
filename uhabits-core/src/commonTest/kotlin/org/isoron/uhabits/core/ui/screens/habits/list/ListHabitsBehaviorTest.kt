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
package org.isoron.uhabits.core.ui.screens.habits.list

import dev.mokkery.answering.calls
import dev.mokkery.answering.returns
import dev.mokkery.answering.throws
import dev.mokkery.every
import dev.mokkery.matcher.any
import dev.mokkery.mock
import dev.mokkery.spy
import dev.mokkery.verify
import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.UserFile
import org.isoron.platform.time.getToday
import org.isoron.platform.time.setTimeOfDay
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.callbacks.NumberPickerCallback
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import dev.mokkery.verify.VerifyMode.Companion.not as notCalled

class ListHabitsBehaviorTest : BaseUnitTest() {
    private val dirFinder: ListHabitsBehavior.DirFinder = mock()

    private val prefs: Preferences = mock()
    private lateinit var behavior: ListHabitsBehavior

    private val screen: ListHabitsBehavior.Screen = mock()
    private lateinit var habit1: Habit
    private lateinit var habit2: Habit

    private var capturedPicker: NumberPickerCallback? = null

    private val bugReporter: ListHabitsBehavior.BugReporter = mock()

    @BeforeTest
    override fun setUp() {
        super.setUp()
        habit1 = fixtures.createShortHabit()
        habit2 = fixtures.createNumericalHabit()
        habitList.add(habit1)
        habitList.add(habit2)
        habitList = spy(habitList)
        behavior = ListHabitsBehavior(
            habitList,
            dirFinder,
            taskRunner,
            screen,
            commandRunner,
            prefs,
            bugReporter
        )
    }

    @Test
    fun testOnEdit() {
        val today = getToday()
        every {
            screen.showNumberPopup(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } calls { args ->
            capturedPicker = args.arg<NumberPickerCallback>(10)
            Unit
        }
        behavior.onEdit(habit2.id!!, today, 0f, 0f)
        verify {
            screen.showNumberPopup(0.1, "", false, null, false, false, any(), emptyList(), any(), any(), any())
        }
        capturedPicker!!.onNumberPicked(100.0, "", Entry.TIME_UNCHANGED)
        assertEquals(100000, habit2.computedEntries.get(today).value)
    }

    @Test
    fun testOnIncrement_addsStepAndUndoRestoresValue() {
        val today = getToday()
        habit2.stepSize = 0.2
        var undo: (() -> Unit)? = null
        every { screen.showIncrementUndo(any(), any(), any()) } calls { args ->
            undo = args.arg<() -> Unit>(2)
            Unit
        }
        behavior.onIncrement(habit2.id!!, today, 0f, 0f)
        assertEquals(300, habit2.computedEntries.get(today).value)
        behavior.onIncrement(habit2.id!!, today, 0f, 0f)
        assertEquals(500, habit2.computedEntries.get(today).value)
        undo!!.invoke()
        assertEquals(300, habit2.computedEntries.get(today).value)
    }

    @Test
    fun testOnIncrement_startsFromZeroOnEmptyDay() {
        val day = getToday().minus(30)
        every { screen.showIncrementUndo(any(), any(), any()) } returns Unit
        behavior.onIncrement(habit2.id!!, day, 0f, 0f)
        assertEquals(1000, habit2.computedEntries.get(day).value)
    }

    @Test
    fun testOnIncrement_ignoresYesNoHabits() {
        val today = getToday()
        val before = habit1.computedEntries.get(today).value
        behavior.onIncrement(habit1.id!!, today, 0f, 0f)
        assertEquals(before, habit1.computedEntries.get(today).value)
    }

    private fun progressionHabit(): Habit {
        val habit = fixtures.createEmptyNumericalHabit(NumericalHabitType.AT_LEAST)
        habit.trackProgression = true
        habit.stepSize = 0.5
        habit.originalEntries.add(Entry(getToday().minus(10), 80_000))
        habit.originalEntries.add(Entry(getToday().minus(3), 79_000))
        habitList.add(habit)
        habit.recompute()
        return habit
    }

    @Test
    fun testTrackProgression_firstDoubleTapAdoptsTheLastValueThenAddsSteps() {
        val habit = progressionHabit()
        every { screen.showIncrementUndo(any(), any(), any()) } returns Unit
        behavior.onIncrement(habit.id!!, getToday(), 0f, 0f)
        assertEquals(79_000, habit.computedEntries.get(getToday()).value)
        behavior.onIncrement(habit.id!!, getToday(), 0f, 0f)
        assertEquals(79_500, habit.computedEntries.get(getToday()).value)
    }

    @Test
    fun testTrackProgression_pastDayAdoptsTheLastValueBeforeThatDay() {
        val habit = progressionHabit()
        every { screen.showIncrementUndo(any(), any(), any()) } returns Unit
        behavior.onIncrement(habit.id!!, getToday().minus(5), 0f, 0f)
        assertEquals(80_000, habit.computedEntries.get(getToday().minus(5)).value)
    }

    @Test
    fun testTrackProgression_withoutEarlierValueBehavesAsBefore() {
        val habit = progressionHabit()
        every { screen.showIncrementUndo(any(), any(), any()) } returns Unit
        behavior.onIncrement(habit.id!!, getToday().minus(20), 0f, 0f)
        assertEquals(500, habit.computedEntries.get(getToday().minus(20)).value)
    }

    @Test
    fun testTrackProgression_offByDefaultStartsFromZero() {
        val habit = progressionHabit()
        habit.trackProgression = false
        every { screen.showIncrementUndo(any(), any(), any()) } returns Unit
        behavior.onIncrement(habit.id!!, getToday(), 0f, 0f)
        assertEquals(500, habit.computedEntries.get(getToday()).value)
    }

    @Test
    fun testTrackProgression_dialogProposesTheLastValueBeforeTheDay() {
        val habit = progressionHabit()
        every { screen.showNumberPopup(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } calls { Unit }
        behavior.onEdit(habit.id!!, getToday(), 0f, 0f)
        verify { screen.showNumberPopup(79.0, "", false, null, false, false, any(), emptyList(), any(), any(), any()) }
        behavior.onEdit(habit.id!!, getToday().minus(5), 0f, 0f)
        verify { screen.showNumberPopup(80.0, "", false, null, false, false, any(), emptyList(), any(), any(), any()) }
    }

    @Test
    fun testOnExportCSV() = runTest {
        val outputDir = createTempDir()
        every { dirFinder.getCSVOutputDir() } returns outputDir
        behavior.onExportCSV()
        taskRunner.await()
        verify { screen.showSendFileScreen(any()) }
        val files = outputDir.listFiles()
        assertEquals(1, files!!.size)
    }

    @Test
    fun testOnExportCSV_fail() = runTest {
        val mockDir: UserFile = mock()
        every { mockDir.resolve(any()) } throws RuntimeException("not writable")
        every { dirFinder.getCSVOutputDir() } returns mockDir
        behavior.onExportCSV()
        taskRunner.await()
        verify { screen.showMessage(ListHabitsBehavior.Message.COULD_NOT_EXPORT) }
    }

    @Test
    fun testOnHabitClick() {
        behavior.onClickHabit(habit1.id!!)
        verify { screen.showHabitScreen(habit1.id!!) }
    }

    @Test
    fun testReorderHabit() {
        habitList.primaryOrder = HabitList.Order.BY_POSITION
        behavior.reorderHabit(habit2.id!!, habit1.id!!, true, "")
        assertEquals(habit2, habitList.getByPosition(0))
        assertEquals(habit1, habitList.getByPosition(1))
    }

    @Test
    fun testReorderHabit_crossCategory() {
        habitList.primaryOrder = HabitList.Order.BY_POSITION
        habit1.categories = listOfNotNull(habitList.categories.getOrCreate("A"))
        habit1.position = 0
        habit2.categories = listOfNotNull(habitList.categories.getOrCreate("B"))
        habit2.position = 1
        habitList.update(listOf(habit1, habit2))
        behavior.reorderHabit(habit2.id!!, habit1.id!!, true, "A")
        assertEquals("A", habit2.primaryCategoryName)
        assertEquals(habit2, habitList.getByPosition(0))
        assertEquals(habit1, habitList.getByPosition(1))
    }

    @Test
    fun testReorderHabit_refIdNull_categoryOnly() {
        habitList.primaryOrder = HabitList.Order.BY_POSITION
        habit1.categories = listOfNotNull(habitList.categories.getOrCreate("A"))
        habit1.position = 0
        habit2.categories = listOfNotNull(habitList.categories.getOrCreate("B"))
        habit2.position = 1
        habitList.update(listOf(habit1, habit2))
        behavior.reorderHabit(habit2.id!!, null, false, "A")
        assertEquals("A", habit2.primaryCategoryName)
        assertEquals(habit1, habitList.getByPosition(0))
        assertEquals(habit2, habitList.getByPosition(1))
    }

    @Test
    fun testOnCreateHabitInCategory_opensCreateFlowWithTheCategory() {
        every { screen.showCreateHabitInCategory(any()) } returns Unit
        behavior.onCreateHabitInCategory("Health")
        verify { screen.showCreateHabitInCategory("Health") }
    }

    @Test
    fun testOnToggleCategory_collapsesAndExpands() {
        val sport = habitList.categories.getOrCreate("Sport")!!
        behavior.onToggleCategory("Sport")
        assertTrue(sport.collapsed)
        behavior.onToggleCategory("Sport")
        assertFalse(sport.collapsed)
    }

    @Test
    fun testOnCategoryMenu_offersSettingsMoveAndDelete() {
        habitList.categories.getOrCreate("A")
        var action: ((CategoryAction) -> Unit)? = null
        every { screen.showCategoryMenu(any(), any()) } calls { args ->
            assertEquals("A", args.arg<String>(0))
            action = args.arg<(CategoryAction) -> Unit>(1)
            Unit
        }
        every { screen.startCategoryMove(any()) } calls { Unit }
        behavior.onCategoryMenu("A")
        action!!.invoke(CategoryAction.MOVE)
        verify { screen.startCategoryMove("A") }
    }

    @Test
    fun testOnCategoriesReordered_appliesTheDraggedOrder() {
        habitList.categories.getOrCreate("A")
        habitList.categories.getOrCreate("B")
        habitList.categories.getOrCreate("C")
        behavior.onCategoriesReordered(listOf("C", "A", "B"))
        assertEquals(listOf("C", "A", "B"), habitList.categories.getAll().map { it.name })
    }

    @Test
    fun testOnCategoriesReordered_categoriesWithoutRowKeepTheirPlace() {
        habitList.categories.getOrCreate("A")
        habitList.categories.getOrCreate("Empty")
        habitList.categories.getOrCreate("C")
        // only A and C are shown; C is dragged above A
        behavior.onCategoriesReordered(listOf("C", "A"))
        assertEquals(listOf("C", "Empty", "A"), habitList.categories.getAll().map { it.name })
    }

    @Test
    fun testOnCategoriesReordered_otherCategoryCanBeMoved() {
        habitList.categories.getOrCreate("A")
        habitList.categories.getOrCreate("B")
        // Other starts first; dragged below B
        behavior.onCategoriesReordered(listOf("A", "B", ""))
        assertEquals(listOf("A", "B"), habitList.categories.getAll().map { it.name })
        assertEquals(2, habitList.categories.getOther().position)
        behavior.onCategoriesReordered(listOf("A", "", "B"))
        assertEquals(1, habitList.categories.getOther().position)
    }

    @Test
    fun testOnOtherCategorySettings_renamesAndEmptyNameRestoresTheDefault() {
        habitList.categories.getOrCreate("A")
        var saved: ((String) -> Unit)? = null
        every { screen.showOtherCategorySettingsDialog(any(), any(), any()) } calls { args ->
            saved = args.arg<(String) -> Unit>(2)
            Unit
        }
        behavior.onOtherCategorySettings()
        saved!!.invoke(" Misc ")
        assertEquals("Misc", habitList.categories.getOther().name)
        saved!!.invoke("a") // taken by another category
        assertEquals("Misc", habitList.categories.getOther().name)
        saved!!.invoke("")
        assertEquals("", habitList.categories.getOther().name)
    }

    @Test
    fun testOnCategoryMenu_deleteRemovesOnlyTheCategory() {
        habit1.categories = listOfNotNull(habitList.categories.getOrCreate("Gone"))
        habitList.update(listOf(habit1))
        var action: ((CategoryAction) -> Unit)? = null
        var confirm: (() -> Unit)? = null
        every { screen.showCategoryMenu(any(), any()) } calls { args ->
            action = args.arg<(CategoryAction) -> Unit>(1)
            Unit
        }
        every { screen.showDeleteCategoryConfirmation(any(), any()) } calls { args ->
            confirm = args.arg<() -> Unit>(1)
            Unit
        }
        behavior.onCategoryMenu("Gone")
        action!!.invoke(CategoryAction.DELETE)
        assertEquals(1, habitList.categories.getAll().size) // nothing happens before the user confirms
        confirm!!.invoke()
        assertEquals(0, habitList.categories.getAll().size)
        assertEquals(emptyList(), habit1.categories)
        assertTrue(habitList.getById(habit1.id!!) != null)
    }

    @Test
    fun testOnCategorySettings_savesNameAndStreakDisplayTogether() {
        habit1.categories = listOfNotNull(habitList.categories.getOrCreate("Old"))
        habitList.categories.getOrCreate("Other")
        habitList.update(listOf(habit1))
        var saved: ((String, StreakDisplay) -> Unit)? = null
        every { screen.showCategorySettingsDialog(any(), any(), any(), any()) } calls { args ->
            assertEquals("Old", args.arg<String>(0))
            assertEquals(listOf("Other"), args.arg<List<String>>(2))
            saved = args.arg<(String, StreakDisplay) -> Unit>(3)
            Unit
        }
        behavior.onCategorySettings("Old")
        saved!!.invoke("New", StreakDisplay.NONE)
        assertEquals("New", habit1.primaryCategoryName)
        assertEquals(StreakDisplay.NONE, habitList.categories.getByName("New")!!.streakDisplay)
    }

    @Test
    fun testOnCategorySettings_changesOnlyWhatWasEdited() {
        val sport = habitList.categories.getOrCreate("Sport")!!
        var saved: ((String, StreakDisplay) -> Unit)? = null
        every { screen.showCategorySettingsDialog(any(), any(), any(), any()) } calls { args ->
            saved = args.arg<(String, StreakDisplay) -> Unit>(3)
            Unit
        }
        behavior.onCategorySettings("Sport")
        saved!!.invoke("Sport", StreakDisplay.SCORE)
        assertEquals(StreakDisplay.SCORE, sport.streakDisplay)
        assertEquals(listOf("Sport"), habitList.categories.getAll().map { it.name })
    }

    @Test
    fun testOnCategorySettings_ignoresEmptyAndTakenNames() {
        habitList.categories.getOrCreate("Sport")
        habitList.categories.getOrCreate("Work")
        var saved: ((String, StreakDisplay) -> Unit)? = null
        every { screen.showCategorySettingsDialog(any(), any(), any(), any()) } calls { args ->
            saved = args.arg<(String, StreakDisplay) -> Unit>(3)
            Unit
        }
        behavior.onCategorySettings("Sport")
        saved!!.invoke("  ", StreakDisplay.STREAK)
        saved!!.invoke("work", StreakDisplay.STREAK)
        assertEquals(listOf("Sport", "Work"), habitList.categories.getAll().map { it.name })
    }

    @Test
    fun testOnDeleteAllData_deletesNothingBeforeBothConfirmations() {
        var introContinue: (() -> Unit)? = null
        var finalConfirm: (() -> Unit)? = null
        every { screen.showDeleteAllDataIntro(any()) } calls { args ->
            introContinue = args.arg<() -> Unit>(0)
            Unit
        }
        every { screen.showDeleteAllDataFinalConfirmation(any()) } calls { args ->
            finalConfirm = args.arg<() -> Unit>(0)
            Unit
        }
        every { screen.onAllDataDeleted() } returns Unit
        every { prefs.clear() } returns Unit

        behavior.onDeleteAllData()
        assertEquals(2, habitList.size())
        assertTrue(finalConfirm == null)

        introContinue!!.invoke()
        assertEquals(2, habitList.size())
        verify(notCalled) { prefs.clear() }

        finalConfirm!!.invoke()
        assertEquals(0, habitList.size())
        verify { prefs.clear() }
        verify { screen.onAllDataDeleted() }
    }

    @Test
    fun testDeleteAllData_removesEntriesAndPauses() {
        every { screen.onAllDataDeleted() } returns Unit
        every { prefs.clear() } returns Unit
        assertFalse(habit1.originalEntries.getKnown().isEmpty())
        behavior.deleteAllData()
        assertTrue(habitList.isEmpty)
    }

    @Test
    fun testOnRepairDB() {
        behavior.onRepairDB()
        verify { habitList.repair() }
        verify { screen.showMessage(ListHabitsBehavior.Message.DATABASE_REPAIRED) }
    }

    @Test
    fun testOnSendBugReport() {
        every { bugReporter.getBugReport() } returns "hello"
        behavior.onSendBugReport()
        verify { bugReporter.dumpBugReportToFile() }
        verify { screen.showSendBugReportToDeveloperScreen("hello") }
        every { bugReporter.getBugReport() } throws RuntimeException()
        behavior.onSendBugReport()
        verify { screen.showMessage(ListHabitsBehavior.Message.COULD_NOT_GENERATE_BUG_REPORT) }
    }

    @Test
    fun testOnStartup_firstLaunch() {
        val today = getToday()
        every { prefs.isFirstRun } returns true
        behavior.onStartup()
        verify { prefs.isFirstRun = false }
        verify { prefs.updateLastHint(-1, today) }
        verify { screen.showIntroScreen() }
    }

    @Test
    fun testOnStartup_notFirstLaunch() {
        every { prefs.isFirstRun } returns false
        behavior.onStartup()
        verify { prefs.incrementLaunchCount() }
    }

    @Test
    fun testOnToggle() {
        assertTrue(habit1.isCompletedToday())
        behavior.onToggle(
            habitId = habit1.id!!,
            date = getToday(),
            value = Entry.NO,
            notes = "",
            x = 0f,
            y = 0f
        )
        assertFalse(habit1.isCompletedToday())
    }

    private fun timeHabit(): Habit {
        val habit = fixtures.createEmptyHabit()
        habit.type = HabitType.TIME_OF_DAY
        habit.targetType = NumericalHabitType.AT_MOST
        habit.targetValue = 7 * 60.0
        every { prefs.midnightDelayHours } returns 0
        habitList.add(habit)
        return habit
    }

    @Test
    fun testDoubleTapEntersTheCurrentTimeOfDay() {
        val habit = timeHabit()
        setTimeOfDay(6 * 60 + 40)
        try {
            behavior.onIncrement(habit.id!!, getToday(), 0f, 0f)
        } finally {
            setTimeOfDay(null)
        }
        assertEquals(400_000, habit.computedEntries.get(getToday()).value)
        assertTrue(habit.isCompletedToday())
    }

    @Test
    fun testDoubleTapOnADayWithATimeOpensThePicker() {
        val habit = timeHabit()
        habit.originalEntries.add(Entry(getToday(), 400_000))
        habit.recompute()
        every { screen.showNumberPopup(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } calls { Unit }
        behavior.onIncrement(habit.id!!, getToday(), 0f, 0f)
        verify { screen.showNumberPopup(400.0, "", false, null, true, true, any(), emptyList(), any(), any(), any()) }
        // The entered time stays
        assertEquals(400_000, habit.computedEntries.get(getToday()).value)
    }

    @Test
    fun testDoubleTapOnAPastDayOpensThePicker() {
        val habit = timeHabit()
        every { screen.showNumberPopup(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } calls { Unit }
        behavior.onIncrement(habit.id!!, getToday().minus(1), 0f, 0f)
        verify { screen.showNumberPopup(any(), any(), any(), any(), true, true, any(), any(), any(), any(), any()) }
        assertEquals(Entry.UNKNOWN, habit.computedEntries.get(getToday().minus(1)).value)
    }

    @Test
    fun testDoubleTapAfterMidnightBelongsToThePreviousDayWhenTheDayIsExtended() {
        val habit = timeHabit()
        habit.targetValue = 25 * 60.0
        every { prefs.midnightDelayHours } returns 3
        setTimeOfDay(30)
        try {
            behavior.onIncrement(habit.id!!, getToday(), 0f, 0f)
        } finally {
            setTimeOfDay(null)
        }
        // 00:30 is stored as 24:30
        assertEquals(1470_000, habit.computedEntries.get(getToday()).value)
    }

    @Test
    fun testDoubleTapAfterMidnightStaysWhenTheDayIsNotExtended() {
        val habit = timeHabit()
        every { prefs.midnightDelayHours } returns 0
        setTimeOfDay(30)
        try {
            behavior.onIncrement(habit.id!!, getToday(), 0f, 0f)
        } finally {
            setTimeOfDay(null)
        }
        assertEquals(30_000, habit.computedEntries.get(getToday()).value)
    }

    @Test
    fun testPickedTimeAfterMidnightIsStoredPastTwentyFourHours() {
        val habit = timeHabit()
        habit.targetValue = 24 * 60.0
        every { prefs.midnightDelayHours } returns 3
        every { prefs.saveTimeOfDay } returns false
        every { screen.showNumberPopup(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } calls { args ->
            args.arg<NumberPickerCallback>(10).onNumberPicked(30.0, "", null)
            Unit
        }
        behavior.onEdit(habit.id!!, getToday(), 0f, 0f)
        assertEquals(1470_000, habit.computedEntries.get(getToday()).value)
        // 24:30 is later than the target of 24:00, 23:00 is not
        assertFalse(habit.isCompletedToday())
    }
}
