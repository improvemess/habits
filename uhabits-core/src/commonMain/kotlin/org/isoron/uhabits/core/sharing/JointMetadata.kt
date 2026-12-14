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

import org.isoron.platform.time.LocalDate

/**
 * The `joint` block of the share metadata of a joint habit (see
 * `docs/design/friends/JOINT_HABITS.md`): the publisher's view of the joint
 * habit. The settings that have a field of their own in [SharedHabitMetadata]
 * (name, type, target, frequency, ...) belong to the same revision.
 */
data class JointMetadata(
    val id: String,
    val since: LocalDate,
    val createdBy: String,
    /** Revision of the settings; with [updatedAt] and [by] it decides which settings are newer. */
    val rev: Long,
    val updatedAt: Long,
    val by: String,
    /** Encoded histories, copied as they are. */
    val cheatDays: String,
    val dueDays: String,
    val weeklyPlan: String,
    /** [org.isoron.uhabits.core.models.StreakUnit] id, -1 for automatic. */
    val streakUnit: Int,
    /** 1 is Sunday, 7 is Saturday. */
    val firstWeekday: Int,
    val members: List<JointMetadataMember>
)

/** One membership as published in [JointMetadata]. */
data class JointMetadataMember(
    val fp: String,
    val server: String,
    /** First day the member counts, null while joining. */
    val since: LocalDate? = null,
    val left: LocalDate? = null,
    val dormantSince: LocalDate? = null,
    /**
     * The name the member chose, so that somebody who is not their friend yet
     * can be told who is missing. Null if the publisher does not know it.
     */
    val name: String? = null
) {
    /**
     * Combines two views of the same person. The result does not depend on the
     * order in which views are merged.
     *
     * A membership is identified by its first day, which the member's own
     * device sets once. A later first day is a new membership (joined again)
     * and replaces the older one. For the same membership a set end (left or
     * dormant) wins, and the earliest one counts.
     */
    fun merge(other: JointMetadataMember): JointMetadataMember {
        require(fp == other.fp) { "not the same member" }
        val a = normalized()
        val b = other.normalized()
        val order = compareValues(a.since?.daysSince2000, b.since?.daysSince2000)
        if (order != 0) return if (order > 0) a else b
        return a.copy(
            server = minOf(a.server, b.server),
            left = earliest(a.left, b.left),
            dormantSince = earliest(a.dormantSince, b.dormantSince),
            name = listOfNotNull(a.name, b.name).minOrNull()
        )
    }

    /** A membership that ended while joining counts from its end on, i.e. never. */
    fun normalized(): JointMetadataMember =
        if (since != null) this else copy(since = earliest(left, dormantSince))

    private fun earliest(a: LocalDate?, b: LocalDate?): LocalDate? =
        listOfNotNull(a, b).minByOrNull { it.daysSince2000 }
}
