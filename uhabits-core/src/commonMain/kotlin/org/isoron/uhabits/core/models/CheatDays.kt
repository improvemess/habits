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

/**
 * A rule for cheat days: how many a new streak starts with, how many can be held and how fast they are
 * earned. [CheatDayLevel] are the global presets, [CustomCheatDays] is the "x per period" of a habit (see #273).
 *
 * Done units earn points: [earnedPerDoneUnit] points each, and [pointsPerCheatDay] points make one cheat day
 * (0: none can be earned). For the presets a done unit is one point; a custom rule works in days.
 */
interface CheatDayRule {
    val startCheatDays: Int
    val cap: Int

    /** The most cheat days that can be held in [unit]. */
    fun capFor(unit: StreakUnit): Int = cap

    fun earnedPerDoneUnit(unit: StreakUnit): Int

    fun pointsPerCheatDay(unit: StreakUnit): Int
}

/** The period of the pre-#303 "x per day, week or month" rule; only read to migrate stored values. */
private enum class LegacyCheatDayPeriod(val id: Int, val days: Int) {
    DAY(1, 1),
    WEEK(2, 7),
    MONTH(3, 30);

    companion object {
        fun fromId(id: Int): LegacyCheatDayPeriod? = entries.firstOrNull { it.id == id }
    }
}

/**
 * "[count] cheat days per [perDays] completed days" for a single habit (see #273, #303). A new streak starts
 * with [count]; at most [count] can be held (more if the streak unit is longer than [perDays] days), so unused
 * cheat days carry over up to that maximum. Every done unit earns its share of the rate: with 2 per 30 and a
 * daily streak, one cheat day every 15 done days.
 */
data class CustomCheatDays(val count: Int, val perDays: Int) : CheatDayRule {
    override val startCheatDays: Int get() = count
    override val cap: Int get() = count

    override fun capFor(unit: StreakUnit): Int = count * maxOf(1, unit.days / perDays)

    override fun earnedPerDoneUnit(unit: StreakUnit): Int = count * unit.days

    override fun pointsPerCheatDay(unit: StreakUnit): Int = if (count > 0) perDays else 0

    /** The value stored in the history of a habit (see [CheatDayOverrides]). */
    val id: Int get() = ID_BASE + count * 1000 + perDays

    /** Whether [count] and [perDays] are within their bounds. */
    val isValid: Boolean get() = count in 0..MAX_COUNT && perDays in 1..MAX_PER_DAYS

    companion object {
        /** Stored values from this base on are "count per perDays completed days". */
        const val ID_BASE = 10000
        const val MAX_COUNT = 99
        const val MAX_PER_DAYS = 999

        /** Base of the stored values of the older "x per day, week or month" rule (id = base + count * 10 + period). */
        private const val LEGACY_ID_BASE = 1000

        fun fromId(id: Int): CustomCheatDays? {
            if (id >= ID_BASE) {
                val rest = id - ID_BASE
                return CustomCheatDays(rest / 1000, rest % 1000).takeIf { it.isValid }
            }
            if (id < LEGACY_ID_BASE) return null
            // Days, weeks and months are 1, 7 and 30 completed days: the same rate for a daily streak
            val rest = id - LEGACY_ID_BASE
            val period = LegacyCheatDayPeriod.fromId(rest % 10) ?: return null
            return CustomCheatDays(rest / 10, period.days).takeIf { it.isValid }
        }
    }
}

/** Stored value -> rule: a preset (older data), a custom rule, or null for "follow the global level". */
fun cheatDayRuleFromId(id: Int): CheatDayRule? = CustomCheatDays.fromId(id) ?: CheatDayLevel.fromId(id)

/** [CustomCheatDays] that come closest to the preset [level], which is no longer offered per habit (see #273). */
fun CheatDayLevel.asCustom(): CustomCheatDays = when (this) {
    CheatDayLevel.STRICT -> CustomCheatDays(0, 7)
    CheatDayLevel.BALANCED -> CustomCheatDays(2, 30)
    CheatDayLevel.RELAXED -> CustomCheatDays(4, 30)
}

/**
 * How generous the cheat days are (see #20). A cheat day is used automatically when a due unit
 * (day, week or month) is missed: the streak survives, but the number does not grow. Cheat days are
 * earned by done units, up to [cap]; a new streak starts with [startCheatDays].
 *
 * [earnEvery] holds the number of done units that earn one cheat day, for days, weeks, months and years.
 */
enum class CheatDayLevel(
    val id: Int,
    override val startCheatDays: Int,
    override val cap: Int,
    private val earnEvery: List<Int>
) : CheatDayRule {
    /** No cheat days: a miss breaks the streak. */
    STRICT(0, 0, 0, listOf(0, 0, 0, 0)),

    BALANCED(1, 1, 2, listOf(14, 4, 3, 1)),

    RELAXED(2, 2, 3, listOf(7, 3, 2, 1));

    /** Done units that earn one cheat day in [unit]; 0 if the level has no cheat days. */
    fun earnEvery(unit: StreakUnit): Int = earnEvery[unit.id]

    override fun earnedPerDoneUnit(unit: StreakUnit): Int = 1

    override fun pointsPerCheatDay(unit: StreakUnit): Int = earnEvery(unit)

    companion object {
        /** Level used when nothing was chosen. */
        val DEFAULT = BALANCED

        fun fromId(id: Int): CheatDayLevel? = entries.firstOrNull { it.id == id }
    }
}

/** From [since] on (inclusive) the level with id [levelId] applies. */
data class CheatDayChange(val since: LocalDate, val levelId: Int)

/**
 * The global cheat day level as a history: a change only applies from its day on and never to the
 * past, so that past days are always judged by the rule that held back then. Days before the first
 * change use [CheatDayLevel.DEFAULT].
 */
data class CheatDayHistory(val changes: List<CheatDayChange> = emptyList()) {
    private val sorted: List<CheatDayChange> =
        changes.sortedBy { it.since.daysSince2000 }.associateBy { it.since }.values.toList()

    /** The level that applies on [date]. */
    fun levelOn(date: LocalDate): CheatDayLevel {
        val change = sorted.lastOrNull { !it.since.isNewerThan(date) } ?: return CheatDayLevel.DEFAULT
        return CheatDayLevel.fromId(change.levelId) ?: CheatDayLevel.DEFAULT
    }

    /** The latest level. */
    val current: CheatDayLevel
        get() = sorted.lastOrNull()?.let { CheatDayLevel.fromId(it.levelId) } ?: CheatDayLevel.DEFAULT

    /** Returns the history with [level] valid from [since] on; later planned changes are replaced. */
    fun changedFrom(since: LocalDate, level: CheatDayLevel): CheatDayHistory {
        val kept = sorted.filter { it.since.isOlderThan(since) }
        val before = kept.lastOrNull()?.levelId ?: CheatDayLevel.DEFAULT.id
        if (before == level.id) return CheatDayHistory(kept)
        return CheatDayHistory(kept + CheatDayChange(since, level.id))
    }

    /** Text stored in the preferences: `daysSince2000:levelId` pairs separated by commas. */
    fun encode(): String = sorted.joinToString(",") { "${it.since.daysSince2000}:${it.levelId}" }

    companion object {
        fun decode(text: String?): CheatDayHistory {
            if (text.isNullOrBlank()) return CheatDayHistory()
            val result = mutableListOf<CheatDayChange>()
            for (part in text.split(",")) {
                val pair = part.split(":")
                val days = pair.getOrNull(0)?.trim()?.toIntOrNull() ?: continue
                val id = pair.getOrNull(1)?.trim()?.toIntOrNull() ?: continue
                result.add(CheatDayChange(LocalDate(days), id))
            }
            return CheatDayHistory(result)
        }
    }
}

/**
 * The cheat day rule of a single habit as a history (see #228, #273). Each change says from which day on the
 * habit uses a rule of its own ([CustomCheatDays]), or follows the global level again ([FOLLOW_GLOBAL_ID]). Like the global
 * history it never applies to the past. Before the first change the habit follows the global level.
 */
data class CheatDayOverrides(val changes: List<CheatDayChange> = emptyList()) {
    private val sorted: List<CheatDayChange> =
        changes.sortedBy { it.since.daysSince2000 }.associateBy { it.since }.values.toList()

    /** The level of the habit on [date], or null if it follows the global level. */
    fun overrideOn(date: LocalDate): CheatDayRule? {
        val change = sorted.lastOrNull { !it.since.isNewerThan(date) } ?: return null
        return cheatDayRuleFromId(change.levelId)
    }

    /** The latest override, null if the habit follows the global level. */
    val current: CheatDayRule?
        get() = sorted.lastOrNull()?.let { cheatDayRuleFromId(it.levelId) }

    /** The level that applies to the habit on [date]: its own, otherwise the one of [global]. */
    fun levelOn(date: LocalDate, global: CheatDayHistory): CheatDayRule = overrideOn(date) ?: global.levelOn(date)

    /** Returns the overrides with [level] (null: follow the global level) valid from [since] on; later planned changes are replaced. */
    fun changedFrom(since: LocalDate, level: CheatDayRule?): CheatDayOverrides {
        val kept = sorted.filter { it.since.isOlderThan(since) }
        val before = kept.lastOrNull()?.levelId ?: FOLLOW_GLOBAL_ID
        val id = level?.let { idOf(it) } ?: FOLLOW_GLOBAL_ID
        if (before == id) return CheatDayOverrides(kept)
        return CheatDayOverrides(kept + CheatDayChange(since, id))
    }

    /** Text stored in the database: `daysSince2000:levelId` pairs separated by commas, empty without overrides. */
    fun encode(): String = sorted.joinToString(",") { "${it.since.daysSince2000}:${it.levelId}" }

    companion object {
        /** Level id of a change that makes the habit follow the global level again. */
        const val FOLLOW_GLOBAL_ID = -1

        /** Stored value of [rule]. */
        fun idOf(rule: CheatDayRule): Int = when (rule) {
            is CheatDayLevel -> rule.id
            is CustomCheatDays -> rule.id
            else -> FOLLOW_GLOBAL_ID
        }

        /** Presets and the "per day, week or month" rules are no longer offered per habit: they become "x per y completed days" (see #273, #303). */
        private fun migrated(id: Int): Int = CheatDayLevel.fromId(id)?.asCustom()?.id ?: CustomCheatDays.fromId(id)?.id ?: id

        fun decode(text: String?): CheatDayOverrides {
            if (text.isNullOrBlank()) return CheatDayOverrides()
            val result = mutableListOf<CheatDayChange>()
            for (part in text.split(",")) {
                val pair = part.split(":")
                val days = pair.getOrNull(0)?.trim()?.toIntOrNull() ?: continue
                val id = pair.getOrNull(1)?.trim()?.toIntOrNull() ?: continue
                result.add(CheatDayChange(LocalDate(days), migrated(id)))
            }
            return CheatDayOverrides(result)
        }
    }
}

/**
 * What happened in one due unit. Units that were not due are left out. A missed unit needs [missing]
 * cheat days, one per missing repetition (see #222); [emptyDays] are its days without an entry,
 * oldest first, and the ones that a cheat day replaces are marked.
 */
data class UnitOutcome(
    val date: LocalDate,
    val done: Boolean,
    val counts: Boolean,
    val start: LocalDate = date,
    val missing: Int = 1,
    val emptyDays: List<LocalDate> = emptyList()
)

/**
 * A due unit (a day, or a week, month or year) that cheat days bridged: [start]..[end], inclusive.
 * If [days] is not empty, only these days of the unit were replaced by a cheat day; otherwise the whole range.
 */
data class BridgedUnit(val start: LocalDate, val end: LocalDate, val days: List<LocalDate> = emptyList()) {
    operator fun contains(date: LocalDate): Boolean =
        if (days.isNotEmpty()) date in days else !date.isOlderThan(start) && !date.isNewerThan(end)

    /**
     * The day to record as done when the user says "I did it after all" (see #530): the first day that a cheat
     * day replaced, or the last day of a unit that was bridged as a whole. Once it is done, the unit is judged
     * as done and the cheat day goes back to the stock.
     */
    val dayToMark: LocalDate get() = days.firstOrNull() ?: end
}

/**
 * Result of walking through the due units: the streak [count] (only units with [UnitOutcome.counts]),
 * whether the streak is still [alive], whether the latest unit was bridged by a cheat day ([used]),
 * the [cheatDays] left, and whether the next miss would break the streak ([atRisk]; never for a level
 * without cheat days). [untilNext] is the number of done units until the next cheat day is earned,
 * or null if none can be earned (level without cheat days, stock full, or no streak).
 */
data class CheatDayResult(
    val count: Int,
    val alive: Boolean,
    val used: Boolean,
    val cheatDays: Int,
    val atRisk: Boolean,
    val untilNext: Int? = null,
    /** Every unit a cheat day was used on, oldest first. Display only: these units never count (see #180). */
    val bridged: List<BridgedUnit> = emptyList()
)

object CheatDayEvaluator {
    /**
     * Walks through [units] (oldest first). A miss uses a cheat day if one is left, otherwise the streak
     * breaks and the count falls to 0; cheat days may be used in a row. Done units earn cheat days (one
     * per `earnEvery`, never above the cap). A new streak starts with the start cheat days of its level.
     * When the level changes, the stock starts at zero, so a change never grants cheat days.
     *
     * With [streakStart] (the day the habit was created) the first streak begins right there, with the
     * start cheat days, instead of with the first done unit. Cheat days that were used after the last
     * done unit and then ran out (the streak broke) are not reported as bridged: they saved nothing.
     */
    fun evaluate(
        units: List<UnitOutcome>,
        unit: StreakUnit,
        streakStart: LocalDate? = null,
        levelOn: (LocalDate) -> CheatDayRule
    ): CheatDayResult {
        var count = 0
        var alive = false
        var used = false
        val bridged = mutableListOf<BridgedUnit>()
        var tail = 0
        var cheatDays = 0
        var progress = 0
        var level: CheatDayRule? = null
        if (streakStart != null) {
            level = levelOn(streakStart)
            alive = true
            cheatDays = level.startCheatDays
        }
        for (outcome in units) {
            val unitLevel = levelOn(outcome.date)
            if (unitLevel != level) {
                cheatDays = 0
                progress = 0
                level = unitLevel
            }
            if (outcome.done) {
                if (!alive) {
                    alive = true
                    cheatDays = unitLevel.startCheatDays
                    progress = 0
                }
                used = false
                tail = 0
                if (outcome.counts) count++
                val per = unitLevel.pointsPerCheatDay(unit)
                val cap = unitLevel.capFor(unit)
                if (per > 0 && cheatDays < cap) {
                    progress += unitLevel.earnedPerDoneUnit(unit)
                    while (progress >= per && cheatDays < cap) {
                        cheatDays++
                        progress -= per
                    }
                    if (cheatDays >= cap) progress = 0
                }
            } else if (alive) {
                // One cheat day per missing repetition; if they do not suffice, none is used (see #222)
                val needed = maxOf(1, outcome.missing)
                if (cheatDays >= needed) {
                    cheatDays -= needed
                    used = true
                    bridged.add(BridgedUnit(outcome.start, outcome.date, outcome.emptyDays.take(needed)))
                    tail++
                } else {
                    alive = false
                    used = false
                    count = 0
                    progress = 0
                    repeat(tail) { bridged.removeAt(bridged.lastIndex) }
                    tail = 0
                }
            }
        }
        val current = level ?: return CheatDayResult(0, false, false, 0, false, bridged = bridged)
        val per = current.pointsPerCheatDay(unit)
        val gain = current.earnedPerDoneUnit(unit)
        val untilNext = if (alive && per > 0 && cheatDays < current.capFor(unit)) (per - progress + gain - 1) / gain else null
        return CheatDayResult(
            count = count,
            alive = alive,
            used = used && alive,
            cheatDays = if (alive) cheatDays else 0,
            atRisk = alive && cheatDays == 0 && current.capFor(unit) > 0,
            untilNext = untilNext,
            bridged = bridged
        )
    }

    /**
     * Evaluates [habit] up to [today] in its streak unit, with its own level (see #228) or else the global level [history]. Cheat days
     * are not shown where they mean nothing (see #226): habits without a streak never use or earn one,
     * and with the level Strict no bridged unit is reported, not even an older one.
     */
    fun forHabit(habit: Habit, history: CheatDayHistory, today: LocalDate, firstWeekday: DayOfWeek): CheatDayResult {
        // A view of a joint habit carries the result of all members, see [Habit.overall]
        habit.jointCheatDays?.let { return it }
        val unit = habit.streakUnit ?: StreakUnit.defaultFor(habit.effectiveFrequency)
        val units = unitsOf(habit, unit, today, firstWeekday)
        val start = streakStartOf(habit, today)
        if (!habit.hasStreak) return evaluate(units, unit, start) { CheatDayLevel.STRICT }
        val result = evaluate(units, unit, start) { habit.cheatDayOverrides.levelOn(it, history) }
        return if (habit.cheatDayOverrides.levelOn(today, history).capFor(unit) == 0) result.copy(used = false, bridged = emptyList()) else result
    }

    /**
     * The day the first streak of [habit] begins: its creation day, or the oldest entry if that is
     * older. Habits without a creation day (old imports) and habits to quit start with the first
     * entry, as before. Null if there is nothing to evaluate yet.
     */
    fun streakStartOf(habit: Habit, today: LocalDate): LocalDate? {
        val firstEntry = habit.computedEntries.getKnown().lastOrNull()?.date
        val created = habit.createdOn?.takeIf { !habit.isNegative && !it.isNewerThan(today) }
        val start = if (firstEntry == null || (created != null && created.isOlderThan(firstEntry))) created else firstEntry
        return start?.takeIf { !it.isNewerThan(today) }
    }

    /**
     * The due units of [habit] up to [today]: days, or calendar weeks or months for [unit]. A day or
     * period only counts as missed once it is over; today and the running period are pending, unless
     * already done.
     */
    fun unitsOf(habit: Habit, unit: StreakUnit, today: LocalDate, firstWeekday: DayOfWeek): List<UnitOutcome> {
        val first = streakStartOf(habit, today) ?: return emptyList()
        if (first.isNewerThan(today)) return emptyList()
        val result = mutableListOf<UnitOutcome>()
        if (unit == StreakUnit.DAYS) {
            var day = first
            while (!day.isNewerThan(today)) {
                val entry = habit.computedEntries.get(day)
                when {
                    entry.value == Entry.SKIP -> {}
                    entry.completed -> result.add(UnitOutcome(day, true, isPerformed(habit, entry)))
                    day != today -> result.add(UnitOutcome(day, false, false))
                }
                day = day.plus(1)
            }
            return result
        }
        val matchesGoal = StreakUnit.matchesGoal(habit.effectiveFrequency, unit)
        val goal = maxOf(1, habit.effectiveFrequency.numerator)
        for ((start, end) in periodsOf(habit, unit, first, today, firstWeekday, matchesGoal)) {
            val last = if (end.isNewerThan(today)) today else end
            var performed = 0
            var completed = 0
            var missed = 0
            val emptyDays = mutableListOf<LocalDate>()
            val unitStart = if (start.isOlderThan(first)) first else start
            var day = unitStart
            while (!day.isNewerThan(last)) {
                val entry = habit.computedEntries.get(day)
                if (entry.value != Entry.SKIP) {
                    if (entry.completed) {
                        completed++
                    } else if (day != today) {
                        missed++
                        emptyDays.add(day)
                    }
                    if (entry.completed && isPerformed(habit, entry)) performed++
                }
                day = day.plus(1)
            }
            val done = if (matchesGoal) performed >= goal else missed == 0 && completed > 0
            // A calendar period is still running on its last day; rolling blocks end today by design
            val calendar = EntryList.isCalendarPeriod(habit.effectiveFrequency, habit.calendarPeriod)
            val over = if (calendar) end.isOlderThan(today) else !end.isNewerThan(today)
            if (done) {
                result.add(UnitOutcome(last, true, true, unitStart))
            } else if (over && (completed + missed) > 0) {
                // With a matching goal each missing repetition needs a cheat day; otherwise each missed day does
                val missing = if (matchesGoal) goal - performed else missed
                result.add(UnitOutcome(last, false, false, unitStart, maxOf(1, missing), emptyDays))
            }
        }
        return result
    }

    /**
     * The periods of [unit] that count, oldest first: calendar weeks or months in calendar mode,
     * otherwise blocks of 7 or 30 days that end today. Periods that start before the first entry of
     * the habit are left out, unless the goal matches the unit (then reaching it is enough).
     */
    private fun periodsOf(
        habit: Habit,
        unit: StreakUnit,
        first: LocalDate,
        today: LocalDate,
        firstWeekday: DayOfWeek,
        matchesGoal: Boolean
    ): List<Pair<LocalDate, LocalDate>> {
        val periods = mutableListOf<Pair<LocalDate, LocalDate>>()
        if (EntryList.isCalendarPeriod(habit.effectiveFrequency, habit.calendarPeriod)) {
            var start = when (unit) {
                StreakUnit.WEEKS -> first.startOfWeek(firstWeekday)
                StreakUnit.YEARS -> first.startOfYear()
                else -> first.startOfMonth()
            }
            while (!start.isNewerThan(today)) {
                val end = when (unit) {
                    StreakUnit.WEEKS -> start.plus(6)
                    StreakUnit.YEARS -> start.plus(start.yearLength - 1)
                    else -> start.plus(start.monthLength - 1)
                }
                if (!start.isOlderThan(first) || matchesGoal) periods.add(start to end)
                start = end.plus(1)
            }
        } else {
            val length = unit.days
            var end = today
            while (!end.isOlderThan(first)) {
                val start = end.minus(length - 1)
                if (!start.isOlderThan(first) || matchesGoal) periods.add(start to end)
                end = start.minus(1)
            }
            periods.reverse()
        }
        return periods
    }

    private fun isPerformed(habit: Habit, entry: Entry): Boolean =
        if (habit.isNumerical) entry.completed && entry.value != Entry.SKIP else entry.value == Entry.YES_MANUAL
}

/** Cheat days that were used for [habit] and not announced yet; [units] are oldest first. */
data class CheatDayUse(val habit: Habit, val units: List<BridgedUnit>)

/** Finds the cheat days that were used since the user was last told about them (see #210). */
object CheatDayNotices {
    /** Whether the user can record a used cheat day of [habit] as done after all (see #530): yes/no habits of their own. */
    fun canMarkDone(habit: Habit): Boolean = !habit.isNumerical && !habit.isNegative && habit.jointCheatDays == null

    /**
     * The units that a cheat day bridged for each of [habits] and that ended after [notifiedUntil]
     * (exclusive) and before [today]. Habits without such units are left out. Today is never part of
     * it: a unit is only judged once it is over.
     */
    fun newUses(
        habits: List<Habit>,
        history: CheatDayHistory,
        today: LocalDate,
        firstWeekday: DayOfWeek,
        notifiedUntil: LocalDate
    ): List<CheatDayUse> {
        val result = mutableListOf<CheatDayUse>()
        for (habit in habits) {
            if (habit.isNegative) continue
            val units = CheatDayEvaluator.forHabit(habit, history, today, firstWeekday).bridged
                .filter { it.end.isNewerThan(notifiedUntil) && it.end.isOlderThan(today) }
            if (units.isNotEmpty()) result.add(CheatDayUse(habit, units))
        }
        return result
    }
}
