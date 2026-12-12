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
package org.isoron.uhabits.core.commands

import me.tatarka.inject.annotations.Inject
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.ui.NotificationTray
import kotlin.math.roundToInt

/**
 * Restricts what an [ExternalEntryWriter] accepts. Days in the future are always rejected; the
 * default allows everything else.
 *
 * @param yesNoValues the entry values that may be written to a yes/no habit. Numerical habits only
 *   take numbers (and see [numericalUnknown]).
 * @param earliestDate the oldest day that may be written, or null for no limit.
 */
data class WritePolicy(
    val yesNoValues: Set<Int> = setOf(Entry.YES_MANUAL, Entry.NO, Entry.SKIP, Entry.UNKNOWN),
    val earliestDate: LocalDate? = null,
    /** Whether `unknown` (clearing the entry) is accepted for numerical habits too. */
    val numericalUnknown: Boolean = false
)

/**
 * Validates an entry that comes from outside the app and writes it. The caller authenticates the
 * sender and looks up the habit.
 */
@Inject
class ExternalEntryWriter(
    private val habitList: HabitList,
    private val commandRunner: CommandRunner,
    private val notificationTray: NotificationTray
) {
    sealed interface Result {
        data class Ok(val date: LocalDate, val value: Int) : Result
        data object InvalidValue : Result
        data object InvalidDate : Result
    }

    /** A checked write; [command] is null exactly if [result] is not [Result.Ok]. */
    data class Prepared(val result: Result, val command: CreateRepetitionCommand? = null)

    /**
     * Checks and writes an entry, see [prepare].
     */
    fun write(
        habit: Habit,
        rawDate: String?,
        rawValue: String?,
        source: EntrySource,
        policy: WritePolicy = WritePolicy()
    ): Result {
        val prepared = prepare(habit, rawDate, rawValue, source, policy)
        prepared.command?.let {
            commandRunner.run(it)
            cancelReminder(it)
        }
        return prepared.result
    }

    /** A reminder of today has nothing left to ask for once [command] ran. */
    fun cancelReminder(command: CreateRepetitionCommand) {
        if (command.date == getToday()) notificationTray.cancel(command.habit)
    }

    /**
     * Checks an entry without writing it, for callers that run the command themselves.
     *
     * @param rawDate `YYYY-MM-DD`; today if null or blank.
     * @param rawValue for yes/no habits `yes`/`no`/`skip`/`unknown` (or `1`/`0`, `true`/`false`);
     *   for numerical habits a number in the habit's unit.
     * @param timeOfDay see [CreateRepetitionCommand.timeOfDay].
     */
    fun prepare(
        habit: Habit,
        rawDate: String?,
        rawValue: String?,
        source: EntrySource,
        policy: WritePolicy = WritePolicy(),
        timeOfDay: Int? = Entry.TIME_UNCHANGED
    ): Prepared {
        val today = getToday()
        val date = when (val raw = rawDate?.trim()) {
            null, "" -> today
            else -> parseDate(raw) ?: return Prepared(Result.InvalidDate)
        }
        if (date.isNewerThan(today)) return Prepared(Result.InvalidDate)
        if (policy.earliestDate != null && date.isOlderThan(policy.earliestDate)) {
            return Prepared(Result.InvalidDate)
        }

        val raw = rawValue?.trim()?.lowercase() ?: return Prepared(Result.InvalidValue)
        val value = when {
            !habit.isNumerical -> yesNoValue(raw)?.takeIf { it in policy.yesNoValues }
            raw == "unknown" && policy.numericalUnknown -> Entry.UNKNOWN
            else -> numericalValue(raw)
        }
        if (value == null) return Prepared(Result.InvalidValue)

        val notes = habit.originalEntries.get(date).notes
        return Prepared(
            Result.Ok(date, value),
            CreateRepetitionCommand(habitList, habit, date, value, notes, source, timeOfDay)
        )
    }

    private fun yesNoValue(raw: String): Int? = when (raw) {
        "yes", "1", "true" -> Entry.YES_MANUAL
        "no", "0", "false" -> Entry.NO
        "skip" -> Entry.SKIP
        "unknown" -> Entry.UNKNOWN
        else -> null
    }

    /** Numerical entries are stored in thousandths of the habit's unit. */
    private fun numericalValue(raw: String): Int? {
        val number = raw.toDoubleOrNull() ?: return null
        if (number.isNaN() || number < 0 || number > MAX_NUMERICAL_VALUE) return null
        return (number * 1000).roundToInt()
    }

    private fun parseDate(raw: String): LocalDate? {
        val match = DATE_PATTERN.matchEntire(raw) ?: return null
        val (y, m, d) = match.destructured
        val month = m.toInt()
        val day = d.toInt()
        if (month !in 1..12 || day !in 1..31) return null
        val date = LocalDate(y.toInt(), month, day)
        // Rejects days that do not exist in that month, e.g. 2026-02-30.
        return date.takeIf { it.toCSVString() == raw }
    }

    private companion object {
        /** Keeps `value * 1000` well within [Int]. */
        const val MAX_NUMERICAL_VALUE = 1_000_000.0
        val DATE_PATTERN = Regex("""(\d{4})-(\d{2})-(\d{2})""")
    }
}
