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

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.isoron.uhabits.core.sharing.SharingApiException.Kind

/**
 * [FriendsApi], [FriendshipsApi], [GrantsApi], [InboxApi] and [WritesApi] over HTTP(S), for the
 * JVM and Android. Talks to the identity, friend, grant and write request endpoints of
 * habits-server API v1 (see its `/docs`).
 */
class HttpFriendsApi(
    connectTimeoutMillis: Int = 15_000,
    readTimeoutMillis: Int = 30_000
) : FriendsApi, FriendshipsApi, GrantsApi, InboxApi, WritesApi {

    private val json = Json { ignoreUnknownKeys = true }
    private val client = HttpJsonClient(connectTimeoutMillis, readTimeoutMillis)
    private val discovery = HttpSharingApi(connectTimeoutMillis, readTimeoutMillis)

    override suspend fun discover(serverUrl: String): ServerInfo = discovery.discover(serverUrl)

    override suspend fun registerIdentity(
        serverUrl: String,
        x25519PublicKey: String,
        ed25519PublicKey: String,
        signature: String,
        name: String?,
        deviceToken: String?
    ): RegisteredIdentity {
        val body = json.encodeToString(
            RegisterBody.serializer(),
            RegisterBody(x25519PublicKey, ed25519PublicKey, signature, name, deviceToken)
        )
        val response = client.request(serverUrl, "POST", "/api/v1/identities", body = body)
        val r = decode(serverUrl) { json.decodeFromString(RegisteredBody.serializer(), response) }
        return RegisteredIdentity(r.identityId, r.personId, r.fingerprint, r.ownerId)
    }

    override suspend fun createChallenge(serverUrl: String, identityId: String): IdentityChallenge {
        val response = client.request(
            serverUrl,
            "POST",
            "/api/v1/identities/challenges",
            body = json.encodeToString(ChallengeBody.serializer(), ChallengeBody(identityId))
        )
        val r = decode(serverUrl) { json.decodeFromString(ChallengeResponse.serializer(), response) }
        return IdentityChallenge(r.challengeId, r.nonce, r.expiresAt)
    }

    override suspend fun createSession(
        serverUrl: String,
        identityId: String,
        challengeId: String,
        signature: String
    ): IdentitySession {
        val response = client.request(
            serverUrl,
            "POST",
            "/api/v1/identities/sessions",
            body = json.encodeToString(SessionBody.serializer(), SessionBody(identityId, challengeId, signature))
        )
        val r = decode(serverUrl) { json.decodeFromString(SessionResponse.serializer(), response) }
        return IdentitySession(r.sessionToken, r.expiresAt)
    }

    override suspend fun bindOwner(serverUrl: String, sessionToken: String, deviceToken: String): String {
        val response = client.request(
            serverUrl,
            "PUT",
            "/api/v1/identities/self/owner",
            token = sessionToken,
            body = json.encodeToString(OwnerBody.serializer(), OwnerBody(deviceToken))
        )
        return decode(serverUrl) { json.decodeFromString(OwnerResponse.serializer(), response).ownerId }
    }

    // Friend codes, requests and friendships

    override suspend fun createFriendCode(
        serverUrl: String,
        sessionToken: String,
        displayName: String?,
        ttlHours: Int?,
        sasCommitment: String?
    ): FriendCode {
        val response = client.request(
            serverUrl,
            "POST",
            "/api/v1/friend-codes",
            token = sessionToken,
            body = json.encodeToString(CodeBody.serializer(), CodeBody(displayName, ttlHours, sasCommitment))
        )
        val r = decode(serverUrl) { json.decodeFromString(CodeResponse.serializer(), response) }
        return FriendCode(r.codeId, r.code, r.url, r.fingerprint, r.expiresAt, r.sasCommitment)
    }

    override suspend fun resolveFriendCode(serverUrl: String, code: String): ResolvedFriendCode {
        val response = client.request(serverUrl, "GET", "/api/v1/friend-codes/${segment(code)}")
        val r = decode(serverUrl) { json.decodeFromString(ResolvedResponse.serializer(), response) }
        return ResolvedFriendCode(r.issuer.toPeer(), r.expiresAt, r.sasCommitment)
    }

    override suspend fun sendFriendRequest(
        serverUrl: String,
        sessionToken: String,
        code: String,
        displayName: String?,
        sasNonce: String?
    ): SentFriendRequest {
        val response = client.request(
            serverUrl,
            "POST",
            "/api/v1/friend-codes/${segment(code)}/requests",
            token = sessionToken,
            body = json.encodeToString(FriendRequestBody.serializer(), FriendRequestBody(displayName, sasNonce))
        )
        val r = decode(serverUrl) { json.decodeFromString(SentResponse.serializer(), response) }
        return SentFriendRequest(r.requestId, r.state, r.issuer.toPeer(), r.expiresAt, r.sas?.toValues())
    }

    override suspend fun listFriendRequests(serverUrl: String, sessionToken: String): List<FriendRequest> {
        val response = client.request(serverUrl, "GET", "/api/v1/friend-requests", token = sessionToken)
        val r = decode(serverUrl) { json.decodeFromString(RequestsResponse.serializer(), response) }
        return r.requests.mapNotNull { item ->
            val direction = FriendRequest.Direction.of(item.direction) ?: return@mapNotNull null
            FriendRequest(
                item.requestId,
                direction,
                FriendRequest.State.of(item.state),
                item.peer.toPeer(),
                item.createdAt,
                item.expiresAt,
                item.sas?.toValues()
            )
        }
    }

    override suspend fun revealFriendRequest(serverUrl: String, sessionToken: String, requestId: String, sasNonce: String) {
        client.request(
            serverUrl,
            "POST",
            "/api/v1/friend-requests/${segment(requestId)}/reveal",
            token = sessionToken,
            body = json.encodeToString(RevealBody.serializer(), RevealBody(sasNonce))
        )
    }

    override suspend fun acceptFriendRequest(
        serverUrl: String,
        sessionToken: String,
        requestId: String
    ): AcceptedFriendship {
        val response = client.request(
            serverUrl,
            "POST",
            "/api/v1/friend-requests/${segment(requestId)}/accept",
            token = sessionToken
        )
        val r = decode(serverUrl) { json.decodeFromString(AcceptedResponse.serializer(), response) }
        return AcceptedFriendship(r.friendshipId, r.peer.toPeer())
    }

    override suspend fun declineFriendRequest(serverUrl: String, sessionToken: String, requestId: String) {
        client.request(
            serverUrl,
            "POST",
            "/api/v1/friend-requests/${segment(requestId)}/decline",
            token = sessionToken
        )
    }

    override suspend fun cancelFriendRequest(serverUrl: String, sessionToken: String, requestId: String) {
        client.request(serverUrl, "DELETE", "/api/v1/friend-requests/${segment(requestId)}", token = sessionToken)
    }

    override suspend fun listFriendships(serverUrl: String, sessionToken: String): List<FriendshipSummary> {
        val response = client.request(serverUrl, "GET", "/api/v1/friendships", token = sessionToken)
        val r = decode(serverUrl) { json.decodeFromString(FriendshipsResponse.serializer(), response) }
        return r.friendships.map {
            FriendshipSummary(
                it.friendshipId,
                it.state == "active",
                it.endedReason,
                FriendshipPeer(it.peer.personId, it.peer.displayName, it.peer.fingerprint),
                it.createdAt,
                it.endedAt
            )
        }
    }

    override suspend fun getFriendship(
        serverUrl: String,
        sessionToken: String,
        friendshipId: String
    ): FriendshipDetail {
        val response = client.request(
            serverUrl,
            "GET",
            "/api/v1/friendships/${segment(friendshipId)}",
            token = sessionToken
        )
        val r = decode(serverUrl) { json.decodeFromString(FriendshipResponse.serializer(), response) }
        return FriendshipDetail(
            r.friendshipId,
            r.state == "active",
            r.peer.personId,
            r.peer.displayName,
            r.peer.devices.map {
                FriendDevice(
                    it.identityId,
                    it.x25519PublicKey,
                    it.ed25519PublicKey,
                    it.fingerprint,
                    it.endorsement?.let { e -> FriendDevice.Endorsement(e.endorserIdentityId, e.signature) },
                    it.state == "active"
                )
            }
        )
    }

    override suspend fun deleteFriendship(serverUrl: String, sessionToken: String, friendshipId: String) {
        client.request(serverUrl, "DELETE", "/api/v1/friendships/${segment(friendshipId)}", token = sessionToken)
    }

    // Grants

    override suspend fun uploadGrants(
        serverUrl: String,
        deviceToken: String,
        friendshipId: String,
        shareId: String,
        keyRevision: Int,
        senderIdentityId: String,
        grants: List<GrantUpload>
    ): List<UploadedGrant> {
        val body = json.encodeToString(
            GrantsBody.serializer(),
            GrantsBody(shareId, keyRevision, senderIdentityId, grants.map { GrantItem(it.identityId, it.grant, it.signature) })
        )
        val response = client.request(
            serverUrl,
            "POST",
            "/api/v1/friendships/${segment(friendshipId)}/grants",
            token = deviceToken,
            body = body
        )
        val r = decode(serverUrl) { json.decodeFromString(UploadedGrantsResponse.serializer(), response) }
        return r.grants.map { UploadedGrant(it.grantId, it.identityId, it.expiresAt) }
    }

    override suspend fun listShareGrants(serverUrl: String, deviceToken: String, shareId: String): List<PendingGrant> {
        val response = client.request(serverUrl, "GET", "/api/v1/shares/${segment(shareId)}/grants", token = deviceToken)
        val r = decode(serverUrl) { json.decodeFromString(PendingGrantsResponse.serializer(), response) }
        return r.grants.map {
            PendingGrant(it.grantId, it.friendshipId, it.identityId, it.keyRevision, it.createdAt, it.expiresAt)
        }
    }

    // Inbox

    override suspend fun listInbox(serverUrl: String, sessionToken: String): List<InboxItem> {
        val response = client.request(serverUrl, "GET", "/api/v1/inbox", token = sessionToken)
        val r = decode(serverUrl) { json.decodeFromString(InboxResponse.serializer(), response) }
        return r.items.map {
            InboxItem(
                it.grantId,
                it.friendshipId,
                it.shareId,
                it.keyRevision,
                it.grant,
                it.senderIdentityId,
                it.senderSignature,
                it.createdAt,
                it.expiresAt
            )
        }
    }

    override suspend fun redeemGrant(
        serverUrl: String,
        sessionToken: String,
        grantId: String,
        displayName: String?
    ): GrantRedemption {
        val response = client.request(
            serverUrl,
            "POST",
            "/api/v1/inbox/${segment(grantId)}/redeem",
            token = sessionToken,
            body = json.encodeToString(RequestBody.serializer(), RequestBody(displayName))
        )
        val r = decode(serverUrl) { json.decodeFromString(GrantRedeemedResponse.serializer(), response) }
        return GrantRedemption(r.shareId, r.readerId, r.readerToken, r.keyRevision, r.status)
    }

    override suspend fun discardGrant(serverUrl: String, sessionToken: String, grantId: String) {
        client.request(serverUrl, "DELETE", "/api/v1/inbox/${segment(grantId)}", token = sessionToken)
    }

    // Write requests

    override suspend fun allowWrite(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String) {
        client.request(serverUrl, "PUT", writePermissionPath(shareId, friendshipId), token = deviceToken)
    }

    override suspend fun forbidWrite(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String) {
        client.request(serverUrl, "DELETE", writePermissionPath(shareId, friendshipId), token = deviceToken)
    }

    private fun writePermissionPath(shareId: String, friendshipId: String) =
        "/api/v1/shares/${segment(shareId)}/friends/${segment(friendshipId)}/write"

    override suspend fun submitWriteRequest(
        serverUrl: String,
        sessionToken: String,
        shareId: String,
        request: WriteRequestUpload
    ): SentWriteRequest {
        val body = WriteRequestBody(request.requestId, request.keyRevision, request.payload, request.signature)
        val response = client.request(
            serverUrl,
            "POST",
            "/api/v1/shares/${segment(shareId)}/write-requests",
            token = sessionToken,
            body = json.encodeToString(WriteRequestBody.serializer(), body)
        )
        return decode(serverUrl) { json.decodeFromString(SentWriteRequestBody.serializer(), response) }.toRequest()
    }

    override suspend fun listSentWriteRequests(
        serverUrl: String,
        sessionToken: String,
        shareId: String
    ): List<SentWriteRequest> {
        val response = client.request(
            serverUrl,
            "GET",
            "/api/v1/shares/${segment(shareId)}/write-requests",
            token = sessionToken
        )
        val r = decode(serverUrl) { json.decodeFromString(SentWriteRequestsResponse.serializer(), response) }
        return r.writeRequests.map { it.toRequest() }
    }

    override suspend fun listPendingWriteRequests(serverUrl: String, deviceToken: String): List<PendingWriteRequest> {
        val response = client.request(serverUrl, "GET", "/api/v1/write-requests?state=pending", token = deviceToken)
        val r = decode(serverUrl) { json.decodeFromString(PendingWriteRequestsResponse.serializer(), response) }
        return r.writeRequests.map {
            PendingWriteRequest(
                it.writeRequestId,
                it.requestId,
                it.shareId,
                it.friendshipId,
                it.senderIdentityId,
                it.keyRevision,
                it.payload,
                it.signature,
                it.createdAt
            )
        }
    }

    override suspend fun acknowledgeWriteRequest(
        serverUrl: String,
        deviceToken: String,
        writeRequestId: String,
        ack: WriteAckUpload
    ) {
        val body = WriteAckRequestBody(ack.signerIdentityId, ack.keyRevision, ack.payload, ack.signature)
        client.request(
            serverUrl,
            "POST",
            "/api/v1/write-requests/${segment(writeRequestId)}/ack",
            token = deviceToken,
            body = json.encodeToString(WriteAckRequestBody.serializer(), body)
        )
    }

    private fun SentWriteRequestBody.toRequest() = SentWriteRequest(
        writeRequestId,
        requestId,
        shareId,
        keyRevision,
        payload,
        signature,
        createdAt,
        ack?.let { SealedWriteAck(it.keyRevision, it.signerIdentityId, it.payload, it.signature, it.ackedAt) }
    )

    /** A path segment: codes and ids are base64url or UUIDs, anything else would change the path. */
    private fun segment(value: String): String {
        if (!SEGMENT.matches(value)) throw SharingApiException(null, "Invalid id", null, Kind.INVALID_URL)
        return value
    }

    private fun SasBody.toValues() = SasValues(commitment, requesterNonce, issuerNonce)

    private fun PeerBody.toPeer() = FriendPeer(identityId, x25519PublicKey, ed25519PublicKey, fingerprint, displayName)

    private inline fun <T> decode(serverUrl: String, block: () -> T): T = try {
        block()
    } catch (e: IllegalArgumentException) {
        throw SharingApiException(null, "Unexpected response from $serverUrl", e, Kind.INVALID_RESPONSE)
    }

    @Serializable
    private data class RegisterBody(
        val x25519PublicKey: String,
        val ed25519PublicKey: String,
        val signature: String,
        val name: String? = null,
        val deviceToken: String? = null
    )

    @Serializable
    private data class RegisteredBody(
        val identityId: String,
        val personId: String,
        val fingerprint: String,
        val ownerId: String? = null
    )

    @Serializable
    private data class ChallengeBody(val identityId: String)

    @Serializable
    private data class ChallengeResponse(val challengeId: String, val nonce: String, val expiresAt: String)

    @Serializable
    private data class SessionBody(val identityId: String, val challengeId: String, val signature: String)

    @Serializable
    private data class SessionResponse(val sessionToken: String, val expiresAt: String)

    @Serializable
    private data class OwnerBody(val deviceToken: String)

    @Serializable
    private data class OwnerResponse(val ownerId: String)

    @Serializable
    private data class CodeBody(
        val displayName: String? = null,
        val ttlHours: Int? = null,
        val sasCommitment: String? = null
    )

    @Serializable
    private data class CodeResponse(
        val codeId: String,
        val code: String,
        val url: String,
        val fingerprint: String,
        val expiresAt: String,
        val sasCommitment: String? = null
    )

    @Serializable
    private data class FriendRequestBody(val displayName: String? = null, val sasNonce: String? = null)

    @Serializable
    private data class RevealBody(val sasNonce: String)

    @Serializable
    private data class SasBody(
        val commitment: String,
        val requesterNonce: String? = null,
        val issuerNonce: String? = null
    )

    @Serializable
    private data class PeerBody(
        val identityId: String,
        val x25519PublicKey: String,
        val ed25519PublicKey: String,
        val fingerprint: String = "",
        val displayName: String? = null
    )

    @Serializable
    private data class ResolvedResponse(val issuer: PeerBody, val expiresAt: String, val sasCommitment: String? = null)

    @Serializable
    private data class RequestBody(val displayName: String? = null)

    @Serializable
    private data class SentResponse(
        val requestId: String,
        val state: String,
        val issuer: PeerBody,
        val expiresAt: String,
        val sas: SasBody? = null
    )

    @Serializable
    private data class RequestItem(
        val requestId: String,
        val direction: String,
        val state: String,
        val peer: PeerBody,
        val createdAt: String,
        val expiresAt: String,
        val sas: SasBody? = null
    )

    @Serializable
    private data class RequestsResponse(val requests: List<RequestItem>)

    @Serializable
    private data class AcceptedResponse(val friendshipId: String, val peer: PeerBody)

    @Serializable
    private data class FriendshipPeerBody(
        val personId: String,
        val displayName: String? = null,
        val fingerprint: String = ""
    )

    @Serializable
    private data class FriendshipItem(
        val friendshipId: String,
        val state: String,
        val endedReason: String? = null,
        val peer: FriendshipPeerBody,
        val createdAt: String,
        val endedAt: String? = null
    )

    @Serializable
    private data class FriendshipsResponse(val friendships: List<FriendshipItem>)

    @Serializable
    private data class EndorsementBody(val endorserIdentityId: String, val signature: String)

    @Serializable
    private data class DeviceBody(
        val identityId: String,
        val x25519PublicKey: String,
        val ed25519PublicKey: String,
        val fingerprint: String = "",
        val endorsement: EndorsementBody? = null,
        val state: String = "active"
    )

    @Serializable
    private data class FriendshipDevicesPeer(
        val personId: String,
        val displayName: String? = null,
        val devices: List<DeviceBody> = emptyList()
    )

    @Serializable
    private data class FriendshipResponse(
        val friendshipId: String,
        val state: String,
        val peer: FriendshipDevicesPeer
    )

    @Serializable
    private data class GrantItem(val identityId: String, val grant: String, val signature: String)

    @Serializable
    private data class GrantsBody(
        val shareId: String,
        val keyRevision: Int,
        val senderIdentityId: String,
        val grants: List<GrantItem>
    )

    @Serializable
    private data class UploadedGrantBody(val grantId: String, val identityId: String, val expiresAt: String)

    @Serializable
    private data class UploadedGrantsResponse(val grants: List<UploadedGrantBody>)

    @Serializable
    private data class PendingGrantBody(
        val grantId: String,
        val friendshipId: String,
        val identityId: String,
        val keyRevision: Int,
        val createdAt: String,
        val expiresAt: String
    )

    @Serializable
    private data class PendingGrantsResponse(val grants: List<PendingGrantBody>)

    @Serializable
    private data class InboxItemBody(
        val grantId: String,
        val friendshipId: String,
        val shareId: String,
        val keyRevision: Int,
        val grant: String,
        val senderIdentityId: String,
        val senderSignature: String,
        val createdAt: String,
        val expiresAt: String
    )

    @Serializable
    private data class InboxResponse(val items: List<InboxItemBody>)

    @Serializable
    private data class GrantRedeemedResponse(
        val shareId: String,
        val readerId: String,
        val readerToken: String,
        val keyRevision: Int = 1,
        val status: String = "active"
    )

    @Serializable
    private data class WriteRequestBody(
        val requestId: String,
        val keyRevision: Int,
        val payload: String,
        val signature: String
    )

    @Serializable
    private data class SealedWriteAckBody(
        val keyRevision: Int,
        val signerIdentityId: String,
        val payload: String,
        val signature: String,
        val ackedAt: String
    )

    @Serializable
    private data class SentWriteRequestBody(
        val writeRequestId: String,
        val requestId: String,
        val shareId: String,
        val keyRevision: Int,
        val payload: String,
        val signature: String,
        val createdAt: String,
        val ack: SealedWriteAckBody? = null
    )

    @Serializable
    private data class SentWriteRequestsResponse(val writeRequests: List<SentWriteRequestBody>)

    @Serializable
    private data class PendingWriteRequestBody(
        val writeRequestId: String,
        val requestId: String,
        val shareId: String,
        val friendshipId: String,
        val senderIdentityId: String,
        val keyRevision: Int,
        val payload: String,
        val signature: String,
        val createdAt: String
    )

    @Serializable
    private data class PendingWriteRequestsResponse(val writeRequests: List<PendingWriteRequestBody>)

    @Serializable
    private data class WriteAckRequestBody(
        val signerIdentityId: String,
        val keyRevision: Int,
        val payload: String,
        val signature: String
    )

    private companion object {
        val SEGMENT = Regex("^[A-Za-z0-9_-]{1,128}$")
    }
}
