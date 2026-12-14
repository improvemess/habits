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

package org.isoron.uhabits.core.ui.screens.habits.show.views

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.models.Amount
import org.isoron.uhabits.core.models.CheatDayEvaluator
import org.isoron.uhabits.core.models.CheatDayHistory
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Entry.Companion.SKIP
import org.isoron.uhabits.core.models.Entry.Companion.YES_AUTO
import org.isoron.uhabits.core.models.Entry.Companion.YES_MANUAL
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.timeOfDayForStorage
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.callbacks.CheckMarkDialogCallback
import org.isoron.uhabits.core.ui.callbacks.NumberPickerCallback
import org.isoron.uhabits.core.ui.screens.habits.list.ZzState
import org.isoron.uhabits.core.ui.screens.habits.list.zzStates
import org.isoron.uhabits.core.ui.views.HistoryChart
import org.isoron.uhabits.core.ui.views.HistoryChart.Square.BRIDGED
import org.isoron.uhabits.core.ui.views.HistoryChart.Square.DIMMED
import org.isoron.uhabits.core.ui.views.HistoryChart.Square.FAILED
import org.isoron.uhabits.core.ui.views.HistoryChart.Square.GREY
import org.isoron.uhabits.core.ui.views.HistoryChart.Square.HATCHED
import org.isoron.uhabits.core.ui.views.HistoryChart.Square.HATCHED_GRAY
import org.isoron.uhabits.core.ui.views.HistoryChart.Square.OFF
import org.isoron.uhabits.core.ui.views.HistoryChart.Square.ON
import org.isoron.uhabits.core.ui.views.OnDateClickedListener
import org.isoron.uhabits.core.ui.views.Theme
import kotlin.math.roundToInt

data class HistoryCardState(
    val color: PaletteColor,
    val firstWeekday: DayOfWeek,
    val series: List<HistoryChart.Square>,
    val defaultSquare: HistoryChart.Square,
    val notesIndicators: List<Boolean>,
    val theme: Theme,
    val today: LocalDate
)

class HistoryCardPresenter(
    val commandRunner: CommandRunner,
    val habit: Habit,
    val habitList: HabitList,
    val preferences: Preferences,
    val screen: Screen
) : OnDateClickedListener {

    override fun onDateLongPress(date: LocalDate) {
        screen.showFeedback()
        if (habit.isNumerical) {
            showNumberPopup(date)
        } else {
            if (preferences.isShortToggleEnabled) {
                showCheckmarkPopup(date)
            } else {
                toggle(date)
            }
        }
    }

    override fun onDateShortPress(date: LocalDate) {
        screen.showFeedback()
        if (habit.isNumerical) {
            showNumberPopup(date)
        } else {
            if (preferences.isShortToggleEnabled) {
                toggle(date)
            } else {
                showCheckmarkPopup(date)
            }
        }
    }

    private fun showCheckmarkPopup(date: LocalDate) {
        val entry = habit.computedEntries.get(date)
        screen.showCheckmarkPopup(
            entry.value,
            entry.notes,
            habit.color,
            habit.isNegative,
            habit.isUnknownAllowedOn(date),
            entry.timeOfDay
        ) { newValue, newNotes, newTime ->
            commandRunner.run(
                CreateRepetitionCommand(
                    habitList,
                    habit,
                    date,
                    newValue,
                    newNotes,
                    timeOfDay = newTime,
                    captureTime = preferences.saveTimeOfDay
                )
            )
        }
    }

    private fun toggle(date: LocalDate) {
        val entry = habit.computedEntries.get(date)
        // Tapping a "zz" day checks it; checking it again leads back to "zz"
        val nextValue = if (entry.value == SKIP) {
            Entry.YES_MANUAL
        } else {
            Entry.nextToggleValue(
                value = entry.value,
                isBeforeCreation = habit.isUnknownAllowedOn(date)
            )
        }
        commandRunner.run(
            CreateRepetitionCommand(
                habitList,
                habit,
                date,
                nextValue,
                entry.notes,
                captureTime = preferences.saveTimeOfDay
            )
        )
    }

    private fun showNumberPopup(date: LocalDate) {
        val entry = habit.computedEntries.get(date)
        val oldValue = entry.value
        screen.showNumberPopup(
            value = oldValue / 1000.0,
            notes = entry.notes,
            allowUnknown = habit.isUnknownAllowedOn(date),
            timeOfDay = entry.timeOfDay,
            isDuration = habit.isDuration,
            isTimeOfDay = habit.isTimeOfDay,
            unit = habit.unit,
            amounts = entry.amounts,
            timerHabitId = habit.id.takeIf { habit.supportsTimer && date == getToday() },
            color = habit.color
        ) { newValue: Double, newNotes: String, newTime: Int? ->
            var thousands = (newValue * 1000).roundToInt()
            if (habit.isTimeOfDay && thousands >= 0) {
                thousands = timeOfDayForStorage(thousands / 1000, preferences.midnightDelayHours).coerceAtLeast(1) * 1000
            }
            commandRunner.run(
                CreateRepetitionCommand(
                    habitList,
                    habit,
                    date,
                    thousands,
                    newNotes,
                    timeOfDay = newTime,
                    captureTime = preferences.saveTimeOfDay
                )
            )
        }
    }

    fun onClickEditButton() {
        screen.showHistoryEditorDialog(this)
    }

    companion object {
        fun buildState(
            habit: Habit,
            firstWeekday: DayOfWeek,
            theme: Theme,
            cheatDayHistory: CheatDayHistory = CheatDayHistory()
        ): HistoryCardState {
            val shown = habit.overall
            val today = getToday()
            val oldest = shown.computedEntries.getKnown().lastOrNull()?.date ?: today
            val entries = shown.computedEntries.getByInterval(oldest, today)
            // Every day that does not affect the streak looks the same; only the color differs
            val zz = zzStates(shown, oldest, today)
            fun zzSquare(index: Int) = when (zz.getOrNull(index)) {
                null, ZzState.NONE -> null
                ZzState.STREAK -> HATCHED
                ZzState.GRAY -> HATCHED_GRAY
            }
            // Days a cheat day bridged (see #180): display only, the day stays a miss
            // A relapse of a habit to quit stays visible in red, so only regular habits are marked
            val bridged = if (habit.isNegative) emptyList() else CheatDayEvaluator.forHabit(shown, cheatDayHistory, today, firstWeekday).bridged
            fun isBridged(index: Int): Boolean {
                val entry = entries[index]
                return entry.value != SKIP && !entry.completed && bridged.any { entry.date in it }
            }
            val series = if (habit.isNumerical) {
                entries.mapIndexed { index, it ->
                    when {
                        it.value == SKIP -> zzSquare(index) ?: HATCHED_GRAY
                        habit.isNegative && !it.completed && it.value > 0 -> FAILED
                        (it.completed && it.value > 0) -> ON
                        it.completed -> DIMMED
                        it.value > 0 -> GREY
                        else -> OFF
                    }
                }
            } else {
                entries.mapIndexed { index, it ->
                    when (it.value) {
                        // Joint habit: done by the user, but not by everyone or not known yet
                        YES_MANUAL -> if (habit.joint != null && (!it.completed || it.date in shown.jointPendingDays)) DIMMED else ON
                        YES_AUTO, SKIP -> zzSquare(index) ?: HATCHED_GRAY
                        Entry.NO -> if (habit.isNegative) FAILED else OFF
                        else -> OFF
                    }
                }
            }
            val markedSeries = if (bridged.isEmpty()) series else series.mapIndexed { index, square -> if (isBridged(index)) BRIDGED else square }
            val notesIndicators = entries.map {
                when (it.notes) {
                    "" -> false
                    else -> true
                }
            }

            return HistoryCardState(
                color = habit.color,
                firstWeekday = firstWeekday,
                today = today,
                theme = theme,
                series = markedSeries,
                defaultSquare = OFF,
                notesIndicators = notesIndicators
            )
        }
    }

    interface Screen {
        fun showHistoryEditorDialog(listener: OnDateClickedListener)
        fun showFeedback()
        fun showNumberPopup(
            value: Double,
            notes: String,
            allowUnknown: Boolean = true,
            timeOfDay: Int? = null,
            isDuration: Boolean = false,
            isTimeOfDay: Boolean = false,
            unit: String = "",
            amounts: List<Amount> = emptyList(),
            timerHabitId: Long? = null,
            color: PaletteColor,
            callback: NumberPickerCallback
        )

        fun showCheckmarkPopup(
            selectedValue: Int,
            notes: String,
            color: PaletteColor,
            isNegative: Boolean = false,
            allowUnknown: Boolean = true,
            timeOfDay: Int? = null,
            callback: CheckMarkDialogCallback
        )
    }
}
