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
package org.isoron.uhabits.core.models

import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getFirstWeekday
import org.isoron.platform.time.getToday
import kotlin.math.max
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Shown instead of the name of a private habit where blurring is not possible (see #241). */
const val PRIVATE_HABIT_NAME = "\u2022\u2022\u2022\u2022\u2022\u2022"

@OptIn(ExperimentalUuidApi::class)
data class Habit(
    var categories: List<Category> = emptyList(),
    /** Id of the [HabitCollection] this habit is shown in (see #290). */
    var listId: Long = HabitCollection.DEFAULT_ID,
    var color: PaletteColor = PaletteColor(8),
    var description: String = "",
    var frequency: Frequency = Frequency.DAILY,
    var id: Long? = null,
    var isArchived: Boolean = false,
    var name: String = "",
    var position: Int = 0,
    var reminder: Reminder? = null,
    var stepSize: Double = 1.0,
    var targetType: NumericalHabitType = NumericalHabitType.AT_LEAST,
    var targetValue: Double = 0.0,
    /** Upper bound (inclusive) of a [NumericalHabitType.BETWEEN] target; [targetValue] is the lower bound (see #224). */
    var targetValueUpper: Double = 0.0,
    var type: HabitType = HabitType.YES_NO,
    var unit: String = "",
    /** What [unit] and the values mean; durations are stored as minutes (see #167). */
    var unitKind: UnitKind = UnitKind.OWN,
    var uuid: String? = null,
    /** First day on which an avoided ("negative") habit counts as done; null for normal habits. */
    var negativeSince: LocalDate? = null,
    /** Day on which the habit was created; null for habits from before it was recorded (see #70). */
    var createdOn: LocalDate? = null,
    /** Whether a weekly goal counts per calendar week instead of per rolling 7 days (see #23). */
    var calendarPeriod: Boolean = false,
    /**
     * Measurable habit: [targetValue] is a threshold per day and [frequency] says on how many days of
     * the period it must be reached, instead of one sum per period (see #81).
     */
    var countDays: Boolean = false,
    /** Measurable habit that only records values: no target, score, streak or completion (see #166). */
    var recordOnly: Boolean = false,
    /** Unit of the streak flame; null means automatic, derived from the frequency (see #15). */
    var streakUnit: StreakUnit? = null,
    /** Fixed weekdays on which the habit is due, as a history; empty for the plain frequency (see #19). */
    var dueDays: DueDays = DueDays(),
    /** Whether [frequency] means "once every n units" instead of "x times in n days" (see #164). */
    var intervalMode: IntervalMode = IntervalMode.NONE,
    /** Health Connect record type this habit is filled in from automatically; null means manual (see #234). */
    var healthConnectDataType: HealthConnectDataType? = null,
    /** A different target per weekday, as a history; empty for the single [targetValue] (see #157). */
    var weeklyPlan: WeeklyPlan = WeeklyPlan(),
    /**
     * Measurable habit: proposes the last recorded value (gray, adopted by the first double tap) and shows
     * days without an entry as "zz" instead of 0 (see #220). For state values such as body weight.
     */
    var trackProgression: Boolean = false,
    /** What the list shows for this habit: streak, score or nothing; no streak hides the card and cheat days (see #227, #272). */
    var streakDisplay: StreakDisplay = StreakDisplay.DEFAULT,
    /** Cheat day level of this habit over time; no override means the global level applies (see #228). */
    var cheatDayOverrides: CheatDayOverrides = CheatDayOverrides(),
    /** Name and description are blurred while the private mode is on (see #241). */
    var privateBlur: Boolean = false,
    /** Pauses the habit automatically while the device is outside an area; off by default (see #230). */
    var autoPause: AutoPauseSettings = AutoPauseSettings(),
    val computedEntries: EntryList,
    val originalEntries: EntryList,
    val scores: ScoreList,
    val streaks: StreakList,
    val pauses: PauseList = PauseList(),
    /** The days on which the habit was paused automatically (see #230). */
    val autoPauseDays: AutoPauseDays = AutoPauseDays()
) {
    init {
        if (uuid == null) this.uuid = Uuid.random().toHexString()
    }

    var observable = ModelObservable()

    /** The members of a joint habit (see #444), null for other habits and while the user does not count yet. */
    var team: JointTeam? = null

    /** What the members did together; kept up to date by [recompute]. */
    var joint: JointProgress? = null
        private set

    /**
     * The habit as far as done together: the own values, but completion, score, streak and cheat days
     * of all members. For anything that is not joint, the habit itself. Reminders, "hide completed"
     * and sorting stay personal and use the habit.
     */
    val overall: Habit
        get() = joint?.view ?: this

    /** Set on [overall] views of joint habits: the result of all members, see [CheatDayEvaluator.forHabit]. */
    var jointCheatDays: CheatDayResult? = null
        private set

    /** Days of [overall] that are done as far as known, but wait for the data of another member. */
    var jointPendingDays: Set<LocalDate> = emptySet()
        private set

    /** First weekday if it is not the one of this device: a joint habit counts weeks as its creator does. */
    var weekStart: DayOfWeek? = null

    private val firstWeekdayOfHabit: DayOfWeek
        get() = team?.firstWeekday ?: weekStart ?: getFirstWeekday()

    val isNegative: Boolean
        get() = negativeSince != null

    /** First day that belongs to the habit: the start of an avoided habit, otherwise [createdOn]. */
    val creationDay: LocalDate?
        get() = negativeSince ?: createdOn

    /** The name as shown where it cannot be blurred (title, widgets, notifications): masked in private mode (see #241). */
    fun shownName(privateMode: Boolean): String = if (privateMode && privateBlur) PRIVATE_HABIT_NAME else name

    /** Whether the habit only records values and has no target (see #166). */
    val isRecordOnly: Boolean
        get() = isNumerical && recordOnly

    /**
     * Whether the last recorded value is proposed and days without an entry show as "zz" instead of 0
     * (see #220). Only for measurable habits with a plain number (not times of day).
     */
    val tracksProgression: Boolean
        get() = trackProgression && type == HabitType.NUMERICAL

    /**
     * The last value that was recorded before [date], or null if there is none. Days that were only
     * skipped or reset to "no entry" do not count.
     */
    fun lastValueBefore(date: LocalDate): Double? {
        val entry = originalEntries.getKnown().firstOrNull {
            date.isNewerThan(it.date) && it.value >= 0 && it.value != Entry.SKIP
        }
        return entry?.let { it.value / 1000.0 }
    }

    /** Whether completion, score and streak exist for this habit. */
    val hasTarget: Boolean
        get() = !isRecordOnly

    /** Whether the habit has a streak, and with it cheat days (see #226). */
    val hasStreak: Boolean
        get() = !isRecordOnly && streakDisplay.hasStreak

    /** Whether the values are minutes shown as h:mm: durations, and the times of a time-of-day habit. */
    val isDuration: Boolean
        get() = isTimeOfDay || (isNumerical && unitKind == UnitKind.DURATION)

    /** Whether a timer can track the time of this habit: a duration, not a time of day (see #24). */
    val supportsTimer: Boolean
        get() = isDuration && !isTimeOfDay

    /** Unit as plain text for exports and sharing: "min" for durations. */
    val plainUnit: String
        get() = if (isDuration) DurationFormat.UNIT_TEXT else unit

    /** Whether entries are values (numbers or times) instead of a yes or no. */
    /** Name of the first category or "" – the single `category` of the external wire formats (Home Assistant, sharing). */
    val primaryCategoryName: String
        get() = categories.firstOrNull()?.name ?: ""

    val isNumerical: Boolean
        get() = type != HabitType.YES_NO

    /**
     * Whether the entry of a day is a time of day, in minutes since the start of the day (see #165).
     * [targetType] says whether it must be at the latest (at most) or at the earliest (at least)
     * [targetValue]. No entry counts as not done, and the target is judged per day, never summed.
     */
    val isTimeOfDay: Boolean
        get() = type == HabitType.TIME_OF_DAY

    /** Whether a day can hold several timed amounts: a plain measurable habit, not a duration or a time (see #161). */
    val tracksAmounts: Boolean
        get() = type == HabitType.NUMERICAL && !isDuration

    val uriString: String
        get() = "content://org.isoron.uhabits/habit/$id"

    fun hasReminder(): Boolean = reminder != null

    /**
     * Whether the given day lies before the habit was created. Only there "unknown" (no entry) is a
     * state of its own and can be set again; from the creation day on, a day is done or not (see #70).
     */
    fun isUnknownAllowedOn(date: LocalDate): Boolean {
        val since = creationDay ?: return false
        return since.isNewerThan(date)
    }

    fun isCompletedOn(date: LocalDate): Boolean {
        return computedEntries.get(date).completed
    }

    fun isCompletedToday(): Boolean {
        return isCompletedOn(getToday())
    }

    /**
     * Whether a reminder has nothing left to ask for today (see #174). A habit that only records
     * values has no target to reach, so any entry of today is enough.
     */
    fun isDoneForReminder(): Boolean = if (isRecordOnly) isEnteredToday() else isCompletedToday()

    fun isEnteredToday(): Boolean {
        val today = getToday()
        val value = computedEntries.get(today).value
        return value != Entry.UNKNOWN
    }

    /**
     * Whether the habit is due every n units (see #164). Not for avoided habits, record-only habits
     * or habits with fixed weekdays, which keep their own rules.
     */
    val isInterval: Boolean
        get() = intervalMode != IntervalMode.NONE && !isTimeOfDay && !isNegative && !isRecordOnly && !dueDays.isEverFixed && !weeklyPlan.isEverPlanned

    /** The due days of an interval habit, or null for the plain frequency. */
    val intervalSchedule: IntervalSchedule?
        get() = if (isInterval) IntervalSchedule(intervalMode, frequency.period, frequency.periodCount, periodAnchor) else null

    /** Whether a value completes an interval habit: a yes, or a value that reaches the target. */
    private fun isIntervalCompletion(value: Int): Boolean = when {
        isNumerical -> value > 0 && reachesThreshold(value, targetValue)
        else -> value == Entry.YES_MANUAL || value == Entry.YES_AUTO
    }

    /**
     * The day on which an interval habit is due next: one interval after the latest completion, or
     * the creation day if it was never completed. Null for habits without interval. A day in the
     * past means the habit is overdue.
     */
    fun nextDueDate(): LocalDate? {
        val schedule = intervalSchedule ?: return null
        val last = originalEntries.getKnown().firstOrNull { isIntervalCompletion(it.value) }?.date
        return if (last != null) schedule.nextDueAfter(last) else periodAnchor
    }

    /** Whether an interval habit is past its due day. */
    fun isOverdue(): Boolean = nextDueDate()?.isOlderThan(getToday()) == true

    /**
     * Whether the days that reach the daily threshold are counted instead of summing values (see #81).
     * A time-of-day habit always works like this: a time is never summed, and a day without time
     * does not reach the target.
     */
    val countsDays: Boolean
        get() = isNumerical && !recordOnly && !isInterval &&
            (isTimeOfDay || hasWeeklyPlan || (countDays && frequency.denominator > 1 && !dueDays.isEverFixed))

    /**
     * Day from which calendar periods of several units ("2 weeks") are counted: the start of the
     * period that contains the creation day, or the oldest entry for habits without a creation day.
     */
    val periodAnchor: LocalDate
        get() = createdOn ?: originalEntries.getKnown().lastOrNull()?.date ?: getToday()

    /** Denominator of the period that [targetValue] refers to: one day if the target is per day. */
    val valuePeriodDays: Int
        get() = if (countsDays) 1 else effectiveFrequency.denominator

    fun recompute() {
        recomputeOwn()
        joint = team?.let { JointProgress.of(this, it) }
    }

    private fun recomputeOwn() {
        val base = entriesWithAutoChecks(entriesWithIntervalRestDays(entriesWithRestDays(entriesWithPauses())))
        if (isRecordOnly) {
            // Values only: no completion, score or streak
            computedEntries.recomputeFrom(base, effectiveFrequency, true, calendarPeriod, periodAnchor, firstWeekdayOfHabit)
            recomputeScoresAndStreaks(EntryList(), true)
            return
        }
        // Days that reach the threshold count like the yes of a "X times per period" habit. The
        // values stay in the computed entries; completion, score and streaks follow the days.

        computedEntries.recomputeFrom(
            originalEntries = base,
            frequency = effectiveFrequency,
            isNumerical = isNumerical,
            calendarPeriod = calendarPeriod,
            anchor = periodAnchor,
            firstWeekday = firstWeekdayOfHabit
        )

        if (countsDays) {
            val days = EntryList()
            days.recomputeFrom(computeDayEntries(base), effectiveFrequency, false, calendarPeriod, periodAnchor, firstWeekdayOfHabit)
            days.recomputeCompletion(effectiveFrequency, false, targetType, targetValue, calendarPeriod, periodAnchor, targetValueUpper, firstWeekdayOfHabit)
            for (entry in computedEntries.getKnown()) {
                val completed = days.get(entry.date).completed
                if (entry.completed != completed) computedEntries.add(entry.copy(completed = completed))
            }
            // Days of a fulfilled period before the first entry have no placeholder yet
            val today = getToday()
            for (entry in days.getKnown()) {
                if (entry.completed && !entry.date.isNewerThan(today) && computedEntries.get(entry.date).value == Entry.UNKNOWN &&
                    !computedEntries.get(entry.date).completed
                ) {
                    computedEntries.add(Entry(entry.date, Entry.UNKNOWN, completed = true))
                }
            }
            recomputeScoresAndStreaks(days, false)
            clearCompletionBeforeCreation()
            return
        }

        computedEntries.recomputeCompletion(
            frequency = effectiveFrequency,
            isNumerical = isNumerical,
            targetType = targetType,
            targetValue = targetValue,
            targetValueUpper = targetValueUpper,
            calendarPeriod = calendarPeriod,
            anchor = periodAnchor,
            firstWeekday = firstWeekdayOfHabit
        )

        clearCompletionBeforeCreation()
        recomputeScoresAndStreaks(computedEntries, isNumerical)
    }

    /**
     * Fills this view of the joint habit [source]: the own values, where the days in [undone] are not
     * done because not every member did their part. Score and streaks follow that.
     */
    internal fun showJointly(source: Habit, undone: Set<LocalDate>, pending: Set<LocalDate>, cheatDays: CheatDayResult) {
        jointCheatDays = cheatDays
        jointPendingDays = pending
        computedEntries.clear()
        for (entry in source.computedEntries.getKnown()) {
            val missing = entry.date in undone && entry.value != Entry.SKIP
            computedEntries.add(if (missing) entry.copy(completed = false) else entry)
        }
        val numerical = isNumerical && !countsDays
        val input = EntryList()
        for (entry in (if (countsDays) computeDayEntries(computedEntries) else computedEntries).getKnown()) {
            val value = when {
                entry.date !in undone || entry.value == Entry.SKIP -> entry.value
                !numerical -> if (entry.value == Entry.YES_MANUAL) Entry.NO else entry.value
                // Any value over twice the limit scores nothing
                targetType == NumericalHabitType.AT_MOST -> ((2 * targetValue + 1) * 1000).toInt()
                else -> 0
            }
            input.add(entry.copy(value = value))
        }
        val (from, to) = scoreRange(computedEntries)
        recomputeScores(input, numerical, from, to)
        streaks.recompute(computedEntries, from, to, numerical, targetValue, targetType)
    }

    /** Turns every value of [source] into a yes or no for the daily threshold; skips and unknowns stay. */
    private fun computeDayEntries(source: EntryList): EntryList {
        val result = EntryList()
        for (entry in source.getKnown()) {
            val target = targetOn(entry.date)
            val value = when {
                entry.value == Entry.SKIP || entry.value == Entry.UNKNOWN -> entry.value
                // A weekday that the plan does not rate is neither done nor missed
                target == null -> Entry.SKIP
                reachesThreshold(entry.value, target) -> Entry.YES_MANUAL
                else -> Entry.NO
            }
            result.add(Entry(entry.date, value, entry.notes, timeOfDay = entry.timeOfDay))
        }
        return result
    }

    /**
     * The target of [date]: the single [targetValue], or the value of the weekly plan (see #157).
     * Null means the weekday is not rated.
     */
    fun targetOn(date: LocalDate): Double? =
        if (hasWeeklyPlan) weeklyPlan.targetOn(date, targetValue) else targetValue

    /** Whether a weekly plan is valid for this habit (measurable and time-of-day habits only). */
    val hasWeeklyPlan: Boolean
        get() = isNumerical && !recordOnly && weeklyPlan.isEverPlanned

    /**
     * Sum of the targets of the days from [from] to [to] (inclusive) under the weekly plan. Days that
     * are not rated and skipped days (pauses) add nothing.
     */
    fun plannedTarget(from: LocalDate, to: LocalDate): Double {
        var sum = 0.0
        var day = from
        while (!day.isNewerThan(to)) {
            if (computedEntries.get(day).value != Entry.SKIP) sum += targetOn(day) ?: 0.0
            day = day.plus(1)
        }
        return sum
    }

    /** Whether a weekly plan does not rate [date]. */
    fun isNotRated(date: LocalDate): Boolean = hasWeeklyPlan && targetOn(date) == null

    private fun reachesThreshold(rawValue: Int, target: Double): Boolean {
        // A time of day of 0 is "no time": it must not count as being at the latest
        if (isTimeOfDay && rawValue <= 0) return false
        val value = max(0, rawValue) / 1000.0
        // A range keeps its width when a weekly plan moves the lower bound of a weekday
        return targetType.isMet(value, target, target + (targetValueUpper - targetValue))
    }

    private fun recomputeScoresAndStreaks(entries: EntryList, numerical: Boolean) {
        val (from, to) = scoreRange(entries)
        recomputeScores(entries, numerical, from, to)
        streaks.recompute(
            entries,
            from,
            to,
            numerical,
            targetValue,
            targetType
        )
    }

    private fun scoreRange(entries: EntryList): Pair<LocalDate, LocalDate> {
        val today = getToday()
        val to = today.plus(30)
        var from = entries.getKnown().lastOrNull()?.date ?: today
        if (from.isNewerThan(to)) from = to
        return from to to
    }

    private fun recomputeScores(entries: EntryList, numerical: Boolean, from: LocalDate, to: LocalDate) {
        scores.recompute(
            frequency = effectiveFrequency,
            isNumerical = numerical,
            numericalHabitType = targetType,
            calendarPeriod = calendarPeriod,
            anchor = periodAnchor,
            targetValue = targetValue,
            targetValueUpper = targetValueUpper,
            computedEntries = entries,
            from = from,
            to = to,
            firstWeekday = firstWeekdayOfHabit
        )
    }

    /**
     * Returns the original entries, where every paused day that has no entry of its own (or only
     * a NO) is marked as SKIP. Paused days far in the future are ignored until they come closer.
     */
    private fun entriesWithPauses(): EntryList {
        val pauseList = pauses.getAll()
        // Days paused automatically (see #230) behave like a pause of one day
        val autoDays = autoPauseDays.getOutsideDays()
        if (pauseList.isEmpty() && autoDays.isEmpty()) return originalEntries
        val result = EntryList()
        originalEntries.getKnown().forEach { result.add(it) }
        val limit = getToday().plus(PauseList.MAX_DAYS_AHEAD)
        fun markPaused(day: LocalDate) {
            val existing = originalEntries.get(day)
            // A paused day replaces "unknown" and "no", but never a manual "yes"
            if (existing.value == Entry.UNKNOWN || existing.value == Entry.NO) {
                result.add(Entry(day, Entry.SKIP, existing.notes, timeOfDay = existing.timeOfDay))
            }
        }
        for (pause in pauseList) {
            var day = pause.start
            while (!day.isNewerThan(pause.end) && !day.isNewerThan(limit)) {
                markPaused(day)
                day = day.plus(1)
            }
        }
        for (day in autoDays) {
            if (!day.isNewerThan(limit)) markPaused(day)
        }
        return result
    }

    /**
     * Returns [source], where every day on which the habit is not due (see [dueDays]) and that has
     * no entry of its own (or only a NO) is marked as SKIP: a rest day. It does not count as done,
     * but it is not missed either, so it neither breaks a streak nor lowers the score. A manual
     * "yes" on a rest day stays. Rest days far in the future are ignored until they come closer.
     */
    private fun entriesWithRestDays(source: EntryList): EntryList {
        val firstFixed = listOfNotNull(dueDays.firstFixedSince, weeklyPlan.firstPlannedSince.takeIf { hasWeeklyPlan })
            .minByOrNull { it.daysSince2000 }
        if (firstFixed == null || isNegative) return source
        val today = getToday()
        val limit = today.plus(PauseList.MAX_DAYS_AHEAD)
        // Starts 90 days back or at the oldest entry, not at the year 2000 of a new habit
        val oldestEntry = source.getKnown().lastOrNull()?.date ?: today
        val oldest = if (oldestEntry.isOlderThan(today.minus(90))) oldestEntry else today.minus(90)
        var day = if (oldest.isOlderThan(firstFixed)) firstFixed else oldest
        val result = EntryList()
        source.getKnown().forEach { result.add(it) }
        while (!day.isNewerThan(limit)) {
            if (!dueDays.isDueOn(day) || isNotRated(day)) {
                val existing = source.get(day)
                if (existing.value == Entry.UNKNOWN || existing.value == Entry.NO) {
                    result.add(Entry(day, Entry.SKIP, existing.notes, timeOfDay = existing.timeOfDay))
                }
            }
            day = day.plus(1)
        }
        return result
    }

    /**
     * Returns [source], where every day between a completion and the next due day of an interval
     * habit that has no entry of its own (or only a NO) is marked as SKIP: not due yet, so neither
     * done nor missed. From the due day on the days stay as they are, so every day without a
     * completion counts as missed (overdue) until the habit is done.
     */
    private fun entriesWithIntervalRestDays(source: EntryList): EntryList {
        val schedule = intervalSchedule ?: return source
        val oldest = source.getKnown().lastOrNull()?.date ?: return source
        val limit = getToday().plus(PauseList.MAX_DAYS_AHEAD)
        val result = EntryList()
        source.getKnown().forEach { result.add(it) }
        var nextDue: LocalDate? = null
        var day = oldest
        while (!day.isNewerThan(limit)) {
            val existing = source.get(day)
            if (isIntervalCompletion(existing.value)) {
                nextDue = schedule.nextDueAfter(day)
            } else if (nextDue != null && day.isOlderThan(nextDue) && (existing.value == Entry.UNKNOWN || existing.value == Entry.NO)) {
                result.add(Entry(day, Entry.SKIP, existing.notes, timeOfDay = existing.timeOfDay))
            }
            day = day.plus(1)
        }
        return result
    }

    /** Whether the habit is not due on [date] because of its fixed weekdays. */
    fun isRestDay(date: LocalDate): Boolean = !isNegative && (!dueDays.isDueOn(date) || isNotRated(date))

    /**
     * Avoided habits are always evaluated daily: every day is either kept or relapsed. The same
     * holds for habits with fixed weekdays: each due day counts like a day of a daily habit.
     */
    val effectiveFrequency: Frequency
        get() = if ((isNegative && !isNumerical) || (dueDays.isEverFixed && !isNegative) || hasWeeklyPlan || isInterval) Frequency.DAILY else frequency

    /**
     * Days before [negativeSince] of an avoided habit are not part of it. A question mark set there
     * stays unknown and is never counted as done, so it neither looks achieved nor extends a streak.
     */
    private fun clearCompletionBeforeCreation() {
        val since = negativeSince ?: return
        for (entry in computedEntries.getKnown()) {
            if (entry.date < since && entry.value == Entry.UNKNOWN && entry.completed) {
                computedEntries.add(entry.copy(completed = false))
            }
        }
    }

    /**
     * For avoided ("negative") habits, every day from [negativeSince] until today without an
     * entry counts as done. Nothing is persisted: a tap on a day stores NO (relapse), and
     * returning to the check removes it again. For measurable habits, such days count as 0.
     * Days before [negativeSince] stay unknown.
     */
    private fun entriesWithAutoChecks(source: EntryList): EntryList {
        val since = negativeSince
        if (since == null) return source
        val autoValue = if (isNumerical) 0 else Entry.YES_MANUAL
        val result = EntryList()
        source.getKnown().forEach { result.add(it) }
        val today = getToday()
        var day: LocalDate = since
        while (!day.isNewerThan(today)) {
            val existing = source.get(day)
            if (existing.value == Entry.UNKNOWN) {
                result.add(Entry(day, autoValue, existing.notes, timeOfDay = existing.timeOfDay))
            }
            day = day.plus(1)
        }
        return result
    }

    fun copyFrom(other: Habit) {
        this.categories = other.categories
        this.listId = other.listId
        this.color = other.color
        this.description = other.description
        this.frequency = other.frequency
        // this.id should not be copied
        this.isArchived = other.isArchived
        this.name = other.name
        this.position = other.position
        this.reminder = other.reminder
        this.stepSize = other.stepSize
        this.targetType = other.targetType
        this.targetValue = other.targetValue
        this.targetValueUpper = other.targetValueUpper
        this.type = other.type
        this.unit = other.unit
        this.unitKind = other.unitKind
        this.uuid = other.uuid
        this.negativeSince = other.negativeSince
        this.createdOn = other.createdOn
        this.calendarPeriod = other.calendarPeriod
        this.countDays = other.countDays
        this.recordOnly = other.recordOnly
        this.streakUnit = other.streakUnit
        this.dueDays = other.dueDays
        this.weeklyPlan = other.weeklyPlan
        this.intervalMode = other.intervalMode
        this.healthConnectDataType = other.healthConnectDataType
        this.trackProgression = other.trackProgression
        this.streakDisplay = other.streakDisplay
        this.cheatDayOverrides = other.cheatDayOverrides
        this.privateBlur = other.privateBlur
        this.autoPause = other.autoPause
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Habit) return false

        if (categories != other.categories) return false
        if (listId != other.listId) return false
        if (color != other.color) return false
        if (description != other.description) return false
        if (frequency != other.frequency) return false
        if (id != other.id) return false
        if (isArchived != other.isArchived) return false
        if (name != other.name) return false
        if (position != other.position) return false
        if (reminder != other.reminder) return false
        if (stepSize != other.stepSize) return false
        if (targetType != other.targetType) return false
        if (targetValue != other.targetValue) return false
        if (targetValueUpper != other.targetValueUpper) return false
        if (type != other.type) return false
        if (unit != other.unit) return false
        if (unitKind != other.unitKind) return false
        if (uuid != other.uuid) return false
        if (negativeSince != other.negativeSince) return false
        if (createdOn != other.createdOn) return false
        if (calendarPeriod != other.calendarPeriod) return false
        if (countDays != other.countDays) return false
        if (recordOnly != other.recordOnly) return false
        if (streakUnit != other.streakUnit) return false
        if (dueDays != other.dueDays) return false
        if (weeklyPlan != other.weeklyPlan) return false
        if (intervalMode != other.intervalMode) return false
        if (healthConnectDataType != other.healthConnectDataType) return false
        if (trackProgression != other.trackProgression) return false
        if (streakDisplay != other.streakDisplay) return false
        if (cheatDayOverrides != other.cheatDayOverrides) return false
        if (privateBlur != other.privateBlur) return false
        if (autoPause != other.autoPause) return false

        return true
    }

    override fun hashCode(): Int {
        var result = categories.hashCode()
        result = 31 * result + listId.hashCode()
        result = 31 * result + color.hashCode()
        result = 31 * result + description.hashCode()
        result = 31 * result + frequency.hashCode()
        result = 31 * result + (id?.hashCode() ?: 0)
        result = 31 * result + isArchived.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + position
        result = 31 * result + (reminder?.hashCode() ?: 0)
        result = 31 * result + stepSize.hashCode()
        result = 31 * result + targetType.value
        result = 31 * result + targetValue.hashCode()
        result = 31 * result + targetValueUpper.hashCode()
        result = 31 * result + type.value
        result = 31 * result + unit.hashCode()
        result = 31 * result + unitKind.hashCode()
        result = 31 * result + (uuid?.hashCode() ?: 0)
        result = 31 * result + (negativeSince?.hashCode() ?: 0)
        result = 31 * result + (createdOn?.hashCode() ?: 0)
        result = 31 * result + calendarPeriod.hashCode()
        result = 31 * result + countDays.hashCode()
        result = 31 * result + recordOnly.hashCode()
        result = 31 * result + (streakUnit?.hashCode() ?: 0)
        result = 31 * result + dueDays.hashCode()
        result = 31 * result + weeklyPlan.hashCode()
        result = 31 * result + intervalMode.hashCode()
        result = 31 * result + (healthConnectDataType?.hashCode() ?: 0)
        result = 31 * result + trackProgression.hashCode()
        result = 31 * result + streakDisplay.hashCode()
        result = 31 * result + cheatDayOverrides.hashCode()
        result = 31 * result + privateBlur.hashCode()
        result = 31 * result + autoPause.hashCode()
        return result
    }
}
