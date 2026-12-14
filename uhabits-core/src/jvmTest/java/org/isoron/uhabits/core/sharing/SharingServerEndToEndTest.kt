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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.setToday
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.io.StandardLogging
import org.isoron.uhabits.core.models.Entry
import org.junit.Assume.assumeTrue
import java.net.HttpURLConnection
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * Runs the owner side of sharing against a real uhabits-server. Skipped unless
 * `UHABITS_SERVER_URL` is set, e.g.:
 *
 *     docker run --rm -p 3000:3000 ghcr.io/oliverlorenz/uhabits-server
 *     UHABITS_SERVER_URL=http://localhost:3000 ./gradlew :uhabits-core:jvmTest
 */
class SharingServerEndToEndTest : BaseUnitTest() {
    private val server: String? = System.getenv("UHABITS_SERVER_URL")

    @Test
    fun testOwnerDeviceSyncsMetaAndEntries() = runTest {
        assumeTrue("UHABITS_SERVER_URL not set", server != null)
        val url = server!!
        val db = buildMemoryDatabase()
        val store = ShareStore(db)
        val tokens = MemoryDeviceTokenStore()
        val identityStore = OwnerIdentityStore(db)
        val devices = object : DeviceIdStorage {
            var id: String? = null
            override fun load() = id
            override fun store(deviceId: String) {
                id = deviceId
            }
        }
        val api = HttpSharingApi()
        val syncer = ShareSyncer(store, habitList, api, tokens, identityStore, DeviceIdentity(devices), StandardLogging())

        val habit = fixtures.createEmptyHabit()
        habitList.add(habit)
        val start = LocalDate(2026, 11, 20)
        setToday(LocalDate(2026, 11, 24))
        habit.originalEntries.add(Entry(start, Entry.YES_MANUAL))
        habit.originalEntries.add(Entry(start.plus(1), Entry.SKIP))

        val sessions = ServerSessions(api, tokens, identityStore, DeviceIdentity(devices))
        val service = SharingService(store, api, sessions, { System.currentTimeMillis() })
        val check = service.checkServer(url, allowInsecure = true)
        check(check is ServerCheck.Ok) { "server check failed: $check" }

        val share = service.share(habit, url, SharedHistory.ALL)
        assertEquals(start, share.historyStart)
        assertEquals(ShareSyncer.Result.DONE, syncer.sync())
        assertEquals(ShareSyncer.Result.DONE, syncer.heartbeat())

        // Invite links of older versions of the app keep working: the server issues and redeems
        // them, the app no longer does. The key is what such a link carried in its fragment.
        val key = share.key
        val redeemed = redeemInvite(url, tokens.get(url)!!, share.shareId, "Anna")
        val readerToken = redeemed["readerToken"]!!.jsonPrimitive.content
        assertEquals(listOf("Anna"), service.readers(share).map { it.displayName })

        val shareId = share.shareId
        val read = get(url, "/api/v1/shares/$shareId", readerToken)
        val meta = SharePayloads.openMetadata(key, shareId, read["meta"]!!.jsonPrimitive.content)
        assertEquals(habit.name, meta.name)
        assertEquals(start, meta.historyStart)
        val entries = read["entries"]!!.jsonArray.associate {
            val e = it.jsonObject
            val (y, m, d) = e["date"]!!.jsonPrimitive.content.split("-").map { part -> part.toInt() }
            val date = LocalDate(y, m, d)
            date to SharePayloads.openEntry(key, shareId, date, e["data"]!!.jsonPrimitive.content).state
        }
        assertEquals(mapOf(start to SharedEntry.State.YES, start.plus(1) to SharedEntry.State.SKIP), entries)

        // The friend's app: a share received that way (a second invite, invites work once)
        // is still read and computed locally.
        val friendDb = buildMemoryDatabase()
        val friendStore = FriendStore(friendDb)
        val friends = FriendsService(friendStore, api, StandardLogging()) { 1234L }
        val second = redeemInvite(url, tokens.get(url)!!, share.shareId, "Ben")
        val redemption = Redemption(
            share.shareId,
            second["readerId"]!!.jsonPrimitive.content,
            second["readerToken"]!!.jsonPrimitive.content,
            second["status"]!!.jsonPrimitive.content
        )
        val inserted = friendStore.insert(url, redemption, key, System.currentTimeMillis())
        assertEquals(true, friends.refresh(inserted))
        val followed = friends.friendShares().single()
        assertEquals(habit.name, followed.metadata?.name)
        val friendHabit = friends.habitOf(followed)!!
        assertEquals(Entry.YES_MANUAL, friendHabit.originalEntries.get(start).value)
        assertEquals(Entry.SKIP, friendHabit.originalEntries.get(start.plus(1)).value)
        assertEquals(listOf("Anna", "Ben"), service.readers(share).map { it.displayName })

        // A new check mark reaches the friend with the next incremental sync.
        habit.originalEntries.add(Entry(start.plus(2), Entry.YES_MANUAL))
        store.enqueue(OutboxItem(share.id, OutboxItem.Kind.ENTRY, start.plus(2), System.currentTimeMillis()))
        assertEquals(ShareSyncer.Result.DONE, syncer.sync())
        assertEquals(FriendsService.Result.DONE, friends.sync())
        assertEquals(Entry.YES_MANUAL, friends.habitOf(friends.friendShares().single())!!.originalEntries.get(start.plus(2)).value)

        service.removeReader(share, redeemed["readerId"]!!.jsonPrimitive.content)
        assertEquals(listOf("Ben"), service.readers(share).map { it.displayName })

        service.stopSharing(share)
        assertEquals(ShareSyncer.Result.DONE, syncer.sync())
        val token = tokens.get(url)!!
        assertEquals("ended", get(url, "/api/v1/shares/$shareId", token)["status"]!!.jsonPrimitive.content)
        friends.sync()
        assertEquals(FriendShare.Status.ENDED, friends.friendShares().single().status)
        friendDb.close()
        db.close()
    }

    @Test
    fun testFriendRequestsAWriteAndOwnerAnswers() = runTest {
        assumeTrue("UHABITS_SERVER_URL not set", server != null)
        val url = server!!
        val api = HttpFriendsApi()
        val sharing = HttpSharingApi()
        assumeTrue("server without writes-v1", api.discover(url).supportsWrites)
        val serverUrl = FriendCrypto.canonicalServerUrl(url)!!

        val owner = OwnerIdentity.generate()
        sharing.createOwner(url, owner)
        val deviceToken = sharing.registerDevice(url, owner, randomUuidV4())
        val ownerKeys = IdentityKeys.generate()
        val friendKeys = IdentityKeys.generate()
        val (ownerId, ownerSession) = signIn(api, url, ownerKeys, deviceToken)
        val (friendId, friendSession) = signIn(api, url, friendKeys, null)

        val code = api.createFriendCode(url, ownerSession, "Owner", null)
        val request = api.sendFriendRequest(url, friendSession, code.code, "Friend")
        val friendshipId = api.acceptFriendRequest(url, ownerSession, request.requestId).friendshipId

        val key = ShareKey.generate()
        val shareId = sharing.createShare(url, deviceToken, "v1.meta")
        val grant = FriendCrypto.sealGrant(key, shareId, 1, friendKeys.x25519PublicKey, friendKeys.fingerprint)
        val grantMessage = FriendCrypto.grantSignatureMessage(
            serverUrl,
            shareId,
            1,
            ownerKeys.fingerprint,
            friendKeys.fingerprint,
            grant
        )
        api.uploadGrants(
            url,
            deviceToken,
            friendshipId,
            shareId,
            1,
            ownerId,
            listOf(GrantUpload(friendId, grant, ownerKeys.sign(grantMessage)))
        )
        api.redeemGrant(url, friendSession, api.listInbox(url, friendSession).single().grantId, "Friend")

        api.allowWrite(url, deviceToken, shareId, friendshipId)
        val now = Instant.fromEpochMilliseconds(System.currentTimeMillis())
        val write = WriteRequest(
            randomUuidV4(),
            shareId,
            1,
            LocalDate(2026, 11, 24),
            WriteRequest.Op.SET,
            SharedEntry(SharedEntry.State.YES),
            now,
            now + 1.days
        )
        val payload = WritePayloads.sealRequest(key, write)
        val signature = friendKeys.sign(
            FriendCrypto.writeSignatureMessage(
                serverUrl,
                shareId,
                1,
                friendKeys.fingerprint,
                ownerKeys.fingerprint,
                write.requestId,
                payload
            )
        )
        val upload = WriteRequestUpload(write.requestId, 1, payload, signature)
        val sent = api.submitWriteRequest(url, friendSession, shareId, upload)

        val pending = api.listPendingWriteRequests(url, deviceToken).single()
        assertEquals(sent.writeRequestId, pending.writeRequestId)
        assertEquals(friendId, pending.senderIdentityId)
        assertEquals(write, WritePayloads.openRequest(key, shareId, 1, pending.requestId, pending.payload))

        val answer = WriteAck(write.requestId, WriteAck.Status.APPLIED)
        val ackPayload = WritePayloads.sealAck(key, shareId, 1, answer)
        val ackMessage = FriendCrypto.writeAckSignatureMessage(
            serverUrl,
            shareId,
            1,
            ownerKeys.fingerprint,
            friendKeys.fingerprint,
            write.requestId,
            ackPayload
        )
        api.acknowledgeWriteRequest(
            url,
            deviceToken,
            pending.writeRequestId,
            WriteAckUpload(ownerId, 1, ackPayload, ownerKeys.sign(ackMessage))
        )
        assertEquals(emptyList(), api.listPendingWriteRequests(url, deviceToken))
        val ack = api.listSentWriteRequests(url, friendSession, shareId).single().ack!!
        assertEquals(answer, WritePayloads.openAck(key, shareId, ack.keyRevision, write.requestId, ack.payload))

        api.forbidWrite(url, deviceToken, shareId, friendshipId)
        val refused = assertFailsWith<SharingApiException> {
            api.submitWriteRequest(url, friendSession, shareId, upload.copy(requestId = randomUuidV4()))
        }
        assertEquals(FriendsError.WRITE_NOT_ALLOWED, refused.friendsError)
    }

    /** Registers [keys] and opens a session; returns the identity id and the session token. */
    private suspend fun signIn(
        api: HttpFriendsApi,
        url: String,
        keys: IdentityKeys,
        deviceToken: String?
    ): Pair<String, String> {
        val serverUrl = FriendCrypto.canonicalServerUrl(url)!!
        val x = keys.x25519PublicKeyEncoded
        val e = keys.ed25519PublicKeyEncoded
        val proof = keys.sign(FriendCrypto.registrationMessage(serverUrl, x, e))
        val id = api.registerIdentity(url, x, e, proof, null, deviceToken).identityId
        val challenge = api.createChallenge(url, id)
        val answer = keys.sign(FriendCrypto.authMessage(serverUrl, id, challenge.challengeId, challenge.nonce))
        return id to api.createSession(url, id, challenge.challengeId, answer).sessionToken
    }

    private fun redeemInvite(url: String, deviceToken: String, shareId: String, name: String): JsonObject {
        val invite = post(url, "/api/v1/shares/$shareId/invites", deviceToken, "{}")
        val code = invite["code"]!!.jsonPrimitive.content
        return post(url, "/api/v1/invites/$code/redeem", null, "{\"displayName\":\"$name\"}")
    }

    private fun post(url: String, path: String, token: String?, body: String): JsonObject =
        call(url, "POST", path, token, body)

    private fun get(url: String, path: String, token: String): JsonObject = call(url, "GET", path, token, null)

    private fun call(url: String, method: String, path: String, token: String?, body: String?): JsonObject {
        val c = URI(url.trimEnd('/') + path).toURL().openConnection() as HttpURLConnection
        c.requestMethod = method
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.encodeToByteArray()) }
        }
        val text = (if (c.responseCode < 300) c.inputStream else c.errorStream).use { it.readBytes().decodeToString() }
        check(c.responseCode < 300) { "$method $path: ${c.responseCode} $text" }
        return Json.parseToJsonElement(text).jsonObject
    }
}
