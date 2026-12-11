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
 * The identity of this device on habits-servers, for link-less sharing:
 * generates the key pairs once, registers them on a server and signs in with a
 * challenge signature (no password). The private keys stay in
 * [IdentityKeyStorage].
 *
 * @param now epoch millis, for the lifetime of cached sessions.
 */
class IdentityService(
    private val keys: IdentityKeyStorage,
    private val registrations: IdentityRegistrations,
    private val api: FriendsApi,
    private val now: () -> Long
) {
    private data class CachedSession(val token: String, val validUntil: Long)

    private val sessions = mutableMapOf<String, CachedSession>()

    /**
     * The keys of this device, generated on first use. New keys belong to a new
     * identity, so registrations of lost keys are forgotten with them.
     */
    fun identityKeys(): IdentityKeys = keys.load() ?: IdentityKeys.generate().also {
        registrations.clear()
        sessions.clear()
        keys.store(it)
    }

    /** The fingerprint of this device's identity, to show to a friend. */
    fun fingerprint(): String = identityKeys().fingerprint

    /** The identity on [serverUrl] if this device registered one there. */
    fun registration(serverUrl: String): IdentityRegistration? = registrations.get(canonical(serverUrl))

    /**
     * Registers this device on [serverUrl] unless it is registered already.
     * [deviceName] is a label only the person's own devices see; [deviceToken]
     * binds the identity to the owner of that token (needed to share).
     *
     * @throws SharingApiException if the server refuses.
     * @throws FriendsException with [FriendsError.INVALID_PUBLIC_KEY] if the
     *   fingerprint the server computed differs from ours.
     */
    suspend fun ensureRegistered(
        serverUrl: String,
        deviceName: String? = null,
        deviceToken: String? = null
    ): IdentityRegistration {
        val server = canonical(serverUrl)
        registrations.get(server)?.let { return it }
        val identity = identityKeys()
        val proof = identity.sign(
            FriendCrypto.registrationMessage(server, identity.x25519PublicKeyEncoded, identity.ed25519PublicKeyEncoded)
        )
        val registered = api.registerIdentity(
            server,
            identity.x25519PublicKeyEncoded,
            identity.ed25519PublicKeyEncoded,
            proof,
            deviceName?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() },
            deviceToken
        )
        // The client never trusts the server's fingerprint, it recomputes it.
        if (registered.fingerprint != identity.fingerprint) throw FriendsException(FriendsError.INVALID_PUBLIC_KEY)
        val registration = IdentityRegistration(registered.identityId, registered.personId)
        registrations.put(server, registration)
        return registration
    }

    /**
     * Runs [block] with an identity session for [serverUrl], registering and
     * signing in first if needed, and once more with a new session if the
     * server says the session expired.
     */
    suspend fun <T> withSession(serverUrl: String, block: suspend (sessionToken: String) -> T): T {
        val server = canonical(serverUrl)
        val token = cachedSession(server) ?: login(server)
        return try {
            block(token)
        } catch (e: SharingApiException) {
            if (e.status != 401 || e.friendsError != FriendsError.SESSION_EXPIRED) throw e
            sessions.remove(server)
            block(login(server))
        }
    }

    /** Binds this device's person on [serverUrl] to the owner of [deviceToken] and returns the owner id. */
    suspend fun bindOwner(serverUrl: String, deviceToken: String): String =
        withSession(serverUrl) { api.bindOwner(canonical(serverUrl), it, deviceToken) }

    /**
     * Deletes the identity of this device: keys and registrations. The servers
     * keep the public keys until the identity expires from lack of use; friends
     * see it end. A later use creates a new identity.
     */
    fun deleteIdentity() {
        keys.clear()
        registrations.clear()
        sessions.clear()
    }

    /** Forgets cached sessions, e.g. after a failed sign-in. */
    fun forgetSessions() {
        sessions.clear()
    }

    private fun cachedSession(server: String): String? =
        sessions[server]?.takeIf { it.validUntil > now() }?.token

    private suspend fun login(server: String): String {
        val registration = ensureRegistered(server)
        val identity = identityKeys()
        val challenge = try {
            api.createChallenge(server, registration.identityId)
        } catch (e: SharingApiException) {
            // The server forgot the identity: register again next time.
            if (e.friendsError == FriendsError.IDENTITY_NOT_FOUND) registrations.remove(server)
            throw e
        }
        val signature = identity.sign(
            FriendCrypto.authMessage(server, registration.identityId, challenge.challengeId, challenge.nonce)
        )
        val session = api.createSession(server, registration.identityId, challenge.challengeId, signature)
        sessions[server] = CachedSession(session.sessionToken, now() + SESSION_SAFE_MILLIS)
        return session.sessionToken
    }

    private fun canonical(serverUrl: String): String =
        FriendCrypto.canonicalServerUrl(serverUrl) ?: throw IllegalArgumentException("Invalid server URL")

    private companion object {
        const val MAX_NAME = 40

        /** Sessions last 15 minutes by default; use one for 10 at most to stay clear of the limit. */
        const val SESSION_SAFE_MILLIS = 10 * 60 * 1000L
    }
}
