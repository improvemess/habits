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

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HttpFriendsApiTest {
    private data class Request(
        val method: String,
        val path: String,
        val auth: String?,
        val body: String,
        val query: String?
    )

    private lateinit var server: HttpServer
    private lateinit var url: String
    private val requests = mutableListOf<Request>()
    private var status = 200
    private var response = "{}"
    private val api = HttpFriendsApi()

    @BeforeTest
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            requests.add(
                Request(
                    exchange.requestMethod,
                    exchange.requestURI.rawPath,
                    exchange.requestHeaders.getFirst("Authorization"),
                    exchange.requestBody.readBytes().decodeToString(),
                    exchange.requestURI.rawQuery
                )
            )
            val bytes = response.encodeToByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
            exchange.close()
        }
        server.start()
        url = "http://127.0.0.1:${server.address.port}"
    }

    @AfterTest
    fun stop() {
        server.stop(0)
    }

    @Test
    fun testRegisterIdentity() = runTest {
        status = 201
        response = """{"identityId":"i-1","personId":"p-1","fingerprint":"123","ownerId":null,"createdAt":"x"}"""
        val identity = api.registerIdentity(url, "XKEY", "EKEY", "SIG", "Pixel 8", "dt_abc")
        assertEquals(RegisteredIdentity("i-1", "p-1", "123", null), identity)
        val r = requests.single()
        assertEquals("POST", r.method)
        assertEquals("/api/v1/identities", r.path)
        assertNull(r.auth)
        assertEquals(
            """{"x25519PublicKey":"XKEY","ed25519PublicKey":"EKEY","signature":"SIG","name":"Pixel 8","deviceToken":"dt_abc"}""",
            r.body
        )
    }

    @Test
    fun testRegisterIdentityOmitsOptionalFields() = runTest {
        status = 201
        response = """{"identityId":"i-1","personId":"p-1","fingerprint":"123","ownerId":"o-1"}"""
        assertEquals("o-1", api.registerIdentity(url, "XKEY", "EKEY", "SIG", null, null).ownerId)
        assertEquals("""{"x25519PublicKey":"XKEY","ed25519PublicKey":"EKEY","signature":"SIG"}""", requests.single().body)
    }

    @Test
    fun testChallengeAndSession() = runTest {
        status = 201
        response = """{"challengeId":"c-1","nonce":"n-1","expiresAt":"t"}"""
        assertEquals(IdentityChallenge("c-1", "n-1", "t"), api.createChallenge(url, "i-1"))
        assertEquals("/api/v1/identities/challenges", requests[0].path)
        assertEquals("""{"identityId":"i-1"}""", requests[0].body)

        response = """{"sessionToken":"it_abc","expiresAt":"t2"}"""
        assertEquals(IdentitySession("it_abc", "t2"), api.createSession(url, "i-1", "c-1", "SIG"))
        assertEquals("/api/v1/identities/sessions", requests[1].path)
        assertEquals("""{"identityId":"i-1","challengeId":"c-1","signature":"SIG"}""", requests[1].body)
    }

    @Test
    fun testBindOwnerUsesSession() = runTest {
        response = """{"ownerId":"o-1"}"""
        assertEquals("o-1", api.bindOwner(url, "it_abc", "dt_abc"))
        val r = requests.single()
        assertEquals("PUT", r.method)
        assertEquals("/api/v1/identities/self/owner", r.path)
        assertEquals("Bearer it_abc", r.auth)
        assertEquals("""{"deviceToken":"dt_abc"}""", r.body)
    }

    private val peerJson = """{"identityId":"i-2","x25519PublicKey":"XK","ed25519PublicKey":"EK","fingerprint":"111","displayName":"Alice"}"""
    private val peer = FriendPeer("i-2", "XK", "EK", "111", "Alice")

    @Test
    fun testCreateFriendCode() = runTest {
        status = 201
        response = """{"codeId":"c-1","code":"CODE","url":"https://h/friend/CODE","fingerprint":"111","expiresAt":"t"}"""
        assertEquals(FriendCode("c-1", "CODE", "https://h/friend/CODE", "111", "t"), api.createFriendCode(url, "it_s", "Alice", 48))
        val r = requests.single()
        assertEquals("POST", r.method)
        assertEquals("/api/v1/friend-codes", r.path)
        assertEquals("Bearer it_s", r.auth)
        assertEquals("""{"displayName":"Alice","ttlHours":48}""", r.body)
    }

    @Test
    fun testResolveFriendCodeNeedsNoSession() = runTest {
        response = """{"issuer":$peerJson,"expiresAt":"t"}"""
        assertEquals(ResolvedFriendCode(peer, "t"), api.resolveFriendCode(url, "Zq3v1mT0cX8yWb2nA5rK4g"))
        val r = requests.single()
        assertEquals("GET", r.method)
        assertEquals("/api/v1/friend-codes/Zq3v1mT0cX8yWb2nA5rK4g", r.path)
        assertNull(r.auth)
    }

    @Test
    fun testIdsCannotChangeThePath() = runTest {
        val e = assertFailsWith<SharingApiException> { api.resolveFriendCode(url, "../identities") }
        assertEquals(SharingApiException.Kind.INVALID_URL, e.kind)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun testSendFriendRequest() = runTest {
        status = 201
        response = """{"requestId":"r-1","state":"pending","issuer":$peerJson,"expiresAt":"t"}"""
        assertEquals(SentFriendRequest("r-1", "pending", peer, "t"), api.sendFriendRequest(url, "it_s", "CODE1234567890123", "Bob"))
        val r = requests.single()
        assertEquals("/api/v1/friend-codes/CODE1234567890123/requests", r.path)
        assertEquals("""{"displayName":"Bob"}""", r.body)
    }

    @Test
    fun testListFriendRequests() = runTest {
        response = """{"requests":[
            {"requestId":"r-1","direction":"incoming","state":"pending","peer":$peerJson,"createdAt":"a","expiresAt":"b"},
            {"requestId":"r-2","direction":"outgoing","state":"declined","peer":$peerJson,"createdAt":"a","expiresAt":"b"},
            {"requestId":"r-3","direction":"sideways","state":"pending","peer":$peerJson,"createdAt":"a","expiresAt":"b"}
        ]}"""
        val list = api.listFriendRequests(url, "it_s")
        assertEquals(
            listOf(
                FriendRequest("r-1", FriendRequest.Direction.INCOMING, FriendRequest.State.PENDING, peer, "a", "b"),
                FriendRequest("r-2", FriendRequest.Direction.OUTGOING, FriendRequest.State.DECLINED, peer, "a", "b")
            ),
            list
        )
        assertEquals("/api/v1/friend-requests", requests.single().path)
    }

    @Test
    fun testAcceptDeclineCancel() = runTest {
        response = """{"friendshipId":"f-1","peer":$peerJson}"""
        assertEquals(AcceptedFriendship("f-1", peer), api.acceptFriendRequest(url, "it_s", "r-1"))
        assertEquals("POST", requests[0].method)
        assertEquals("/api/v1/friend-requests/r-1/accept", requests[0].path)

        status = 200
        response = ""
        api.declineFriendRequest(url, "it_s", "r-1")
        assertEquals("POST", requests[1].method)
        assertEquals("/api/v1/friend-requests/r-1/decline", requests[1].path)

        api.cancelFriendRequest(url, "it_s", "r-1")
        assertEquals("DELETE", requests[2].method)
        assertEquals("/api/v1/friend-requests/r-1", requests[2].path)
    }

    @Test
    fun testTheFieldsOfTheEmojiCheck() = runTest {
        status = 201
        response = """{"codeId":"c-1","code":"CODE","url":"u","fingerprint":"111","expiresAt":"t","sasCommitment":"C"}"""
        assertEquals("C", api.createFriendCode(url, "it_s", null, null, "C").sasCommitment)
        assertEquals("""{"sasCommitment":"C"}""", requests[0].body)

        response = """{"issuer":$peerJson,"expiresAt":"t","sasCommitment":null}"""
        assertNull(api.resolveFriendCode(url, "Zq3v1mT0cX8yWb2nA5rK4g").sasCommitment)

        val sas = """"sas":{"commitment":"C","requesterNonce":"R","issuerNonce":null}"""
        response = """{"requestId":"r-1","state":"pending","issuer":$peerJson,"expiresAt":"t",$sas}"""
        val sent = api.sendFriendRequest(url, "it_s", "CODE1234567890123", null, "R")
        assertEquals(SasValues("C", "R", null), sent.sas)
        assertEquals("""{"sasNonce":"R"}""", requests[2].body)

        response = """{"requests":[{"requestId":"r-1","direction":"incoming","state":"accepted","peer":$peerJson,
            "createdAt":"a","expiresAt":"b","sas":{"commitment":"C","requesterNonce":"R","issuerNonce":"I"}}]}"""
        assertEquals(SasValues("C", "R", "I"), api.listFriendRequests(url, "it_s").single().sas)

        status = 204
        response = ""
        api.revealFriendRequest(url, "it_s", "r-1", "I")
        assertEquals("/api/v1/friend-requests/r-1/reveal", requests.last().path)
        assertEquals("""{"sasNonce":"I"}""", requests.last().body)
    }

    @Test
    fun testListFriendships() = runTest {
        response = """{"friendships":[
            {"friendshipId":"f-1","state":"active","endedReason":null,"peer":{"personId":"p-2","displayName":"Alice","fingerprint":"111"},"createdAt":"a","endedAt":null},
            {"friendshipId":"f-2","state":"ended","endedReason":"removed","peer":{"personId":"p-3","fingerprint":"222"},"createdAt":"a","endedAt":"b"}
        ]}"""
        val list = api.listFriendships(url, "it_s")
        assertEquals(FriendshipSummary("f-1", true, null, FriendshipPeer("p-2", "Alice", "111"), "a", null), list[0])
        assertEquals(FriendshipSummary("f-2", false, "removed", FriendshipPeer("p-3", null, "222"), "a", "b"), list[1])
    }

    @Test
    fun testGetFriendshipHasTheRootFirst() = runTest {
        response = """{"friendshipId":"f-1","state":"active","peer":{"personId":"p-2","displayName":"Alice","devices":[
            {"identityId":"p-2","x25519PublicKey":"X1","ed25519PublicKey":"E1","fingerprint":"1","endorsement":null,"state":"active"},
            {"identityId":"d-2","x25519PublicKey":"X2","ed25519PublicKey":"E2","fingerprint":"2","endorsement":{"endorserIdentityId":"p-2","signature":"S"},"state":"expired"}
        ]}}"""
        val detail = api.getFriendship(url, "it_s", "f-1")
        assertEquals("/api/v1/friendships/f-1", requests.single().path)
        assertEquals("p-2", detail.personId)
        assertEquals("X1", detail.root?.x25519PublicKey)
        assertEquals(FriendDevice.Endorsement("p-2", "S"), detail.devices[1].endorsement)
        assertFalse(detail.devices[1].active)
        assertTrue(detail.devices[0].active)
    }

    @Test
    fun testDeleteFriendship() = runTest {
        status = 200
        response = ""
        api.deleteFriendship(url, "it_s", "f-1")
        assertEquals("DELETE", requests.single().method)
        assertEquals("/api/v1/friendships/f-1", requests.single().path)
    }

    @Test
    fun testFriendErrorCodes() = runTest {
        status = 410
        response = """{"error":"used","code":"friend_code_used"}"""
        val e = assertFailsWith<SharingApiException> { api.resolveFriendCode(url, "Zq3v1mT0cX8yWb2nA5rK4g") }
        assertEquals(FriendsError.FRIEND_CODE_USED, e.friendsError)
    }

    @Test
    fun testUploadGrants() = runTest {
        status = 201
        response = """{"grants":[{"grantId":"g-1","identityId":"d-1","expiresAt":"t"}]}"""
        val uploaded = api.uploadGrants(
            url,
            "dt_abc",
            "f-1",
            "s-1",
            2,
            "me-1",
            listOf(GrantUpload("d-1", "g1.AAAA", "SIG"))
        )
        assertEquals(listOf(UploadedGrant("g-1", "d-1", "t")), uploaded)
        val r = requests.single()
        assertEquals("POST", r.method)
        assertEquals("/api/v1/friendships/f-1/grants", r.path)
        assertEquals("Bearer dt_abc", r.auth)
        assertEquals(
            """{"shareId":"s-1","keyRevision":2,"senderIdentityId":"me-1","grants":[{"identityId":"d-1","grant":"g1.AAAA","signature":"SIG"}]}""",
            r.body
        )
    }

    @Test
    fun testListShareGrantsHasNoCiphertext() = runTest {
        response = """{"grants":[{"grantId":"g-1","friendshipId":"f-1","identityId":"d-1","keyRevision":2,"createdAt":"a","expiresAt":"b"}]}"""
        assertEquals(listOf(PendingGrant("g-1", "f-1", "d-1", 2, "a", "b")), api.listShareGrants(url, "dt_abc", "s-1"))
        assertEquals("/api/v1/shares/s-1/grants", requests.single().path)
        assertEquals("GET", requests.single().method)
    }

    @Test
    fun testListInbox() = runTest {
        response = """{"items":[{"grantId":"g-1","friendshipId":"f-1","shareId":"s-1","keyRevision":2,"grant":"g1.x","senderIdentityId":"d-1","senderSignature":"sig","createdAt":"a","expiresAt":"b"}]}"""
        assertEquals(
            listOf(InboxItem("g-1", "f-1", "s-1", 2, "g1.x", "d-1", "sig", "a", "b")),
            api.listInbox(url, "st_abc")
        )
        assertEquals("/api/v1/inbox", requests.single().path)
        assertEquals("Bearer st_abc", requests.single().auth)
    }

    @Test
    fun testRedeemGrantReturnsTheReaderToken() = runTest {
        status = 201
        response = """{"shareId":"s-1","readerId":"r-1","readerToken":"rt_abc","keyRevision":2,"status":"active"}"""
        assertEquals(GrantRedemption("s-1", "r-1", "rt_abc", 2, "active"), api.redeemGrant(url, "st_abc", "g-1", "Bob"))
        assertEquals("POST", requests.single().method)
        assertEquals("/api/v1/inbox/g-1/redeem", requests.single().path)
        assertEquals("""{"displayName":"Bob"}""", requests.single().body)
    }

    @Test
    fun testRedeemGrantErrorCode() = runTest {
        status = 409
        response = """{"error":"stale","code":"key_rotated"}"""
        val e = assertFailsWith<SharingApiException> { api.redeemGrant(url, "st_abc", "g-1", null) }
        assertEquals(FriendsError.KEY_ROTATED, e.friendsError)
    }

    @Test
    fun testDiscardGrant() = runTest {
        status = 204
        response = ""
        api.discardGrant(url, "st_abc", "g-1")
        assertEquals("DELETE", requests.single().method)
        assertEquals("/api/v1/inbox/g-1", requests.single().path)
    }

    @Test
    fun testGrantErrorCodes() = runTest {
        status = 409
        response = """{"error":"stale","code":"key_revision_conflict"}"""
        val e = assertFailsWith<SharingApiException> {
            api.uploadGrants(url, "dt_abc", "f-1", "s-1", 1, "me-1", emptyList())
        }
        assertEquals(FriendsError.KEY_REVISION_CONFLICT, e.friendsError)
    }

    @Test
    fun testErrorCodeOfTheServerIsKept() = runTest {
        status = 409
        response = """{"error":"This key pair is already registered","code":"identity_exists"}"""
        val e = assertFailsWith<SharingApiException> { api.registerIdentity(url, "X", "E", "S", null, null) }
        assertEquals(409, e.status)
        assertEquals("identity_exists", e.code)
        assertEquals(FriendsError.IDENTITY_EXISTS, e.friendsError)
    }

    @Test
    fun testErrorWithoutCode() = runTest {
        status = 400
        response = """{"error":"Validation failed"}"""
        val e = assertFailsWith<SharingApiException> { api.createChallenge(url, "i-1") }
        assertNull(e.code)
        assertNull(e.friendsError)
    }

    @Test
    fun testWritePermission() = runTest {
        status = 204
        response = ""
        api.allowWrite(url, "dt_x", "s-1", "f-1")
        api.forbidWrite(url, "dt_x", "s-1", "f-1")
        assertEquals(listOf("PUT", "DELETE"), requests.map { it.method })
        for (r in requests) {
            assertEquals("/api/v1/shares/s-1/friends/f-1/write", r.path)
            assertEquals("Bearer dt_x", r.auth)
        }
    }

    private val sentWriteRequest = """{"writeRequestId":"w-1","requestId":"r-1","shareId":"s-1","keyRevision":2,
        "payload":"v1.p","signature":"SIG","state":"pending","createdAt":"t","ack":null}"""

    @Test
    fun testSubmitAndListSentWriteRequests() = runTest {
        status = 201
        response = sentWriteRequest
        val pending = SentWriteRequest("w-1", "r-1", "s-1", 2, "v1.p", "SIG", "t", null)
        assertEquals(pending, api.submitWriteRequest(url, "it_s", "s-1", WriteRequestUpload("r-1", 2, "v1.p", "SIG")))
        assertEquals("POST", requests[0].method)
        assertEquals("/api/v1/shares/s-1/write-requests", requests[0].path)
        assertEquals("Bearer it_s", requests[0].auth)
        assertEquals("""{"requestId":"r-1","keyRevision":2,"payload":"v1.p","signature":"SIG"}""", requests[0].body)

        status = 200
        val ack = """{"keyRevision":3,"signerIdentityId":"i-1","payload":"v1.a","signature":"S2","ackedAt":"t2"}"""
        response = """{"writeRequests":[${sentWriteRequest.replace("\"ack\":null", "\"ack\":$ack")}]}"""
        assertEquals(
            listOf(pending.copy(ack = SealedWriteAck(3, "i-1", "v1.a", "S2", "t2"))),
            api.listSentWriteRequests(url, "it_s", "s-1")
        )
        assertEquals("GET", requests[1].method)
        assertEquals("/api/v1/shares/s-1/write-requests", requests[1].path)
    }

    @Test
    fun testPendingWriteRequestsAndAcknowledge() = runTest {
        response = """{"writeRequests":[{"writeRequestId":"w-1","requestId":"r-1","shareId":"s-1",
            "friendshipId":"f-1","senderIdentityId":"i-2","keyRevision":2,"payload":"v1.p",
            "signature":"SIG","createdAt":"t"}]}"""
        assertEquals(
            listOf(PendingWriteRequest("w-1", "r-1", "s-1", "f-1", "i-2", 2, "v1.p", "SIG", "t")),
            api.listPendingWriteRequests(url, "dt_x")
        )
        assertEquals("/api/v1/write-requests", requests[0].path)
        assertEquals("state=pending", requests[0].query)
        assertEquals("Bearer dt_x", requests[0].auth)

        status = 409
        response = """{"error":"x","code":"write_already_acked"}"""
        val e = assertFailsWith<SharingApiException> {
            api.acknowledgeWriteRequest(url, "dt_x", "w-1", WriteAckUpload("i-1", 2, "v1.a", "S2"))
        }
        assertEquals(FriendsError.WRITE_ALREADY_ACKED, e.friendsError)
        assertEquals("/api/v1/write-requests/w-1/ack", requests[1].path)
        assertEquals(
            """{"signerIdentityId":"i-1","keyRevision":2,"payload":"v1.a","signature":"S2"}""",
            requests[1].body
        )
    }

    @Test
    fun testDiscoverDetectsWrites() = runTest {
        response = """{"apiVersions":["v1"],"features":["friends-v1","writes-v1"]}"""
        assertTrue(api.discover(url).supportsWrites)
        response = """{"apiVersions":["v1"],"features":["friends-v1"]}"""
        assertFalse(api.discover(url).supportsWrites)
    }

    @Test
    fun testDiscoveryReportsFriendsFeature() = runTest {
        response = """{"apiVersions":["v1"],"version":"2.0.0","features":["friends-v1"]}"""
        assertTrue(api.discover(url).supportsFriends)
        response = """{"apiVersions":["v1"],"version":"1.0.0"}"""
        assertFalse(api.discover(url).supportsFriends)
    }
}
