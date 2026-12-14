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
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.models.CheatDayOverrides
import org.isoron.uhabits.core.models.Dormancy
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.Membership
import org.isoron.uhabits.core.models.ModelFactory
import org.isoron.uhabits.core.models.asCustom
import org.isoron.uhabits.core.preferences.Preferences
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A member changed the settings of the joint habit [habitUuid]. */
data class JointSettingsChange(
    val habitUuid: String,
    /** Fingerprint of the member who made the change. */
    val by: String,
    /** The settings that were replaced were changed on this device. */
    val replacedOwnChange: Boolean
)

/**
 * Keeps joint habits the same on all members' devices, through the `joint`
 * block of the share metadata:
 *
 * - [metadataOf] publishes the own view with every share of a joint habit.
 * - [sync] merges the views of the members, updates the own habits and
 *   [store], and queues the own metadata again if that changed anything. As
 *   merging the same view again changes nothing, devices do not keep answering
 *   each other.
 * - As a [CommandRunner.Listener] it notices changes of shared settings made
 *   on this device; the newest change wins.
 *
 * [create], [join], [updateMember] and [setDormant] are what creating, joining,
 * inviting, leaving, removing and setting dormant change.
 */
class JointSync(
    private val store: JointHabitStore,
    private val shares: ShareStore,
    private val friends: FriendStore,
    private val pins: FriendPinStore,
    private val habitList: HabitList,
    private val commandRunner: CommandRunner,
    private val modelFactory: ModelFactory,
    private val preferences: Preferences,
    /** Fingerprint of the own identity. */
    private val fingerprint: () -> String,
    private val now: () -> Long,
    private val onOutboxChanged: () -> Unit = {},
    private val onSettingsChanged: (JointSettingsChange) -> Unit = {}
) : ShareMetadataSource, CommandRunner.Listener {

    /** A view of a member; [sender] is null for the invitation the user accepted. */
    private data class View(val sender: String?, val share: FriendShare?, val metadata: SharedHabitMetadata)

    /** The shared settings of the joint habit of [habitUuid], e.g. for its first weekday. */
    fun settingsOf(habitUuid: String): JointSettings? =
        store.findByHabit(habitUuid)?.settings?.let { JointSettings.decode(it) }

    override fun isFrozen(habit: Habit): Boolean {
        val joint = habit.uuid?.let { store.findByHabit(it) } ?: return false
        return joint.state == JointHabit.State.ENDED || hasLeft(joint)
    }

    /** Whether the own membership has ended, by leaving or being removed. */
    private fun hasLeft(joint: JointHabit): Boolean {
        val me = fingerprint()
        return store.members(joint.jointId).any { it.fingerprint == me && it.leftOn != null }
    }

    override fun metadataOf(habit: Habit, historyStart: LocalDate): SharedHabitMetadata {
        val plain = ShareMetadataSource.PLAIN.metadataOf(habit, historyStart)
        val joint = habit.uuid?.let { store.findByHabit(it) } ?: return plain
        val settings = joint.settings?.let { JointSettings.decode(it) } ?: return plain
        return settings.into(plain).copy(joint = publishedBy(joint, settings))
    }

    /**
     * Makes [habit] (already in the habit list) a new joint habit with this
     * device as its only member. It gets a cheat day rule of its own if it has
     * none, and is not record-only.
     */
    @OptIn(ExperimentalUuidApi::class)
    suspend fun create(habit: Habit, serverUrl: String): JointHabit {
        val uuid = requireNotNull(habit.uuid) { "habit has no uuid" }
        require(store.findByHabit(uuid) == null) { "habit is joint already" }
        val me = fingerprint()
        val today = getToday()
        commandRunner.runExclusively {
            val settings = JointSettings.of(habit, globalCheatDays(), ownFirstWeekday())
            val jointId = Uuid.random().toString()
            val modified = copyOf(habit)
            settings.applyTo(modified, preferences.midnightDelayHours)
            store.put(
                JointHabit(
                    habitUuid = uuid,
                    jointId = jointId,
                    ownShareId = null,
                    state = JointHabit.State.ACTIVE,
                    since = today,
                    configRevision = 1,
                    configUpdatedAt = now(),
                    configBy = me,
                    createdBy = me,
                    settings = settings.encode()
                )
            )
            store.putMember(
                JointMember(jointId, me, canonical(serverUrl), null, null, JointMember.State.ACTIVE, countsSince = today)
            )
            edit(habit, modified)
        }
        enqueueMeta(uuid)
        return requireNotNull(store.findByHabit(uuid))
    }

    /**
     * Makes [habit], a new habit of this device, part of the joint habit of the
     * invitation [metadata] and takes over its settings. The own membership
     * starts once [updateMember] sets `countsSince`. [earlier] are the own
     * memberships before, when joining again.
     */
    suspend fun join(
        habit: Habit,
        metadata: SharedHabitMetadata,
        serverUrl: String,
        earlier: List<Membership> = emptyList()
    ): JointHabit {
        val uuid = requireNotNull(habit.uuid) { "habit has no uuid" }
        val invitation = requireNotNull(metadata.joint) { "not a joint habit" }
        require(store.findByHabit(uuid) == null && store.findByJointId(invitation.id) == null) { "joined already" }
        val me = fingerprint()
        store.put(
            JointHabit(
                habitUuid = uuid,
                jointId = invitation.id,
                ownShareId = null,
                state = JointHabit.State.JOINING,
                since = invitation.since,
                configRevision = 0,
                configUpdatedAt = 0,
                configBy = "",
                createdBy = invitation.createdBy
            )
        )
        store.putMember(
            JointMember(
                invitation.id,
                me,
                canonical(serverUrl),
                null,
                null,
                JointMember.State.JOINING,
                earlier = earlier
            )
        )
        commandRunner.runExclusively { reconcile(uuid, listOf(View(null, null, metadata))) }
        return requireNotNull(store.findByHabit(uuid))
    }

    /**
     * Stores a change of a member made on this device (invite, join, leave,
     * remove) and publishes it. `countsSince` is set once, by the member's own
     * device. Coming back after `leftOn` means a new membership: the old one
     * moves to `earlier`, `countsSince` and `leftOn` are empty again.
     */
    fun updateMember(member: JointMember) {
        val normalized = member.published().normalized()
        store.putMember(
            member.copy(
                serverUrl = canonical(member.serverUrl),
                countsSince = normalized.since,
                leftOn = normalized.left,
                earlier = normalized.earlier
            )
        )
        store.findByJointId(member.jointId)?.let { enqueueMeta(it.habitUuid) }
    }

    /**
     * Sets [member] dormant from today on, or ends that from today on. Days
     * before today stay as they were.
     */
    fun setDormant(member: JointMember, dormant: Boolean) {
        if ((member.dormantSince != null) == dormant) return
        val today = getToday()
        val spans = member.dormancies
        val old = if (dormant) spans.firstOrNull { it.since == today } else spans.last { it.until == null }
        val changed = Dormancy(
            since = old?.since ?: today,
            until = if (dormant) null else today,
            // Newer than what it replaces, also if another phone's clock was ahead
            changedAt = maxOf(now(), (old?.changedAt ?: 0) + 1),
            changedBy = fingerprint()
        )
        updateMember(member.copy(dormancies = Dormancy.merge(spans.filter { it.since != changed.since }, listOf(changed))))
    }

    /**
     * Whether the group of [joint] is one in which friendships are required: the
     * fingerprints of the members who count but are no friends of this device's
     * user any more.
     */
    internal fun apartFrom(joint: JointHabit): List<String> {
        val members = store.members(joint.jointId)
        val me = fingerprint()
        val own = members.firstOrNull { it.fingerprint == me }
        if (joint.state == JointHabit.State.ENDED || own?.countsSince == null || own.leftOn != null) return emptyList()
        val friendly = pins.all()
            .filter { it.state == FriendPin.State.PINNED && it.friendshipId != null }
            .map { it.fingerprint to it.serverUrl }
            .toSet()
        return members.filter {
            it.fingerprint != me && it.countsSince != null && it.leftOn == null &&
                (it.fingerprint to it.serverUrl) !in friendly
        }.map { it.fingerprint }
    }

    /**
     * Applies what the followed habits of the members say about the joint
     * habits of this device. Safe to call at any time. A joint habit the user
     * left or was removed from stays as it is.
     */
    suspend fun sync() {
        for (joint in store.findAll()) {
            if (joint.state == JointHabit.State.ENDED || hasLeft(joint)) continue
            commandRunner.runExclusively { reconcile(joint.habitUuid, viewsOf(joint.jointId)) }
        }
    }

    override fun onCommandFinished(command: Command) {
        if (command !is EditHabitCommand) return
        val habit = habitList.getById(command.habitId) ?: return
        val joint = habit.uuid?.let { store.findByHabit(it) } ?: return
        if (joint.state == JointHabit.State.ENDED || hasLeft(joint)) return
        val captured = withLocalChanges(joint, habit)
        if (captured == joint) return
        store.put(captured)
        enqueueMeta(joint.habitUuid)
    }

    /**
     * The joint habits of this device that wait for the habit of [sender]: the
     * user created or joined them, [sender] is a member and their habit is not
     * followed yet. A grant of a pinned friend for one of these is taken over
     * without asking, see [GrantInbox].
     */
    fun jointIdsAwaiting(sender: FriendPin): Set<String> {
        if (sender.state != FriendPin.State.PINNED) return emptySet()
        val me = fingerprint()
        return store.findAll().filter { joint ->
            if (joint.state == JointHabit.State.ENDED || habitList.getByUUID(joint.habitUuid) == null) return@filter false
            val members = store.members(joint.jointId)
            if (members.none { it.fingerprint == me && it.leftOn == null }) return@filter false
            members.any { member ->
                member.fingerprint == sender.fingerprint && member.serverUrl == sender.serverUrl &&
                    member.leftOn == null && !isFollowed(member)
            }
        }.map { it.jointId }.toSet()
    }

    /** Whether the habit of [member] arrives on this device. */
    fun isFollowed(member: JointMember): Boolean {
        val shareId = member.friendShareId ?: return false
        val status = friends.find(member.serverUrl, shareId)?.status
        return status == FriendShare.Status.ACTIVE || status == FriendShare.Status.INACTIVE
    }

    private fun viewsOf(jointId: String): List<View> {
        val known = pins.all().filter { it.state == FriendPin.State.PINNED }
        return friends.findAll().filter { it.status != FriendShare.Status.HELD }.mapNotNull { share ->
            val metadata = share.metadata?.takeIf { it.joint?.id == jointId } ?: return@mapNotNull null
            val server = canonical(share.serverUrl)
            val pin = known.firstOrNull { it.friendshipId == share.friendshipId && it.serverUrl == server }
                ?: return@mapNotNull null
            View(pin.fingerprint, share, metadata)
        }.sortedWith(compareBy<View> { it.sender }.thenBy { it.share?.id })
    }

    /** Merges [views] into the joint habit of [habitUuid]; returns the command that changed the habit. */
    private fun reconcile(habitUuid: String, views: List<View>): Command? {
        val stored = store.findByHabit(habitUuid) ?: return null
        val habit = habitList.getByUUID(habitUuid) ?: return null
        val before = stored.settings?.let { JointSettings.decode(it) }?.let { publishedBy(stored, it) }
        var joint = withLocalChanges(stored, habit)
        val me = fingerprint()
        var change: JointSettingsChange? = null

        // A view can introduce the sender of another one, so go on as long as one is accepted.
        val open = views.toMutableList()
        do {
            val accepted = open.filter { view ->
                view.sender == null || store.members(joint.jointId).any { it.fingerprint == view.sender }
            }
            open.removeAll(accepted)
            for (view in accepted) {
                val published = view.metadata.joint ?: continue
                val sender = store.members(joint.jointId).firstOrNull { it.fingerprint == view.sender }
                // Who has left only speaks for themselves, e.g. to come back.
                val gone = sender?.leftOn != null
                for (member in published.members) {
                    if (!gone || member.fp == view.sender) merge(joint.jointId, member)
                }
                if (view.share != null) link(joint.jointId, view.sender!!, view.share, published)
                if (gone || !isNewer(published, joint)) continue
                val settings = JointSettings.of(view.metadata) ?: continue
                if (joint.configRevision > 0 && published.by != me) {
                    change = JointSettingsChange(habitUuid, published.by, joint.configBy == me)
                }
                joint = joint.copy(
                    configRevision = published.rev,
                    configUpdatedAt = published.updatedAt,
                    configBy = published.by,
                    settings = settings.encode()
                )
            }
        } while (accepted.isNotEmpty())

        val settings = joint.settings?.let { JointSettings.decode(it) } ?: return null
        val modified = copyOf(habit)
        settings.applyTo(modified, preferences.midnightDelayHours)
        // Stored as the habit has it, so that it is not taken for a change of its own.
        val applied = JointSettings.of(modified, settings.cheatDays, settings.firstWeekday)
        joint = joint.copy(settings = applied.encode())
        store.put(joint)
        if (publishedBy(joint, applied) != before) enqueueMeta(habitUuid)
        change?.let(onSettingsChanged)
        return if (modified == habit) null else edit(habit, modified)
    }

    /** Gives settings changed on this device a revision of their own. */
    private fun withLocalChanges(joint: JointHabit, habit: Habit): JointHabit {
        // Nothing to compare with before the first settings arrived.
        val agreed = joint.settings?.let { JointSettings.decode(it) } ?: return joint
        val current = JointSettings.of(habit, agreed.cheatDays, agreed.firstWeekday)
        if (current == agreed) return joint
        return joint.copy(
            configRevision = joint.configRevision + 1,
            configUpdatedAt = now(),
            configBy = fingerprint(),
            settings = current.encode()
        )
    }

    private fun isNewer(published: JointMetadata, joint: JointHabit): Boolean = compareValuesBy(
        Triple(published.rev, published.updatedAt, published.by),
        Triple(joint.configRevision, joint.configUpdatedAt, joint.configBy),
        { it.first },
        { it.second },
        { it.third }
    ) > 0

    private fun merge(jointId: String, published: JointMetadataMember) {
        // Names are only shown, never stored.
        val incoming = published.copy(name = null)
        val known = store.members(jointId).firstOrNull { it.fingerprint == incoming.fp }
        val old = known?.published()
        val merged = old?.merge(incoming) ?: incoming.normalized()
        if (merged == old) return
        // Somebody who joins again gets access anew, and sends a new habit
        val replaced = old != null && merged.earlier.size > old.earlier.size
        val previous = known?.state?.takeIf { !replaced }
        val state = when {
            merged.left != null -> if (previous == JointMember.State.REMOVED) JointMember.State.REMOVED else JointMember.State.LEFT
            merged.since != null -> JointMember.State.ACTIVE
            else -> previous ?: JointMember.State.INVITED
        }
        store.putMember(
            JointMember(
                jointId = jointId,
                fingerprint = incoming.fp,
                serverUrl = merged.server,
                friendshipId = known?.friendshipId,
                friendShareId = known?.friendShareId?.takeIf { !replaced },
                state = state,
                countsSince = merged.since,
                leftOn = merged.left,
                dormancies = merged.dormant,
                granted = !replaced && known?.granted == true,
                earlier = merged.earlier
            )
        )
    }

    /** Remembers which followed habit and friendship belong to the member. */
    private fun link(jointId: String, fingerprint: String, share: FriendShare, published: JointMetadata) {
        val member = store.members(jointId).firstOrNull { it.fingerprint == fingerprint } ?: return
        // Not the habit of an earlier membership of somebody who is back
        val own = published.members.firstOrNull { it.fp == fingerprint }
        if (member.leftOn == null && (own == null || own.left != null || own.earlier.size < member.earlier.size)) return
        val linked = member.copy(friendshipId = share.friendshipId, friendShareId = share.shareId)
        if (linked != member) store.putMember(linked)
    }

    private fun publishedBy(joint: JointHabit, settings: JointSettings) = JointMetadata(
        id = joint.sharedId,
        since = joint.since,
        createdBy = joint.createdBy,
        rev = joint.configRevision,
        updatedAt = joint.configUpdatedAt,
        by = joint.configBy,
        cheatDays = settings.cheatDays,
        dueDays = settings.dueDays,
        weeklyPlan = settings.weeklyPlan,
        streakUnit = settings.streakUnit,
        firstWeekday = settings.firstWeekday,
        members = store.members(joint.jointId).map { it.published().copy(name = nameToPublish(it.fingerprint)) },
        apart = apartFrom(joint)
    )

    /** What the person chose to show to friends, never the label this device's user gave them. */
    private fun nameToPublish(fp: String): String? =
        if (fp == fingerprint()) {
            pins.ownDisplayName
        } else {
            pins.all().firstOrNull { it.fingerprint == fp }?.displayName
        }?.takeIf { it.isNotBlank() }

    private fun JointMember.published() =
        JointMetadataMember(fingerprint, serverUrl, countsSince, leftOn, dormancies, earlier = earlier)

    internal fun enqueueMeta(habitUuid: String) {
        val active = shares.findActiveByHabit(habitUuid)
        if (active.isEmpty()) return
        val time = now()
        for (share in active) shares.enqueue(OutboxItem(share.id, OutboxItem.Kind.META, null, time))
        onOutboxChanged()
    }

    private fun copyOf(habit: Habit): Habit = modelFactory.buildHabit().also {
        it.copyFrom(habit)
        it.id = habit.id
    }

    private fun edit(habit: Habit, modified: Habit): Command =
        EditHabitCommand(habitList, habit.id!!, modified).also { it.run() }

    private fun globalCheatDays(): String {
        val rule = preferences.cheatDayHistory.current.asCustom()
        return CheatDayOverrides().changedFrom(LocalDate(0), rule).encode()
    }

    private fun ownFirstWeekday(): Int = preferences.firstWeekday.daysSinceSunday + 1

    private fun canonical(url: String) = FriendCrypto.canonicalServerUrl(url) ?: url
}
