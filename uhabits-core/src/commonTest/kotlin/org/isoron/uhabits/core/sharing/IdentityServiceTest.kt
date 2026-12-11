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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class InMemoryIdentityKeyStorage : IdentityKeyStorage {
    var keys: IdentityKeys? = null
    var stores = 0

    override fun load(): IdentityKeys? = keys

    override fun store(keys: IdentityKeys) {
        this.keys = keys
        stores++
    }

    override fun clear() {
        keys = null
    }
}

class InMemoryIdentityRegistrations : IdentityRegistrations {
    val map = mutableMapOf<String, IdentityRegistration>()

    override fun get(serverUrl: String) = map[serverUrl]

    override fun put(serverUrl: String, registration: IdentityRegistration) {
        map[serverUrl] = registration
    }

    override fun remove(serverUrl: String) {
        map.remove(serverUrl)
    }

    override fun clear() {
        map.clear()
    }
}

class FakeFriendsApi : FriendsApi {
    data class Registration(
        val server: String,
        val x25519: String,
        val ed25519: String,
        val signature: String,
        val name: String?,
        val deviceToken: String?
    )

    val registrations = mutableListOf<Registration>()
    val challenges = mutableListOf<String>()
    val sessionRequests = mutableListOf<List<String>>()
    val boundOwners = mutableListOf<Pair<String, String>>()
    var features = listOf(ServerInfo.FEATURE_FRIENDS)
    var fingerprintOverride: String? = null
    var failChallenge: SharingApiException? = null
    var sessionCounter = 0

    override suspend fun discover(serverUrl: String) = ServerInfo(listOf("v1"), "1.0.0", features)

    override suspend fun registerIdentity(
        serverUrl: String,
        x25519PublicKey: String,
        ed25519PublicKey: String,
        signature: String,
        name: String?,
        deviceToken: String?
    ): RegisteredIdentity {
        registrations.add(Registration(serverUrl, x25519PublicKey, ed25519PublicKey, signature, name, deviceToken))
        val fingerprint = fingerprintOverride ?: FriendCrypto.fingerprintOfEncoded(x25519PublicKey, ed25519PublicKey)!!
        return RegisteredIdentity(IDENTITY_ID, IDENTITY_ID, fingerprint, null)
    }

    override suspend fun createChallenge(serverUrl: String, identityId: String): IdentityChallenge {
        failChallenge?.let { throw it }
        challenges.add(identityId)
        return IdentityChallenge("challenge-${challenges.size}", "nonce-${challenges.size}", "2026-12-01T10:02:00.000Z")
    }

    override suspend fun createSession(
        serverUrl: String,
        identityId: String,
        challengeId: String,
        signature: String
    ): IdentitySession {
        sessionRequests.add(listOf(serverUrl, identityId, challengeId, signature))
        return IdentitySession("it_${++sessionCounter}", "2026-12-01T10:15:00.000Z")
    }

    override suspend fun bindOwner(serverUrl: String, sessionToken: String, deviceToken: String): String {
        boundOwners.add(sessionToken to deviceToken)
        return "owner-1"
    }

    companion object {
        const val IDENTITY_ID = "c2a7e5d4-1b3f-4e6a-8d9c-0f1e2d3c4b5a"
    }
}

class IdentityServiceTest {
    private val storage = InMemoryIdentityKeyStorage()
    private val registrations = InMemoryIdentityRegistrations()
    private val api = FakeFriendsApi()
    private var now = 1_000_000L
    private val service = IdentityService(storage, registrations, api) { now }
    private val server = "https://habits.example.com/habits"

    @Test
    fun testKeysAreGeneratedOnceAndStored() {
        val first = service.identityKeys()
        assertSame(first, storage.keys)
        assertEquals(1, storage.stores)
        assertEquals(first.fingerprint, service.fingerprint())
        assertEquals(60, first.fingerprint.length)
        assertEquals(1, storage.stores)
    }

    @Test
    fun testNewKeysForgetRegistrationsOfLostKeys() = runTest {
        service.ensureRegistered(server)
        storage.keys = null
        val fresh = service.identityKeys()
        assertNull(service.registration(server))
        assertEquals(fresh.fingerprint, service.fingerprint())
    }

    @Test
    fun testDeleteIdentityRemovesKeysAndRegistrations() = runTest {
        service.ensureRegistered(server)
        val before = service.fingerprint()
        service.deleteIdentity()
        assertNull(storage.keys)
        assertNull(service.registration(server))
        assertNotEquals(before, service.fingerprint())
    }

    @Test
    fun testGeneratedKeysAreDifferentEachTime() {
        assertNotEquals(IdentityKeys.generate().fingerprint, IdentityKeys.generate().fingerprint)
    }

    @Test
    fun testKeysSurviveExportAndImport() {
        val keys = IdentityKeys.generate()
        val restored = assertNotNull(IdentityKeys.importPrivateKeys(keys.exportPrivateKeys()))
        assertEquals(keys.fingerprint, restored.fingerprint)
        assertNull(IdentityKeys.importPrivateKeys(ByteArray(10)))
    }

    @Test
    fun testToStringDoesNotLeakPrivateKeys() {
        val keys = IdentityKeys.generate()
        val text = keys.toString()
        assertTrue(keys.fingerprint in text)
        for (key in listOf(keys.exportPrivateKeys().copyOfRange(0, 32), keys.exportPrivateKeys().copyOfRange(32, 64))) {
            assertTrue(FriendCrypto.encode(key) !in text)
        }
    }

    @Test
    fun testRegistrationSendsValidProofAndStoresIdentity() = runTest {
        val registration = service.ensureRegistered("HTTPS://Habits.Example.com:443/habits/", "Pixel 8", "dt_abc")
        assertEquals(FakeFriendsApi.IDENTITY_ID, registration.identityId)
        val sent = api.registrations.single()
        assertEquals(server, sent.server)
        assertEquals("Pixel 8", sent.name)
        assertEquals("dt_abc", sent.deviceToken)
        val keys = service.identityKeys()
        assertEquals(keys.x25519PublicKeyEncoded, sent.x25519)
        val message = FriendCrypto.registrationMessage(server, sent.x25519, sent.ed25519)
        assertTrue(FriendCrypto.verify(sent.ed25519, message, sent.signature))
        assertEquals(registration, service.registration(server))
        assertEquals(registration, registrations.map[server])
    }

    @Test
    fun testRegistersOnlyOncePerServer() = runTest {
        service.ensureRegistered(server)
        service.ensureRegistered(server)
        assertEquals(1, api.registrations.size)
        service.ensureRegistered("https://other.example.org")
        assertEquals(2, api.registrations.size)
        assertEquals(1, storage.stores)
    }

    @Test
    fun testBlankDeviceNameIsNotSent() = runTest {
        service.ensureRegistered(server, "   ")
        assertNull(api.registrations.single().name)
    }

    @Test
    fun testFingerprintFromServerIsNeverTrusted() = runTest {
        api.fingerprintOverride = "1".repeat(60)
        val error = assertFailsWith<FriendsException> { service.ensureRegistered(server) }
        assertEquals(FriendsError.INVALID_PUBLIC_KEY, error.error)
        assertNull(service.registration(server))
    }

    @Test
    fun testSessionSignsTheChallengeBoundToServerAndIdentity() = runTest {
        val token = service.withSession(server) { it }
        assertEquals("it_1", token)
        val request = api.sessionRequests.single()
        val message = FriendCrypto.authMessage(server, FakeFriendsApi.IDENTITY_ID, "challenge-1", "nonce-1")
        assertTrue(FriendCrypto.verify(service.identityKeys().ed25519PublicKeyEncoded, message, request[3]))
        val otherServer = FriendCrypto.authMessage("https://other.example.org", FakeFriendsApi.IDENTITY_ID, "challenge-1", "nonce-1")
        assertTrue(!FriendCrypto.verify(service.identityKeys().ed25519PublicKeyEncoded, otherServer, request[3]))
    }

    @Test
    fun testSessionIsReusedUntilItExpires() = runTest {
        assertEquals("it_1", service.withSession(server) { it })
        now += 5 * 60 * 1000
        assertEquals("it_1", service.withSession(server) { it })
        now += 6 * 60 * 1000
        assertEquals("it_2", service.withSession(server) { it })
    }

    @Test
    fun testExpiredSessionIsRenewedOnce() = runTest {
        var calls = 0
        val result = service.withSession(server) { token ->
            calls++
            if (calls == 1) {
                throw SharingApiException(401, "expired", code = FriendsError.SESSION_EXPIRED.code)
            }
            token
        }
        assertEquals(2, calls)
        assertEquals("it_2", result)
    }

    @Test
    fun testOtherErrorsAreNotRetried() = runTest {
        var calls = 0
        assertFailsWith<SharingApiException> {
            service.withSession(server) {
                calls++
                throw SharingApiException(403, "forbidden")
            }
        }
        assertEquals(1, calls)
    }

    @Test
    fun testUnknownIdentityOnServerForgetsRegistration() = runTest {
        service.ensureRegistered(server)
        api.failChallenge = SharingApiException(404, "gone", code = FriendsError.IDENTITY_NOT_FOUND.code)
        val error = assertFailsWith<SharingApiException> { service.withSession(server) { it } }
        assertEquals(FriendsError.IDENTITY_NOT_FOUND, error.friendsError)
        assertNull(service.registration(server))
    }

    @Test
    fun testBindOwnerUsesSession() = runTest {
        assertEquals("owner-1", service.bindOwner(server, "dt_xyz"))
        assertEquals(listOf("it_1" to "dt_xyz"), api.boundOwners)
    }

    @Test
    fun testFriendsErrorCodes() {
        assertEquals(FriendsError.KEY_ROTATED, FriendsError.of("key_rotated"))
        assertNull(FriendsError.of("something_new"))
        assertNull(FriendsError.of(null))
        assertEquals(FriendsError.entries.size, FriendsError.entries.map { it.code }.toSet().size)
        assertEquals(FriendsError.ACCESS_REVOKED, SharingApiException(401, "x", code = "access_revoked").friendsError)
        assertNull(SharingApiException(401, "x").friendsError)
    }
}
