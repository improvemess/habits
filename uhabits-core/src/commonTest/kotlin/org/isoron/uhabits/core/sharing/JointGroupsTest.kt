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
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.platform.time.setToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.io.StandardLogging
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Frequency
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.HealthConnectDataType
import org.isoron.uhabits.core.models.Membership
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.Pause
import org.isoron.uhabits.core.models.Reminder
import org.isoron.uhabits.core.models.WeekdayList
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

        /** Reader token to the share it reads and the friendship it was granted through. */
        private val readers = mutableMapOf<String, Pair<String, String>>()
        private val ended = mutableSetOf<String>()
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
                if (readers[readerToken]?.first != shareId) throw SharingApiException(401, "not a reader")
                // The content of an ended share is gone
                if (shareId in ended) return ShareContent("ended", null, emptyList(), since)
                val entries = sharing.entries[shareId].orEmpty()
                    .mapIndexed { i, e -> ReadEntry(e.date, e.data, i + 1L) }
                    .filter { it.revision > since }
                return ShareContent("active", sharing.metas[shareId], entries, sharing.entries[shareId].orEmpty().size.toLong())
            }

            override suspend fun removeFriendAccess(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String) {
                readers.values.removeAll { it == shareId to friendshipId }
            }

            override suspend fun endShare(serverUrl: String, deviceToken: String, shareId: String) {
                ended.add(shareId)
            }
        }

        fun isEnded(shareId: String) = shareId in ended

        /** [a] removes [b] as a friend: both lose the access granted through the friendship. */
        fun unfriend(a: Device, b: Device) {
            val id = friendships.entries.first { (_, both) -> both == a to b || both == b to a }.key
            friendships.remove(id)
            a.pins.remove(server, b.name)
            b.pins.remove(server, a.name)
            readers.values.removeAll { it.second == id }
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
                readers["rt-$grantId"] = item.shareId to item.friendshipId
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
        lateinit var publisher: JointPublisher
        lateinit var access: ShareAccess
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
            val grants = GrantService(identity, friendshipsApi, hub.grantsOf(this), sessions)
            access = ShareAccess(shares, hub.api, grants, pins, sessions, ShareWriterStore(db), { time++ }, sync) {}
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
                grants,
                access,
                inbox,
                { fp },
                StandardLogging()
            ) { syncer.sync() }
            publisher = JointPublisher(store, shares, progress(), habits, sync, { time++ })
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
            publisher.publish()
            syncer.sync()
            inbox.sync()
            friends.sync()
            groups.connect()
            publisher.publish()
            syncer.sync()
        }

        /** The joint habit the user takes part in, or took part in last. */
        val joint: JointHabit get() = store.findAll().single { it.jointId == it.sharedId }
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
        // Publishing has attached the team already
        progress.attach()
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
        progress.attach()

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

    /** alice creates, the others join; all count. */
    private suspend fun group(vararg names: String): List<Device> {
        val all = devices(*names)
        val alice = all.first()
        for (a in all) for (b in all.dropWhile { it !== a }.drop(1)) hub.befriend(a, b)
        alice.groups.create(alice.newHabit("Steps"), all.drop(1).map { alice.friend(it) }, server)
        alice.groups.connect()
        for (other in all.drop(1)) {
            other.groups.join(accept(other, alice))
            other.groups.connect()
        }
        run(*all.toTypedArray())
        for (device in all) assertEquals(getToday(), device.countsSince, device.name)
        return all
    }

    private fun Device.record(value: Int, date: LocalDate = getToday(), notes: String = "") {
        habit.originalEntries.add(Entry(date, value, notes))
        habit.recompute()
        for (share in shares.findActiveByHabit(habit.uuid!!)) {
            shares.enqueue(OutboxItem(share.id, OutboxItem.Kind.ENTRY, date, time++))
        }
    }

    /** What this device holds of the habit of [other]. */
    private fun Device.followedOf(other: Device) =
        friends.friendShares().single { it.shareId == member(other).friendShareId }

    private fun Device.progress() = JointProgressService(
        store,
        sync,
        groups,
        followed,
        habits,
        dayOf = { getToday() },
        nameOf = { it.name ?: "?" }
    )

    /** Every entry this device uploaded to the own joint habit's share, oldest first. */
    private suspend fun Device.uploads(): List<Pair<LocalDate, SharedEntry>> {
        val share = shares.findActiveByHabit(habit.uuid!!).single()
        return hub.sharing.entries[share.shareId].orEmpty().map {
            it.date to SharePayloads.openEntry(share.key, share.shareId, it.date, it.data)
        }
    }

    /** What the server holds: the latest upload of each day. */
    private suspend fun Device.published(): Map<LocalDate, SharedEntry> = uploads().toMap()

    @Test
    fun testPublishesTheJointResultOfEachDay() = runTest {
        val (alice, bob) = group("alice", "bob")
        val today = getToday()

        alice.record(12_000_000)
        run(alice, bob)
        val half = JointDay(done = false, doneCount = 1, memberCount = 2)
        assertEquals(SharedEntry(SharedEntry.State.VALUE, 12000.0, half), alice.published()[today])
        // Bob has no entry of his own: the result alone, which reads as "no entry"
        assertEquals(SharedEntry(SharedEntry.State.UNKNOWN, joint = half), bob.published()[today])
        assertTrue(alice.followed.entries(alice.followedOf(bob).id).isEmpty())

        bob.record(10_000_000)
        run(bob, alice)
        val both = JointDay(done = true, doneCount = 2, memberCount = 2)
        assertEquals(SharedEntry(SharedEntry.State.VALUE, 12000.0, both), alice.published()[today])
        assertEquals(SharedEntry(SharedEntry.State.VALUE, 10000.0, both), bob.published()[today])

        // Nothing changed: nothing is queued or sent, however often the devices sync
        val uploads = alice.uploads().size to bob.uploads().size
        repeat(2) { run(alice, bob) }
        assertFalse(alice.publisher.publish())
        assertFalse(bob.publisher.publish())
        assertEquals(uploads, alice.uploads().size to bob.uploads().size)
    }

    @Test
    fun testResendsWhenTheMembershipChanges() = runTest {
        val (alice, bob, carol) = group("alice", "bob", "carol")
        val today = getToday()
        alice.record(10_000_000)
        bob.record(Entry.SKIP)
        run(alice, bob, carol)
        // Bob is excused and does not count
        assertEquals(JointDay(false, 1, 2), alice.published()[today]!!.joint)
        assertEquals(SharedEntry(SharedEntry.State.SKIP, joint = JointDay(false, 1, 2)), bob.published()[today])

        alice.groups.setDormant(alice.joint.habitUuid, carol.fp, true)
        assertTrue(alice.publisher.publish())
        alice.syncer.sync()
        assertEquals(JointDay(true, 1, 1), alice.published()[today]!!.joint)
    }

    @Test
    fun testFrozenHabitPublishesNothing() = runTest {
        val (alice, bob) = group("alice", "bob")
        bob.record(10_000_000)
        run(alice, bob)
        bob.groups.leave(bob.joint.habitUuid, continueAlone = false)
        alice.record(10_000_000)
        assertFalse(bob.publisher.publish())
    }

    @Test
    fun testResultsAreSentAgainAfterAKeyRotation() = runTest {
        val (alice, bob) = group("alice", "bob")
        bob.record(10_000_000)
        run(alice, bob)
        val share = alice.shares.findActiveByHabit(alice.habit.uuid!!).single()
        alice.access.renewKey(alice.habit, share)
        alice.syncer.sync()
        // The fake server dropped the old entries, as the real one does
        assertEquals(
            SharedEntry(SharedEntry.State.UNKNOWN, joint = JointDay(false, 1, 2)),
            alice.published()[getToday()]
        )
    }

    @Test
    fun testWeekUnitIsPublishedOnItsFirstSharedDayAndWithdrawn() = runTest {
        val (alice) = devices("alice")
        val today = getToday()
        val habit = alice.newHabit("Gym")
        habit.frequency = Frequency(1, 7)
        habit.calendarPeriod = true
        alice.habits.update(habit)
        alice.groups.create(habit, emptyList(), server)
        alice.groups.connect()
        setToday(today.plus(2))
        alice.record(10_000_000)
        alice.run()

        val monday = today.plus(2).startOfWeek(alice.habit.also { alice.publisher.publish() }.team!!.firstWeekday)
        val day = maxOf(monday, today)
        val expected = JointDay(true, 1, 1, monday, monday.plus(6))
        assertEquals(expected, alice.published()[day]!!.joint)

        // The result stays on that day while the week goes on
        setToday(today.plus(3))
        assertFalse(alice.publisher.publish())

        // Removed again: the week has no unit any more
        alice.record(Entry.UNKNOWN, today.plus(2))
        alice.run()
        assertNull(alice.published()[day]!!.joint)
    }

    @Test
    fun testRollingWindowsAreNotRewrittenEveryDay() = runTest {
        val (alice) = devices("alice")
        val today = getToday()
        val habit = alice.newHabit("Gym")
        habit.frequency = Frequency(1, 7)
        habit.calendarPeriod = false
        alice.habits.update(habit)
        alice.groups.create(habit, emptyList(), server)
        alice.groups.connect()
        for (i in 0..9) {
            setToday(today.plus(i))
            alice.record(10_000_000)
            alice.run()
        }
        val last = today.plus(9)
        assertEquals(JointDay(true, 1, 1, last.minus(6), last), alice.published()[last]!!.joint)
        // One upload for the entry of each day: earlier windows are left alone
        assertEquals((0..9).map { today.plus(it) }, alice.uploads().map { it.first }.distinct())
        assertTrue(alice.uploads().size <= 20, "${alice.uploads().size}")
    }

    @Test
    fun testLeaveAndContinueAlone() = runTest {
        val (alice, bob) = group("alice", "bob")
        val yesterday = getToday().minus(1)
        val own = bob.habit
        own.reminder = Reminder(8, 30, WeekdayList.EVERY_DAY)
        own.healthConnectDataType = HealthConnectDataType.STEPS
        own.pauses.add(Pause(yesterday.minus(5), yesterday.minus(3)))
        bob.habits.update(own)
        bob.record(12_000_000, yesterday, "long walk")
        bob.record(Entry.SKIP, yesterday.minus(1))
        bob.record(11_000_000)
        alice.record(10_000_000)
        run(alice, bob)
        val aliceShare = alice.joint.ownShareId!!
        val bobShare = bob.joint.ownShareId!!
        val jointUuid = own.uuid!!

        val copy = bob.groups.leave(jointUuid, continueAlone = true)!!

        assertEquals(2, bob.habits.size())
        assertTrue(copy.uuid != jointUuid)
        assertFalse(bob.groups.isJoint(copy))
        assertFalse(copy.isArchived)
        assertEquals(own.name, copy.name)
        assertEquals(own.targetValue, copy.targetValue)
        assertEquals(own.cheatDayOverrides, copy.cheatDayOverrides)
        assertEquals(Reminder(8, 30, WeekdayList.EVERY_DAY), copy.reminder)
        assertEquals(HealthConnectDataType.STEPS, copy.healthConnectDataType)
        assertEquals(own.originalEntries.getKnown(), copy.originalEntries.getKnown())
        assertEquals("long walk", copy.originalEntries.get(yesterday).notes)
        assertEquals(own.pauses.getAll(), copy.pauses.getAll())
        val frozen = bob.habits.getByUUID(jointUuid)!!
        assertTrue(frozen.isArchived)
        assertNull(frozen.reminder)
        assertNull(frozen.healthConnectDataType)
        assertEquals(JointHabit.State.ENDED, bob.joint.state)
        assertEquals(getToday(), bob.member(bob).leftOn)
        assertNull(bob.groups.pendingExit(jointUuid))

        // The share stays until alice knows that bob left
        bob.groups.connect()
        assertFalse(hub.isEnded(bobShare))
        run(alice, bob)
        assertEquals(getToday(), alice.member(bob).leftOn)
        assertFalse(alice.member(bob).granted)
        assertEquals(JointExit.ALONE, alice.groups.pendingExit(alice.joint.habitUuid))
        // Then bob stops sharing, alice stops letting him read
        assertTrue(hub.isEnded(bobShare))
        assertFalse(hub.isEnded(aliceShare))
        assertEquals(FriendShare.Status.ENDED, alice.followedOf(bob).status)
        assertEquals(FriendShare.Status.REMOVED, bob.followedOf(alice).status)

        // Both keep what they have of each other
        assertEquals(11_000_000, alice.followed.entries(alice.followedOf(bob).id)[getToday()])
        assertEquals(10_000_000, bob.followed.entries(bob.followedOf(alice).id)[getToday()])
    }

    @Test
    fun testGroupResultIsFrozenWhenLeaving() = runTest {
        val (alice, bob) = group("alice", "bob")
        val today = getToday()
        setToday(today.plus(3))
        for (day in 0..2) {
            alice.record(10_000_000, today.plus(day))
            bob.record(10_000_000, today.plus(day))
        }
        run(alice, bob)
        val uuid = bob.joint.habitUuid
        bob.groups.leave(uuid, continueAlone = false)
        assertEquals(1, bob.habits.size())
        val progress = bob.progress()
        progress.attach()
        val frozen = bob.habits.getByUUID(uuid)!!
        assertEquals(3, frozen.joint!!.result.count)
        assertNull(frozen.joint!!.now)

        setToday(today.plus(20))
        alice.record(10_000_000, today.plus(10))
        run(alice, bob)
        progress.attach()
        assertEquals(today.plus(3), frozen.team!!.asOf)
        assertEquals(3, frozen.joint!!.result.count)
    }

    @Test
    fun testTheLastOneCanLeaveToo() = runTest {
        val (alice, bob) = group("alice", "bob")
        bob.groups.leave(bob.joint.habitUuid, continueAlone = false)
        run(alice, bob)
        val uuid = alice.joint.habitUuid
        val share = alice.joint.ownShareId!!
        assertEquals(JointExit.ALONE, alice.groups.pendingExit(uuid))

        val copy = alice.groups.leave(uuid, continueAlone = true)!!
        alice.groups.connect()

        assertTrue(hub.isEnded(share))
        assertTrue(alice.habits.getByUUID(uuid)!!.isArchived)
        assertFalse(alice.groups.isJoint(copy))
        assertNull(alice.groups.pendingExit(uuid))
        assertNull(alice.groups.leave(uuid, continueAlone = true))
        assertEquals(2, alice.habits.size())
    }

    @Test
    fun testRemovedMemberLearnsItBeforeLosingAccess() = runTest {
        val (alice, bob, carol) = group("alice", "bob", "carol")
        val member = alice.member(bob)
        alice.sync.updateMember(member.copy(leftOn = getToday(), state = JointMember.State.REMOVED))

        // Bob has not heard of it: he keeps his access
        alice.run()
        assertTrue(alice.member(bob).granted)
        carol.run()
        assertTrue(carol.member(bob).granted)

        bob.run()
        val uuid = bob.joint.habitUuid
        assertEquals(JointExit.REMOVED, bob.groups.pendingExit(uuid))
        assertNull(alice.groups.pendingExit(alice.joint.habitUuid))
        // What bob records before choosing is not shared any more
        val bobShare = bob.joint.ownShareId!!
        val sent = hub.sharing.entries[bobShare].orEmpty().size
        bob.record(1000)
        bob.run()
        assertEquals(sent, hub.sharing.entries[bobShare].orEmpty().size)

        run(alice, carol, bob)
        assertFalse(alice.member(bob).granted)
        assertFalse(carol.member(bob).granted)
        assertTrue(hub.isEnded(bobShare))

        val copy = bob.groups.leave(uuid, continueAlone = true)!!
        assertEquals(1000, copy.originalEntries.get(getToday()).value)
        assertEquals(JointHabit.State.ENDED, bob.joint.state)
    }

    @Test
    fun testNobodyWaitsForeverForAnAnswer() = runTest {
        val (alice, bob) = group("alice", "bob")
        val uuid = bob.joint.habitUuid
        val share = bob.joint.ownShareId!!
        val today = getToday()
        bob.groups.leave(uuid, continueAlone = false)
        setToday(today.plus(JointGroups.GRACE_DAYS - 1))
        bob.groups.connect()
        assertFalse(hub.isEnded(share))
        setToday(today.plus(JointGroups.GRACE_DAYS))
        bob.groups.connect()
        assertTrue(hub.isEnded(share))
    }

    @Test
    fun testOnlyTheCreatorRemovesUntilTheyLeft() = runTest {
        val (alice, bob, carol) = group("alice", "bob", "carol")
        val uuid = alice.joint.habitUuid
        assertTrue(alice.groups.canRemove(uuid, bob.fp))
        assertFalse(alice.groups.canRemove(uuid, alice.fp))
        assertFalse(bob.groups.canRemove(bob.joint.habitUuid, carol.fp))
        assertTrue(runCatching { bob.groups.remove(bob.joint.habitUuid, carol.fp) }.isFailure)

        alice.groups.leave(uuid, continueAlone = false)
        run(alice, bob, carol)
        assertTrue(bob.groups.canRemove(bob.joint.habitUuid, carol.fp))
        bob.groups.remove(bob.joint.habitUuid, carol.fp)
        run(bob, carol)
        assertEquals(JointExit.REMOVED, carol.groups.pendingExit(carol.joint.habitUuid))
        assertFalse(bob.member(carol).granted)
    }

    @Test
    fun testSettingDormantAndBackReachesEverybody() = runTest {
        val (alice, bob, carol) = group("alice", "bob", "carol")
        val today = getToday()
        // bob is inactive: alice sets him dormant, then carol brings him back
        setToday(today.plus(2))
        alice.groups.setDormant(alice.joint.habitUuid, bob.fp, true)
        run(alice, carol, bob)
        for (device in listOf(alice, bob, carol)) {
            assertEquals(today.plus(2), device.member(bob).dormantSince, device.name)
            assertEquals(today, device.member(bob).countsSince)
            assertNull(device.groups.pendingExit(device.joint.habitUuid))
        }
        setToday(today.plus(5))
        carol.groups.setDormant(carol.joint.habitUuid, bob.fp, false)
        run(carol, alice, bob)
        for (device in listOf(alice, bob, carol)) {
            assertNull(device.member(bob).dormantSince, device.name)
            val span = device.member(bob).dormancies.single()
            assertEquals(today.plus(2) to today.plus(5), span.since to span.until)
            assertEquals(today, device.member(bob).countsSince)
        }
        // Once more, and reverted on the same day
        bob.groups.setDormant(bob.joint.habitUuid, bob.fp, true)
        bob.groups.setDormant(bob.joint.habitUuid, bob.fp, false)
        bob.groups.setDormant(bob.joint.habitUuid, bob.fp, true)
        run(bob, alice, carol)
        assertEquals(today.plus(5), alice.member(bob).dormantSince)
        assertEquals(2, carol.member(bob).dormancies.size)
    }

    @Test
    fun testDormantMembersStillCountAsPresent() = runTest {
        val (alice, bob, carol) = group("alice", "bob", "carol")
        alice.groups.setDormant(alice.joint.habitUuid, carol.fp, true)
        bob.groups.leave(bob.joint.habitUuid, continueAlone = false)
        run(alice, bob, carol)
        assertNull(alice.groups.pendingExit(alice.joint.habitUuid))
    }

    @Test
    fun testAnEndedFriendshipIsSeenByEveryMember() = runTest {
        val (alice, bob, carol) = group("alice", "bob", "carol")
        for (device in listOf(alice, bob, carol)) assertTrue(device.groups.rifts(device.joint.habitUuid).isEmpty())

        hub.unfriend(alice, bob)
        run(alice, bob, carol)

        val rift = listOf(alice.fp, bob.fp).sorted().let { JointRift(it[0], it[1]) }
        for (device in listOf(alice, bob, carol)) {
            assertEquals(listOf(rift), device.groups.rifts(device.joint.habitUuid), device.name)
        }
        assertFalse(alice.member(bob).granted)

        hub.befriend(alice, bob)
        run(alice, bob, carol)
        run(alice, bob, carol)
        for (device in listOf(alice, bob, carol)) {
            assertTrue(device.groups.rifts(device.joint.habitUuid).isEmpty(), device.name)
        }
    }

    @Test
    fun testADeletedJointHabitGoesOnceTheOthersKnow() = runTest {
        val (alice, bob) = group("alice", "bob")
        val uuid = bob.joint.habitUuid
        val share = bob.joint.ownShareId!!
        val habit = bob.habit
        assertTrue(bob.groups.isMember(habit))

        bob.groups.leave(uuid, continueAlone = false)
        bob.groups.deleteWhenKnown(uuid)
        bob.groups.connect()
        // alice has not heard of it: the share and the habit stay
        assertFalse(hub.isEnded(share))
        assertTrue(bob.habits.getByUUID(uuid)!!.isArchived)
        assertTrue(bob.groups.isShared(habit))

        run(alice, bob)
        assertEquals(getToday(), alice.member(bob).leftOn)
        assertTrue(hub.isEnded(share))
        assertNull(bob.habits.getByUUID(uuid))
        // The joint habit stays known, so that old data does not invite again
        assertEquals(JointHabit.State.ENDED, bob.joint.state)
    }

    @Test
    fun testADeletedJointHabitTakenOutOfTheArchiveStays() = runTest {
        val (_, bob) = group("alice", "bob")
        val uuid = bob.joint.habitUuid
        bob.groups.leave(uuid, continueAlone = false)
        bob.groups.deleteWhenKnown(uuid)
        bob.habits.getByUUID(uuid)!!.isArchived = false
        setToday(getToday().plus(JointGroups.GRACE_DAYS))
        bob.groups.connect()
        assertNotNull(bob.habits.getByUUID(uuid))
        assertFalse(bob.joint.deletePending)
    }

    /** bob counted two days, left for two and is back since today (the fifth day). */
    private suspend fun rejoined(): Triple<Device, Device, String> {
        val (alice, bob) = group("alice", "bob")
        val first = getToday()
        for (day in 0..1) {
            setToday(first.plus(day))
            alice.record(10_000_000)
            bob.record(10_000_000, notes = "day $day")
            run(alice, bob)
        }
        setToday(first.plus(2))
        val old = bob.joint.habitUuid
        bob.groups.leave(old, continueAlone = false)
        run(alice, bob)
        for (day in 2..3) {
            setToday(first.plus(day))
            alice.record(10_000_000)
            run(alice, bob)
        }
        setToday(first.plus(4))
        val uuid = alice.joint.habitUuid
        assertEquals(listOf(bob.fp), alice.groups.invitable(uuid).map { it.fingerprint })
        alice.groups.invite(uuid, listOf(alice.friend(bob)))
        run(alice, bob)

        val share = bob.friends.friendShares().single { bob.groups.invitedAgain(it.metadata) != null }
        bob.groups.join(share)
        run(bob, alice)
        return Triple(alice, bob, old)
    }

    @Test
    fun testJoiningAgainKeepsTheEarlierMembership() = runTest {
        val first = getToday()
        val (alice, bob, old) = rejoined()

        assertTrue(bob.joint.habitUuid != old)
        assertEquals(first.plus(4), bob.countsSince)
        for (device in listOf(alice, bob)) {
            val member = device.member(bob)
            assertEquals(listOf(Membership(first, first.plus(2))), member.earlier, device.name)
            assertEquals(first.plus(4), member.countsSince)
            assertNull(member.leftOn)
            assertTrue(member.granted == (device === alice))
        }
        assertEquals("day 0", bob.habit.originalEntries.get(first).notes)

        bob.record(10_000_000)
        alice.record(10_000_000)
        run(bob, alice)
        val progress = alice.progress()
        progress.attach()
        val units = alice.habit.joint!!.result.units.associateBy { it.date }
        for (day in listOf(0, 1, 4)) {
            assertEquals(2, units.getValue(first.plus(day)).done.size, "day $day")
        }
        for (day in listOf(2, 3)) assertEquals(listOf(alice.fp), units.getValue(first.plus(day)).done, "day $day")
        assertEquals(5, alice.habit.joint!!.result.count)

        // The new habit of bob shows the days he counted
        val own = bob.progress()
        own.attach()
        assertEquals(
            listOf(first, first.plus(1), first.plus(4)),
            bob.habit.joint!!.result.units.map { it.date }
        )
        assertEquals(3, bob.habit.joint!!.result.count)
        // and the old one stays as it was
        val frozen = bob.habits.getByUUID(old)!!
        assertTrue(frozen.isArchived)
        assertEquals(first.plus(2), frozen.team!!.asOf)
        assertEquals(2, frozen.joint!!.result.count)
        assertEquals(JointHabit.State.ENDED, bob.store.findByHabit(old)!!.state)
        assertNull(bob.groups.pendingExit(old))
    }

    @Test
    fun testARemovedMemberCanBeInvitedAgainBeforeChoosing() = runTest {
        val (alice, bob, carol) = group("alice", "bob", "carol")
        val old = bob.joint.habitUuid
        val today = getToday()
        alice.groups.remove(alice.joint.habitUuid, bob.fp)
        run(alice, bob, carol)
        assertEquals(JointExit.REMOVED, bob.groups.pendingExit(old))
        // What was sent before the removal is no invitation
        assertTrue(bob.friends.friendShares().none { bob.groups.invitationIn(it.metadata) != null })

        alice.groups.invite(alice.joint.habitUuid, listOf(alice.friend(bob)))
        run(alice, carol, bob)
        bob.groups.join(bob.friends.friendShares().first { bob.groups.invitedAgain(it.metadata) != null })
        run(bob, carol, alice)

        // Removed and back on the day he joined: the new membership gets a first day of its own
        for (device in listOf(alice, bob, carol)) {
            val member = device.member(bob)
            assertNull(member.leftOn, device.name)
            assertEquals(today.plus(1), member.countsSince, device.name)
            assertEquals(listOf(Membership(today, today)), member.earlier, device.name)
        }
        assertTrue(carol.member(bob).granted)
        assertEquals(2, bob.habits.size())
        assertEquals(JointHabit.State.ENDED, bob.store.findByHabit(old)!!.state)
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
