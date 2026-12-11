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
 * [FriendsApi] over HTTP(S), for the JVM and Android. Talks to the identity
 * endpoints of habits-server API v1 (see its `/docs`).
 */
class HttpFriendsApi(
    connectTimeoutMillis: Int = 15_000,
    readTimeoutMillis: Int = 30_000
) : FriendsApi {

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
}
