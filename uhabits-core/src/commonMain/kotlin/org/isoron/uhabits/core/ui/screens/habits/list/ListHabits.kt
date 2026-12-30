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

import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getFirstWeekday
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.models.CategoryDay
import org.isoron.uhabits.core.models.CategoryProgress
import org.isoron.uhabits.core.models.CategoryProgressResult
import org.isoron.uhabits.core.models.CheatDayEvaluator
import org.isoron.uhabits.core.models.CheatDayHistory
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.EntryList
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitList.Order
import org.isoron.uhabits.core.models.HabitMatcher
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.StreakDisplay
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.ui.views.Theme

data class ListHabitsState(
    val items: List<HabitCardState>,
    val hasHabits: Boolean,
    val primaryOrder: Order,
    val secondaryOrder: Order,
    val isSortable: Boolean,
    val checkmarkCount: Int,
    val theme: Theme,
    val showStreak: Boolean = false,
    /** Every category in header order, with its collapsed state (see #198). Only those with habits in [items] are shown. */
    val categories: List<CategoryHeader> = emptyList()
)

object ListHabitsPresenter {
    fun buildState(
        allHabits: HabitList,
        filter: HabitMatcher?,
        primaryOrder: Order,
        secondaryOrder: Order,
        checkmarkCount: Int,
        theme: Theme,
        showStreak: Boolean = false,
        /** UUIDs of habits shared with friends; their cards get a marker. */
        sharedHabits: Set<String> = emptySet(),
        /** Global cheat days level history (see #20). */
        cheatDayHistory: CheatDayHistory = CheatDayHistory(),
        /** Collapsed state of the virtual "Uncategorized" category (see #411). */
        uncategorizedCollapsed: Boolean = false,
        /** Private mode is on: habits marked "blur in private mode" get a blurred name (see #241). */
        privateMode: Boolean = false
    ): ListHabitsState {
        val view = allHabits.getFiltered(filter)
        view.primaryOrder = primaryOrder
        view.secondaryOrder = secondaryOrder

        val items = mutableListOf<HabitCardState>()
        for (habit in view) {
            val id = habit.id ?: continue
            items.add(cardState(habit, id, checkmarkCount, isShared = habit.uuid in sharedHabits, cheatDayHistory = cheatDayHistory, privateMode = privateMode))
        }
        return ListHabitsState(
            items = items,
            hasHabits = !allHabits.isEmpty,
            primaryOrder = primaryOrder,
            secondaryOrder = secondaryOrder,
            isSortable = primaryOrder == Order.BY_POSITION,
            checkmarkCount = checkmarkCount,
            theme = theme,
            showStreak = showStreak,
            categories = categoryHeaders(allHabits, checkmarkCount, cheatDayHistory, uncategorizedCollapsed)
        )
    }

    /**
     * Every category with its derived check mark, history and streak (see #199). They always look at
     * all habits of the category, not at the ones a filter leaves visible, so that hiding the done
     * habits does not change the state of a category. Every habit is evaluated once, however many
     * categories it is in.
     */
    internal fun categoryHeaders(allHabits: HabitList, days: Int, cheatDayHistory: CheatDayHistory, uncategorizedCollapsed: Boolean = false): List<CategoryHeader> {
        val categories = allHabits.categories.getAll().filter { it.id != null }
        if (categories.isEmpty()) return emptyList()
        val today = getToday()
        val firstWeekday = getFirstWeekday()
        val perHabit = HashMap<Long, List<CategoryDay>>()
        val habits = allHabits.getFiltered(HabitMatcher()).toList()
        for (habit in habits) {
            val id = habit.id ?: continue
            perHabit[id] = CategoryProgress.habitDays(habit.overall, today, cheatDayHistory, firstWeekday, days)
        }
        val real = categories.map { category ->
            val memberHabits = habits.filter { h -> h.categories.any { it.id == category.id } }
            val members = memberHabits.mapNotNull { perHabit[it.id] }
            val display = category.streakDisplay
            val score = if (display == StreakDisplay.SCORE) {
                CategoryProgress.score(memberHabits.map { it.overall }, today)
            } else {
                0.0
            }
            CategoryHeader(category.id!!, category.name, category.collapsed, CategoryProgress.combine(members, days), display, score)
        }
        // The virtual "Uncategorized" category (see #411) only exists next to real ones
        val looseHabits = habits.filter { it.categories.isEmpty() }
        if (looseHabits.isEmpty()) return real
        val loose = looseHabits.mapNotNull { perHabit[it.id] }
        val other = allHabits.categories.getOther()
        val uncategorized = CategoryHeader(CategoryHeader.UNCATEGORIZED_ID, other.name, uncategorizedCollapsed, CategoryProgress.combine(loose, days))
        // It sits before the real category at its position (see #547)
        val at = other.position.coerceIn(0, real.size)
        return real.subList(0, at) + uncategorized + real.subList(at, real.size)
    }

    /**
     * The card of one habit with its last [checkmarkCount] days. Also used for
     * friends' habits, which are shown with the same cards (read-only).
     */
    fun cardState(
        habit: Habit,
        id: Long,
        checkmarkCount: Int,
        isShared: Boolean = false,
        cheatDayHistory: CheatDayHistory = CheatDayHistory(),
        privateMode: Boolean = false
    ): HabitCardState {
        val today = getToday()
        val dateFrom = today.minus(checkmarkCount - 1)
        // A joint habit shows what all members did; the values stay the own ones (see #444)
        val shown = habit.overall
        val score = shown.scores[today].value
        val streakUnit = habit.streakUnit ?: StreakUnit.defaultFor(habit.effectiveFrequency)
        val cheatDays = CheatDayEvaluator.forHabit(shown, cheatDayHistory, today, getFirstWeekday())
        val streak = cheatDays.count
        // A manually skipped day keeps the streak alive, but it is not "done". During a pause
        // the flame stays colored (if there is a streak); on the first day after the pause it
        // is gray again until the streak is continued or lapses.
        val skippedToday = shown.computedEntries.get(today).value == Entry.SKIP
        // In weeks or months the streak only counts completed periods; until the first one is
        // complete there is no streak yet and the flame stays gray at 0.
        val streakDoneToday = cheatDays.alive && shown.computedEntries.get(today).completed &&
            (streakUnit == StreakUnit.DAYS || streak > 0) &&
            (!skippedToday || (streak > 0 && (habit.pauses.isPaused(today) || habit.autoPauseDays.isAutoPaused(today))))
        val entries = shown.computedEntries.getByInterval(dateFrom, today)
        return HabitCardState(
            id = id,
            name = habit.name,
            color = habit.color,
            unit = habit.unit,
            isNumerical = habit.isNumerical,
            hasTarget = habit.hasTarget,
            hasStreak = habit.hasStreak,
            streakDisplay = habit.streakDisplay,
            isDuration = habit.isDuration,
            isTimeOfDay = habit.isTimeOfDay,
            isNegative = habit.isNegative,
            archived = habit.isArchived,
            score = score,
            checkmarks = entries.map { it.value },
            completed = entries.map { it.completed },
            notes = entries.map { it.notes },
            zz = if (habit.tracksProgression) progressionZz(entries, today) else zzStates(shown, dateFrom, today),
            proposal = if (habit.tracksProgression && habit.computedEntries.get(today).value == Entry.UNKNOWN) habit.lastValueBefore(today) else null,
            // A relapse of a habit to quit stays visible in red, so only regular habits are marked
            bridged = if (cheatDays.bridged.isEmpty() || habit.isNegative) {
                emptyList()
            } else {
                // The own check mark stays, also where a joint habit was bridged by somebody else
                entries.map {
                    !it.completed && it.value != Entry.SKIP && (habit.isNumerical || it.value != Entry.YES_MANUAL) &&
                        cheatDays.bridged.any { unit -> it.date in unit }
                }
            },
            category = habit.primaryCategoryName,
            categoryIds = habit.categories.mapNotNull { it.id },
            streak = streak,
            streakUnit = streakUnit,
            streakDoneToday = streakDoneToday,
            beforeCreation = if (habit.creationDay != null) {
                entries.map { habit.isUnknownAllowedOn(it.date) }
            } else {
                emptyList()
            },
            isShared = isShared,
            together = habit.joint?.let { joint ->
                joint.now?.takeIf { it.waitingForOthers }?.let { now ->
                    TogetherState(now.done, now.total, now.missing.mapNotNull { id -> habit.team?.nameOf(id) })
                }
            },
            blurred = privateMode && habit.privateBlur
        )
    }
}

data class HabitCardState(
    val id: Long,
    val name: String,
    val color: PaletteColor,
    val unit: String,
    val isNumerical: Boolean,
    /** False for measurable habits that only record values (see #166): no score, streak or goal color. */
    val hasTarget: Boolean = true,
    /** False when the streak is hidden for this habit (see #227): no flame, the score ring shows instead. */
    val hasStreak: Boolean = true,
    /** What the indicator slot shows: flame, score ring or nothing (see #272). */
    val streakDisplay: StreakDisplay = StreakDisplay.DEFAULT,
    /** Values are minutes and shown as h:mm (see #167). */
    val isDuration: Boolean = false,
    val isTimeOfDay: Boolean = false,
    val isNegative: Boolean = false,
    val archived: Boolean,
    val score: Double,
    val checkmarks: List<Int>,
    val completed: List<Boolean>,
    val notes: List<String>,
    /** Per day: whether it is shown as "zz" (see [ZzState]); empty if no day is. */
    val zz: List<ZzState> = emptyList(),
    /** Last value before today, shown in gray until a value is entered today; only for habits that track their progression (see #220). */
    val proposal: Double? = null,
    /** Per day: a missed day (or unit) that a cheat day bridged, shown with an outlined check (see #180); empty if none is. */
    val bridged: List<Boolean> = emptyList(),
    /** Per day: lies before the creation day of the habit; empty when it has none (see #70). */
    val beforeCreation: List<Boolean> = emptyList(),
    val category: String,
    /** Ids of all categories the habit is filed under; it is listed under each of them (see #198). */
    val categoryIds: List<Long> = emptyList(),
    val streak: Int = 0,
    val streakUnit: StreakUnit = StreakUnit.DAYS,
    val streakDoneToday: Boolean = false,
    val isShared: Boolean = false,
    /** The name is blurred: private mode is on and the habit is marked (see #241). */
    val blurred: Boolean = false,
    /** Joint habit that the user has done in the running unit while others have not (see #444). */
    val together: TogetherState? = null
)

/** [done] of [total] members of a joint habit did it; [missing] are the names of the others. */
data class TogetherState(val done: Int, val total: Int, val missing: List<String>)

/**
 * How a day is shown: "zz" stands for every day that is passed over without affecting the streak.
 * It does not break it and does not count towards it, no matter why (pause, weekday on which the
 * habit is not due, covered by the weekly or monthly goal, or skipped by hand).
 */
enum class ZzState {
    /** A normal day. */
    NONE,

    /** A "zz" that continues a streak: shown in the habit color. */
    STREAK,

    /** A "zz" without a running streak: shown gray. */
    GRAY
}

private const val ZZ_LOOKBACK_DAYS = 366

/**
 * Returns the [ZzState] of every day from [today] back to [from] (newest first). A "zz" day
 * continues a streak if a day that was actually performed lies before it in the same unbroken run
 * of completed days.
 */
fun zzStates(habit: Habit, from: LocalDate, today: LocalDate): List<ZzState> {
    // Days that the user checked themselves are never "zz"
    fun isZz(e: Entry) = e.value == Entry.SKIP || (e.value == Entry.YES_AUTO && !habit.isNumerical)
    val entries = habit.computedEntries.getByInterval(from.minus(ZZ_LOOKBACK_DAYS), today)
    if (entries.none { isZz(it) }) return emptyList()
    val result = ArrayList<ZzState>(entries.size)
    var performedInRun = false
    for (entry in entries.asReversed()) {
        result.add(
            when {
                !entry.completed -> {
                    performedInRun = false
                    ZzState.NONE
                }
                isZz(entry) -> if (performedInRun) ZzState.STREAK else ZzState.GRAY
                else -> {
                    performedInRun = true
                    ZzState.NONE
                }
            }
        )
    }
    result.reverse()
    return result.take(from.daysUntil(today) + 1)
}

/**
 * Counts the days in [from]..[to] on which the habit was actually performed. Days that are only
 * covered because the frequency does not require a repetition (YES_AUTO) and skipped days keep
 * a streak alive, but do not increase its number.
 */
internal fun countPerformedDays(habit: Habit, from: LocalDate, to: LocalDate): Int {
    return habit.computedEntries.getByInterval(from, to).count {
        when {
            habit.isNumerical -> it.completed && it.value != Entry.SKIP
            else -> it.value == Entry.YES_MANUAL
        }
    }
}

/**
 * Number shown on the streak flame: performed days for [StreakUnit.DAYS], otherwise the streak
 * converted to weeks or months. Only the display changes; which days belong to the streak is always
 * decided by the frequency, so switching the unit never revives a broken streak.
 */
internal fun countStreak(habit: Habit, from: LocalDate, to: LocalDate, unit: StreakUnit): Int {
    if (unit == StreakUnit.DAYS) return countPerformedDays(habit, from, to)
    val calendar = EntryList.isCalendarPeriod(habit.effectiveFrequency, habit.calendarPeriod)
    val matchesGoal = StreakUnit.matchesGoal(habit.effectiveFrequency, unit)
    if (matchesGoal && !calendar) {
        // Only full weeks or months count, also with the days the goal filled in: 6 check marks in a
        // row of a "3 times per week" goal span about 10 days, which is one week, not two. The one
        // exception is a goal that was just reached while the streak is shorter than a period (the
        // rest of its period still lies in the future): that is already 1.
        val periodLength = unit.days
        val fullPeriods = (from.daysUntil(to) + 1) / periodLength
        val goalReached = countPerformedDays(habit, from, to) >= maxOf(1, habit.effectiveFrequency.numerator)
        return maxOf(fullPeriods, if (goalReached) 1 else 0)
    }
    return StreakUnit.convert(
        from = from,
        to = to,
        unit = unit,
        calendar = calendar,
        firstWeekday = getFirstWeekday()
    )
}

/**
 * [ZzState] of the days of a habit that tracks its progression (see #220): a past day without an
 * entry is shown as a gray "zz" instead of 0. Today stays open, since a value can still be entered.
 * Newest day first, like [entries]; empty if no day is "zz".
 */
internal fun progressionZz(entries: List<Entry>, today: LocalDate): List<ZzState> {
    val result = entries.map { if (it.value == Entry.UNKNOWN && it.date != today) ZzState.GRAY else ZzState.NONE }
    return if (result.any { it != ZzState.NONE }) result else emptyList()
}

/**
 * A category header of the habit list. [progress] is derived from the habits of the category (see #199):
 * [CategoryProgressResult.today] is the check mark, [CategoryProgressResult.history] the row under the
 * header (newest day first, one entry per day column) and [CategoryProgressResult.streak] the small
 * streak in the header.
 */
data class CategoryHeader(
    val id: Long,
    val name: String,
    val collapsed: Boolean,
    val progress: CategoryProgressResult = CategoryProgressResult(emptyList(), 0),
    /** What the header shows (see #414): the streak, the score ring or nothing. */
    val streakDisplay: StreakDisplay = StreakDisplay.STREAK,
    /** The score of the category, 0 to 1; only computed when [streakDisplay] is [StreakDisplay.SCORE]. */
    val score: Double = 0.0
) {
    /** The virtual "Uncategorized" header (see #411); its [name] is empty for the default, which the UI localizes (see #547). */
    val isUncategorized: Boolean get() = id == UNCATEGORIZED_ID

    companion object {
        /** Real category ids start at 1, so 0 can stand for "no category". */
        const val UNCATEGORIZED_ID = 0L
    }
}
