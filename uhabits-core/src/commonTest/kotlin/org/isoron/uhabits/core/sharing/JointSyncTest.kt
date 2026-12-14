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
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.commands.EditHabitCommand
import org.isoron.uhabits.core.models.CustomCheatDays
import org.isoron.uhabits.core.models.Dormancy
import org.isoron.uhabits.core.models.DueDays
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.Membership
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.models.PaletteColor
import org.isoron.uhabits.core.models.StreakUnit
import org.isoron.uhabits.core.models.WeeklyPlan
import org.isoron.uhabits.core.models.memory.MemoryModelFactory
import org.isoron.uhabits.core.preferences.MemoryStorage
import org.isoron.uhabits.core.preferences.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JointSyncTest : BaseUnitTest() {

    private val server = "https://h.example"
    private var time = 1000L

    /** One person's device: own database, habit list and identity. */
    private inner class Device(val fp: String) {
        lateinit var store: JointHabitStore
        lateinit var shares: ShareStore
        lateinit var friends: FriendStore
        lateinit var pins: InMemoryFriendPinStore
        lateinit var sync: JointSync
        val habits = MemoryModelFactory().buildHabitList()
        val changes = mutableListOf<JointSettingsChange>()
        lateinit var habit: Habit

        suspend fun init(): Device {
            val db = buildMemoryDatabase()
            store = JointHabitStore(db)
            shares = ShareStore(db)
            friends = FriendStore(db)
            pins = InMemoryFriendPinStore()
            sync = JointSync(
                store,
                shares,
                friends,
                pins,
                habits,
                commandRunner,
                modelFactory,
                Preferences(MemoryStorage()),
                { fp },
                { time++ },
                onSettingsChanged = { changes.add(it) }
            )
            habit = modelFactory.buildHabit()
            habit.name = "own $fp"
            habits.add(habit)
            shares.insert("share-$fp", habit.uuid!!, server, ShareKey.generate(), LocalDate(0), 0)
            return this
        }

        fun metadata(): SharedHabitMetadata =
            SharePayloads.decodeMetadata(SharePayloads.encodeMetadata(sync.metadataOf(habit, LocalDate(0))))

        /** Stores what [other] publishes, as FriendsService does. */
        fun receive(other: Device, metadata: SharedHabitMetadata = other.metadata()) {
            if (pins.all().none { it.fingerprint == other.fp }) {
                pins.put(
                    FriendPin(server, other.fp, "x", "e", other.fp, null, 0, FriendPin.State.PINNED, "f-${other.fp}", true)
                )
            }
            val shareId = "share-${other.fp}"
            val share = friends.find(server, shareId) ?: friends.insert(
                server,
                Redemption(shareId, "r", "t", "active"),
                ShareKey.generate(),
                0,
                friendshipId = "f-${other.fp}"
            )
            friends.update(share.id, FriendShare.Status.ACTIVE, 1, metadata, canWrite = false)
        }

        fun edit(change: Habit.() -> Unit) {
            val modified = modelFactory.buildHabit()
            modified.copyFrom(habit)
            modified.change()
            val command = EditHabitCommand(habits, habit.id!!, modified)
            command.run()
            sync.onCommandFinished(command)
        }

        fun sent() {
            for (share in shares.findAll()) shares.pending(share.id).forEach { shares.markSent(it) }
        }

        val resends: Boolean get() = shares.sharesWithPending().isNotEmpty()
        val joint: JointHabit get() = store.findByHabit(habit.uuid!!)!!
        val members: List<JointMember> get() = store.members(joint.jointId)
    }

    /** alice creates, bob and carol join. */
    private suspend fun group(): List<Device> {
        val alice = Device("alice").init()
        alice.habit.name = "Steps"
        alice.habit.type = HabitType.NUMERICAL
        alice.habit.unit = "steps"
        alice.habit.targetValue = 10000.0
        alice.habit.color = PaletteColor(1)
        alice.habit.streakUnit = StreakUnit.WEEKS
        alice.habit.dueDays = DueDays().changedFrom(LocalDate(0), 62)
        alice.habit.cheatDayOverrides =
            alice.habit.cheatDayOverrides.changedFrom(LocalDate(0), CustomCheatDays(1, 14))
        alice.sync.create(alice.habit, server)
        val others = listOf("bob", "carol").map { Device(it).init() }
        for (fp in listOf("bob", "carol")) {
            alice.sync.updateMember(
                JointMember(alice.joint.jointId, fp, server, null, null, JointMember.State.INVITED)
            )
        }
        for (other in others) other.sync.join(other.habit, alice.metadata(), server)
        val all = listOf(alice) + others
        exchange(all)
        all.forEach {
            it.sent()
            it.changes.clear()
        }
        return all
    }

    private suspend fun exchange(devices: List<Device>) {
        repeat(3) {
            for (to in devices) {
                for (from in devices) if (from !== to) to.receive(from)
                to.sync.sync()
            }
        }
    }

    private fun assertSameJointHabit(a: Device, b: Device) {
        assertEquals(a.metadata().joint, b.metadata().joint)
        assertEquals(a.joint.settings, b.joint.settings)
        assertEquals(a.habit.name, b.habit.name)
        assertEquals(a.habit.targetValue, b.habit.targetValue)
    }

    @Test
    fun testPayloadRoundTrip() = runTest {
        val (alice) = group()
        val metadata = alice.sync.metadataOf(alice.habit, LocalDate(0))
        val decoded = SharePayloads.decodeMetadata(SharePayloads.encodeMetadata(metadata))
        assertEquals(metadata, decoded)
        assertEquals(3, decoded.joint!!.members.size)
        assertFalse(SharePayloads.encodeMetadata(ShareMetadataSource.PLAIN.metadataOf(alice.habit, LocalDate(0))).contains("joint"))
    }

    @Test
    fun testJoinTakesOverSharedSettingsOnly() = runTest {
        val (alice, bob) = group()
        val habit = bob.habit
        assertEquals("Steps", habit.name)
        assertEquals(HabitType.NUMERICAL, habit.type)
        assertEquals("steps", habit.unit)
        assertEquals(10000.0, habit.targetValue)
        assertEquals(NumericalHabitType.AT_LEAST, habit.targetType)
        assertEquals(StreakUnit.WEEKS, habit.streakUnit)
        assertEquals(alice.habit.dueDays, habit.dueDays)
        assertEquals(alice.habit.cheatDayOverrides, habit.cheatDayOverrides)
        assertEquals(PaletteColor(8), habit.color)
        assertEquals(alice.joint.jointId, bob.joint.jointId)
        assertEquals("alice", bob.joint.createdBy)
        assertEquals("share-alice", bob.members.first { it.fingerprint == "alice" }.friendShareId)
        assertEquals("f-alice", bob.members.first { it.fingerprint == "alice" }.friendshipId)
    }

    @Test
    fun testApplyingTwiceChangesNothing() = runTest {
        val (alice, bob, carol) = group()
        alice.edit { targetValue = 12000.0 }
        alice.sent()
        bob.receive(alice)
        bob.sync.sync()
        assertTrue(bob.resends)
        val joint = bob.joint
        val members = bob.members
        bob.sent()
        bob.sync.sync()
        assertEquals(joint, bob.joint)
        assertEquals(members, bob.members)
        assertFalse(bob.resends)
        assertEquals(listOf(JointSettingsChange(bob.habit.uuid!!, "alice", false)), bob.changes)
        // The answer changes nothing for alice: no ping-pong.
        alice.receive(bob)
        alice.sync.sync()
        assertFalse(alice.resends)
        assertTrue(alice.changes.isEmpty())
        assertEquals(12000.0, bob.habit.targetValue)
    }

    @Test
    fun testOrderOfSyncsDoesNotMatter() = runTest {
        for (aliceFirst in listOf(true, false)) {
            val (alice, bob, carol) = group()
            alice.edit { name = "Walk" }
            bob.edit { targetValue = 8000.0 }
            val order = if (aliceFirst) listOf(alice, bob) else listOf(bob, alice)
            for (from in order) {
                carol.receive(from)
                carol.sync.sync()
            }
            // Both are revision 2; bob changed later, so bob's whole set wins.
            assertEquals("Steps", carol.habit.name)
            assertEquals(8000.0, carol.habit.targetValue)
            exchange(order + carol)
            assertSameJointHabit(alice, bob)
            assertSameJointHabit(alice, carol)
            assertEquals("Steps", alice.habit.name)
            assertEquals(JointSettingsChange(alice.habit.uuid!!, "bob", true), alice.changes.single())
        }
    }

    @Test
    fun testLaterRevisionReplacesEarlier() = runTest {
        val (alice, bob) = group()
        alice.edit { weeklyPlan = WeeklyPlan().changedFrom(getToday(), List(7) { 5.0 }) }
        bob.receive(alice)
        bob.sync.sync()
        assertEquals(alice.habit.weeklyPlan, bob.habit.weeklyPlan)
        bob.edit { weeklyPlan = weeklyPlan.changedFrom(getToday(), null) }
        assertEquals(3, bob.joint.configRevision)
        alice.receive(bob)
        alice.sync.sync()
        assertEquals(bob.habit.weeklyPlan, alice.habit.weeklyPlan)
    }

    @Test
    fun testPersonalChangesAreNotSettings() = runTest {
        val (alice) = group()
        alice.edit { color = PaletteColor(3) }
        assertEquals(1, alice.joint.configRevision)
    }

    @Test
    fun testOwnCheatDayRuleAndNotRecordOnly() = runTest {
        val alice = Device("alice").init()
        alice.habit.type = HabitType.NUMERICAL
        alice.habit.recordOnly = true
        alice.sync.create(alice.habit, server)
        val rule = alice.habit.cheatDayOverrides.current
        assertTrue(rule != null)
        assertFalse(alice.habit.recordOnly)

        alice.edit {
            cheatDayOverrides = cheatDayOverrides.changedFrom(getToday(), null)
            recordOnly = true
        }
        alice.sync.sync()
        assertEquals(rule, alice.habit.cheatDayOverrides.current)
        assertFalse(alice.habit.recordOnly)
        assertEquals(1, alice.joint.configRevision)
    }

    @Test
    fun testMemberWhoLeftIsKeptAsTombstone() = runTest {
        val (alice, bob, carol) = group()
        val own = bob.members.first { it.fingerprint == "bob" }
        bob.sync.updateMember(own.copy(countsSince = getToday(), state = JointMember.State.ACTIVE))
        exchange(listOf(alice, bob, carol))
        val member = bob.members.first { it.fingerprint == "bob" }
        bob.sync.updateMember(member.copy(leftOn = getToday().plus(3), state = JointMember.State.LEFT))
        carol.receive(bob)
        carol.sync.sync()
        // alice still has the old view, which does not bring bob back.
        carol.receive(alice)
        carol.sync.sync()
        val seen = carol.members.first { it.fingerprint == "bob" }
        assertEquals(getToday().plus(3), seen.leftOn)
        assertEquals(JointMember.State.LEFT, seen.state)

        // Who has left does not change the settings any more.
        bob.edit { name = "Mine now" }
        carol.receive(bob)
        carol.sync.sync()
        assertEquals("Steps", carol.habit.name)
    }

    @Test
    fun testUnknownSendersAreIgnored() = runTest {
        val (alice) = group()
        val mallory = Device("mallory").init()
        mallory.sync.join(mallory.habit, alice.metadata(), server)
        mallory.edit { name = "Hacked" }
        val before = alice.members
        alice.receive(mallory)
        alice.sync.sync()
        assertEquals("Steps", alice.habit.name)
        assertEquals(before, alice.members)
        assertNull(alice.members.firstOrNull { it.fingerprint == "mallory" })
    }

    @Test
    fun testMemberMergeIsIndependentOfTheOrder() {
        val days = listOf(null, LocalDate(1), LocalDate(2), LocalDate(3))
        val histories = listOf(
            emptyList(),
            listOf(Membership(LocalDate(1), LocalDate(2))),
            listOf(Membership(LocalDate(2), null)),
            listOf(Membership(LocalDate(1), LocalDate(1)), Membership(LocalDate(2), LocalDate(3)))
        )
        val views = days.flatMap { since ->
            days.flatMap { left ->
                listOf(emptyList(), listOf(Dormancy(LocalDate(2))), listOf(Dormancy(LocalDate(2), LocalDate(3), 1)))
                    .flatMap { dormant ->
                        histories.map { JointMetadataMember("a", server, since, left, dormant, earlier = it) }
                    }
            }
            // As published: the current membership starts after the earlier ones
        }.map { it.normalized() }.distinct().filter { view ->
            view.since == null || view.earlier.all { it.since.daysSince2000 < view.since!!.daysSince2000 }
        }
        for (a in views) {
            assertEquals(a.normalized(), a.merge(a))
            for (b in views) {
                assertEquals(a.merge(b), b.merge(a), "$a $b")
                for (c in views) assertEquals(a.merge(b).merge(c), a.merge(b.merge(c)), "$a $b $c")
            }
        }
        val gone = JointMetadataMember("a", server, LocalDate(1), left = LocalDate(5))
        val back = JointMetadataMember("a", server, LocalDate(7))
        assertEquals(back.copy(earlier = listOf(Membership(LocalDate(1), LocalDate(5)))), gone.merge(back))
        // Invited again: the old view does not end the new membership
        val invited = JointMetadataMember("a", server, earlier = listOf(Membership(LocalDate(1), LocalDate(5))))
        assertEquals(invited, gone.merge(invited))
        // Removed while still joining: the removal wins over an older first day.
        val removed = JointMetadataMember("a", server, left = LocalDate(5))
        assertEquals(LocalDate(5), JointMetadataMember("a", server, LocalDate(3)).merge(removed).left)
    }
}
