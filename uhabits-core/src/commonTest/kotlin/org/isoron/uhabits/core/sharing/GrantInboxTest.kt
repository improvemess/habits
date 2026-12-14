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
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.setToday
import org.isoron.uhabits.core.events.HabitEvent
import org.isoron.uhabits.core.io.StandardLogging
import org.isoron.uhabits.core.models.Entry
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FakeInboxApi : InboxApi {
    var items = mutableListOf<InboxItem>()
    val calls = mutableListOf<String>()
    var failList: SharingApiException? = null
    var failRedeem: SharingApiException? = null
    var redeemedKeyRevision: Int? = null

    override suspend fun listInbox(serverUrl: String, sessionToken: String): List<InboxItem> {
        calls.add("list")
        failList?.let { throw it }
        return items.toList()
    }

    override suspend fun redeemGrant(
        serverUrl: String,
        sessionToken: String,
        grantId: String,
        displayName: String?
    ): GrantRedemption {
        calls.add("redeem:$grantId:$displayName")
        failRedeem?.let { throw it }
        val item = items.first { it.grantId == grantId }
        items.remove(item)
        return GrantRedemption(item.shareId, "reader-$grantId", "rt_$grantId", redeemedKeyRevision ?: item.keyRevision, "active")
    }

    override suspend fun discardGrant(serverUrl: String, sessionToken: String, grantId: String) {
        calls.add("discard:$grantId")
        items.removeAll { it.grantId == grantId }
    }
}

class GrantInboxTest {
    private val today = LocalDate(2026, 11, 24)
    private val server = "https://habits.example.com/habits"
    private val shareId = "9f8e7d6c-5b4a-4f3e-a2d1-c0b9a8f7e6d5"
    private val shareKey = ShareKey.generate()
    private val alice = TestPerson("alice-1", "Alice")
    private val me = IdentityKeys.generate()

    private lateinit var db: Database
    private lateinit var store: FriendStore
    private lateinit var sharingApi: FakeSharingApi
    private val pins = InMemoryFriendPinStore().apply { ownDisplayName = "Bob" }
    private val friendshipsApi = FakeFriendshipsApi()
    private val inboxApi = FakeInboxApi()
    private lateinit var inbox: GrantInbox

    private val metadata = SharedHabitMetadata(
        name = "Run",
        description = "",
        category = "",
        color = 3,
        frequencyNumerator = 1,
        frequencyDenominator = 1,
        habitType = HabitEvent.Type.YES_NO,
        unit = "",
        target = null,
        targetType = null,
        historyStart = today
    )

    @AfterTest
    fun closeDatabase() {
        if (::db.isInitialized) db.close()
    }

    private suspend fun init(pinned: Boolean = true) {
        setToday(today)
        db = TestDatabaseHelper.createEmptyDatabase()
        store = FriendStore(db)
        sharingApi = FakeSharingApi()
        val identity = IdentityService(
            InMemoryIdentityKeyStorage().apply { keys = me },
            InMemoryIdentityRegistrations(),
            FakeFriendsApi()
        ) { 1_000_000L }
        val friends = FriendsService(store, sharingApi, StandardLogging()) { 1234L }
        inbox = GrantInbox(identity, friendshipsApi, inboxApi, pins, store, friends) { 42L }
        if (pinned) {
            pins.put(
                FriendPin(
                    server,
                    alice.id,
                    alice.keys.x25519PublicKeyEncoded,
                    alice.keys.ed25519PublicKeyEncoded,
                    alice.fingerprint,
                    "Alice",
                    0,
                    FriendPin.State.PINNED,
                    "fs-1",
                    true
                )
            )
            friendshipsApi.details["fs-1"] = FriendshipDetail(
                "fs-1",
                true,
                alice.id,
                "Alice",
                listOf(
                    FriendDevice(
                        alice.id,
                        alice.keys.x25519PublicKeyEncoded,
                        alice.keys.ed25519PublicKeyEncoded,
                        alice.fingerprint,
                        null,
                        true
                    )
                )
            )
        }
    }

    private suspend fun grant(
        id: String = "g-1",
        keyRevision: Int = 1,
        key: ShareKey = shareKey,
        sealedTo: IdentityKeys = me,
        signer: IdentityKeys = alice.keys,
        friendshipId: String = "fs-1"
    ): InboxItem {
        val sealed = FriendCrypto.sealGrant(key, shareId, keyRevision, sealedTo.x25519PublicKey, sealedTo.fingerprint)
        val message = FriendCrypto.grantSignatureMessage(server, shareId, keyRevision, alice.fingerprint, me.fingerprint, sealed)
        return InboxItem(id, friendshipId, shareId, keyRevision, sealed, alice.id, signer.sign(message), "a", "b")
    }

    private suspend fun content(key: ShareKey = shareKey, revision: Long = 3, days: List<LocalDate> = emptyList()) = ShareContent(
        "active",
        SharePayloads.sealMetadata(key, shareId, metadata),
        days.map { ReadEntry(it, SharePayloads.sealEntry(key, shareId, it, SharedEntry(SharedEntry.State.YES)), revision) },
        revision
    )

    @Test
    fun testANewShareWaitsForConfirmationAndIsNotRedeemedBefore() = runTest {
        init()
        inboxApi.items.add(grant())
        val sync = inbox.sync()
        assertEquals(listOf("list"), inboxApi.calls)
        val pending = sync.pending.single()
        assertEquals("Alice", pending.friend.displayName)
        assertNull(pending.existing)
        assertTrue(store.findAll().isEmpty())
        assertTrue(sync.suspicious.isEmpty() && sync.received.isEmpty() && sync.errors.isEmpty())
    }

    @Test
    fun testAcceptingStoresKeyTokenAndFetchesTheHabit() = runTest {
        init()
        sharingApi.shareContents[shareId] = content(revision = 3, days = listOf(today))
        inboxApi.items.add(grant(keyRevision = 2))
        val followed = inbox.accept(inbox.sync().pending.single())
        assertEquals("rt_g-1", followed.readerToken)
        assertEquals(shareKey, followed.key)
        assertEquals(2, followed.keyRevision)
        assertEquals("fs-1", followed.friendshipId)
        assertEquals("Run", followed.metadata?.name)
        assertEquals(3, followed.revision)
        assertEquals(mapOf(today to Entry.YES_MANUAL), store.entries(followed.id))
        assertEquals("redeem:g-1:Bob", inboxApi.calls.last())
        assertEquals(FriendShare.Status.ACTIVE, followed.status)
    }

    @Test
    fun testAGrantWithAForgedSignatureIsNeverUnsealedOrRedeemed() = runTest {
        init()
        inboxApi.items.add(grant(signer = IdentityKeys.generate()))
        val sync = inbox.sync()
        assertTrue(sync.pending.isEmpty())
        assertEquals(FriendsError.GRANT_SENDER_UNVERIFIED, sync.suspicious.single().reason)
        assertEquals(listOf("list"), inboxApi.calls)
        assertTrue(store.findAll().isEmpty())
    }

    @Test
    fun testAGrantFromAnUnknownFriendshipIsSuspicious() = runTest {
        init()
        inboxApi.items.add(grant(friendshipId = "fs-other"))
        assertEquals(FriendsError.FRIENDSHIP_NOT_FOUND, inbox.sync().suspicious.single().reason)
    }

    @Test
    fun testAGrantWhoseSenderDeviceIsUnknownIsSuspicious() = runTest {
        init()
        inboxApi.items.add(grant().copy(senderIdentityId = "stranger"))
        assertEquals(FriendsError.GRANT_SENDER_UNVERIFIED, inbox.sync().suspicious.single().reason)
    }

    @Test
    fun testAChangedRootKeyMakesEveryGrantOfThatFriendSuspicious() = runTest {
        init()
        val impostor = IdentityKeys.generate()
        friendshipsApi.details["fs-1"] = FriendshipDetail(
            "fs-1",
            true,
            alice.id,
            "Alice",
            listOf(FriendDevice(alice.id, impostor.x25519PublicKeyEncoded, impostor.ed25519PublicKeyEncoded, impostor.fingerprint, null, true))
        )
        inboxApi.items.add(grant())
        assertEquals(FriendsError.PEER_KEY_CHANGED, inbox.sync().suspicious.single().reason)
    }

    @Test
    fun testAnEndedFriendshipIsSuspicious() = runTest {
        init()
        friendshipsApi.details["fs-1"] = friendshipsApi.details.getValue("fs-1").copy(active = false)
        inboxApi.items.add(grant())
        assertEquals(FriendsError.FRIENDSHIP_ENDED, inbox.sync().suspicious.single().reason)
    }

    @Test
    fun testAMalformedGrantIsSuspicious() = runTest {
        init()
        inboxApi.items.add(grant().copy(grant = "g1.short"))
        assertEquals(FriendsError.GRANT_INVALID, inbox.sync().suspicious.single().reason)
    }

    @Test
    fun testAGrantSealedToAnotherDeviceCannotBeAccepted() = runTest {
        init()
        // The signature names this device, but the key inside is sealed to somebody else.
        val sealed = FriendCrypto.sealGrant(shareKey, shareId, 1, alice.keys.x25519PublicKey, alice.fingerprint)
        val message = FriendCrypto.grantSignatureMessage(server, shareId, 1, alice.fingerprint, me.fingerprint, sealed)
        inboxApi.items.add(InboxItem("g-1", "fs-1", shareId, 1, sealed, alice.id, alice.keys.sign(message), "a", "b"))
        val pending = inbox.sync().pending.single()
        val e = assertFailsWith<FriendsException> { inbox.accept(pending) }
        assertEquals(FriendsError.GRANT_UNSEAL_FAILED, e.error)
        assertTrue(inboxApi.calls.none { it.startsWith("redeem") })
        assertTrue(store.findAll().isEmpty())
    }

    @Test
    fun testARotatedKeyFromTheSameFriendIsTakenOverWithoutAsking() = runTest {
        init()
        val oldKey = ShareKey.generate()
        val existing = store.insert(server, Redemption(shareId, "reader-old", "rt_old", "active"), oldKey, 1, 1, "fs-1")
        store.setEntry(existing.id, today.minus(5), Entry.YES_MANUAL)
        store.setStatus(existing.id, FriendShare.Status.STALE)
        sharingApi.shareContents[shareId] = content(revision = 1, days = listOf(today))
        inboxApi.items.add(grant(keyRevision = 2))
        val sync = inbox.sync()
        assertTrue(sync.pending.isEmpty())
        val renewed = sync.received.single()
        assertEquals(existing.id, renewed.id)
        assertEquals(shareKey, renewed.key)
        assertEquals("rt_g-1", renewed.readerToken)
        assertEquals(2, renewed.keyRevision)
        assertEquals(FriendShare.Status.ACTIVE, renewed.status)
        assertEquals(mapOf(today to Entry.YES_MANUAL), store.entries(renewed.id), "entries of the old key are dropped")
        assertEquals(1, store.findAll().size)
    }

    @Test
    fun testAnOlderRevisionThanTheFollowedOneIsDiscarded() = runTest {
        init()
        store.insert(server, Redemption(shareId, "reader-old", "rt_old", "active"), shareKey, 1, 3, "fs-1")
        inboxApi.items.add(grant(keyRevision = 2))
        val sync = inbox.sync()
        assertTrue(sync.isEmpty)
        assertEquals("discard:g-1", inboxApi.calls.last())
        assertEquals("rt_old", store.findAll().single().readerToken)
    }

    @Test
    fun testAGrantForAKnownShareFromAnotherFriendNeedsConfirmation() = runTest {
        init()
        store.insert(server, Redemption(shareId, "reader-old", "rt_old", "active"), shareKey, 1, 1, "fs-other")
        inboxApi.items.add(grant(keyRevision = 2))
        assertEquals(1, inbox.sync().pending.size)
        assertEquals("rt_old", store.findAll().single().readerToken)
    }

    @Test
    fun testDiscardDeletesTheGrantOnTheServer() = runTest {
        init()
        inboxApi.items.add(grant())
        val pending = inbox.sync().pending.single()
        inbox.discard(pending.serverUrl, pending.item)
        assertEquals("discard:g-1", inboxApi.calls.last())
        assertTrue(inbox.sync().isEmpty)
    }

    @Test
    fun testAnUnreachableServerIsReportedPerServer() = runTest {
        init()
        inboxApi.failList = SharingApiException(null, "offline")
        val sync = inbox.sync()
        assertEquals(setOf(server), sync.errors.keys)
        assertTrue(sync.pending.isEmpty())
    }

    @Test
    fun testServerRefusingTheRedemptionIsPassedOn() = runTest {
        init()
        inboxApi.items.add(grant())
        val pending = inbox.sync().pending.single()
        inboxApi.failRedeem = SharingApiException(410, "gone", code = "grant_expired")
        val e = assertFailsWith<SharingApiException> { inbox.accept(pending) }
        assertEquals(FriendsError.GRANT_EXPIRED, e.friendsError)
        assertTrue(store.findAll().isEmpty())
    }

    @Test
    fun testNoFriendsMeansNoRequests() = runTest {
        init(pinned = false)
        assertTrue(inbox.servers().isEmpty())
        assertTrue(inbox.sync().isEmpty)
        assertTrue(inboxApi.calls.isEmpty())
    }
}
