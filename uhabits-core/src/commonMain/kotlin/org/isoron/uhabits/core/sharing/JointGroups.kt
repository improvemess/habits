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
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateHabitCommand
import org.isoron.uhabits.core.io.Logging
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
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

/**
 * Creating, inviting into and joining joint habits, and connecting their
 * members: every member shares their habit with every other member who is a
 * pinned friend, and counts from the day all these connections are in place.
 * [JointSync] keeps settings and member list the same on all devices.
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
        return candidates(own.serverUrl).filter { pin -> members.none { it.fingerprint == pin.fingerprint } }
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
        val new = friends.filter { pin -> members.none { it.fingerprint == pin.fingerprint } }
        require(new.size <= freeSlots(habitUuid)) { "too many members" }
        for (pin in new) {
            require(pin.serverUrl == own.serverUrl && pin.state == FriendPin.State.PINNED) { "not a friend" }
            jointSync.updateMember(
                JointMember(
                    joint.jointId,
                    pin.fingerprint,
                    pin.serverUrl,
                    pin.friendshipId,
                    null,
                    JointMember.State.INVITED
                )
            )
        }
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

    /** The invitation in [metadata] if the user is invited and has not joined yet. */
    fun invitationIn(metadata: SharedHabitMetadata?): JointMetadata? {
        val joint = metadata?.joint ?: return null
        if (store.findByJointId(joint.id) != null) return null
        val me = fingerprint()
        if (joint.members.none { it.fp == me && it.left == null }) return null
        if (joint.members.count { it.since != null && it.left == null && it.fp != me } >= MAX_MEMBERS) return null
        return joint
    }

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
     */
    suspend fun join(invitation: FriendShare): Habit {
        val metadata = requireNotNull(invitation.metadata) { "nothing received yet" }
        requireNotNull(invitationIn(metadata)) { "not invited" }
        val model = modelFactory.buildHabit()
        JointSettings.of(metadata)?.applyTo(model, preferences.midnightDelayHours)
        model.color = PaletteColor(metadata.color)
        model.createdOn = getToday()
        model.listId = preferences.selectedListId
        commandRunner.runExclusively {
            CreateHabitCommand(modelFactory, habitList, model).also { it.run() }
        }
        val habit = requireNotNull(habitList.getByUUID(model.uuid))
        jointSync.join(habit, metadata, canonical(invitation.serverUrl))
        return habit
    }

    /** The members of the joint habit of [habitUuid], the user first. */
    fun people(habitUuid: String): List<JointPerson> {
        val joint = store.findByHabit(habitUuid) ?: return emptyList()
        val me = fingerprint()
        val published = friends.friendShares()
            .mapNotNull { share -> share.metadata?.joint?.takeIf { it.id == joint.jointId } }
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
            if (joint.state == JointHabit.State.ENDED) continue
            val habit = habitList.getByUUID(joint.habitUuid) ?: continue
            val own = store.members(joint.jointId).own() ?: continue
            if (own.leftOn != null) continue
            try {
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
        var complete = true
        publish()
        val server = own.serverUrl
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
        }
        startMembership(joint.habitUuid, own.fingerprint)
        return complete
    }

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
                    started = own.copy(countsSince = getToday(), state = JointMember.State.ACTIVE)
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
    }
}
