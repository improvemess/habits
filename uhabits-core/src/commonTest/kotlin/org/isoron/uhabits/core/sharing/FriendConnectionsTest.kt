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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InMemoryFriendPinStore : FriendPinStore {
    val map = LinkedHashMap<Pair<String, String>, FriendPin>()
    override var ownDisplayName: String? = null

    override fun all() = map.values.toList()

    override fun find(serverUrl: String, personId: String) = map[serverUrl to personId]

    override fun put(pin: FriendPin) {
        map[pin.serverUrl to pin.personId] = pin
    }

    override fun remove(serverUrl: String, personId: String) {
        map.remove(serverUrl to personId)
    }

    override fun clear() {
        map.clear()
        ownDisplayName = null
    }
}

/** A friend as the server shows it: keys of a freshly generated identity. */
class TestPerson(val id: String, val name: String?) {
    val keys = IdentityKeys.generate()
    val fingerprint get() = keys.fingerprint
    fun peer() = FriendPeer(id, keys.x25519PublicKeyEncoded, keys.ed25519PublicKeyEncoded, fingerprint, name)
}

class InMemorySasStore : SasStore {
    val issued = LinkedHashMap<String, SasIssuerRecord>()
    val requested = LinkedHashMap<Pair<String, String>, SasRequesterRecord>()
    private val offered = mutableSetOf<String>()
    private val mismatches = mutableMapOf<String, Int>()
    var failWrites = false

    override fun issuers() = issued.values.toList()

    override fun putIssuer(record: SasIssuerRecord) {
        issued[record.commitment] = record
    }

    override fun removeIssuer(commitment: String) {
        issued.remove(commitment)
    }

    override fun lockOnce(commitment: String, requesterFingerprint: String, requesterNonce: String): SasIssuerRecord? {
        val record = issued[commitment] ?: return null
        if (record.lockedFingerprint != null) return record
        check(!failWrites) { "disk full" }
        return record.copy(lockedFingerprint = requesterFingerprint, lockedNonce = requesterNonce).also { putIssuer(it) }
    }

    override fun requester(serverUrl: String, issuerFingerprint: String) = requested[serverUrl to issuerFingerprint]

    override fun putRequester(record: SasRequesterRecord) {
        requested[record.serverUrl to record.issuerFingerprint] = record
    }

    override fun removeRequester(serverUrl: String, issuerFingerprint: String) {
        requested.remove(serverUrl to issuerFingerprint)
    }

    override fun hasOffered(serverUrl: String) = serverUrl in offered

    override fun setOffered(serverUrl: String) {
        offered.add(serverUrl)
    }

    override fun mismatches(fingerprint: String) = mismatches[fingerprint] ?: 0

    override fun addMismatch(fingerprint: String) {
        mismatches[fingerprint] = mismatches(fingerprint) + 1
    }

    override fun clear() {
        issued.clear()
        requested.clear()
        offered.clear()
        mismatches.clear()
    }
}

class FakeFriendshipsApi : FriendshipsApi {
    /** Whether the server knows the fields of the emoji check. */
    var keepsSas = true

    /** The commitment of the code [resolveFriendCode] finds. */
    var codeCommitment: String? = null

    /** What the last request sent. */
    var sentNonce: String? = null
    var createdCommitment: String? = null
    var echo: ((SasValues) -> SasValues?) = { it }
    val revealed = mutableListOf<String>()
    var issuer: FriendPeer? = null
    var swapIssuerOnRequest: FriendPeer? = null
    var requests = mutableListOf<FriendRequest>()
    var friendships = mutableListOf<FriendshipSummary>()
    var details = mutableMapOf<String, FriendshipDetail>()
    var failList: SharingApiException? = null
    val calls = mutableListOf<String>()
    var sentName: String? = null

    override suspend fun createFriendCode(
        serverUrl: String,
        sessionToken: String,
        displayName: String?,
        ttlHours: Int?,
        sasCommitment: String?
    ): FriendCode {
        calls.add("createCode:$displayName:$ttlHours")
        createdCommitment = sasCommitment
        val stored = sasCommitment.takeIf { keepsSas }
        return FriendCode("cid", CODE, "$serverUrl/friend/$CODE", "ignored", "2026-12-02T10:00:00.000Z", stored)
    }

    override suspend fun resolveFriendCode(serverUrl: String, code: String): ResolvedFriendCode {
        calls.add("resolve:$code")
        return ResolvedFriendCode(issuer ?: throw SharingApiException(404, "x", code = "friend_code_not_found"), "t", codeCommitment)
    }

    override suspend fun sendFriendRequest(
        serverUrl: String,
        sessionToken: String,
        code: String,
        displayName: String?,
        sasNonce: String?
    ): SentFriendRequest {
        calls.add("send:$code")
        sentName = displayName
        sentNonce = sasNonce
        val values = codeCommitment?.let { echo(SasValues(it, sasNonce, null)) }
        return SentFriendRequest("req-1", "pending", swapIssuerOnRequest ?: issuer!!, "t", values)
    }

    override suspend fun listFriendRequests(serverUrl: String, sessionToken: String): List<FriendRequest> {
        failList?.let { throw it }
        return requests
    }

    override suspend fun revealFriendRequest(serverUrl: String, sessionToken: String, requestId: String, sasNonce: String) {
        calls.add("reveal:$requestId")
        revealed.add(sasNonce)
    }

    override suspend fun acceptFriendRequest(serverUrl: String, sessionToken: String, requestId: String): AcceptedFriendship {
        calls.add("accept:$requestId")
        val request = requests.first { it.requestId == requestId }
        return AcceptedFriendship("fs-1", request.peer)
    }

    override suspend fun declineFriendRequest(serverUrl: String, sessionToken: String, requestId: String) {
        calls.add("decline:$requestId")
    }

    override suspend fun cancelFriendRequest(serverUrl: String, sessionToken: String, requestId: String) {
        calls.add("cancel:$requestId")
    }

    override suspend fun listFriendships(serverUrl: String, sessionToken: String): List<FriendshipSummary> = friendships

    override suspend fun getFriendship(serverUrl: String, sessionToken: String, friendshipId: String): FriendshipDetail =
        details.getValue(friendshipId)

    override suspend fun deleteFriendship(serverUrl: String, sessionToken: String, friendshipId: String) {
        calls.add("delete:$friendshipId")
    }

    companion object {
        const val CODE = "Zq3v1mT0cX8yWb2nA5rK4g"
    }
}

class FriendConnectionsTest {
    private val server = "https://habits.example.com/habits"
    private val identity = IdentityService(
        InMemoryIdentityKeyStorage(),
        InMemoryIdentityRegistrations(),
        FakeFriendsApi()
    ) { 1_000_000L }
    private val api = FakeFriendshipsApi()
    private val pins = InMemoryFriendPinStore()
    private val sasStore = InMemorySasStore()
    private val removed = mutableListOf<String>()
    private val friends = FriendConnections(identity, api, pins, sasStore, { _, id -> removed.add(id) }) { 5_000L }
    private val alice = TestPerson("alice-id", "Alice")

    private fun summary(person: TestPerson, id: String = "fs-1", active: Boolean = true, fingerprint: String = person.fingerprint) =
        FriendshipSummary(
            id,
            active,
            if (active) null else "removed",
            FriendshipPeer(person.id, person.name, fingerprint),
            "t",
            null
        )

    private fun request(person: TestPerson, direction: FriendRequest.Direction, state: FriendRequest.State = FriendRequest.State.PENDING) =
        FriendRequest("req-1", direction, state, person.peer(), "t", "t")

    private suspend fun requestAlice(verified: Boolean = false): FriendPin {
        api.issuer = alice.peer()
        val candidate = friends.resolve(server, FakeFriendshipsApi.CODE, alice.fingerprint)
        return friends.sendRequest(candidate, "Bob", verified)
    }

    @Test
    fun testCreateCodeBuildsTheLinkWithOwnFingerprint() = runTest {
        friends.ownDisplayName = "  Bob  "
        val code = friends.createCode("https://Habits.Example.com:443/habits/", 48)
        assertEquals("createCode:Bob:48", api.calls.single())
        assertEquals(identity.fingerprint(), code.fingerprint)
        // The fingerprint of the link is ours, never the one the server sends.
        assertEquals(
            "$server/friend/${FakeFriendshipsApi.CODE}#fp=${identity.fingerprint()}&v=1&sas=1",
            code.link
        )
    }

    @Test
    fun testResolveComparesWithTheLink() = runTest {
        api.issuer = alice.peer()
        val candidate = friends.resolve(server, FakeFriendshipsApi.CODE, alice.fingerprint)
        assertEquals(alice.fingerprint, candidate.fingerprint)
        assertTrue(candidate.matchesLink)
        assertNull(candidate.changedFrom)
        val typed = friends.resolve(server, FakeFriendshipsApi.CODE, null)
        assertFalse(typed.matchesLink)
    }

    @Test
    fun testResolveRejectsAFingerprintOtherThanTheLinks() = runTest {
        api.issuer = alice.peer()
        val other = TestPerson("x", null).fingerprint
        val e = assertFailsWith<FriendsException> { friends.resolve(server, FakeFriendshipsApi.CODE, other) }
        assertEquals(FriendsError.FINGERPRINT_MISMATCH, e.error)
        assertTrue(pins.all().isEmpty())
    }

    @Test
    fun testResolveRejectsAServerFingerprintThatIsNotTheKeys() = runTest {
        api.issuer = alice.peer().copy(fingerprint = "1".repeat(60))
        val e = assertFailsWith<FriendsException> { friends.resolve(server, FakeFriendshipsApi.CODE, null) }
        assertEquals(FriendsError.FINGERPRINT_MISMATCH, e.error)
    }

    @Test
    fun testResolveRejectsAMalformedCode() = runTest {
        val e = assertFailsWith<FriendsException> { friends.resolve(server, "../x", null) }
        assertEquals(FriendsError.FRIEND_LINK_INVALID, e.error)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun testSendRequestPinsProvisionally() = runTest {
        val pin = requestAlice(verified = true)
        assertEquals(FriendPin.State.PROVISIONAL, pin.state)
        assertTrue(pin.verified)
        assertEquals(alice.fingerprint, pin.fingerprint)
        assertEquals(server, pin.serverUrl)
        assertEquals("Bob", api.sentName)
        assertEquals("Bob", friends.ownDisplayName)
        assertEquals(pin, pins.find(server, "alice-id"))
    }

    @Test
    fun testSendRequestWithdrawsWhenTheServerSwapsTheKeys() = runTest {
        api.issuer = alice.peer()
        api.swapIssuerOnRequest = TestPerson("alice-id", "Alice").peer()
        val candidate = friends.resolve(server, FakeFriendshipsApi.CODE, alice.fingerprint)
        val e = assertFailsWith<FriendsException> { friends.sendRequest(candidate, null, false) }
        assertEquals(FriendsError.FINGERPRINT_MISMATCH, e.error)
        assertTrue("cancel:req-1" in api.calls)
        assertTrue(pins.all().isEmpty())
    }

    @Test
    fun testAKnownFriendWithOtherKeysIsNotRequestedAgain() = runTest {
        requestAlice()
        val impostor = TestPerson("alice-id", "Alice")
        api.issuer = impostor.peer()
        val candidate = friends.resolve(server, FakeFriendshipsApi.CODE, impostor.fingerprint)
        assertEquals(alice.fingerprint, candidate.changedFrom?.fingerprint)
        val e = assertFailsWith<FriendsException> { friends.sendRequest(candidate, null, false) }
        assertEquals(FriendsError.PEER_KEY_CHANGED, e.error)
        assertEquals(alice.fingerprint, pins.find(server, "alice-id")?.fingerprint)
    }

    @Test
    fun testAcceptedRequestBecomesAFriend() = runTest {
        requestAlice()
        api.friendships.add(summary(alice))
        val overview = friends.refresh()
        val entry = overview.friends.single()
        assertEquals(FriendEntry.Status.ACTIVE, entry.status)
        assertEquals(FriendPin.State.PINNED, entry.pin.state)
        assertEquals("fs-1", entry.pin.friendshipId)
        assertEquals(FriendPin.State.PINNED, pins.find(server, "alice-id")?.state)
    }

    @Test
    fun testPendingRequestStaysWaiting() = runTest {
        requestAlice()
        api.requests.add(request(alice, FriendRequest.Direction.OUTGOING))
        val overview = friends.refresh()
        assertEquals(FriendEntry.Status.WAITING, overview.friends.single().status)
        assertEquals(1, overview.outgoing.size)
        assertEquals(alice.fingerprint, overview.outgoing.single().fingerprint)
    }

    @Test
    fun testDeclinedRequestDropsTheProvisionalPin() = runTest {
        requestAlice()
        api.requests.add(request(alice, FriendRequest.Direction.OUTGOING, FriendRequest.State.DECLINED))
        val overview = friends.refresh()
        assertTrue(overview.friends.isEmpty())
        assertEquals("alice-id", overview.dropped.single().personId)
        assertTrue(pins.all().isEmpty())
    }

    @Test
    fun testChangedKeysAreFlaggedAndNeverPinnedSilently() = runTest {
        requestAlice()
        api.friendships.add(summary(alice))
        friends.refresh()
        val newFingerprint = TestPerson("alice-id", "Alice").fingerprint
        api.friendships.clear()
        api.friendships.add(summary(alice, fingerprint = newFingerprint))
        val overview = friends.refresh()
        assertEquals(FriendEntry.Status.KEY_CHANGED, overview.friends.single().status)
        assertEquals(alice.fingerprint, pins.find(server, "alice-id")?.fingerprint)
    }

    @Test
    fun testRepinTakesTheRootKeysOfTheServer() = runTest {
        requestAlice()
        api.friendships.add(summary(alice))
        friends.refresh()
        val newAlice = TestPerson("alice-id", "Alice")
        api.details["fs-1"] = FriendshipDetail(
            "fs-1",
            true,
            "alice-id",
            "Alice",
            listOf(
                FriendDevice("alice-id", newAlice.keys.x25519PublicKeyEncoded, newAlice.keys.ed25519PublicKeyEncoded, "", null, true)
            )
        )
        val pin = friends.repin(pins.find(server, "alice-id")!!, newAlice.fingerprint)
        assertEquals(newAlice.fingerprint, pin.fingerprint)
        assertTrue(pin.verified)
        assertEquals(newAlice.fingerprint, pins.find(server, "alice-id")?.fingerprint)
        val e = assertFailsWith<FriendsException> { friends.repin(pin, alice.fingerprint) }
        assertEquals(FriendsError.FINGERPRINT_MISMATCH, e.error)
    }

    @Test
    fun testEndedFriendshipIsShown() = runTest {
        requestAlice()
        api.friendships.add(summary(alice, active = false))
        assertEquals(FriendEntry.Status.ENDED, friends.refresh().friends.single().status)
    }

    @Test
    fun testFriendshipWithoutPinIsOfferedForPinning() = runTest {
        api.friendships.add(summary(alice))
        val overview = friends.refresh(listOf(server))
        val unpinned = overview.unpinned.single()
        val keys = alice.keys
        api.details["fs-1"] = FriendshipDetail(
            "fs-1",
            true,
            "alice-id",
            "Alice",
            listOf(FriendDevice("alice-id", keys.x25519PublicKeyEncoded, keys.ed25519PublicKeyEncoded, "", null, true))
        )
        val pin = friends.pin(unpinned, verified = false)
        assertEquals(alice.fingerprint, pin.fingerprint)
        assertFalse(pin.verified)
        assertTrue(friends.refresh().unpinned.isEmpty())
    }

    @Test
    fun testIncomingRequestIsAcceptedAfterComparison() = runTest {
        api.requests.add(request(alice, FriendRequest.Direction.INCOMING))
        val incoming = friends.refresh(listOf(server)).incoming.single()
        assertEquals(alice.fingerprint, incoming.fingerprint)
        assertNull(incoming.sameNameAs)
        val pin = friends.accept(incoming, verified = true)
        assertEquals("accept:req-1", api.calls.last())
        assertEquals(FriendPin.State.PINNED, pin.state)
        assertEquals("fs-1", pin.friendshipId)
        assertTrue(pin.verified)
        assertEquals(pin, pins.find(server, "alice-id"))
    }

    @Test
    fun testIncomingRequestWithALyingFingerprintIsNotAccepted() = runTest {
        val lie = request(alice, FriendRequest.Direction.INCOMING)
        api.requests.add(lie.copy(peer = lie.peer.copy(fingerprint = "9".repeat(60))))
        val incoming = friends.refresh(listOf(server)).incoming.single()
        val e = assertFailsWith<FriendsException> { friends.accept(incoming, verified = false) }
        assertEquals(FriendsError.FINGERPRINT_MISMATCH, e.error)
        assertTrue(api.calls.none { it.startsWith("accept") })
    }

    @Test
    fun testSameNameWithOtherKeysIsWarnedAbout() = runTest {
        api.requests.add(request(alice, FriendRequest.Direction.INCOMING))
        friends.accept(friends.refresh(listOf(server)).incoming.single(), verified = true)
        api.requests.clear()
        api.friendships.add(summary(alice))
        val newAlice = TestPerson("alice-2", "alice")
        api.requests.add(request(newAlice, FriendRequest.Direction.INCOMING))
        val incoming = friends.refresh().incoming.single()
        assertEquals(alice.fingerprint, incoming.sameNameAs?.fingerprint)
    }

    @Test
    fun testDeclineAndCancel() = runTest {
        api.requests.add(request(alice, FriendRequest.Direction.INCOMING))
        friends.decline(friends.refresh(listOf(server)).incoming.single())
        assertEquals("decline:req-1", api.calls.last())

        api.requests.clear()
        requestAlice()
        api.requests.add(request(alice, FriendRequest.Direction.OUTGOING))
        friends.cancel(friends.refresh().outgoing.single())
        assertEquals("cancel:req-1", api.calls.last())
        assertTrue(pins.all().isEmpty())
    }

    @Test
    fun testRemoveEndsTheFriendshipAndForgetsThePin() = runTest {
        requestAlice()
        api.friendships.add(summary(alice))
        val pin = friends.refresh().friends.single().pin
        friends.remove(pin)
        assertEquals("delete:fs-1", api.calls.last())
        assertTrue(pins.all().isEmpty())
        assertEquals(listOf("fs-1"), removed)
    }

    @Test
    fun testSetVerified() = runTest {
        val pin = requestAlice()
        friends.setVerified(pin, true)
        assertTrue(assertNotNull(pins.find(server, "alice-id")).verified)
    }

    @Test
    fun testServerErrorKeepsThePinsVisible() = runTest {
        requestAlice()
        api.failList = SharingApiException(null, "down")
        val overview = friends.refresh()
        assertEquals(1, overview.errors.size)
        assertEquals(1, overview.friends.size)
        assertEquals(1, pins.all().size)
    }

    @Test
    fun testPinDecision() {
        val pin = FriendPin(server, "p", "x", "e", "111", null, 0, FriendPin.State.PINNED, null, false)
        assertEquals(PinDecision.NEW, PinDecision.of(null, "111"))
        assertEquals(PinDecision.SAME, PinDecision.of(pin, "111"))
        assertEquals(PinDecision.CHANGED, PinDecision.of(pin, "222"))
        // A provisional pin is a pin too: the keys of a request cannot change either.
        assertEquals(PinDecision.CHANGED, PinDecision.of(pin.copy(state = FriendPin.State.PROVISIONAL), "222"))
    }

    @Test
    fun testLinkOfKindMcpPreselectsAnMcpFriend() = runTest {
        api.issuer = alice.peer()
        val candidate = friends.resolve(server, FakeFriendshipsApi.CODE, alice.fingerprint, mcp = true)
        assertTrue(candidate.mcp)
        assertFalse(friends.resolve(server, FakeFriendshipsApi.CODE, alice.fingerprint).mcp)
        val pin = friends.sendRequest(candidate, null, verified = false, mcp = true)
        assertTrue(pin.mcp)
    }

    @Test
    fun testMcpFlagSurvivesSyncAndRepin() = runTest {
        api.issuer = alice.peer()
        val candidate = friends.resolve(server, FakeFriendshipsApi.CODE, alice.fingerprint)
        friends.sendRequest(candidate, null, verified = false, mcp = true)
        api.friendships.add(summary(alice))
        assertTrue(friends.refresh().friends.single().pin.mcp)
        val pin = pins.find(server, "alice-id")!!
        friends.setMcp(pin, false)
        assertFalse(pins.find(server, "alice-id")!!.mcp)
        friends.setMcp(pin, true)
        assertTrue(pin.notifyEntries)
        friends.setNotifyEntries(pins.find(server, "alice-id")!!, false)
        val keys = alice.keys
        api.details["fs-1"] = FriendshipDetail(
            "fs-1",
            true,
            "alice-id",
            "Alice",
            listOf(FriendDevice("alice-id", keys.x25519PublicKeyEncoded, keys.ed25519PublicKeyEncoded, "", null, true))
        )
        val repinned = friends.repin(pin, alice.fingerprint)
        assertTrue(repinned.mcp)
        assertFalse(repinned.notifyEntries)
    }
}
