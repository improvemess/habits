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

import kotlinx.coroutines.test.runTest
import org.isoron.platform.time.getToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.io.StandardLogging
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.sqlite.SQLModelFactory
import org.isoron.uhabits.core.preferences.MemoryStorage
import org.isoron.uhabits.core.preferences.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Creating, inviting and joining joint habits between several devices and one server. */
class JointGroupsTest : BaseUnitTest() {

    private val server = "https://h.example"
    private var time = 1000L

    /** Shares, grants, inboxes and friendships of all devices. */
    private inner class Server {
        val sharing = FakeSharingApi()
        private val readers = mutableMapOf<String, String>()
        private val inboxes = mutableMapOf<String, MutableList<InboxItem>>()
        private val devices = mutableListOf<Device>()
        private val friendships = mutableMapOf<String, Pair<Device, Device>>()
        private var grantCount = 0

        /** Every device that was granted access, as "sharer>recipient". */
        val granted = mutableListOf<String>()

        fun add(device: Device) {
            devices.add(device)
        }

        /** Makes [a] and [b] friends who checked each other. */
        fun befriend(a: Device, b: Device) {
            val id = "f-${a.name}-${b.name}"
            friendships[id] = a to b
            a.pin(b, id)
            b.pin(a, id)
        }

        val api: SharingApi = object : SharingApi by sharing {
            override suspend fun readShare(serverUrl: String, readerToken: String, shareId: String, since: Long): ShareContent {
                if (readers[readerToken] != shareId) throw SharingApiException(401, "not a reader")
                val entries = sharing.entries[shareId].orEmpty()
                    .mapIndexed { i, e -> ReadEntry(e.date, e.data, i + 1L) }
                    .filter { it.revision > since }
                return ShareContent("active", sharing.metas[shareId], entries, sharing.entries[shareId].orEmpty().size.toLong())
            }
        }

        fun friendshipsOf(me: Device): FriendshipsApi = object : FriendshipsApi by FakeFriendshipsApi() {
            override suspend fun getFriendship(serverUrl: String, sessionToken: String, friendshipId: String): FriendshipDetail {
                val (a, b) = friendships.getValue(friendshipId)
                val other = if (a === me) b else a
                val keys = other.keys
                return FriendshipDetail(
                    friendshipId,
                    true,
                    other.name,
                    other.name,
                    listOf(
                        FriendDevice(
                            other.name,
                            keys.x25519PublicKeyEncoded,
                            keys.ed25519PublicKeyEncoded,
                            keys.fingerprint,
                            null,
                            true
                        )
                    )
                )
            }
        }

        fun grantsOf(me: Device) = object : GrantsApi {
            override suspend fun uploadGrants(
                serverUrl: String,
                deviceToken: String,
                friendshipId: String,
                shareId: String,
                keyRevision: Int,
                senderIdentityId: String,
                grants: List<GrantUpload>
            ): List<UploadedGrant> = grants.map { grant ->
                val grantId = "grant-${++grantCount}"
                granted.add("${me.name}>${grant.identityId}")
                inboxes.getOrPut(grant.identityId) { mutableListOf() }.add(
                    InboxItem(
                        grantId,
                        friendshipId,
                        shareId,
                        keyRevision,
                        grant.grant,
                        me.name,
                        grant.signature,
                        "2026-12-01T00:00:00.000Z",
                        "2027-03-01T00:00:00.000Z"
                    )
                )
                UploadedGrant(grantId, grant.identityId, "2027-03-01T00:00:00.000Z")
            }

            override suspend fun listShareGrants(serverUrl: String, deviceToken: String, shareId: String) =
                emptyList<PendingGrant>()
        }

        fun inboxOf(me: Device) = object : InboxApi {
            override suspend fun listInbox(serverUrl: String, sessionToken: String) = inboxes[me.name].orEmpty().toList()

            override suspend fun redeemGrant(
                serverUrl: String,
                sessionToken: String,
                grantId: String,
                displayName: String?
            ): GrantRedemption {
                val item = inboxes.getValue(me.name).first { it.grantId == grantId }
                inboxes.getValue(me.name).remove(item)
                readers["rt-$grantId"] = item.shareId
                return GrantRedemption(item.shareId, "reader-$grantId", "rt-$grantId", item.keyRevision, "active")
            }

            override suspend fun discardGrant(serverUrl: String, sessionToken: String, grantId: String) {
                inboxes[me.name]?.removeAll { it.grantId == grantId }
            }
        }
    }

    /** One person's device; the person id on the server is [name]. */
    private inner class Device(val name: String, private val hub: Server) {
        val keys = IdentityKeys.generate()
        val fp get() = keys.fingerprint

        /** The habits are stored in a database, as in the app. */
        private lateinit var models: SQLModelFactory

        lateinit var habits: HabitList
        val pins = InMemoryFriendPinStore().apply { ownDisplayName = name }
        lateinit var store: JointHabitStore
        lateinit var shares: ShareStore
        lateinit var followed: FriendStore
        lateinit var friends: FriendsService
        lateinit var inbox: GrantInbox
        lateinit var sharing: SharingService
        lateinit var sync: JointSync
        lateinit var syncer: ShareSyncer
        lateinit var groups: JointGroups
        private lateinit var identityService: IdentityService
        private lateinit var serverSessions: ServerSessions

        fun identity() = identityService
        fun sessions() = serverSessions

        suspend fun init(): Device {
            hub.add(this)
            val db = buildMemoryDatabase()
            models = SQLModelFactory(db)
            habits = models.buildHabitList()
            store = JointHabitStore(db)
            shares = ShareStore(db)
            followed = FriendStore(db)
            val identity = IdentityService(
                InMemoryIdentityKeyStorage().apply { this.keys = this@Device.keys },
                InMemoryIdentityRegistrations(),
                FakeFriendsApi()
            ) { 1_000_000L }
            identityService = identity
            val preferences = Preferences(MemoryStorage())
            val owners = OwnerIdentityStore(db)
            val tokens = MemoryDeviceTokenStore()
            val deviceIdentity = DeviceIdentity(MemoryDeviceIdStorage())
            sync = JointSync(
                store,
                shares,
                followed,
                pins,
                habits,
                commandRunner,
                models,
                preferences,
                { fp },
                { time++ }
            )
            syncer = ShareSyncer(shares, habits, hub.api, tokens, owners, deviceIdentity, StandardLogging(), sync)
            val sessions = ServerSessions(hub.api, tokens, owners, deviceIdentity)
            serverSessions = sessions
            sharing = SharingService(shares, hub.api, sessions, { time++ }, metadataSource = sync)
            friends = FriendsService(followed, hub.api, StandardLogging(), sync::sync) { time++ }
            val friendshipsApi = hub.friendshipsOf(this)
            inbox = GrantInbox(identity, friendshipsApi, hub.inboxOf(this), pins, followed, friends, sync::jointIdsAwaiting) {
                time++
            }
            groups = JointGroups(
                sync,
                store,
                friends,
                pins,
                habits,
                commandRunner,
                models,
                preferences,
                sharing,
                GrantService(identity, friendshipsApi, hub.grantsOf(this), sessions),
                inbox,
                { fp },
                StandardLogging()
            ) { syncer.sync() }
            return this
        }

        fun pin(other: Device, friendshipId: String) = pins.put(
            FriendPin(
                server,
                other.name,
                other.keys.x25519PublicKeyEncoded,
                other.keys.ed25519PublicKeyEncoded,
                other.fp,
                other.name,
                0,
                FriendPin.State.PINNED,
                friendshipId,
                true
            )
        )

        fun friend(other: Device) = pins.all().first { it.fingerprint == other.fp }

        fun newHabit(habitName: String): Habit {
            val habit = models.buildHabit()
            habit.name = habitName
            habit.type = HabitType.NUMERICAL
            habit.unit = "steps"
            habit.targetValue = 10000.0
            habit.color = PaletteColor(3)
            habits.add(habit)
            return habit
        }

        /** What the background sync of the app does. */
        suspend fun run() {
            syncer.sync()
            inbox.sync()
            friends.sync()
            groups.connect()
            syncer.sync()
        }

        val joint: JointHabit get() = store.findAll().single()
        fun member(other: Device) = store.members(joint.jointId).first { it.fingerprint == other.fp }
        val countsSince get() = member(this).countsSince
        val habit: Habit get() = habits.getByUUID(joint.habitUuid)!!
    }

    private class MemoryDeviceIdStorage : DeviceIdStorage {
        private var id: String? = null
        override fun load(): String? = id
        override fun store(deviceId: String) {
            id = deviceId
        }
    }

    private val hub = Server()

    private suspend fun devices(vararg names: String) = names.map { Device(it, hub).init() }

    private suspend fun run(vararg devices: Device) = repeat(3) { devices.forEach { it.run() } }

    /** [from] invites; the user of [to] accepts the offer and returns the followed habit. */
    private suspend fun accept(to: Device, from: Device): FriendShare {
        val offer = to.inbox.sync().pending.single { it.friend.fingerprint == from.fp }
        return to.inbox.accept(offer)
    }

    @Test
    fun testThreeDevicesWithMissingFriendship() = runTest {
        val (alice, bob, carol) = devices("alice", "bob", "carol")
        hub.befriend(alice, bob)
        hub.befriend(alice, carol)

        val habit = alice.newHabit("Steps")
        alice.groups.create(habit, listOf(alice.friend(bob), alice.friend(carol)), server)
        assertTrue(alice.groups.connect())
        assertEquals(getToday(), alice.countsSince)
        assertEquals(JointHabit.State.ACTIVE, alice.joint.state)
        assertNotNull(alice.joint.ownShareId)
        assertEquals(listOf("alice>bob", "alice>carol"), hub.granted.sorted())

        // The invitation is a normal offer: nothing is taken over without asking.
        val offer = accept(bob, alice)
        val invitation = bob.groups.invitationIn(offer.metadata)!!
        assertEquals(listOf("carol"), bob.groups.missingFriends(invitation, server).map { it.name })

        bob.groups.join(offer)
        bob.groups.connect()
        carol.groups.join(accept(carol, alice))
        carol.groups.connect()
        run(alice, bob, carol)

        assertEquals("Steps", bob.habit.name)
        assertEquals(10000.0, carol.habit.targetValue)
        assertEquals(alice.habit.cheatDayOverrides, bob.habit.cheatDayOverrides)
        // Bob and carol are not friends: both stay joining, alice sees that too.
        for (device in listOf(bob, carol)) {
            assertNull(device.countsSince)
            assertEquals(JointHabit.State.JOINING, device.joint.state)
            assertTrue(device.groups.isJoining())
        }
        assertNull(alice.member(bob).countsSince)
        val carolSeenByBob = bob.groups.people(bob.joint.habitUuid).single { it.member.fingerprint == carol.fp }
        assertTrue(carolSeenByBob.missingFriendship)
        assertEquals("carol", carolSeenByBob.name)
        assertFalse(hub.granted.contains("bob>carol"))

        hub.befriend(bob, carol)
        run(bob, carol, alice)

        for (device in listOf(alice, bob, carol)) {
            assertEquals(JointHabit.State.ACTIVE, device.joint.state)
            assertFalse(device.groups.isJoining())
            for (member in listOf(alice, bob, carol)) {
                assertEquals(getToday(), device.member(member).countsSince, "${device.name} ${member.name}")
            }
            // Members grant each other without being asked, and each only once.
            assertTrue(device.friends.heldShares().isEmpty())
            assertTrue(device.inbox.sync().pending.isEmpty(), device.name)
            assertEquals(2, device.friends.friendShares().size)
        }
        assertEquals(6, hub.granted.size)
    }

    @Test
    fun testOnlyHabitsOfMembersAreTakenOverWithoutAsking() = runTest {
        val (alice, bob, dave) = devices("alice", "bob", "dave")
        hub.befriend(alice, bob)
        hub.befriend(alice, dave)
        alice.groups.create(alice.newHabit("Steps"), listOf(alice.friend(bob)), server)
        alice.groups.connect()

        // A friend who is no member: the normal offer.
        val daves = dave.newHabit("Dave's diary")
        val share = dave.sharing.share(daves, server, SharedHistory.FROM_TODAY)
        GrantService(dave.identity(), hub.friendshipsOf(dave), hub.grantsOf(dave), dave.sessions())
            .shareWithFriend(share, dave.friend(alice), share.keyRevision)

        // A member sharing another habit: held until alice decides, not added.
        val other = bob.newHabit("Bob's diary")
        val bobs = bob.sharing.share(other, server, SharedHistory.FROM_TODAY)
        GrantService(bob.identity(), hub.friendshipsOf(bob), hub.grantsOf(bob), bob.sessions())
            .shareWithFriend(bobs, bob.friend(alice), bobs.keyRevision)

        val found = alice.inbox.sync()
        assertEquals(listOf(dave.fp), found.pending.map { it.friend.fingerprint })
        assertTrue(found.received.isEmpty())
        assertEquals(listOf("Bob's diary"), alice.friends.heldShares().map { it.metadata!!.name })
        assertTrue(alice.friends.friendShares().isEmpty())
        alice.friends.sync()
        assertEquals(1, alice.friends.heldShares().size)

        // Bob's joint habit is taken over, although another of his is waiting.
        bob.groups.join(accept(bob, alice))
        bob.groups.connect()
        alice.run()
        assertEquals(listOf("Steps"), alice.friends.friendShares().map { it.metadata!!.name })
        assertEquals(1, alice.friends.heldShares().size)
        assertEquals(1, alice.inbox.sync().pending.size)
        run(alice, bob)
        assertEquals(getToday(), bob.countsSince)

        alice.friends.confirm(alice.friends.heldShares().single())
        assertEquals(2, alice.friends.friendShares().size)
    }

    @Test
    fun testAnyMemberCanInviteLater() = runTest {
        val (alice, bob, carol) = devices("alice", "bob", "carol")
        hub.befriend(alice, bob)
        alice.groups.create(alice.newHabit("Steps"), listOf(alice.friend(bob)), server)
        alice.groups.connect()
        bob.groups.join(accept(bob, alice))
        run(bob, alice)
        assertEquals(getToday(), bob.countsSince)

        hub.befriend(bob, carol)
        assertEquals(listOf(carol.fp), bob.groups.invitable(bob.joint.habitUuid).map { it.fingerprint })
        bob.groups.invite(bob.joint.habitUuid, listOf(bob.friend(carol)))
        bob.groups.connect()
        carol.groups.join(accept(carol, bob))
        run(carol, bob, alice)

        // Alice and carol are no friends yet: bob keeps counting, carol waits.
        assertNull(carol.countsSince)
        assertEquals(getToday(), bob.countsSince)
        assertNotNull(alice.member(carol))

        hub.befriend(alice, carol)
        run(carol, alice, bob)
        assertEquals(getToday(), carol.countsSince)
        assertEquals(getToday(), alice.member(carol).countsSince)
    }

    @Test
    fun testJointProgressFollowsTheOtherMember() = runTest {
        val (alice, bob) = devices("alice", "bob")
        hub.befriend(alice, bob)
        alice.groups.create(alice.newHabit("Steps"), listOf(alice.friend(bob)), server)
        alice.groups.connect()
        bob.groups.join(accept(bob, alice))
        run(bob, alice)
        val progress = JointProgressService(
            alice.store,
            alice.sync,
            alice.groups,
            alice.followed,
            alice.habits,
            dayOf = { getToday() },
            nameOf = { it.name ?: "?" }
        )

        // A habit of the SQLite model, whose views are only held in memory
        alice.habit.originalEntries.add(Entry(getToday(), 12_000_000))
        alice.habit.recompute()
        assertTrue(progress.attach())
        assertFalse(progress.attach())

        var now = alice.habit.joint!!.now!!
        assertTrue(now.waitingForOthers)
        assertEquals(1 to 2, now.done to now.total)
        assertEquals(listOf("bob"), now.missing.map { alice.habit.team!!.nameOf(it) })
        // Reminders and filters stay personal, the joint view is not done
        assertTrue(alice.habit.isCompletedToday())
        assertFalse(alice.habit.overall.isCompletedToday())
        assertEquals(0, alice.habit.joint!!.result.count)

        bob.habit.originalEntries.add(Entry(getToday(), 10_000_000))
        bob.habit.recompute()
        for (share in bob.shares.findActiveByHabit(bob.habit.uuid!!)) {
            bob.shares.enqueue(OutboxItem(share.id, OutboxItem.Kind.ENTRY, getToday(), time++))
        }
        run(bob, alice)
        assertTrue(progress.attach())

        now = alice.habit.joint!!.now!!
        assertEquals(2 to 2, now.done to now.total)
        assertTrue(alice.habit.overall.isCompletedToday())
        assertEquals(1, alice.habit.joint!!.result.count)

        // Recorded again on the own device: the result follows without attaching
        alice.habit.originalEntries.add(Entry(getToday(), 500_000))
        alice.habit.recompute()
        assertFalse(alice.habit.overall.isCompletedToday())
        assertFalse(alice.habit.joint!!.now!!.iAmDone)

        val habit = alice.habit
        alice.store.delete(habit.uuid!!)
        assertTrue(progress.attach())
        assertNull(habit.joint)
        assertSame(habit, habit.overall)
    }

    @Test
    fun testAtMostEightMembers() = runTest {
        val all = devices("a", "b", "c", "d", "e", "f", "g", "h", "i")
        val alice = all.first()
        for (other in all.drop(1)) hub.befriend(alice, other)
        alice.groups.create(alice.newHabit("Steps"), all.subList(1, 8).map { alice.friend(it) }, server)
        val uuid = alice.joint.habitUuid
        assertEquals(0, alice.groups.freeSlots(uuid))
        assertTrue(alice.groups.invitable(uuid).isEmpty())
        val result = runCatching { alice.groups.invite(uuid, listOf(alice.friend(all[8]))) }
        assertTrue(result.isFailure)
    }
}
