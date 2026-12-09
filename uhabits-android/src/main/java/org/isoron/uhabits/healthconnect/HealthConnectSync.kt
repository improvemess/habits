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
package org.isoron.uhabits.healthconnect

import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.commands.EntrySource
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HealthConnectDataType
import org.isoron.uhabits.core.models.UnitKind
import java.time.LocalDateTime
import kotlin.math.roundToInt

/**
 * Writes Health Connect values into the habits linked to a data type (see #234).
 *
 * Free of Android types, so the policy below can be tested on the JVM against a fake
 * [HealthConnectValueReader]:
 * - Only measurable habits with a [org.isoron.uhabits.core.models.HealthConnectDataType] link
 *   are touched, and only while the needed permission is granted.
 * - A day is only ever filled in when it is currently blank ([Entry.UNKNOWN]). An entry the user
 *   made, or that a previous sync wrote, is never overwritten; this is a deliberate "fill gaps
 *   only" policy, since entries don't record where they came from, so a later sync could not
 *   tell its own earlier entry apart from a manual one.
 * - A day is only filled in once its Health Connect window ([window]) has ended. Since nothing is
 *   ever overwritten, a value read while the day is still running (today's steps at 8:00) would
 *   otherwise stay incomplete for good. Today's steps therefore show up the next day, last
 *   night's sleep from [SLEEP_DAY_START_HOUR]:00 on.
 * - Up to [backfillDays] are checked each run (today included), so a habit just linked to Health
 *   Connect also gets its recent history filled in, not only today onward.
 */
class HealthConnectSync(
    private val habitList: HabitList,
    private val commandRunner: CommandRunner,
    private val reader: HealthConnectValueReader,
    private val backfillDays: Int = 7,
    private val now: () -> LocalDateTime = { LocalDateTime.now() }
) {
    suspend fun sync() {
        if (!reader.isAvailable()) return
        val today = getToday()
        for (habit in habitList) {
            val type = habit.healthConnectDataType ?: continue
            if (!habit.isNumerical) continue
            ensureDurationUnit(habit, type)
            if (!reader.hasPermission(type)) continue
            for (offset in 0 until backfillDays) {
                syncDay(habit, type, today.minus(offset))
            }
        }
    }

    /**
     * Sleep duration is always shown as h:mm, not as a bare minutes number (see #285). Fixes
     * habits linked to it before the unit kind was set automatically; new links are already
     * handled in the editor.
     */
    private fun ensureDurationUnit(habit: Habit, type: HealthConnectDataType) {
        if (type != HealthConnectDataType.SLEEP_DURATION || habit.unitKind == UnitKind.DURATION) return
        habit.unitKind = UnitKind.DURATION
        habit.unit = ""
        habitList.update(habit)
    }

    private suspend fun syncDay(habit: Habit, type: HealthConnectDataType, date: LocalDate) {
        if (habit.originalEntries.get(date).value != Entry.UNKNOWN) return
        if (type.window(date).end > now()) return
        val value = reader.read(type, date) ?: return
        val notes = habit.originalEntries.get(date).notes
        commandRunner.run(
            CreateRepetitionCommand(
                habitList,
                habit,
                date,
                (value * 1000).roundToInt(),
                notes,
                EntrySource.EXTERNAL
            )
        )
    }
}
