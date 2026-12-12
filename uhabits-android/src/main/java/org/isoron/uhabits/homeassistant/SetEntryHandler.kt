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
package org.isoron.uhabits.homeassistant

import me.tatarka.inject.annotations.Inject
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.EntrySource
import org.isoron.uhabits.core.commands.ExternalEntryWriter
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.ui.NotificationTray
import java.security.MessageDigest

/**
 * Handles a "set entry" command sent by Home Assistant.
 *
 * Free of Android types, so that the validation can be tested on the JVM:
 * the receiver passes the intent extras in as [extras].
 *
 * Extras (all strings, as the Companion App's `intent_extras` syntax can also
 * send typed values, which arrive via [Any.toString]):
 * - `token`: the shared secret
 * - `habit_uuid`
 * - `value`: for yes/no habits `yes`/`no`/`skip`/`unknown` (or `1`/`0`,
 *   `true`/`false`); for numerical habits a number in the habit's unit
 * - `date` (optional): `YYYY-MM-DD`, today by default; must not be in the future
 */
@Inject
class SetEntryHandler(
    private val habitList: HabitList,
    commandRunner: CommandRunner,
    notificationTray: NotificationTray
) {
    private val writer = ExternalEntryWriter(habitList, commandRunner, notificationTray)

    sealed interface Result {
        data class Ok(val habit: Habit, val date: LocalDate, val value: Int) : Result

        /** The integration is disabled or has no token. */
        data object Disabled : Result
        data object Unauthorized : Result
        data object UnknownHabit : Result
        data object InvalidValue : Result
        data object InvalidDate : Result
    }

    /**
     * @param acceptedToken the token commands must carry, or null if commands
     *   are not accepted at all.
     */
    fun handle(extras: (String) -> String?, acceptedToken: String?): Result {
        if (acceptedToken == null) return Result.Disabled
        if (!tokenMatches(extras(EXTRA_TOKEN), acceptedToken)) return Result.Unauthorized

        val habit = extras(EXTRA_HABIT_UUID)?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { habitList.getByUUID(it) }
            ?: return Result.UnknownHabit

        val result = writer.write(
            habit,
            extras(EXTRA_DATE),
            extras(EXTRA_VALUE),
            EntrySource.EXTERNAL
        )
        return when (result) {
            is ExternalEntryWriter.Result.Ok -> Result.Ok(habit, result.date, result.value)
            ExternalEntryWriter.Result.InvalidDate -> Result.InvalidDate
            ExternalEntryWriter.Result.InvalidValue -> Result.InvalidValue
        }
    }

    private fun tokenMatches(given: String?, expected: String): Boolean {
        if (given == null) return false
        return MessageDigest.isEqual(given.toByteArray(), expected.toByteArray())
    }

    companion object {
        const val ACTION_SET_ENTRY = "org.isoron.uhabits.SET_ENTRY"
        const val EXTRA_TOKEN = "token"
        const val EXTRA_HABIT_UUID = "habit_uuid"
        const val EXTRA_VALUE = "value"
        const val EXTRA_DATE = "date"
    }
}
