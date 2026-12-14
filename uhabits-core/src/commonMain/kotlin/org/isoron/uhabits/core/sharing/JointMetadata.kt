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
import org.isoron.uhabits.core.models.Dormancy
import org.isoron.uhabits.core.models.Membership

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
    val members: List<JointMetadataMember>,
    /**
     * Fingerprints of the counting members the publisher is not friends with
     * any more, so that the others know that the group is incomplete.
     */
    val apart: List<String> = emptyList()
)

/** One membership as published in [JointMetadata]. */
data class JointMetadataMember(
    val fp: String,
    val server: String,
    /** First day the member counts, null while joining. */
    val since: LocalDate? = null,
    val left: LocalDate? = null,
    val dormant: List<Dormancy> = emptyList(),
    /**
     * The name the member chose, so that somebody who is not their friend yet
     * can be told who is missing. Null if the publisher does not know it.
     */
    val name: String? = null,
    /** The memberships before the current one, oldest first; empty unless joining again. */
    val earlier: List<Membership> = emptyList()
) {
    /**
     * Combines two views of the same person. The result does not depend on the
     * order in which views are merged.
     *
     * A membership is identified by its first day, which the member's own
     * device sets once. [since], [left] describe the current one; somebody who
     * is invited again starts a new one, and the ones before are kept in
     * [earlier]. A current membership that another view lists as earlier, or a
     * later first day, is replaced. For the same membership a set end wins, and
     * the earliest one counts. The dormant stretches are combined, see
     * [Dormancy.merge].
     */
    fun merge(other: JointMetadataMember): JointMetadataMember {
        require(fp == other.fp) { "not the same member" }
        val views = listOf(normalized(), other.normalized())
        val declared = views.flatMap { it.earlier }
        val past = declared.maxOfOrNull { it.since.daysSince2000 }
        val current = views.filter { it.since == null || past == null || it.since.daysSince2000 > past }
        val since = current.mapNotNull { it.since }.maxByOrNull { it.daysSince2000 }
        val same = current.filter { it.since == since }
        val replaced = views.filter { it.since != null && it.since != since }
            .map { Membership(it.since!!, it.left) }
        return JointMetadataMember(
            fp = fp,
            server = same.minOf { it.server },
            since = since,
            left = same.map { it.left }.reduce(::earliest),
            dormant = Dormancy.merge(views[0].dormant, views[1].dormant),
            name = same.mapNotNull { it.name }.minOrNull(),
            earlier = closed(declared + replaced, since)
        )
    }

    /**
     * A membership that ended while joining counts from its end on, i.e. never;
     * it starts after the ones before, so that it is not taken for one of them.
     */
    fun normalized(): JointMetadataMember {
        val before = closed(earlier, since)
        if (since != null || left == null) return copy(earlier = before)
        val free = before.lastOrNull()?.since?.plus(1)
        val day = if (free != null && free.isNewerThan(left)) free else left
        return copy(since = day, left = day, earlier = before)
    }

    /** One entry per first day, oldest first, each ended by the time the next one starts. */
    private fun closed(periods: List<Membership>, current: LocalDate?): List<Membership> {
        val unique = periods.groupBy { it.since }
            .map { (since, views) -> Membership(since, views.map { it.left }.reduce(::earliest)) }
            .sortedBy { it.since.daysSince2000 }
        return unique.mapIndexed { i, period ->
            period.copy(left = earliest(period.left, unique.getOrNull(i + 1)?.since ?: current))
        }
    }

    private fun earliest(a: LocalDate?, b: LocalDate?): LocalDate? =
        listOfNotNull(a, b).minByOrNull { it.daysSince2000 }
}
