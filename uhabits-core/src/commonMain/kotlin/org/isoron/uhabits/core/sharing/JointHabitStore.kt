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
package org.isoron.uhabits.core.sharing

import org.isoron.platform.io.Database
import org.isoron.platform.io.PreparedStatement
import org.isoron.platform.io.StepResult
import org.isoron.platform.io.run
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.models.Dormancy
import org.isoron.uhabits.core.models.Membership

/** An own habit that is done together with others. */
data class JointHabit(
    val habitUuid: String,
    /** Common id of all members' habits. */
    val jointId: String,
    /** Server id of the own [Share] of the habit, null as long as there is none. */
    val ownShareId: String?,
    val state: State,
    /** First day of the joint habit. */
    val since: LocalDate,
    /** Revision of the joint settings; the newest change wins. */
    val configRevision: Long,
    /** When the settings were changed last (epoch millis). */
    val configUpdatedAt: Long,
    /** Fingerprint of the member who changed the settings last. */
    val configBy: String,
    /** Fingerprint of the creator. */
    val createdBy: String,
    /** The shared settings of this revision, encoded [JointSettings]; null before they arrived. */
    val settings: String? = null,
    /** The user deleted the habit; it is removed once the others know that they left. */
    val deletePending: Boolean = false
) {
    /**
     * The id as the members know it. A habit that the user left and then joined
     * again is kept under its own [jointId], see [JointHabitStore.retire].
     */
    val sharedId: String get() = jointId.substringBefore(RETIRED)

    enum class State { INVITED, JOINING, ACTIVE, ENDED }

    companion object {
        const val RETIRED = '#'
    }
}

/** A member of a joint habit. */
data class JointMember(
    val jointId: String,
    val fingerprint: String,
    val serverUrl: String,
    /** Null if this device is not a friend of the member. */
    val friendshipId: String?,
    /** Server id of the member's [FriendShare], null as long as there is none. */
    val friendShareId: String?,
    val state: State,
    /** First day the member counts, null as long as not all connections are in place. */
    val countsSince: LocalDate? = null,
    /** Day the member left or was removed. */
    val leftOn: LocalDate? = null,
    /** The stretches in which the member does not count, oldest first. */
    val dormancies: List<Dormancy> = emptyList(),
    /** This device has granted the member access to the own share. */
    val granted: Boolean = false,
    /** The memberships before the current one, oldest first. */
    val earlier: List<Membership> = emptyList()
) {
    /** First day the member ever counted, also in an earlier membership. */
    val firstSince: LocalDate?
        get() = (earlier + listOfNotNull(countsSince?.let { Membership(it, leftOn) }))
            .firstOrNull { it.counted }?.since

    /** First day of the running stretch in which the member is dormant, null while not dormant. */
    val dormantSince: LocalDate? get() = dormancies.lastOrNull { it.until == null }?.since

    enum class State { INVITED, JOINING, ACTIVE, LEFT, REMOVED }
}

/**
 * Joint habits and their members, in the `JointHabits` and `JointMembers`
 * tables. Members who left or were removed are kept, because they still count
 * for the days before.
 */
class JointHabitStore(private val db: Database) {

    /** Adds the joint habit or replaces the stored one. */
    fun put(habit: JointHabit) {
        db.run(
            "INSERT OR REPLACE INTO JointHabits(habit, joint_id, own_share_id, state, since, config_rev, " +
                "config_updated_at, config_by, created_by, settings, delete_pending) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
        ) {
            bindText(1, habit.habitUuid)
            bindText(2, habit.jointId)
            bindTextOrNull(3, habit.ownShareId)
            bindText(4, habit.state.name)
            bindLong(5, habit.since.unixTime)
            bindLong(6, habit.configRevision)
            bindLong(7, habit.configUpdatedAt)
            bindText(8, habit.configBy)
            bindText(9, habit.createdBy)
            bindTextOrNull(10, habit.settings)
            bindInt(11, if (habit.deletePending) 1 else 0)
        }
    }

    fun findByHabit(habitUuid: String): JointHabit? =
        queryHabits("WHERE habit = ?") { bindText(1, habitUuid) }.firstOrNull()

    fun findByJointId(jointId: String): JointHabit? =
        queryHabits("WHERE joint_id = ?") { bindText(1, jointId) }.firstOrNull()

    fun findAll(): List<JointHabit> = queryHabits("") {}

    /** Adds the member or replaces the stored one. */
    fun putMember(member: JointMember) {
        db.run(
            "INSERT OR REPLACE INTO JointMembers(joint_id, fingerprint, server_url, friendship_id, " +
                "friend_share_id, state, counts_since, left_on, dormant_since, granted, dormancies, earlier) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
        ) {
            bindText(1, member.jointId)
            bindText(2, member.fingerprint)
            bindText(3, member.serverUrl)
            bindTextOrNull(4, member.friendshipId)
            bindTextOrNull(5, member.friendShareId)
            bindText(6, member.state.name)
            bindDateOrNull(7, member.countsSince)
            bindDateOrNull(8, member.leftOn)
            bindDateOrNull(9, member.dormantSince)
            bindInt(10, if (member.granted) 1 else 0)
            bindTextOrNull(11, encode(member.dormancies))
            bindTextOrNull(12, encodePeriods(member.earlier))
        }
    }

    fun members(jointId: String): List<JointMember> {
        val stmt = db.prepareStatement(
            "SELECT joint_id, fingerprint, server_url, friendship_id, friend_share_id, state, counts_since, " +
                "left_on, granted, dormancies, earlier FROM JointMembers WHERE joint_id = ? ORDER BY fingerprint"
        )
        stmt.bindText(1, jointId)
        val result = mutableListOf<JointMember>()
        while (stmt.step() == StepResult.ROW) {
            result.add(
                JointMember(
                    jointId = stmt.getText(0),
                    fingerprint = stmt.getText(1),
                    serverUrl = stmt.getText(2),
                    friendshipId = stmt.getTextOrNull(3),
                    friendShareId = stmt.getTextOrNull(4),
                    state = JointMember.State.valueOf(stmt.getText(5)),
                    countsSince = stmt.getLongOrNull(6)?.let { LocalDate.fromUnixTime(it) },
                    leftOn = stmt.getLongOrNull(7)?.let { LocalDate.fromUnixTime(it) },
                    dormancies = decodeDormancies(stmt.getTextOrNull(9)),
                    granted = stmt.getInt(8) != 0,
                    earlier = decodePeriods(stmt.getTextOrNull(10))
                )
            )
        }
        stmt.finalize()
        return result
    }

    /**
     * Moves the joint habit of [habitUuid], which the user left, out of the way,
     * so that the user can join the same group again with a new habit. The old
     * habit keeps showing the group as it was.
     */
    fun retire(habitUuid: String) {
        val habit = findByHabit(habitUuid) ?: return
        val retired = "${habit.sharedId}${JointHabit.RETIRED}$habitUuid"
        for (table in listOf("JointMembers", "JointHabits")) {
            db.run("UPDATE $table SET joint_id = ? WHERE joint_id = ?") {
                bindText(1, retired)
                bindText(2, habit.jointId)
            }
        }
    }

    /** Forgets the joint habit of [habitUuid] and its members; the habit itself stays. */
    fun delete(habitUuid: String) {
        val habit = findByHabit(habitUuid) ?: return
        db.run("DELETE FROM JointMembers WHERE joint_id = ?") { bindText(1, habit.jointId) }
        db.run("DELETE FROM JointHabits WHERE habit = ?") { bindText(1, habitUuid) }
    }

    /** Forgets all joint habits, e.g. when all data is deleted. */
    fun clear() {
        db.run("DELETE FROM JointMembers")
        db.run("DELETE FROM JointHabits")
    }

    private fun queryHabits(where: String, bind: PreparedStatement.() -> Unit): List<JointHabit> {
        val stmt = db.prepareStatement(
            "SELECT habit, joint_id, own_share_id, state, since, config_rev, config_updated_at, config_by, " +
                "created_by, settings, delete_pending FROM JointHabits $where ORDER BY joint_id"
        )
        stmt.bind()
        val result = mutableListOf<JointHabit>()
        while (stmt.step() == StepResult.ROW) {
            result.add(
                JointHabit(
                    habitUuid = stmt.getText(0),
                    jointId = stmt.getText(1),
                    ownShareId = stmt.getTextOrNull(2),
                    state = JointHabit.State.valueOf(stmt.getText(3)),
                    since = LocalDate.fromUnixTime(stmt.getLong(4)),
                    configRevision = stmt.getLong(5),
                    configUpdatedAt = stmt.getLong(6),
                    configBy = stmt.getText(7),
                    createdBy = stmt.getText(8),
                    settings = stmt.getTextOrNull(9),
                    deletePending = stmt.getInt(10) != 0
                )
            )
        }
        stmt.finalize()
        return result
    }

    /** `since,until,changedAt,changedBy` per stretch, separated by `;`; dates as Unix time. */
    private fun encode(dormancies: List<Dormancy>): String? = dormancies
        .joinToString(";") { "${it.since.unixTime},${it.until?.unixTime ?: ""},${it.changedAt},${it.changedBy}" }
        .ifEmpty { null }

    private fun decodeDormancies(encoded: String?): List<Dormancy> = encoded?.split(";").orEmpty().map {
        val (since, until, changedAt, changedBy) = it.split(",")
        Dormancy(
            LocalDate.fromUnixTime(since.toLong()),
            until.toLongOrNull()?.let(LocalDate::fromUnixTime),
            changedAt.toLong(),
            changedBy
        )
    }

    /** `since,left` per membership, separated by `;`; dates as Unix time. */
    private fun encodePeriods(periods: List<Membership>): String? = periods
        .joinToString(";") { "${it.since.unixTime},${it.left?.unixTime ?: ""}" }
        .ifEmpty { null }

    private fun decodePeriods(encoded: String?): List<Membership> = encoded?.split(";").orEmpty().map {
        val (since, left) = it.split(",")
        Membership(LocalDate.fromUnixTime(since.toLong()), left.toLongOrNull()?.let(LocalDate::fromUnixTime))
    }

    private fun PreparedStatement.bindTextOrNull(index: Int, value: String?) {
        if (value == null) bindNull(index) else bindText(index, value)
    }

    private fun PreparedStatement.bindDateOrNull(index: Int, value: LocalDate?) {
        if (value == null) bindNull(index) else bindLong(index, value.unixTime)
    }
}
