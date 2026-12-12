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

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.setToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ShareAccessTest : BaseUnitTest() {
    private val today = LocalDate(2026, 11, 24)
    private val server = "https://habits.example.com"
    private val bob = TestPerson("bob-1", "Bob")
    private lateinit var db: Database
    private lateinit var store: ShareStore
    private lateinit var api: FakeSharingApi
    private lateinit var grantsApi: FakeGrantsApi
    private lateinit var access: ShareAccess
    private lateinit var habit: Habit
    private lateinit var share: Share
    private val pins = InMemoryFriendPinStore()
    private var outboxChanges = 0

    @AfterTest
    fun closeDatabase() {
        if (::db.isInitialized) db.close()
    }

    private suspend fun init() {
        setToday(today)
        db = buildMemoryDatabase()
        store = ShareStore(db)
        api = FakeSharingApi()
        grantsApi = FakeGrantsApi()
        val friendshipsApi = FakeFriendshipsApi()
        val tokens = FakeDeviceTokens()
        val identity = IdentityService(
            InMemoryIdentityKeyStorage().apply { keys = IdentityKeys.generate() },
            InMemoryIdentityRegistrations(),
            FakeFriendsApi()
        ) { 1_000_000L }
        friendshipsApi.details["fs-1"] = FriendshipDetail(
            "fs-1",
            true,
            bob.id,
            "Bob",
            listOf(FriendDevice(bob.id, bob.keys.x25519PublicKeyEncoded, bob.keys.ed25519PublicKeyEncoded, bob.fingerprint, null, true))
        )
        pins.put(pinOf(bob.keys, "fs-1"))
        access = ShareAccess(store, api, GrantService(identity, friendshipsApi, grantsApi, tokens), pins, tokens, ShareWriterStore(db), { 99 }) {
            outboxChanges++
        }
        habit = fixtures.createEmptyHabit()
        habitList.add(habit)
        habit.originalEntries.add(Entry(today.minus(10), Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(today.minus(1), Entry.NO))
        habit.originalEntries.add(Entry(today, Entry.YES_MANUAL))
        share = store.insert("s1", habit.uuid ?: "habit-uuid", server, ShareKey.generate(), today.minus(10), 1)
        api.readers["s1"] = mutableListOf(
            Reader("r1", "Bob", "2026-11-23T10:00:00.000Z", "fs-1", 1),
            Reader("r2", "Anna by link", "2026-11-23T10:00:00.000Z")
        )
    }

    private fun pinOf(keys: IdentityKeys, friendshipId: String) = FriendPin(
        server,
        bob.id,
        keys.x25519PublicKeyEncoded,
        keys.ed25519PublicKeyEncoded,
        keys.fingerprint,
        "Bob",
        0,
        FriendPin.State.PINNED,
        friendshipId,
        true
    )

    @Test
    fun testRevokeFriendOnlyTellsTheServer() = runTest {
        init()
        val writers = ShareWriterStore(db)
        writers.put(ShareWriter(server, "s1", "fs-1", bob.id, 1))
        access.revokeFriend(share, "fs-1")
        assertTrue(writers.findAll().isEmpty(), "the write permission goes with the access")
        assertEquals(listOf("s1" to "fs-1"), api.revokedFriends)
        assertEquals(share, store.findById(share.id), "the key stays: revoking does not exclude for real")
        assertTrue(api.rotations.isEmpty())
        assertTrue(grantsApi.uploads.isEmpty())
    }

    @Test
    fun testRenewKeyRotatesReuploadsAndGrantsTheRemainingFriends() = runTest {
        init()
        val result = access.renewKey(habit, share)
        assertEquals(2, result.keyRevision)
        assertEquals(listOf<String?>("Bob"), result.regranted)
        assertTrue(result.failed.isEmpty())
        assertEquals(1, result.linkReadersLeft)

        val renewed = store.findById(share.id)!!
        assertEquals(2, renewed.keyRevision)
        assertNotEquals(share.key, renewed.key)
        val rotation = api.rotations.single()
        assertEquals(2, rotation.second)
        assertEquals(habit.name, SharePayloads.openMetadata(renewed.key, "s1", rotation.third).name)

        val dates = store.pending(share.id).filter { it.kind == OutboxItem.Kind.ENTRY }.map { it.date }.toSet()
        assertEquals(setOf<LocalDate?>(today.minus(10), today.minus(1), today), dates)
        assertEquals(1, outboxChanges)

        val upload = grantsApi.uploads.single()
        assertEquals("fs-1", upload.friendshipId)
        assertEquals(2, upload.keyRevision)
        assertEquals(renewed.key, FriendCrypto.openGrant(upload.grants.single().grant, "s1", 2, bob.keys))
    }

    @Test
    fun testARefusedRotationLeavesTheOldKey() = runTest {
        init()
        api.failNext("rotateKey", 409, code = "key_revision_conflict")
        val e = assertFailsWith<SharingApiException> { access.renewKey(habit, share) }
        assertEquals(FriendsError.KEY_REVISION_CONFLICT, e.friendsError)
        assertEquals(share, store.findById(share.id))
        assertTrue(store.pending(share.id).isEmpty())
        assertTrue(grantsApi.uploads.isEmpty())
        assertEquals(0, outboxChanges)
    }

    @Test
    fun testAFriendWhoCannotGetTheNewKeyIsReportedNotSkippedSilently() = runTest {
        init()
        // The pinned key of Bob is not the one the server shows any more.
        pins.put(pinOf(IdentityKeys.generate(), "fs-1"))
        // A grant that waits for a friendship this device has no pin for.
        grantsApi.pending = listOf(PendingGrant("g-2", "fs-2", "dev-1", 1, "a", "b"))
        val result = access.renewKey(habit, share)
        assertEquals(2, store.findById(share.id)!!.keyRevision, "the rotation happened")
        assertTrue(result.regranted.isEmpty())
        assertEquals(
            listOf(
                RenewalFailure("fs-1", "Bob", FriendsError.PEER_KEY_CHANGED),
                RenewalFailure("fs-2", null, FriendsError.FRIENDSHIP_NOT_FOUND)
            ),
            result.failed
        )
        assertTrue(grantsApi.uploads.isEmpty())
    }

    @Test
    fun testFriendsRevokedBeforeAreNotGivenTheNewKey() = runTest {
        init()
        api.readers["s1"] = mutableListOf(Reader("r2", "Anna by link", "x"))
        val result = access.renewKey(habit, share)
        assertTrue(result.regranted.isEmpty() && result.failed.isEmpty())
        assertTrue(grantsApi.uploads.isEmpty())
    }
}
