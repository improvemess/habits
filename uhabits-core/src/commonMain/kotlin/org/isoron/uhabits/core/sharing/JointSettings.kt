/*
 * Copyright (C) 2016-2026 Álinson Santos Xavier <git@axavier.org>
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
package org.isoron.uhabits.core.sharing

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.events.HabitEvent
import org.isoron.uhabits.core.events.HabitEventFactory
import org.isoron.uhabits.core.models.CheatDayOverrides
import org.isoron.uhabits.core.models.DueDays
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.IntervalMode
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.PeriodUnit
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.models.UnitKind
import org.isoron.uhabits.core.models.WeeklyPlan
import org.isoron.uhabits.core.models.timeOfDayForStorage
import org.isoron.uhabits.core.models.timeOfDayOnClock

/**
 * The settings that all members of a joint habit share, in the terms of the
 * share metadata. Everything else (colour, categories, reminder, ...) is
 * personal.
 */
@Serializable
data class JointSettings(
    val name: String,
    val type: HabitEvent.Type,
    val kind: HabitEvent.Kind,
    val unit: String,
    val target: Double? = null,
    val targetType: HabitEvent.TargetType? = null,
    val targetUpper: Double? = null,
    val frequencyNumerator: Int,
    val frequencyDenominator: Int,
    val frequencyUnit: Int? = null,
    val intervalMode: Int = 0,
    val calendarPeriod: Boolean = false,
    val countDays: Boolean = false,
    /** `daysSince2000` of the first day of an avoided habit. */
    val negativeSince: Int? = null,
    val cheatDays: String,
    val dueDays: String = "",
    val weeklyPlan: String = "",
    val streakUnit: Int = StreakUnit.AUTO_ID,
    /** 1 is Sunday, 7 is Saturday. */
    val firstWeekday: Int
) {
    /** Writes the settings into [habit]. A joint habit is never record-only. */
    fun applyTo(habit: Habit, midnightDelayHours: Int) {
        habit.name = name
        habit.type = when {
            type != HabitEvent.Type.NUMERICAL -> HabitType.YES_NO
            kind == HabitEvent.Kind.TIME_OF_DAY -> HabitType.TIME_OF_DAY
            else -> HabitType.NUMERICAL
        }
        habit.unitKind = if (kind == HabitEvent.Kind.DURATION) UnitKind.DURATION else UnitKind.OWN
        // The wire unit of durations and times is only the plain text "min".
        habit.unit = if (habit.isDuration) "" else unit
        if (habit.isTimeOfDay) {
            habit.healthConnectDataType = null
            // Which side of midnight a time is stored on depends on the own setting.
            val clock = target?.toInt()
            if (clock != null && timeOfDayOnClock(habit.targetValue.toInt()) != clock) {
                habit.targetValue = timeOfDayForStorage(clock, midnightDelayHours).toDouble()
            }
        } else if (target != null) {
            habit.targetValue = target
        }
        if (habit.isNumerical) {
            habit.targetType = when (targetType) {
                HabitEvent.TargetType.AT_MOST -> NumericalHabitType.AT_MOST
                HabitEvent.TargetType.BETWEEN -> NumericalHabitType.BETWEEN
                else -> NumericalHabitType.AT_LEAST
            }
            habit.targetValueUpper = targetUpper ?: 0.0
        }
        habit.frequency = Frequency(
            frequencyNumerator,
            frequencyDenominator,
            frequencyUnit?.let { PeriodUnit.fromId(it) }
        )
        habit.intervalMode = IntervalMode.fromId(intervalMode)
        habit.calendarPeriod = calendarPeriod
        habit.countDays = countDays
        habit.recordOnly = false
        habit.negativeSince = negativeSince?.let { LocalDate(it) }
        habit.cheatDayOverrides = CheatDayOverrides.decode(cheatDays)
        habit.dueDays = DueDays.decode(dueDays)
        habit.weeklyPlan = WeeklyPlan.decode(weeklyPlan)
        habit.streakUnit = StreakUnit.fromId(streakUnit)
    }

    /** [metadata] with these settings in place of the ones of the habit. */
    fun into(metadata: SharedHabitMetadata): SharedHabitMetadata = metadata.copy(
        name = name,
        habitType = type,
        kind = kind,
        unit = unit,
        target = target,
        targetType = targetType,
        targetUpper = targetUpper,
        frequencyNumerator = frequencyNumerator,
        frequencyDenominator = frequencyDenominator,
        frequencyUnit = frequencyUnit,
        intervalMode = intervalMode,
        calendarPeriod = calendarPeriod,
        countDays = countDays,
        recordOnly = false,
        negativeSince = negativeSince?.let { LocalDate(it) }
    )

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(text: String): JointSettings? =
            runCatching { json.decodeFromString(serializer(), text) }.getOrNull()

        /**
         * The settings of [habit]. A joint habit always has a cheat day rule of
         * its own: if the habit follows the global level, [cheatDays] is used.
         * The first weekday is not a property of the habit.
         */
        fun of(habit: Habit, cheatDays: String, firstWeekday: Int): JointSettings {
            val s = HabitEventFactory.snapshot(habit, withPauses = false)
            return JointSettings(
                name = s.name,
                type = s.habitType,
                kind = if (s.kind == HabitEvent.Kind.RECORD_ONLY) HabitEvent.Kind.MEASURABLE else s.kind,
                unit = s.unit,
                target = s.target,
                targetType = s.targetType,
                targetUpper = s.targetUpper,
                frequencyNumerator = s.frequencyNumerator,
                frequencyDenominator = s.frequencyDenominator,
                frequencyUnit = s.frequencyUnit,
                intervalMode = s.intervalMode,
                calendarPeriod = s.calendarPeriod,
                countDays = s.countDays,
                negativeSince = s.negativeSince?.daysSince2000,
                cheatDays = if (habit.cheatDayOverrides.current == null) cheatDays else habit.cheatDayOverrides.encode(),
                dueDays = habit.dueDays.encode(),
                weeklyPlan = habit.weeklyPlan.encode(),
                streakUnit = habit.streakUnit?.id ?: StreakUnit.AUTO_ID,
                firstWeekday = firstWeekday
            )
        }

        /** The settings published in [metadata], null if it is not of a joint habit. */
        fun of(metadata: SharedHabitMetadata): JointSettings? {
            val joint = metadata.joint ?: return null
            return JointSettings(
                name = metadata.name,
                type = metadata.habitType,
                kind = metadata.kind,
                unit = metadata.unit,
                target = metadata.target,
                targetType = metadata.targetType,
                targetUpper = metadata.targetUpper,
                frequencyNumerator = metadata.frequencyNumerator,
                frequencyDenominator = metadata.frequencyDenominator,
                frequencyUnit = metadata.frequencyUnit,
                intervalMode = metadata.intervalMode,
                calendarPeriod = metadata.calendarPeriod,
                countDays = metadata.countDays,
                negativeSince = metadata.negativeSince?.daysSince2000,
                cheatDays = joint.cheatDays,
                dueDays = joint.dueDays,
                weeklyPlan = joint.weeklyPlan,
                streakUnit = joint.streakUnit,
                firstWeekday = joint.firstWeekday
            )
        }
    }
}
