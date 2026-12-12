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
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The client rules of the emoji check (section 3.8 of the spec) in [FriendConnections]. */
class FriendEmojiCheckTest {
    private val server = "https://habits.example.com/habits"
    private val identity = IdentityService(
        InMemoryIdentityKeyStorage(),
        InMemoryIdentityRegistrations(),
        FakeFriendsApi()
    ) { 1_000_000L }
    private val api = FakeFriendshipsApi()
    private val pins = InMemoryFriendPinStore()
    private val store = InMemorySasStore()
    private val friends = FriendConnections(identity, api, pins, store) { 5_000L }
    private val alice = TestPerson("alice-id", "Alice")
    private val requesterNonce = EmojiVerification.newValue()

    private fun incoming(person: TestPerson, values: SasValues?, id: String = "req-1") = FriendRequest(
        id,
        FriendRequest.Direction.INCOMING,
        FriendRequest.State.PENDING,
        person.peer(),
        "t",
        "t",
        values
    )

    /** Creates a code and lets [alice] ask with it. */
    private suspend fun codeWithRequest(): SasIssuerRecord {
        assertTrue(friends.createCode(server).sas)
        val record = store.issuers().single()
        api.requests = mutableListOf(incoming(alice, SasValues(record.commitment, requesterNonce, null)))
        return record
    }

    private suspend fun expected(record: SasIssuerRecord) = EmojiVerification.indices(
        server,
        record.code,
        identity.fingerprint(),
        alice.fingerprint,
        record.issuerNonce,
        requesterNonce
    )

    @Test
    fun testTheCommitmentIsStoredBeforeTheCodeIsShown() = runTest {
        val code = friends.createCode(server)
        val record = store.issuers().single()
        assertTrue(code.sas && !code.sasDropped)
        assertTrue(code.link.endsWith("&sas=1"))
        assertEquals(api.createdCommitment, record.commitment)
        assertEquals(EmojiVerification.commitment(server, identity.fingerprint(), record.issuerNonce), record.commitment)
    }

    @Test
    fun testAServerWithoutTheCheckGivesNoSasLinkAndWarnsIfItHadIt() = runTest {
        api.keepsSas = false
        val first = friends.createCode(server)
        assertFalse(first.sas || first.sasDropped)
        assertFalse(first.link.contains("sas"))
        assertTrue(store.issuers().isEmpty())
        api.keepsSas = true
        friends.createCode(server)
        api.keepsSas = false
        assertTrue(friends.createCode(server).sasDropped)
    }

    @Test
    fun testTheIssuerLocksRevealsAndShowsEmojis() = runTest {
        val record = codeWithRequest()
        val request = friends.refresh().incoming.single()
        assertEquals(SasCheck.Emojis(expected(record)), request.sas)
        assertEquals(listOf(record.issuerNonce), api.revealed)
        assertEquals(alice.fingerprint, store.issuers().single().lockedFingerprint)

        // Once revealed, nothing is sent again.
        api.requests = mutableListOf(incoming(alice, SasValues(record.commitment, requesterNonce, record.issuerNonce)))
        assertEquals(SasCheck.Emojis(expected(record)), friends.refresh().incoming.single().sas)
        assertEquals(1, api.revealed.size)

        val pin = friends.accept(request, verified = true)
        assertEquals(expected(record), pin.emojiIndices)
        assertTrue(pin.verified)
    }

    @Test
    fun testAnotherRequesterForTheSameCommitmentIsAConflict() = runTest {
        val record = codeWithRequest()
        friends.refresh()
        val mallory = TestPerson("mallory-id", "Alice")
        api.requests = mutableListOf(incoming(mallory, SasValues(record.commitment, requesterNonce, null)))
        val request = friends.refresh().incoming.single()
        assertEquals(SasCheck.Conflict, request.sas)
        assertEquals(1, api.revealed.size)
        val e = assertFailsWith<FriendsException> { friends.accept(request, verified = false) }
        assertEquals(FriendsError.SAS_CONFLICT, e.error)
    }

    @Test
    fun testAnotherValueOfTheSameRequesterIsAConflict() = runTest {
        val record = codeWithRequest()
        friends.refresh()
        api.requests = mutableListOf(incoming(alice, SasValues(record.commitment, EmojiVerification.newValue(), null)))
        assertEquals(SasCheck.Conflict, friends.refresh().incoming.single().sas)
        assertEquals(1, api.revealed.size)
    }

    @Test
    fun testNothingIsRevealedIfTheLockCannotBeStored() = runTest {
        codeWithRequest()
        store.failWrites = true
        assertEquals(SasCheck.NotReady, friends.refresh().incoming.single().sas)
        assertTrue(api.revealed.isEmpty())
    }

    @Test
    fun testRequestsWithoutTheCheckFallBackToDigitsWithAReason() = runTest {
        codeWithRequest()
        fun digits(reason: DigitsReason) = SasCheck.Digits(reason)
        api.requests = mutableListOf(incoming(alice, null))
        assertEquals(digits(DigitsReason.NO_VERIFICATION), friends.refresh().incoming.single().sas)
        api.requests = mutableListOf(incoming(alice, SasValues(store.issuers().single().commitment, null, null)))
        assertEquals(digits(DigitsReason.NO_REQUESTER_VALUE), friends.refresh().incoming.single().sas)
        api.requests = mutableListOf(incoming(alice, SasValues(EmojiVerification.newValue(), requesterNonce, null)))
        assertEquals(digits(DigitsReason.UNKNOWN_COMMITMENT), friends.refresh().incoming.single().sas)
        assertTrue(api.revealed.isEmpty())
    }

    // Requester

    private val commitmentOfAlice by lazy {
        EmojiVerification.commitment(server, alice.fingerprint, issuerNonce)
    }
    private val issuerNonce = EmojiVerification.newValue()

    private suspend fun askAlice(): FriendPin {
        api.issuer = alice.peer()
        api.codeCommitment = commitmentOfAlice
        val candidate = friends.resolve(server, FakeFriendshipsApi.CODE, alice.fingerprint, sasLink = true)
        return friends.sendRequest(candidate, "Bob", verified = false)
    }

    private fun outgoing(state: FriendRequest.State, revealed: String?) = FriendRequest(
        "req-1",
        FriendRequest.Direction.OUTGOING,
        state,
        alice.peer(),
        "t",
        "t",
        SasValues(commitmentOfAlice, api.sentNonce, revealed)
    )

    private fun friendship() = FriendshipSummary(
        "fs-1",
        true,
        null,
        FriendshipPeer(alice.id, alice.name, alice.fingerprint),
        "t",
        null
    )

    private fun expectedAsRequester() = EmojiVerification.indices(
        server,
        FakeFriendshipsApi.CODE,
        alice.fingerprint,
        identity.fingerprint(),
        issuerNonce,
        api.sentNonce!!
    )

    @Test
    fun testALinkThatPromisesTheCheckIsNotUsedWithoutIt() = runTest {
        api.issuer = alice.peer()
        val e = assertFailsWith<FriendsException> {
            friends.resolve(server, FakeFriendshipsApi.CODE, alice.fingerprint, sasLink = true)
        }
        assertEquals(FriendsError.SAS_DOWNGRADED, e.error)
        val plain = friends.resolve(server, FakeFriendshipsApi.CODE, alice.fingerprint)
        assertNull(plain.sasCommitment)
        assertEquals(DigitsReason.NOT_OFFERED, friends.sendRequest(plain, "Bob", false).digitsReason)
    }

    @Test
    fun testARequestWithoutTheEchoIsWithdrawn() = runTest {
        api.echo = { it.copy(requesterNonce = null) }
        val e = assertFailsWith<FriendsException> { askAlice() }
        assertEquals(FriendsError.SAS_DOWNGRADED, e.error)
        assertTrue("cancel:req-1" in api.calls)
        assertTrue(pins.all().isEmpty())
        assertTrue(store.requested.isEmpty())
    }

    @Test
    fun testEveryRequestDrawsANewValue() = runTest {
        askAlice()
        val first = api.sentNonce
        askAlice()
        assertNotEquals(first, api.sentNonce)
        assertEquals(api.sentNonce, store.requested.values.single().requesterNonce)
    }

    @Test
    fun testTheRevealInAPendingRequestGivesEmojis() = runTest {
        askAlice()
        api.requests = mutableListOf(outgoing(FriendRequest.State.PENDING, null))
        assertNull(friends.refresh().friends.single().pin.emojiIndices)
        api.requests = mutableListOf(outgoing(FriendRequest.State.PENDING, issuerNonce))
        val entry = friends.refresh().friends.single()
        assertEquals(expectedAsRequester(), entry.pin.emojiIndices)
        assertEquals(expectedAsRequester(), pins.all().single().emojiIndices)
        assertFalse(entry.pin.verified)
        assertTrue(store.requested.isEmpty())
    }

    @Test
    fun testTheRevealIsAlsoFoundInAnAcceptedRequest() = runTest {
        askAlice()
        api.requests = mutableListOf(outgoing(FriendRequest.State.ACCEPTED, issuerNonce))
        api.friendships = mutableListOf(friendship())
        val pin = friends.refresh().friends.single().pin
        assertEquals(FriendPin.State.PINNED, pin.state)
        assertEquals(expectedAsRequester(), pin.emojiIndices)
    }

    @Test
    fun testAcceptedWithoutRevealSaysThatTheCheckDidNotHappen() = runTest {
        askAlice()
        api.requests = mutableListOf(outgoing(FriendRequest.State.ACCEPTED, null))
        api.friendships = mutableListOf(friendship())
        assertEquals(DigitsReason.NOT_REVEALED, friends.refresh().friends.single().pin.digitsReason)
        // A later reveal still counts.
        api.requests = mutableListOf(outgoing(FriendRequest.State.ACCEPTED, issuerNonce))
        val pin = friends.refresh().friends.single().pin
        assertNotNull(pin.emojiIndices)
        assertNull(pin.digitsReason)
    }

    @Test
    fun testADeletedRequestSaysThatTheCheckDidNotHappen() = runTest {
        askAlice()
        api.friendships = mutableListOf(friendship())
        assertEquals(DigitsReason.NOT_REVEALED, friends.refresh().friends.single().pin.digitsReason)
    }

    @Test
    fun testAValueThatDoesNotMatchEndsTheConnection() = runTest {
        askAlice()
        api.requests = mutableListOf(outgoing(FriendRequest.State.PENDING, EmojiVerification.newValue()))
        val overview = friends.refresh()
        assertEquals("Alice", overview.mismatched.single().displayName)
        assertTrue(overview.friends.isEmpty())
        assertTrue(pins.all().isEmpty())
        assertTrue("cancel:req-1" in api.calls)
    }

    @Test
    fun testEmojisThatDoNotMatchAreCounted() = runTest {
        askAlice()
        api.requests = mutableListOf(outgoing(FriendRequest.State.PENDING, issuerNonce))
        val overview = friends.refresh()
        val pin = overview.friends.single().pin
        assertEquals(1, friends.mismatch(pin, overview.outgoing.single()))
        assertTrue(pins.all().isEmpty())
        val again = askAlice()
        assertEquals(2, friends.mismatch(again))
    }

    @Test
    fun testClearForgetsTheValues() = runTest {
        friends.createCode(server)
        askAlice()
        friends.clear()
        assertTrue(store.issuers().isEmpty() && store.requested.isEmpty() && pins.all().isEmpty())
    }
}
