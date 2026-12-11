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

/** An identity as the server returns it after registration. */
data class RegisteredIdentity(
    val identityId: String,
    val personId: String,
    val fingerprint: String,
    val ownerId: String?
)

/** A single-use challenge to sign for a session, see section 3.5 of the spec. */
data class IdentityChallenge(val challengeId: String, val nonce: String, val expiresAt: String)

/** A bearer token for identity endpoints (`it_...`), valid for a few minutes. */
data class IdentitySession(val sessionToken: String, val expiresAt: String)

/**
 * The identity calls of habits-server for link-less sharing (API v1,
 * `docs/link-less-sharing.md`). Implemented per platform. More calls (friends,
 * grants, inbox) are added where the features that need them are.
 *
 * @throws SharingApiException on any failure; [SharingApiException.friendsError] has the server's code.
 */
interface FriendsApi {
    /** Reads the discovery document, to find out whether the server supports friends. */
    suspend fun discover(serverUrl: String): ServerInfo

    /**
     * Registers a device identity. [signature] is the registration proof, see
     * [FriendCrypto.registrationMessage]. A [deviceToken] binds the identity to
     * the owner of that token, so that it can share.
     */
    suspend fun registerIdentity(
        serverUrl: String,
        x25519PublicKey: String,
        ed25519PublicKey: String,
        signature: String,
        name: String?,
        deviceToken: String?
    ): RegisteredIdentity

    suspend fun createChallenge(serverUrl: String, identityId: String): IdentityChallenge

    /** Verifies [signature] of the challenge (see [FriendCrypto.authMessage]) and returns a session. */
    suspend fun createSession(
        serverUrl: String,
        identityId: String,
        challengeId: String,
        signature: String
    ): IdentitySession

    /** Binds the person of the session to the owner of [deviceToken]; returns the owner id. */
    suspend fun bindOwner(serverUrl: String, sessionToken: String, deviceToken: String): String
}
