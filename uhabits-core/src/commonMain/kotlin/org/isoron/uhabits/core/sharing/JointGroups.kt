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

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.commands.ArchiveHabitsCommand
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.commands.DeleteHabitsCommand
import org.isoron.uhabits.core.io.Logging
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.Membership
import org.isoron.uhabits.core.models.ModelFactory
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.preferences.Preferences

/** A member of a joint habit as the user sees them. */
data class JointPerson(
    val member: JointMember,
    val isMe: Boolean,
    /** Null if this device is not a friend of the member (or for [isMe]). */
    val friend: FriendPin?,
    /** The name the member chose, for somebody who is not a friend yet. */
    val name: String?,
    /** The habit of the member arrives on this device. */
    val followed: Boolean
) {
    val missingFriendship: Boolean get() = !isMe && member.leftOn == null && friend == null
}

/** Why the user has to decide how to go on, see [JointGroups.pendingExit]. */
enum class JointExit {
    /** Somebody else removed the user. */
    REMOVED,

    /** Everybody else left. */
    ALONE
}

/** Two members of a joint habit (fingerprints) who are no friends any more. */
data class JointRift(val first: String, val second: String) {
    operator fun contains(fingerprint: String) = fingerprint == first || fingerprint == second
}

/**
 * Creating, inviting into, joining and leaving joint habits, removing members
 * and setting them dormant, and connecting
 * their members: every member shares their habit with every other member who is
 * a pinned friend, and counts from the day all these connections are in place.
 * [JointSync] keeps settings and member list the same on all devices.
 *
 * Who is gone loses access once they know that they are gone, and who left
 * stops sharing once the others took their access away, so that both sides
 * learn about it first. After [GRACE_DAYS] neither waits any longer.
 */
class JointGroups(
    private val jointSync: JointSync,
    private val store: JointHabitStore,
    private val friends: FriendsService,
    private val pins: FriendPinStore,
    private val habitList: HabitList,
    private val commandRunner: CommandRunner,
    private val modelFactory: ModelFactory,
    private val preferences: Preferences,
    private val sharing: SharingService,
    private val grants: GrantService,
    private val access: ShareAccess,
    private val inbox: GrantInbox,
    /** Fingerprint of the own identity. */
    private val fingerprint: () -> String,
    logging: Logging,
    /** Sends the outbox, so that a friend who is granted access finds the current metadata. */
    private val publish: suspend () -> Unit
) {
    private val logger = logging.getLogger("JointGroups")

    /** Two runs at once could share a habit twice. */
    private val connecting = Mutex()

    /** The friends who can be members of a joint habit on [serverUrl]. */
    fun candidates(serverUrl: String): List<FriendPin> {
        val server = canonical(serverUrl)
        return pins.all().filter {
            it.state == FriendPin.State.PINNED && it.friendshipId != null && it.serverUrl == server && !it.mcp
        }
    }

    fun isJoint(habit: Habit): Boolean = habit.uuid?.let { store.findByHabit(it) } != null

    /**
     * Makes [habit] a joint habit and invites [friends]. Works without a
     * connection; [connect] sends the invitations.
     */
    suspend fun create(habit: Habit, friends: List<FriendPin>, serverUrl: String) {
        require(friends.size < MAX_MEMBERS) { "too many members" }
        val joint = jointSync.create(habit, canonical(serverUrl))
        invite(joint.habitUuid, friends)
    }

    /** Friends who can still be invited into the joint habit of [habitUuid]. */
    fun invitable(habitUuid: String): List<FriendPin> {
        val joint = store.findByHabit(habitUuid) ?: return emptyList()
        val members = store.members(joint.jointId)
        val own = members.own() ?: return emptyList()
        if (own.leftOn != null || freeSlots(habitUuid) == 0) return emptyList()
        // Somebody who left or was removed can be invited again
        return candidates(own.serverUrl).filter { pin ->
            members.none { it.fingerprint == pin.fingerprint && it.leftOn == null }
        }
    }

    /** How many more people can be invited. */
    fun freeSlots(habitUuid: String): Int {
        val joint = store.findByHabit(habitUuid) ?: return 0
        return (MAX_MEMBERS - store.members(joint.jointId).count { it.leftOn == null }).coerceAtLeast(0)
    }

    /** Adds [friends] to the member list; [connect] sends the invitations. */
    fun invite(habitUuid: String, friends: List<FriendPin>) {
        val joint = requireNotNull(store.findByHabit(habitUuid)) { "not a joint habit" }
        val members = store.members(joint.jointId)
        val own = requireNotNull(members.own()) { "not a member" }
        val new = friends.filter { pin -> members.none { it.fingerprint == pin.fingerprint && it.leftOn == null } }
        require(new.size <= freeSlots(habitUuid)) { "too many members" }
        for (pin in new) {
            require(pin.serverUrl == own.serverUrl && pin.state == FriendPin.State.PINNED) { "not a friend" }
            val before = members.firstOrNull { it.fingerprint == pin.fingerprint }
            jointSync.updateMember(
                JointMember(
                    joint.jointId,
                    pin.fingerprint,
                    pin.serverUrl,
                    pin.friendshipId,
                    null,
                    JointMember.State.INVITED,
                    dormancies = before?.endedDormancies(own.fingerprint).orEmpty(),
                    // A new membership; what counted before stays
                    earlier = before?.let { it.earlier + Membership(it.countsSince!!, it.leftOn) }.orEmpty()
                )
            )
        }
    }

    /** The dormant stretches of a membership that is over, none of them running any more. */
    private fun JointMember.endedDormancies(by: String) = dormancies.map {
        if (it.until != null) return@map it
        val end = if (it.since.isNewerThan(leftOn!!)) it.since else leftOn
        it.copy(until = end, changedAt = it.changedAt + 1, changedBy = by)
    }

    /** Lets [connect] send the invitation to the member again, e.g. after it expired. */
    suspend fun resend(habitUuid: String, fingerprint: String) {
        val joint = store.findByHabit(habitUuid) ?: return
        commandRunner.runExclusively {
            store.members(joint.jointId).firstOrNull { it.fingerprint == fingerprint }
                ?.let { store.putMember(it.copy(granted = false)) }
            null
        }
    }

    /**
     * The invitation in [metadata] if the user is invited and has not joined
     * yet, or left and is invited again.
     */
    fun invitationIn(metadata: SharedHabitMetadata?): JointMetadata? {
        val joint = metadata?.joint ?: return null
        val me = fingerprint()
        val mine = joint.members.firstOrNull { it.fp == me && it.left == null } ?: return null
        val known = store.findByJointId(joint.id)
        if (known != null) {
            val own = store.members(known.jointId).own() ?: return null
            // Only by somebody who knows that the user left, not by what was sent before that
            if (own.leftOn == null || mine.earlier.none { it.since == own.countsSince }) return null
        }
        if (joint.members.count { it.since != null && it.left == null && it.fp != me } >= MAX_MEMBERS) return null
        return joint
    }

    /** Like [invitationIn], but only if the user was a member of this joint habit before. */
    fun invitedAgain(metadata: SharedHabitMetadata?): JointMetadata? =
        invitationIn(metadata)?.takeIf { store.findByJointId(it.id) != null }

    /** Members of the invitation [joint] the user has to add as friends before counting. */
    fun missingFriends(joint: JointMetadata, serverUrl: String): List<JointMetadataMember> {
        val me = fingerprint()
        val known = candidates(serverUrl).map { it.fingerprint }.toSet()
        return joint.members.filter { it.fp != me && it.left == null && it.fp !in known }
    }

    /**
     * "Do it together": creates the own habit from the invitation in
     * [invitation] and makes it part of the joint habit. The membership starts
     * once [connect] finds all connections in place.
     *
     * Somebody who joins again gets a new habit with their history of the
     * earlier membership, which keeps counting. The old habit stays as it was.
     */
    suspend fun join(invitation: FriendShare): Habit {
        val metadata = requireNotNull(invitation.metadata) { "nothing received yet" }
        val joint = requireNotNull(invitationIn(metadata)) { "not invited" }
        val before = store.findByJointId(joint.id)?.let { retire(it) }
        val old = before?.habit
        val model = modelFactory.buildHabit()
        val uuid = model.uuid
        JointSettings.of(metadata)?.applyTo(model, preferences.midnightDelayHours)
        model.color = old?.color ?: PaletteColor(metadata.color)
        model.createdOn = old?.createdOn ?: getToday()
        model.listId = old?.listId ?: preferences.selectedListId
        old?.let { model.categories = it.categories }
        commandRunner.runExclusively {
            val command = CreateHabitCommand(modelFactory, habitList, model).also { it.run() }
            if (old != null) copyHistory(old, requireNotNull(habitList.getByUUID(uuid)), before.leftOn)
            command
        }
        val habit = requireNotNull(habitList.getByUUID(uuid))
        jointSync.join(habit, metadata, canonical(invitation.serverUrl), before?.memberships.orEmpty())
        return habit
    }

    /** What is left of an earlier membership of the user: the frozen habit, if it was not deleted. */
    private class Before(val habit: Habit?, val leftOn: LocalDate, val memberships: List<Membership>)

    /**
     * Ends the earlier part of the user in [joint] for good, before joining
     * again: the old habit stays as it was, its share ends.
     */
    private suspend fun retire(joint: JointHabit): Before {
        // Removed, and not chosen yet how to go on
        if (joint.state != JointHabit.State.ENDED) leave(joint.habitUuid, continueAlone = false)
        val own = requireNotNull(store.members(joint.jointId).own()) { "not a member" }
        val leftOn = requireNotNull(own.leftOn) { "still a member" }
        val habit = habitList.getByUUID(joint.habitUuid)
        val share = habit?.let { sharing.sharesOf(it) }?.firstOrNull { it.shareId == joint.ownShareId }
        if (share != null) {
            publish()
            // Who invites the user again knows that they left
            sharing.stopSharing(share)
            publish()
        }
        commandRunner.runExclusively {
            store.retire(joint.habitUuid)
            null
        }
        return Before(habit, leftOn, own.earlier + Membership(requireNotNull(own.countsSince), leftOn))
    }

    /** The entries, notes and pauses of the earlier membership, so that it keeps counting. */
    private fun copyHistory(from: Habit, to: Habit, until: LocalDate) {
        from.originalEntries.getKnown().filter { !it.date.isNewerThan(until) }.forEach { to.originalEntries.add(it) }
        from.pauses.getAll().forEach { to.pauses.add(it) }
        to.recompute()
        habitList.resort()
    }

    /**
     * Whether the user may remove the member: the creator may, and any member
     * once the creator has left.
     */
    fun canRemove(habitUuid: String, fingerprint: String): Boolean {
        val joint = store.findByHabit(habitUuid) ?: return false
        val members = store.members(joint.jointId)
        val own = members.own() ?: return false
        if (joint.state == JointHabit.State.ENDED || own.leftOn != null) return false
        if (fingerprint == own.fingerprint || members.none { it.fingerprint == fingerprint && it.leftOn == null }) {
            return false
        }
        val creator = members.firstOrNull { it.fingerprint == joint.createdBy }
        return own.fingerprint == joint.createdBy || creator?.leftOn != null
    }

    /**
     * Removes a member: they count until yesterday. Every device takes away the
     * access to its own habit once the removed one knows, see [connect].
     */
    fun remove(habitUuid: String, fingerprint: String) {
        require(canRemove(habitUuid, fingerprint)) { "not allowed to remove this member" }
        val joint = requireNotNull(store.findByHabit(habitUuid))
        val member = store.members(joint.jointId).first { it.fingerprint == fingerprint }
        jointSync.updateMember(member.copy(leftOn = getToday(), state = JointMember.State.REMOVED))
    }

    /** Whether the user may set the member dormant or back: any member, for whoever counts. */
    fun canSetDormant(habitUuid: String, fingerprint: String): Boolean {
        val joint = store.findByHabit(habitUuid) ?: return false
        val members = store.members(joint.jointId)
        val own = members.own() ?: return false
        if (joint.state == JointHabit.State.ENDED || own.leftOn != null) return false
        return members.any { it.fingerprint == fingerprint && it.leftOn == null && it.countsSince != null }
    }

    /** See [JointSync.setDormant]. */
    fun setDormant(habitUuid: String, fingerprint: String, dormant: Boolean) {
        require(canSetDormant(habitUuid, fingerprint)) { "not allowed to change this member" }
        val joint = requireNotNull(store.findByHabit(habitUuid))
        jointSync.setDormant(store.members(joint.jointId).first { it.fingerprint == fingerprint }, dormant)
    }

    /**
     * Pairs of counting members who are no friends any more, from the own
     * friends and from what the others publish. While there is one, the group
     * is incomplete and somebody has to leave.
     */
    fun rifts(habitUuid: String): List<JointRift> {
        val joint = store.findByHabit(habitUuid) ?: return emptyList()
        val members = store.members(joint.jointId)
        val own = members.own() ?: return emptyList()
        if (joint.state == JointHabit.State.ENDED || own.leftOn != null) return emptyList()
        val current = members.filter { it.leftOn == null && it.dormantSince == null && it.countsSince != null }
        val ids = current.map { it.fingerprint }.toSet()
        val shares = friends.friendShares()
        val published = current.filter { it.fingerprint != own.fingerprint }.flatMap { member ->
            shares.firstOrNull { it.shareId == member.friendShareId && canonical(it.serverUrl) == member.serverUrl }
                ?.metadata?.joint?.takeIf { it.id == joint.jointId }
                ?.apart.orEmpty()
                .map { member.fingerprint to it }
        }
        return (jointSync.apartFrom(joint).map { own.fingerprint to it } + published)
            .filter { (a, b) -> a != b && a in ids && b in ids }
            .map { (a, b) -> if (a < b) JointRift(a, b) else JointRift(b, a) }
            .distinct()
            .sortedBy { it.first + it.second }
    }

    /** Whether the user has to choose how to go on with the joint habit of [habitUuid], and why. */
    fun pendingExit(habitUuid: String): JointExit? {
        val joint = store.findByHabit(habitUuid)?.takeIf { it.state != JointHabit.State.ENDED } ?: return null
        val members = store.members(joint.jointId)
        val own = members.own() ?: return null
        if (own.leftOn != null) return JointExit.REMOVED
        val others = members.filter { it.fingerprint != own.fingerprint }
        return if (others.isNotEmpty() && others.all { it.leftOn != null }) JointExit.ALONE else null
    }

    /**
     * Ends the own part in the joint habit of [habitUuid]: by the user's wish,
     * or because of a [pendingExit]. The habit is archived and keeps what
     * everybody did until today. With [continueAlone] a personal copy with the
     * own history takes over, and is returned.
     */
    suspend fun leave(habitUuid: String, continueAlone: Boolean): Habit? {
        var solo: Habit? = null
        var left = false
        // Not waiting for a running [connect]: leaving works at once, also without a connection
        commandRunner.runExclusively {
            val joint = store.findByHabit(habitUuid)?.takeIf { it.state != JointHabit.State.ENDED }
                ?: return@runExclusively null
            val habit = habitList.getByUUID(habitUuid) ?: return@runExclusively null
            val own = store.members(joint.jointId).own() ?: return@runExclusively null
            store.put(joint.copy(state = JointHabit.State.ENDED))
            if (own.leftOn == null) {
                jointSync.updateMember(own.copy(leftOn = getToday(), state = JointMember.State.LEFT))
            }
            left = true
            if (!continueAlone) return@runExclusively null
            val (command, copy) = createSoloCopy(habit)
            solo = copy
            command
        }
        if (!left) return null
        commandRunner.runExclusively {
            val habit = habitList.getByUUID(habitUuid) ?: return@runExclusively null
            // Nothing fills the frozen habit any more; the copy took over
            habit.healthConnectDataType = null
            if (solo != null) habit.reminder = null
            ArchiveHabitsCommand(habitList, listOf(habit)).also { it.run() }
        }
        return solo
    }

    /**
     * Deletes the habit of [habitUuid], which the user has left: at once if
     * nobody has to be told, else archived now and deleted by [connect] once
     * the own share has ended. Deleting it straight away would end the share
     * before the others learn about the leave.
     */
    suspend fun deleteWhenKnown(habitUuid: String) {
        commandRunner.runExclusively {
            val joint = store.findByHabit(habitUuid) ?: return@runExclusively null
            val habit = habitList.getByUUID(habitUuid) ?: return@runExclusively null
            if (!isShared(joint, habit)) return@runExclusively delete(habit)
            store.put(joint.copy(deletePending = true))
            if (habit.isArchived) return@runExclusively null
            ArchiveHabitsCommand(habitList, listOf(habit)).also { it.run() }
        }
    }

    /** Whether the own share of the joint habit of [habit] is still there. */
    fun isShared(habit: Habit): Boolean {
        val joint = habit.uuid?.let { store.findByHabit(it) } ?: return false
        return isShared(joint, habit)
    }

    /** Whether the user still takes part in the joint habit of [habit]. */
    fun isMember(habit: Habit): Boolean {
        val joint = habit.uuid?.let { store.findByHabit(it) } ?: return false
        return joint.state != JointHabit.State.ENDED
    }

    private fun isShared(joint: JointHabit, habit: Habit) =
        sharing.sharesOf(habit).any { it.shareId == joint.ownShareId }

    private fun delete(habit: Habit) = DeleteHabitsCommand(habitList, listOf(habit)).also { it.run() }

    /** Deletes a habit marked by [deleteWhenKnown] once its share is over. */
    private suspend fun finishDeletion(habitUuid: String) {
        commandRunner.runExclusively {
            val joint = store.findByHabit(habitUuid)?.takeIf { it.deletePending } ?: return@runExclusively null
            val habit = habitList.getByUUID(habitUuid) ?: return@runExclusively null
            // Taken out of the archive again: the user wants to keep it
            if (!habit.isArchived) {
                store.put(joint.copy(deletePending = false))
                return@runExclusively null
            }
            if (isShared(joint, habit)) null else delete(habit)
        }
    }

    /** A new personal habit with everything [habit] has: settings, entries, notes and pauses. */
    private fun createSoloCopy(habit: Habit): Pair<CreateHabitCommand, Habit> {
        val model = modelFactory.buildHabit()
        val uuid = model.uuid
        model.copyFrom(habit)
        model.uuid = uuid
        model.isArchived = false
        val command = CreateHabitCommand(modelFactory, habitList, model).also { it.run() }
        val copy = requireNotNull(habitList.getByUUID(uuid))
        habit.originalEntries.getKnown().forEach { copy.originalEntries.add(it) }
        habit.pauses.getAll().forEach { copy.pauses.add(it) }
        copy.recompute()
        habitList.resort()
        return command to copy
    }

    /** The members of the joint habit of [habitUuid], the user first. */
    fun people(habitUuid: String): List<JointPerson> {
        val joint = store.findByHabit(habitUuid) ?: return emptyList()
        val me = fingerprint()
        val published = friends.friendShares()
            .mapNotNull { share -> share.metadata?.joint?.takeIf { it.id == joint.sharedId } }
            .flatMap { it.members }
        return store.members(joint.jointId).map { member ->
            val friend = if (member.fingerprint == me) null else friendOf(member)
            JointPerson(
                member,
                member.fingerprint == me,
                friend,
                published.firstOrNull { it.fp == member.fingerprint && !it.name.isNullOrBlank() }?.name,
                jointSync.isFollowed(member)
            )
        }.sortedBy { !it.isMe }
    }

    /** Whether the own membership of some joint habit has not started yet. */
    fun isJoining(): Boolean = store.findAll().any { joint ->
        val own = store.members(joint.jointId).own()
        joint.state == JointHabit.State.JOINING && own != null && own.leftOn == null
    }

    /**
     * Brings every joint habit up to date: takes over the habits of members,
     * shares the own habit with members who are pinned friends and starts the
     * own membership once everybody is connected. Safe to call at any time.
     * Returns false if something could not be sent and should be tried again.
     */
    suspend fun connect(): Boolean = connecting.withLock {
        var complete = true
        jointSync.sync()
        if (pins.all().any { jointSync.jointIdsAwaiting(it).isNotEmpty() }) {
            if (inbox.sync().errors.values.any { it.isTemporary }) complete = false
        }
        for (joint in store.findAll()) {
            val habit = habitList.getByUUID(joint.habitUuid) ?: continue
            val own = store.members(joint.jointId).own() ?: continue
            try {
                if (own.leftOn != null) {
                    endOwnShare(joint, habit, own)
                    if (joint.deletePending) finishDeletion(joint.habitUuid)
                    continue
                }
                if (joint.state == JointHabit.State.ENDED) continue
                if (!connect(joint, habit, own)) complete = false
            } catch (e: SharingApiException) {
                logger.info("Connecting the members of a joint habit failed: ${e.status}")
                complete = false
            }
        }
        complete
    }

    private suspend fun connect(joint: JointHabit, habit: Habit, own: JointMember): Boolean {
        val share = ownShare(joint, habit, own) ?: return true
        forgetLostFriends(joint, own)
        publish()
        var complete = revokeGone(share, joint.jointId, own)
        val server = own.serverUrl
        var grantedNow = false
        for (member in others(joint.jointId, own)) {
            if (member.granted) continue
            val friend = friendOf(member) ?: continue
            if (friend.serverUrl != server) continue
            try {
                grants.shareWithFriend(share, friend, share.keyRevision)
            } catch (e: FriendsException) {
                logger.info("A member of a joint habit cannot be given access: ${e.error.code}")
                complete = false
                continue
            } catch (e: SharingApiException) {
                logger.info("A member of a joint habit cannot be given access: ${e.status}")
                complete = false
                continue
            }
            updateStored(joint.jointId, member.fingerprint) { it.copy(granted = true, friendshipId = friend.friendshipId) }
            grantedNow = true
        }
        // Who is missing as a friend is part of what is published
        if (grantedNow && joint.state == JointHabit.State.ACTIVE) {
            jointSync.enqueueMeta(joint.habitUuid)
            publish()
        }
        startMembership(joint.habitUuid, own.fingerprint)
        return complete
    }

    /**
     * A friendship that ended took the access with it: granted again if they
     * become friends again, and the others are told that the group is
     * incomplete.
     */
    private suspend fun forgetLostFriends(joint: JointHabit, own: JointMember) {
        val lost = others(joint.jointId, own).filter { it.granted && friendOf(it) == null }
        if (lost.isEmpty()) return
        lost.forEach { member -> updateStored(joint.jointId, member.fingerprint) { it.copy(granted = false) } }
        jointSync.enqueueMeta(joint.habitUuid)
    }

    /**
     * Takes the access to the own [share] away from members who left or were
     * removed, once they know about it. Returns false if it should be tried
     * again later.
     */
    private suspend fun revokeGone(share: Share, jointId: String, own: JointMember): Boolean {
        var complete = true
        for (member in store.members(jointId)) {
            val leftOn = member.leftOn ?: continue
            if (member.fingerprint == own.fingerprint || !member.granted) continue
            val theirs = followedShare(member)
            val knows = theirs != null && (
                theirs.isOver() ||
                    theirs.metadata?.joint?.members?.any { it.fp == member.fingerprint && it.left != null } == true
                )
            if (!knows && !isGraceOver(leftOn)) continue
            val friendshipId = friendOf(member)?.friendshipId ?: continue
            try {
                access.revokeFriend(share, friendshipId)
            } catch (e: SharingApiException) {
                logger.info("A former member of a joint habit still has access: ${e.status}")
                if (e.isTemporary) complete = false
                continue
            }
            updateStored(jointId, member.fingerprint) { it.copy(granted = false) }
        }
        return complete
    }

    /**
     * Stops sharing the habit of a joint habit the user is out of, as soon as
     * everybody who can read it has learned that: they answer by taking the
     * user's access to their habits away.
     */
    private suspend fun endOwnShare(joint: JointHabit, habit: Habit, own: JointMember) {
        val share = sharing.sharesOf(habit).firstOrNull { it.shareId == joint.ownShareId } ?: return
        // The others learn that the user left from what is sent here
        publish()
        val waiting = others(joint.jointId, own).filter { it.granted }
        val everybodyKnows = waiting.all { followedShare(it)?.isOver() == true }
        if (!everybodyKnows && !isGraceOver(own.leftOn!!)) return
        sharing.stopSharing(share)
        publish()
    }

    private fun followedShare(member: JointMember): FriendShare? = friends.friendShares().firstOrNull {
        it.shareId == member.friendShareId && canonical(it.serverUrl) == member.serverUrl
    }

    private fun FriendShare.isOver() = status == FriendShare.Status.ENDED || status == FriendShare.Status.REMOVED

    private fun isGraceOver(leftOn: LocalDate) = !leftOn.plus(GRACE_DAYS).isNewerThan(getToday())

    /**
     * The share of the own habit, created on the first run. Null if the user
     * stopped sharing it: it is not shared again behind their back.
     */
    private suspend fun ownShare(joint: JointHabit, habit: Habit, own: JointMember): Share? {
        val active = sharing.sharesOf(habit).filter { canonical(it.serverUrl) == own.serverUrl }
        active.firstOrNull { it.shareId == joint.ownShareId }?.let { return it }
        val share = active.firstOrNull()
            ?: if (joint.ownShareId == null) {
                sharing.share(habit, own.serverUrl, SharedHistory.FROM_TODAY)
            } else {
                return null
            }
        commandRunner.runExclusively {
            store.findByHabit(joint.habitUuid)?.let { store.put(it.copy(ownShareId = share.shareId)) }
            // Another share than before: everybody needs access to this one.
            if (joint.ownShareId != null) {
                store.members(joint.jointId).forEach { store.putMember(it.copy(granted = false)) }
            }
            null
        }
        // A share from before the habit was joint: its readers need the joint block.
        jointSync.enqueueMeta(joint.habitUuid)
        return share
    }

    /** Sets `countsSince` of the own member once all connections are in place. */
    private suspend fun startMembership(habitUuid: String, me: String) {
        var started: JointMember? = null
        commandRunner.runExclusively {
            val joint = store.findByHabit(habitUuid) ?: return@runExclusively null
            val members = store.members(joint.jointId)
            val own = members.firstOrNull { it.fingerprint == me } ?: return@runExclusively null
            if (own.countsSince == null && own.leftOn == null && own.dormantSince == null) {
                val others = others(joint.jointId, own)
                val counting = others.filter { it.countsSince != null && it.dormantSince == null }
                val connected = others.all { it.granted && friendOf(it) != null } &&
                    counting.all { jointSync.isFollowed(it) }
                if (connected && counting.size < MAX_MEMBERS) {
                    // A first day of its own, also when left and joined again on one day
                    val free = own.earlier.lastOrNull()?.since?.plus(1)
                    val since = if (free != null && free.isNewerThan(getToday())) free else getToday()
                    started = own.copy(countsSince = since, state = JointMember.State.ACTIVE)
                }
            }
            if ((started != null || own.countsSince != null) && joint.state == JointHabit.State.JOINING) {
                store.put(joint.copy(state = JointHabit.State.ACTIVE))
            }
            started?.let { jointSync.updateMember(it) }
            null
        }
        if (started != null) publish()
    }

    private suspend fun updateStored(jointId: String, fingerprint: String, change: (JointMember) -> JointMember) {
        commandRunner.runExclusively {
            store.members(jointId).firstOrNull { it.fingerprint == fingerprint }?.let { store.putMember(change(it)) }
            null
        }
    }

    private fun others(jointId: String, own: JointMember) =
        store.members(jointId).filter { it.fingerprint != own.fingerprint && it.leftOn == null }

    private fun friendOf(member: JointMember): FriendPin? = pins.all().firstOrNull {
        it.state == FriendPin.State.PINNED && it.friendshipId != null &&
            it.fingerprint == member.fingerprint && it.serverUrl == member.serverUrl
    }

    private fun List<JointMember>.own(): JointMember? {
        val me = fingerprint()
        return firstOrNull { it.fingerprint == me }
    }

    private fun canonical(url: String) = FriendCrypto.canonicalServerUrl(url) ?: url

    companion object {
        const val MAX_MEMBERS = 8
        const val GRACE_DAYS = 30
    }
}
