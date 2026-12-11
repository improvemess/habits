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
    private data class Request(val method: String, val path: String, val auth: String?, val body: String)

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
                    exchange.requestBody.readBytes().decodeToString()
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
    fun testDiscoveryReportsFriendsFeature() = runTest {
        response = """{"apiVersions":["v1"],"version":"2.0.0","features":["friends-v1"]}"""
        assertTrue(api.discover(url).supportsFriends)
        response = """{"apiVersions":["v1"],"version":"1.0.0"}"""
        assertFalse(api.discover(url).supportsFriends)
    }
}
