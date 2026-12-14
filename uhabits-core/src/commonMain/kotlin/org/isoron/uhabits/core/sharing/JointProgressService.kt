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

import org.isoron.platform.Synchronized
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getFirstWeekday
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.JointTeam
import org.isoron.uhabits.core.models.Pause
import org.isoron.uhabits.core.models.TeamMember

/**
 * Hands every own joint habit what is known about its members, so that
 * [org.isoron.uhabits.core.models.Habit.overall] shows what was done together.
 * Uses only what is stored on this device.
 */
class JointProgressService(
    private val store: JointHabitStore,
    private val jointSync: JointSync,
    private val groups: JointGroups,
    private val friends: FriendStore,
    private val habitList: HabitList,
    /** The day of a moment (epoch millis) on this device. */
    private val dayOf: (Long) -> LocalDate,
    /** The name of a member as the user knows them. */
    private val nameOf: (JointPerson) -> String
) {
    /**
     * Brings the habits up to date; call before showing them and after data of
     * members arrived. Only habits whose team changed are recomputed. Returns
     * whether any did.
     */
    @Synchronized
    fun attach(): Boolean {
        val joint = store.findAll().associateBy { it.habitUuid }
        var changed = false
        for (habit in habitList) {
            val team = joint[habit.uuid]?.let { teamOf(it) }
            if (team == habit.team) continue
            habit.team = team
            habit.recompute()
            changed = true
        }
        return changed
    }

    private fun teamOf(joint: JointHabit): JointTeam? {
        val people = groups.people(joint.habitUuid)
        val me = people.firstOrNull { it.isMe } ?: return null
        // Until the membership started, the habit is a personal one
        if (me.member.firstSince == null) return null
        val weekday = jointSync.settingsOf(joint.habitUuid)?.firstWeekday
        val shares = friends.findAll().filter { it.status != FriendShare.Status.HELD }.sortedBy { it.id }
        return JointTeam(
            me = me.member.fingerprint,
            members = people.map { memberOf(it, joint.sharedId, shares) },
            firstWeekday = weekday?.let { DayOfWeek.entries[it - 1] } ?: getFirstWeekday(),
            // What the group did stays as it was when the user left
            asOf = me.member.leftOn ?: getToday()
        )
    }

    /**
     * The habits of a member that arrived for this joint habit, oldest first:
     * somebody who joined again has one per membership.
     */
    private fun memberOf(person: JointPerson, jointId: String, shares: List<FriendShare>): TeamMember {
        val member = person.member
        val theirs = if (person.isMe) {
            emptyList()
        } else {
            shares.filter { share ->
                val linked = share.shareId == member.friendShareId
                val earlier = member.friendshipId != null && share.friendshipId == member.friendshipId &&
                    share.metadata?.joint?.id == jointId
                (linked || earlier) && FriendCrypto.canonicalServerUrl(share.serverUrl) == member.serverUrl
            }
        }
        val syncedAt = theirs.mapNotNull { it.syncedAt }.maxOrNull()
        val entries = mutableMapOf<LocalDate, Int>()
        var arrived = false
        for (share in theirs) {
            val metadata = share.metadata ?: continue
            arrived = true
            entries.putAll(friends.entries(share.id).filterKeys { it >= metadata.historyStart })
        }
        return TeamMember(
            id = member.fingerprint,
            name = nameOf(person),
            countsSince = member.countsSince,
            leftOn = member.leftOn,
            dormant = member.dormancies,
            entries = entries.takeIf { arrived },
            pauses = theirs.flatMap { it.metadata?.pauses.orEmpty() }.distinct().map { Pause(it.start, it.end) },
            syncedAt = syncedAt,
            // The own data is complete; without a time of the fetch nothing of the others is over
            knownUntil = if (person.isMe) null else syncedAt?.let(dayOf) ?: LocalDate(0),
            earlier = member.earlier
        )
    }
}
