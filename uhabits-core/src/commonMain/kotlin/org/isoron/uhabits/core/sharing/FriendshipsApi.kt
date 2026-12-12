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

/**
 * The public keys of a person's device as habits-server relays them (never
 * trust [fingerprint]: compute it with [FriendCrypto.fingerprintOfEncoded]).
 */
data class FriendPeer(
    val identityId: String,
    val x25519PublicKey: String,
    val ed25519PublicKey: String,
    val fingerprint: String,
    val displayName: String?
)

/** A friend code just created: [url] is form A of the friends link without fragment. */
data class FriendCode(
    val codeId: String,
    val code: String,
    val url: String,
    val fingerprint: String,
    val expiresAt: String,
    /** The commitment the server stored; null if it does not know the emoji check. */
    val sasCommitment: String? = null
)

/** The values of the emoji check of a request, stored by the server unchanged (section 9.7). */
data class SasValues(val commitment: String, val requesterNonce: String?, val issuerNonce: String?)

/** What resolving a friend code reveals: the issuer's keys. Nothing changes on the server. */
data class ResolvedFriendCode(val issuer: FriendPeer, val expiresAt: String, val sasCommitment: String? = null)

/** A friend request just sent. */
data class SentFriendRequest(
    val requestId: String,
    val state: String,
    val issuer: FriendPeer,
    val expiresAt: String,
    val sas: SasValues? = null
)

/** A request in the lists of [FriendshipsApi.listFriendRequests]; [peer] is the other person. */
data class FriendRequest(
    val requestId: String,
    val direction: Direction,
    val state: State,
    val peer: FriendPeer,
    val createdAt: String,
    val expiresAt: String,
    val sas: SasValues? = null
) {
    enum class Direction(val value: String) {
        INCOMING("incoming"),
        OUTGOING("outgoing");

        companion object {
            fun of(value: String): Direction? = entries.firstOrNull { it.value == value }
        }
    }

    enum class State(val value: String) {
        PENDING("pending"),
        ACCEPTED("accepted"),
        DECLINED("declined"),
        CANCELLED("cancelled"),
        EXPIRED("expired");

        companion object {
            fun of(value: String): State = entries.firstOrNull { it.value == value } ?: EXPIRED
        }
    }
}

/** The result of accepting a request: the new friendship and the requester. */
data class AcceptedFriendship(val friendshipId: String, val peer: FriendPeer)

/** The peer of a friendship as listed: the fingerprint is that of the peer's root identity. */
data class FriendshipPeer(val personId: String, val displayName: String?, val fingerprint: String)

data class FriendshipSummary(
    val friendshipId: String,
    val active: Boolean,
    /** `removed` or `identity_expired` for an ended friendship. */
    val endedReason: String?,
    val peer: FriendshipPeer,
    val createdAt: String,
    val endedAt: String?
)

/** A device of the peer person. The first device with no [endorsement] is the root. */
data class FriendDevice(
    val identityId: String,
    val x25519PublicKey: String,
    val ed25519PublicKey: String,
    val fingerprint: String,
    val endorsement: Endorsement?,
    val active: Boolean
) {
    /** Signed by [endorserIdentityId] over [FriendCrypto.endorsementMessage]. */
    data class Endorsement(val endorserIdentityId: String, val signature: String)
}

data class FriendshipDetail(
    val friendshipId: String,
    val active: Boolean,
    val personId: String,
    val displayName: String?,
    val devices: List<FriendDevice>
) {
    /** The root device, whose keys friends pin. */
    val root: FriendDevice? get() = devices.firstOrNull { it.endorsement == null }
}

/**
 * Friend codes, requests and friendships of habits-server (API v1, sections 5
 * and 9.3 of `docs/link-less-sharing.md`). Every call with a [sessionToken]
 * needs an identity session, see [IdentityService.withSession].
 *
 * @throws SharingApiException on any failure; [SharingApiException.friendsError] has the server's code.
 */
interface FriendshipsApi {
    /** Creates a single-use friend code. [ttlHours] null means the server's default. */
    suspend fun createFriendCode(
        serverUrl: String,
        sessionToken: String,
        displayName: String?,
        ttlHours: Int?,
        sasCommitment: String? = null
    ): FriendCode

    /** Resolves a code without using it. No session needed. */
    suspend fun resolveFriendCode(serverUrl: String, code: String): ResolvedFriendCode

    /** Asks the issuer of [code] to become friends; consumes the code. */
    suspend fun sendFriendRequest(
        serverUrl: String,
        sessionToken: String,
        code: String,
        displayName: String?,
        sasNonce: String? = null
    ): SentFriendRequest

    suspend fun listFriendRequests(serverUrl: String, sessionToken: String): List<FriendRequest>

    /** Reveals the value behind the commitment of the caller's code to the sender of [requestId]. */
    suspend fun revealFriendRequest(serverUrl: String, sessionToken: String, requestId: String, sasNonce: String)

    suspend fun acceptFriendRequest(serverUrl: String, sessionToken: String, requestId: String): AcceptedFriendship

    suspend fun declineFriendRequest(serverUrl: String, sessionToken: String, requestId: String)

    /** Withdraws a request the caller sent. */
    suspend fun cancelFriendRequest(serverUrl: String, sessionToken: String, requestId: String)

    suspend fun listFriendships(serverUrl: String, sessionToken: String): List<FriendshipSummary>

    suspend fun getFriendship(serverUrl: String, sessionToken: String, friendshipId: String): FriendshipDetail

    /** Ends the friendship; the server also revokes everything shared between the two. */
    suspend fun deleteFriendship(serverUrl: String, sessionToken: String, friendshipId: String)
}
