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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.isoron.platform.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FakeGrantsApi : GrantsApi {
    data class Upload(
        val server: String,
        val token: String,
        val friendshipId: String,
        val shareId: String,
        val keyRevision: Int,
        val senderIdentityId: String,
        val grants: List<GrantUpload>
    )

    val uploads = mutableListOf<Upload>()
    var pending = listOf<PendingGrant>()
    var failUpload: SharingApiException? = null

    override suspend fun uploadGrants(
        serverUrl: String,
        deviceToken: String,
        friendshipId: String,
        shareId: String,
        keyRevision: Int,
        senderIdentityId: String,
        grants: List<GrantUpload>
    ): List<UploadedGrant> {
        failUpload?.let { throw it }
        uploads.add(Upload(serverUrl, deviceToken, friendshipId, shareId, keyRevision, senderIdentityId, grants))
        return grants.map { UploadedGrant("grant-${it.identityId}", it.identityId, "2027-03-01T00:00:00.000Z") }
    }

    override suspend fun listShareGrants(serverUrl: String, deviceToken: String, shareId: String) = pending
}

class FakeDeviceTokens : DeviceTokenSource {
    val servers = mutableListOf<String>()

    override suspend fun <T> withToken(server: String, block: suspend (String) -> T): T {
        servers.add(server)
        return block("dt_test")
    }
}

/** The key pairs and values of the specification's test vectors (`link-less-sharing-vectors.json`). */
class GrantServiceTest {
    private val root = Json.parseToJsonElement(LinkLessSharingVectors.JSON).jsonObject
    private val server = "https://habits.example.com/habits"
    private val shareId = "9f8e7d6c-5b4a-4f3e-a2d1-c0b9a8f7e6d5"

    private fun identity(name: String): IdentityKeys {
        val keys = root.getValue("keys").jsonObject.getValue(name).jsonObject
        fun key(type: String) = requireNotNull(
            FriendCrypto.decodeOrNull(keys.getValue(type).jsonObject.getValue("privateKey").jsonPrimitive.content)
        )
        return IdentityKeys(key("x25519"), key("ed25519"))
    }

    private val sharer = identity("sharer")
    private val recipient = identity("recipient")
    private val device2 = identity("recipientDevice2")
    private val endorsement = root.getValue("endorsement").jsonObject.getValue("signature").jsonPrimitive.content
    private val shareKey = ShareKey(ByteArray(32) { it.toByte() })
    private val share = Share(1, shareId, "habit-uuid", server, shareKey, LocalDate(0), false)

    private val keyStorage = InMemoryIdentityKeyStorage().apply { keys = sharer }
    private val friendsApi = FakeFriendsApi()
    private val identityService = IdentityService(keyStorage, InMemoryIdentityRegistrations(), friendsApi) { 1_000_000L }
    private val friendshipsApi = FakeFriendshipsApi()
    private val grantsApi = FakeGrantsApi()
    private val tokens = FakeDeviceTokens()
    private val service = GrantService(identityService, friendshipsApi, grantsApi, tokens)

    private val pin = FriendPin(
        serverUrl = server,
        personId = "rec-1",
        x25519PublicKey = recipient.x25519PublicKeyEncoded,
        ed25519PublicKey = recipient.ed25519PublicKeyEncoded,
        fingerprint = recipient.fingerprint,
        displayName = "Bob",
        pinnedAt = 0,
        state = FriendPin.State.PINNED,
        friendshipId = "fs-1",
        verified = true
    )

    private fun device(id: String, keys: IdentityKeys, endorsement: FriendDevice.Endorsement?, active: Boolean = true) =
        FriendDevice(id, keys.x25519PublicKeyEncoded, keys.ed25519PublicKeyEncoded, keys.fingerprint, endorsement, active)

    private fun endorsedBy(endorser: IdentityKeys, endorsed: IdentityKeys, endorserId: String) = FriendDevice.Endorsement(
        endorserId,
        endorser.sign(FriendCrypto.endorsementMessage(server, endorser.fingerprint, endorsed.fingerprint))
    )

    private fun friendship(vararg devices: FriendDevice, active: Boolean = true) {
        friendshipsApi.details["fs-1"] = FriendshipDetail("fs-1", active, "rec-1", "Bob", devices.toList())
    }

    @Test
    fun testVectorFingerprintsAreTheOnesInTheSpec() {
        assertEquals("084723888308934708575006657291598409693060654272711481412300", recipient.fingerprint)
        assertEquals("372120442702798843424679462564869050060919576755814501109328", device2.fingerprint)
    }

    @Test
    fun testSealsTheShareKeyToEveryVerifiedDevice() = runTest {
        // The endorsement of the second device is the one of the spec's vectors.
        friendship(
            device("rec-1", recipient, null),
            device("rec-2", device2, FriendDevice.Endorsement("rec-1", endorsement))
        )
        val sent = service.shareWithFriend(share, pin)
        assertEquals(0, sent.skippedDevices)
        assertEquals(listOf("rec-1", "rec-2"), sent.grants.map { it.identityId })

        val upload = grantsApi.uploads.single()
        assertEquals("dt_test", upload.token)
        assertEquals("fs-1", upload.friendshipId)
        assertEquals(shareId, upload.shareId)
        assertEquals(1, upload.keyRevision)
        assertEquals(FakeFriendsApi.IDENTITY_ID, upload.senderIdentityId)

        for ((grant, keys) in upload.grants.zip(listOf(recipient, device2))) {
            assertTrue(FriendCrypto.isGrantShape(grant.grant))
            // Each device opens its own grant with its own key, and nothing else.
            assertEquals(shareKey, FriendCrypto.openGrant(grant.grant, shareId, 1, keys))
            assertFailsWith<GrantUnsealException> { FriendCrypto.openGrant(grant.grant, shareId, 2, keys) }
            assertFailsWith<GrantUnsealException> { FriendCrypto.openGrant(grant.grant, shareId, 1, sharer) }
            val message = FriendCrypto.grantSignatureMessage(server, shareId, 1, sharer.fingerprint, keys.fingerprint, grant.grant)
            assertTrue(FriendCrypto.verify(sharer.ed25519PublicKeyEncoded, message, grant.signature))
        }
        assertFailsWith<GrantUnsealException> { FriendCrypto.openGrant(upload.grants[0].grant, shareId, 1, device2) }
    }

    @Test
    fun testGrantsAreFreshForEveryCall() = runTest {
        friendship(device("rec-1", recipient, null))
        service.shareWithFriend(share, pin)
        service.shareWithFriend(share, pin)
        val (first, second) = grantsApi.uploads.map { it.grants.single().grant }
        assertTrue(first != second, "the ephemeral key and the nonce are new for every grant")
    }

    @Test
    fun testDevicesWithoutAValidEndorsementGetNothing() = runTest {
        val stranger = IdentityKeys.generate()
        val forged = FriendDevice.Endorsement("rec-1", stranger.sign("not the endorsement message"))
        val orphan = endorsedBy(stranger, device2, "unknown-device")
        friendship(
            device("rec-1", recipient, null),
            device("rec-9", stranger, forged),
            device("rec-8", device2, orphan),
            device("rec-7", IdentityKeys.generate(), null)
        )
        val sent = service.shareWithFriend(share, pin)
        assertEquals(listOf("rec-1"), sent.grants.map { it.identityId })
        assertEquals(3, sent.skippedDevices)
    }

    @Test
    fun testAChainOfEndorsementsVerifiesFromTheRoot() = runTest {
        val second = IdentityKeys.generate()
        val third = IdentityKeys.generate()
        friendship(
            device("rec-1", recipient, null),
            // Listed before its endorser on purpose, and the endorser itself has expired.
            device("rec-3", third, endorsedBy(second, third, "rec-2")),
            device("rec-2", second, endorsedBy(recipient, second, "rec-1"), active = false)
        )
        val sent = service.shareWithFriend(share, pin)
        assertEquals(listOf("rec-1", "rec-3"), sent.grants.map { it.identityId })
        assertEquals(0, sent.skippedDevices)
    }

    @Test
    fun testMoreThanTenDevicesAreSplitIntoRequests() = runTest {
        val others = List(11) { IdentityKeys.generate() }
        friendship(
            device("rec-1", recipient, null),
            *others.mapIndexed { i, keys -> device("dev-$i", keys, endorsedBy(recipient, keys, "rec-1")) }.toTypedArray()
        )
        val sent = service.shareWithFriend(share, pin)
        assertEquals(12, sent.grants.size)
        assertEquals(listOf(10, 2), grantsApi.uploads.map { it.grants.size })
    }

    @Test
    fun testTheOwnerBindingIsDoneOnce() = runTest {
        friendship(device("rec-1", recipient, null))
        service.shareWithFriend(share, pin)
        service.shareWithFriend(share, pin)
        assertEquals(1, friendsApi.boundOwners.size)
        assertEquals("dt_test", friendsApi.boundOwners.single().second)
    }

    @Test
    fun testAChangedRootKeyBlocksSharing() = runTest {
        friendship(device("rec-1", IdentityKeys.generate(), null))
        val e = assertFailsWith<FriendsException> { service.shareWithFriend(share, pin) }
        assertEquals(FriendsError.PEER_KEY_CHANGED, e.error)
        assertTrue(grantsApi.uploads.isEmpty())
    }

    @Test
    fun testEndedFriendshipBlocksSharing() = runTest {
        friendship(device("rec-1", recipient, null), active = false)
        val e = assertFailsWith<FriendsException> { service.shareWithFriend(share, pin) }
        assertEquals(FriendsError.FRIENDSHIP_ENDED, e.error)
    }

    @Test
    fun testNoActiveDeviceMeansTheIdentityExpired() = runTest {
        friendship(device("rec-1", recipient, null, active = false))
        val e = assertFailsWith<FriendsException> { service.shareWithFriend(share, pin) }
        assertEquals(FriendsError.IDENTITY_EXPIRED, e.error)
        assertTrue(grantsApi.uploads.isEmpty())
    }

    @Test
    fun testAFriendWhoIsOnlyRequestedCannotBeSharedWith() = runTest {
        friendship(device("rec-1", recipient, null))
        val e = assertFailsWith<FriendsException> {
            service.shareWithFriend(share, pin.copy(state = FriendPin.State.PROVISIONAL, friendshipId = null))
        }
        assertEquals(FriendsError.FRIENDSHIP_NOT_FOUND, e.error)
    }

    @Test
    fun testFriendOnAnotherServerIsRefused() = runTest {
        friendship(device("rec-1", recipient, null))
        assertFailsWith<IllegalArgumentException> {
            service.shareWithFriend(share, pin.copy(serverUrl = "https://other.example.com"))
        }
    }

    @Test
    fun testServerAnswersReachTheCaller() = runTest {
        friendship(device("rec-1", recipient, null))
        grantsApi.failUpload = SharingApiException(409, "stale", code = FriendsError.KEY_REVISION_CONFLICT.code)
        val e = assertFailsWith<SharingApiException> { service.shareWithFriend(share, pin, keyRevision = 3) }
        assertEquals(FriendsError.KEY_REVISION_CONFLICT, e.friendsError)
    }

    @Test
    fun testPendingGrantsOfAShare() = runTest {
        grantsApi.pending = listOf(PendingGrant("g-1", "fs-1", "rec-1", 1, "a", "b"))
        assertEquals(grantsApi.pending, service.pending(share))
    }
}
