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
import org.isoron.uhabits.core.io.StandardLogging
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeWritesApi : WritesApi {
    val sent = linkedMapOf<String, SentWriteRequest>()
    var submits = 0
    var failure: SharingApiException? = null
    var failureOnSubmit: SharingApiException? = null

    override suspend fun allowWrite(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String) {}

    override suspend fun forbidWrite(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String) {}

    override suspend fun submitWriteRequest(
        serverUrl: String,
        sessionToken: String,
        shareId: String,
        request: WriteRequestUpload
    ): SentWriteRequest {
        (failure ?: failureOnSubmit)?.let { throw it }
        submits++
        return sent.getOrPut(request.requestId) {
            SentWriteRequest(
                "w-$submits",
                request.requestId,
                shareId,
                request.keyRevision,
                request.payload,
                request.signature,
                "t",
                null
            )
        }
    }

    override suspend fun listSentWriteRequests(serverUrl: String, sessionToken: String, shareId: String): List<SentWriteRequest> {
        failure?.let { throw it }
        return sent.values.filter { it.shareId == shareId }
    }

    override suspend fun listPendingWriteRequests(serverUrl: String, deviceToken: String) = emptyList<PendingWriteRequest>()

    override suspend fun acknowledgeWriteRequest(
        serverUrl: String,
        deviceToken: String,
        writeRequestId: String,
        ack: WriteAckUpload
    ) {}
}

class WriteSenderTest {
    private val day = LocalDate(2026, 11, 24)
    private val server = "https://habits.example.com"
    private val shareId = "9f8e7d6c-5b4a-4f3e-a2d1-c0b9a8f7e6d5"
    private val shareKey = ShareKey.generate()
    private val alice = TestPerson("alice-1", "Alice")
    private val me = IdentityKeys.generate()
    private val yes = SharedEntry(SharedEntry.State.YES)

    private var time = 1_000_000_000L
    private var queued = 0
    private lateinit var db: Database
    private lateinit var store: OutboundWriteStore
    private lateinit var friendStore: FriendStore
    private val sharingApi = FakeSharingApi()
    private val writesApi = FakeWritesApi()
    private val pins = InMemoryFriendPinStore()
    private val friendships = FakeFriendshipsApi()
    private lateinit var sender: WriteSender

    @AfterTest
    fun closeDatabase() {
        if (::db.isInitialized) db.close()
    }

    private suspend fun init(canWrite: Boolean = true): FriendShare {
        db = TestDatabaseHelper.createEmptyDatabase()
        store = OutboundWriteStore(db)
        friendStore = FriendStore(db)
        sharingApi.features = listOf(ServerInfo.FEATURE_WRITES)
        val identity = IdentityService(
            InMemoryIdentityKeyStorage().apply { keys = me },
            InMemoryIdentityRegistrations(),
            FakeFriendsApi()
        ) { time }
        sender = WriteSender(
            store,
            friendStore,
            identity,
            friendships,
            writesApi,
            sharingApi,
            pins,
            StandardLogging(),
            { time }
        ) { queued++ }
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
        friendships.details["fs-1"] = FriendshipDetail(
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
        val share = friendStore.insert(
            server,
            Redemption(shareId, "reader", "rt", "active"),
            shareKey,
            1,
            friendshipId = "fs-1"
        )
        friendStore.update(share.id, FriendShare.Status.ACTIVE, 1, null, canWrite)
        return friendStore.findById(share.id)!!
    }

    /** The owner answers [requestId], signed with [signer]. */
    private suspend fun answer(
        requestId: String,
        status: WriteAck.Status,
        signer: IdentityKeys = alice.keys
    ) {
        val payload = WritePayloads.sealAck(shareKey, shareId, 1, WriteAck(requestId, status))
        val message = FriendCrypto.writeAckSignatureMessage(
            server,
            shareId,
            1,
            alice.fingerprint,
            me.fingerprint,
            requestId,
            payload
        )
        writesApi.sent[requestId] = writesApi.sent.getValue(requestId)
            .copy(ack = SealedWriteAck(1, alice.id, payload, signer.sign(message), "t"))
    }

    @Test
    fun testARequestIsSealedSignedAndSentOnce() = runTest {
        val share = init()
        val write = sender.submit(share, day, WriteRequest.Op.SET, yes, 435)
        assertEquals(1, queued)
        assertEquals(write, store.findAll().single())
        assertEquals(WriteSender.Result.DONE, sender.sync())
        sender.sync()
        assertEquals(1, writesApi.submits)
        val sent = writesApi.sent.getValue(write.requestId)
        val opened = WritePayloads.openRequest(shareKey, shareId, 1, write.requestId, sent.payload)
        assertEquals(yes, opened.entry)
        assertEquals(435, opened.timeOfDay)
        val message = FriendCrypto.writeSignatureMessage(
            server,
            shareId,
            1,
            me.fingerprint,
            alice.fingerprint,
            write.requestId,
            sent.payload
        )
        assertTrue(FriendCrypto.verify(me.ed25519PublicKeyEncoded, message, sent.signature))
        assertNotNull(store.findAll().single().submittedAt)
        assertTrue(sender.hasPending())
    }

    @Test
    fun testSubmitNeedsThePermission() = runTest {
        val share = init(canWrite = false)
        assertFailsWith<IllegalArgumentException> { sender.submit(share, day, WriteRequest.Op.SET, yes) }
        assertTrue(store.findAll().isEmpty())
    }

    @Test
    fun testOfflineRequestsAreRetriedUntilTheyExpire() = runTest {
        val share = init()
        sender.submit(share, day, WriteRequest.Op.SET, yes)
        writesApi.failure = SharingApiException(null, "offline")
        assertEquals(WriteSender.Result.RETRY, sender.sync())
        assertNull(store.findAll().single().status)
        time += WriteRequest.MAX_LIFETIME.inWholeMilliseconds + 1
        sender.sync()
        assertEquals(WriteAck.Status.EXPIRED, store.findAll().single().status)
        writesApi.failure = null
        sender.sync()
        assertEquals(0, writesApi.submits)
    }

    @Test
    fun testTheAnswerOfTheOwnerIsStoredAndUndoneIsFinal() = runTest {
        val share = init()
        val id = sender.submit(share, day, WriteRequest.Op.SET, yes).requestId
        sender.sync()
        answer(id, WriteAck.Status.APPLIED)
        sender.sync()
        assertEquals(WriteAck.Status.APPLIED, store.find(id)?.status)
        answer(id, WriteAck.Status.UNDONE)
        sender.sync()
        assertEquals(WriteAck.Status.UNDONE, store.find(id)?.status)
        store.setResult(id, WriteAck.Status.APPLIED)
        assertEquals(WriteAck.Status.UNDONE, store.find(id)?.status)
        assertTrue(!sender.hasPending())
    }

    @Test
    fun testAnAnswerNotSignedByTheOwnerDoesNotCount() = runTest {
        val share = init()
        val id = sender.submit(share, day, WriteRequest.Op.SET, yes).requestId
        sender.sync()
        answer(id, WriteAck.Status.APPLIED, signer = IdentityKeys.generate())
        sender.sync()
        assertNull(store.find(id)?.status)
    }

    @Test
    fun testARefusedRequestIsRejected() = runTest {
        val share = init()
        sender.submit(share, day, WriteRequest.Op.SET, yes)
        writesApi.failureOnSubmit = SharingApiException(403, "no", code = "write_not_allowed")
        sender.sync()
        assertEquals(WriteAck.Status.REJECTED, store.findAll().single().status)
        assertEquals(WriteAck.Reason.NOT_ALLOWED, store.findAll().single().reason)
    }

    @Test
    fun testServersWithoutWritesAreNotAsked() = runTest {
        val share = init()
        sender.submit(share, day, WriteRequest.Op.SET, yes)
        sharingApi.features = emptyList()
        sender.sync()
        assertEquals(0, writesApi.submits)
        assertTrue(sender.hasPending())
    }

    @Test
    fun testLeavingForgetsTheRequests() = runTest {
        val share = init()
        sender.submit(share, day, WriteRequest.Op.SET, yes)
        friendStore.delete(share.id)
        assertTrue(store.findAll().isEmpty())
    }
}
