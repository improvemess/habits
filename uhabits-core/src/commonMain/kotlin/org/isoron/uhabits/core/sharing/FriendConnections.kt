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

/** A friend code of this device, with the links to hand it on. */
data class OwnFriendCode(
    val serverUrl: String,
    val code: String,
    /** Form A of the friends link, for the QR code and for sending. */
    val link: String,
    /** Fingerprint of this device's identity, computed locally. */
    val fingerprint: String,
    val expiresAt: String,
    /** The server keeps the commitment, so the friend can compare emojis. */
    val sas: Boolean = false,
    /** The server dropped the commitment although it kept earlier ones. */
    val sasDropped: Boolean = false
)

/** A code that was resolved and checked, waiting for the user's confirmation before a request is sent. */
data class FriendCandidate(
    val serverUrl: String,
    val code: String,
    val issuer: FriendPeer,
    /** The fingerprint of the issuer's keys, computed here. This is what the user compares. */
    val fingerprint: String,
    /** The link carried a fingerprint and it matches. False for a code typed by hand. */
    val matchesLink: Boolean,
    /** A pin for the same person with other keys: the key changed. */
    val changedFrom: FriendPin?,
    /** The link says the issuer is an MCP server (`kind=mcp`). Only preselects the choice; the user decides. */
    val mcp: Boolean = false,
    /** The commitment of the code; null without emoji check, then safety numbers are compared. */
    val sasCommitment: String? = null
)

data class IncomingRequest(
    val serverUrl: String,
    val request: FriendRequest,
    /** The fingerprint of the requester's keys, computed here. */
    val fingerprint: String,
    /** An existing friend with the same name but other keys (section 5.5, rule 4). */
    val sameNameAs: FriendPin?,
    val sas: SasCheck = SasCheck.Digits(DigitsReason.NO_VERIFICATION)
)

data class OutgoingRequest(val serverUrl: String, val request: FriendRequest, val fingerprint: String)

data class FriendEntry(
    val pin: FriendPin,
    val status: Status,
    /** For [Status.KEY_CHANGED]: the fingerprint the server reports now, to compare with the pinned one. */
    val newFingerprint: String? = null
) {
    enum class Status {
        /** The request was sent and is not decided yet. */
        WAITING,
        ACTIVE,

        /** The server reports other keys than the pin: nothing is shared with or accepted from this friend. */
        KEY_CHANGED,

        /** The friend removed the friendship (or its identity expired). */
        ENDED
    }
}

/** A friendship the server knows but this device has no pin for, e.g. accepted on another device. */
data class UnpinnedFriendship(val serverUrl: String, val friendship: FriendshipSummary)

data class FriendOverview(
    val incoming: List<IncomingRequest>,
    val outgoing: List<OutgoingRequest>,
    val friends: List<FriendEntry>,
    val unpinned: List<UnpinnedFriendship>,
    /** Requests that were sent and are gone without a friendship: declined, expired or cancelled. */
    val dropped: List<FriendPin>,
    /** Servers that could not be reached or refused, keyed by server URL. */
    val errors: Map<String, SharingApiException>,
    /**
     * Friends whose revealed value did not match the commitment
     * (`sas_commitment_mismatch`): the request or friendship was ended and the
     * pin dropped. The user has to be warned.
     */
    val mismatched: List<FriendPin> = emptyList()
)

/**
 * Friends on habits-server (link-less sharing): create friend codes, send and
 * confirm requests, and keep the keys of friends pinned (trust on first use).
 * The emoji check follows the client rules of section 3.8 of the spec.
 * All trust decisions are made here from keys this device computed itself;
 * the server's fingerprints are only a cross-check.
 */
class FriendConnections(
    private val identity: IdentityService,
    private val api: FriendshipsApi,
    private val pins: FriendPinStore,
    private val sas: SasStore,
    /** Called once a friendship was removed here, e.g. to forget what the friend was allowed to do. */
    private val onRemoved: (serverUrl: String, friendshipId: String) -> Unit = { _, _ -> },
    private val now: () -> Long
) {
    /** The name this person shows to friends, remembered between uses. */
    var ownDisplayName: String?
        get() = pins.ownDisplayName
        set(value) {
            pins.ownDisplayName = value?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() }
        }

    fun pins(): List<FriendPin> = pins.all()

    /** The fingerprint of this device's identity, for the friend to compare. */
    fun ownFingerprint(): String = identity.fingerprint()

    /**
     * Creates a friend code on [serverUrl]. The link carries this device's
     * fingerprint, so that the friend's app can pin the keys from it. The value
     * behind the commitment of the emoji check is stored before the code is
     * returned, so before anybody can see it.
     */
    suspend fun createCode(serverUrl: String, ttlHours: Int? = null): OwnFriendCode {
        val server = canonical(serverUrl)
        val fingerprint = identity.fingerprint()
        val nonce = EmojiVerification.newValue()
        val commitment = EmojiVerification.commitment(server, fingerprint, nonce)
        val created = identity.withSession(server) {
            api.createFriendCode(server, it, ownDisplayName, ttlHours, commitment)
        }
        val offered = created.sasCommitment == commitment
        val dropped = !offered && sas.hasOffered(server)
        if (offered) {
            forgetOldCodes()
            sas.putIssuer(SasIssuerRecord(server, created.code, fingerprint, nonce, commitment, now()))
            sas.setOffered(server)
        }
        val link = FriendLinks.hosted(server, created.code, fingerprint, offered)
            ?: throw FriendsException(FriendsError.FRIEND_LINK_INVALID)
        return OwnFriendCode(server, created.code, link, fingerprint, created.expiresAt, offered, dropped)
    }

    /** A code lives up to a week, the request made with it another week. */
    private fun forgetOldCodes() {
        sas.issuers().filter { now() - it.createdAt > KEEP_CODES_MILLIS }.forEach { sas.removeIssuer(it.commitment) }
    }

    /**
     * Looks up [code] on [serverUrl] and checks the issuer's keys. Nothing is
     * sent or pinned yet. [expectedFingerprint] is the `fp` of a friends link,
     * null for a code typed by hand; [mcp] is its `kind=mcp` hint, [sasLink]
     * its `sas=1`.
     *
     * @throws FriendsException with [FriendsError.FINGERPRINT_MISMATCH] if the
     *   keys do not match the link, or the server's own fingerprint differs
     *   from the one computed from its keys.
     * @throws FriendsException with [FriendsError.SAS_DOWNGRADED] if the link
     *   promises the emoji check and the server does not deliver it.
     */
    suspend fun resolve(
        serverUrl: String,
        code: String,
        expectedFingerprint: String?,
        mcp: Boolean = false,
        sasLink: Boolean = false
    ): FriendCandidate {
        val server = canonical(serverUrl)
        if (!FriendLinks.CODE.matches(code)) throw FriendsException(FriendsError.FRIEND_LINK_INVALID)
        val resolved = api.resolveFriendCode(server, code)
        val issuer = resolved.issuer
        val fingerprint = FriendCrypto.fingerprintOfEncoded(issuer.x25519PublicKey, issuer.ed25519PublicKey)
            ?: throw FriendsException(FriendsError.INVALID_PUBLIC_KEY)
        if (issuer.fingerprint != fingerprint) throw FriendsException(FriendsError.FINGERPRINT_MISMATCH)
        if (expectedFingerprint != null && expectedFingerprint != fingerprint) {
            throw FriendsException(FriendsError.FINGERPRINT_MISMATCH)
        }
        val commitment = resolved.sasCommitment
        if (commitment == null && sasLink) throw FriendsException(FriendsError.SAS_DOWNGRADED)
        if (commitment != null && !EmojiVerification.isValue(commitment)) throw FriendsException(FriendsError.SAS_DOWNGRADED)
        val existing = pins.find(server, issuer.identityId)
        return FriendCandidate(
            server,
            code,
            issuer.copy(fingerprint = fingerprint),
            fingerprint,
            matchesLink = expectedFingerprint != null,
            changedFrom = existing?.takeIf { PinDecision.of(it, fingerprint) == PinDecision.CHANGED },
            mcp = mcp,
            sasCommitment = commitment
        )
    }

    /**
     * Sends the request for [candidate], after the user confirmed its
     * fingerprint, and pins the issuer's keys provisionally. [verified] says
     * the user compared the fingerprint with the friend, [mcp] that the user
     * says the friend is an MCP server.
     *
     * @throws FriendsException with [FriendsError.PEER_KEY_CHANGED] if the
     *   issuer is a friend already with other keys.
     * @throws FriendsException with [FriendsError.FINGERPRINT_MISMATCH] if the
     *   server returns other keys than it showed before; the request is withdrawn.
     * @throws FriendsException with [FriendsError.SAS_DOWNGRADED] if the server
     *   does not echo the values of the emoji check; the request is withdrawn.
     */
    suspend fun sendRequest(
        candidate: FriendCandidate,
        displayName: String?,
        verified: Boolean,
        mcp: Boolean = false
    ): FriendPin {
        if (candidate.changedFrom != null) throw FriendsException(FriendsError.PEER_KEY_CHANGED)
        ownDisplayName = displayName
        val server = candidate.serverUrl
        val commitment = candidate.sasCommitment
        // A new value for every request; stored durably before the request leaves the device.
        val nonce = commitment?.let { EmojiVerification.newValue() }
        if (commitment != null && nonce != null) {
            sas.putRequester(SasRequesterRecord(server, candidate.fingerprint, candidate.code, commitment, nonce))
            sas.setOffered(server)
        } else {
            sas.removeRequester(server, candidate.fingerprint)
        }
        val sent = identity.withSession(server) { token ->
            val request = api.sendFriendRequest(server, token, candidate.code, ownDisplayName, nonce)
            val seen = FriendCrypto.fingerprintOfEncoded(request.issuer.x25519PublicKey, request.issuer.ed25519PublicKey)
            val echoed = commitment == null ||
                (request.sas?.commitment == commitment && request.sas.requesterNonce == nonce)
            val error = when {
                seen != candidate.fingerprint -> FriendsError.FINGERPRINT_MISMATCH
                !echoed -> FriendsError.SAS_DOWNGRADED
                else -> null
            }
            if (error != null) {
                try {
                    api.cancelFriendRequest(server, token, request.requestId)
                } catch (e: SharingApiException) {
                    // The request is of no use to anybody without our pin; it expires on its own.
                }
                sas.removeRequester(server, candidate.fingerprint)
                throw FriendsException(error)
            }
            request
        }
        val pin = FriendPin(
            serverUrl = server,
            personId = sent.issuer.identityId,
            x25519PublicKey = candidate.issuer.x25519PublicKey,
            ed25519PublicKey = candidate.issuer.ed25519PublicKey,
            fingerprint = candidate.fingerprint,
            displayName = candidate.issuer.displayName,
            pinnedAt = now(),
            state = FriendPin.State.PROVISIONAL,
            friendshipId = null,
            verified = verified,
            mcp = mcp,
            digitsReason = if (commitment == null) DigitsReason.NOT_OFFERED else null
        )
        pins.put(pin)
        return pin
    }

    /**
     * Reads requests and friendships of every server this device has friends
     * on, plus [extraServers], and updates the pins: provisional pins become
     * final when the request was accepted and are dropped when it failed.
     * A server that fails is reported in [FriendOverview.errors], the others
     * still count.
     */
    suspend fun refresh(extraServers: Collection<String> = emptyList()): FriendOverview {
        val servers = (
            pins.all().map { it.serverUrl } +
                sas.issuers().filter { now() - it.createdAt <= KEEP_CODES_MILLIS }.map { it.serverUrl } +
                extraServers.mapNotNull { FriendCrypto.canonicalServerUrl(it) }
            ).distinct()
        val incoming = mutableListOf<IncomingRequest>()
        val outgoing = mutableListOf<OutgoingRequest>()
        val friends = mutableListOf<FriendEntry>()
        val unpinned = mutableListOf<UnpinnedFriendship>()
        val dropped = mutableListOf<FriendPin>()
        val errors = mutableMapOf<String, SharingApiException>()
        val mismatched = mutableListOf<FriendPin>()
        for (server in servers) {
            val (requests, friendships) = try {
                identity.withSession(server) { token ->
                    api.listFriendRequests(server, token) to api.listFriendships(server, token)
                }
            } catch (e: SharingApiException) {
                errors[server] = e
                // What we pinned stays visible while the server is away.
                pins.all().filter { it.serverUrl == server }.forEach {
                    friends.add(FriendEntry(it, if (it.state == FriendPin.State.PROVISIONAL) FriendEntry.Status.WAITING else FriendEntry.Status.ACTIVE))
                }
                continue
            }
            val pending = requests.filter { it.state == FriendRequest.State.PENDING }
            syncPins(server, friendships, pending, friends, dropped)
            checkReveals(server, requests, friends, mismatched, errors)
            val pinnedPersons = pins.all().filter { it.serverUrl == server }
            for (friendship in friendships) {
                if (friendship.active && pinnedPersons.none { it.friendshipId == friendship.friendshipId }) {
                    unpinned.add(UnpinnedFriendship(server, friendship))
                }
            }
            for (request in pending) {
                val fingerprint = FriendCrypto.fingerprintOfEncoded(request.peer.x25519PublicKey, request.peer.ed25519PublicKey)
                    ?: continue
                when (request.direction) {
                    FriendRequest.Direction.OUTGOING -> outgoing.add(OutgoingRequest(server, request, fingerprint))
                    FriendRequest.Direction.INCOMING -> {
                        val name = request.peer.displayName?.trim()
                        val clash = if (name.isNullOrEmpty()) {
                            null
                        } else {
                            pinnedPersons.firstOrNull {
                                it.state == FriendPin.State.PINNED &&
                                    it.fingerprint != fingerprint &&
                                    it.displayName?.trim().equals(name, ignoreCase = true)
                            }
                        }
                        val check = checkRequest(server, request, fingerprint, errors)
                        incoming.add(IncomingRequest(server, request, fingerprint, clash, check))
                    }
                }
            }
        }
        return FriendOverview(incoming, outgoing, friends, unpinned, dropped, errors, mismatched)
    }

    /**
     * The emoji check of an incoming request (issuer rules of section 3.8): the
     * commitment is locked to the requester before the value is revealed, and
     * the emojis are only shown once the friend can compute them too.
     */
    private suspend fun checkRequest(
        server: String,
        request: FriendRequest,
        fingerprint: String,
        errors: MutableMap<String, SharingApiException>
    ): SasCheck {
        val own = identity.fingerprint()
        if (fingerprint == own) return SasCheck.Reflection
        val values = request.sas ?: return SasCheck.Digits(DigitsReason.NO_VERIFICATION)
        val requesterNonce = values.requesterNonce
        if (!EmojiVerification.isValue(requesterNonce) || requesterNonce == null) {
            return SasCheck.Digits(DigitsReason.NO_REQUESTER_VALUE)
        }
        val record = try {
            sas.lockOnce(values.commitment, fingerprint, requesterNonce)
        } catch (e: IllegalStateException) {
            return SasCheck.NotReady
        }
        if (record == null || record.serverUrl != server || record.ownFingerprint != own) {
            return SasCheck.Digits(DigitsReason.UNKNOWN_COMMITMENT)
        }
        if (record.lockedFingerprint != fingerprint || record.lockedNonce != requesterNonce ||
            (values.issuerNonce != null && values.issuerNonce != record.issuerNonce)
        ) {
            return SasCheck.Conflict
        }
        if (values.issuerNonce == null) {
            try {
                identity.withSession(server) { api.revealFriendRequest(server, it, request.requestId, record.issuerNonce) }
            } catch (e: SharingApiException) {
                if (e.friendsError == FriendsError.SAS_ALREADY_REVEALED) return SasCheck.Conflict
                errors[server] = e
                return SasCheck.NotReady
            }
        }
        return SasCheck.Emojis(
            EmojiVerification.indices(server, record.code, own, fingerprint, record.issuerNonce, requesterNonce)
        )
    }

    /**
     * Looks for the value the friend revealed, in pending and accepted outgoing
     * requests (requester rules of section 3.8). Only a value that matches the
     * commitment leads to emojis; any other ends the connection.
     */
    private suspend fun checkReveals(
        server: String,
        requests: List<FriendRequest>,
        friends: MutableList<FriendEntry>,
        mismatched: MutableList<FriendPin>,
        errors: MutableMap<String, SharingApiException>
    ) {
        for (pin in pins.all().filter { it.serverUrl == server && it.emojiIndices == null }) {
            val record = sas.requester(server, pin.fingerprint) ?: continue
            val request = requests.firstOrNull {
                it.direction == FriendRequest.Direction.OUTGOING &&
                    it.sas?.commitment == record.commitment &&
                    it.sas.requesterNonce == record.requesterNonce
            }
            if (request == null) {
                // The server deletes decided requests after a while: then nothing can be revealed any more.
                if (pin.friendshipId != null && pin.digitsReason == null) {
                    val updated = pin.copy(digitsReason = DigitsReason.NOT_REVEALED)
                    pins.put(updated)
                    friends.replacePin(updated)
                }
                continue
            }
            val peer = request.peer
            // The emojis cover the keys pinned from the code; other keys are reported as a key change.
            if (FriendCrypto.fingerprintOfEncoded(peer.x25519PublicKey, peer.ed25519PublicKey) != record.issuerFingerprint) {
                continue
            }
            val revealed = request.sas?.issuerNonce
            val updated = when {
                revealed == null ->
                    if (request.state == FriendRequest.State.ACCEPTED) {
                        pin.copy(digitsReason = DigitsReason.NOT_REVEALED)
                    } else {
                        pin
                    }
                !EmojiVerification.isValue(revealed) ||
                    EmojiVerification.commitment(server, record.issuerFingerprint, revealed) != record.commitment -> {
                    try {
                        endConnection(pin, request)
                        mismatched.add(pin)
                        friends.removeAll { it.pin.serverUrl == server && it.pin.personId == pin.personId }
                    } catch (e: SharingApiException) {
                        errors[server] = e
                    }
                    continue
                }
                else -> pin.copy(
                    emojiIndices = EmojiVerification.indices(
                        server,
                        record.code,
                        record.issuerFingerprint,
                        identity.fingerprint(),
                        revealed,
                        record.requesterNonce
                    ),
                    digitsReason = null
                )
            }
            if (updated == pin) continue
            pins.put(updated)
            // The indices are kept with the pin, so the values are not needed any more.
            if (updated.emojiIndices != null) sas.removeRequester(server, pin.fingerprint)
            friends.replacePin(updated)
        }
    }

    private fun MutableList<FriendEntry>.replacePin(pin: FriendPin) {
        for (i in indices) {
            if (this[i].pin.serverUrl == pin.serverUrl && this[i].pin.personId == pin.personId) this[i] = this[i].copy(pin = pin)
        }
    }

    /** Cancels the request or removes the friendship behind [pin], and drops the pin. */
    private suspend fun endConnection(pin: FriendPin, request: FriendRequest) {
        if (pin.friendshipId == null && request.state == FriendRequest.State.PENDING) {
            identity.withSession(pin.serverUrl) { api.cancelFriendRequest(pin.serverUrl, it, request.requestId) }
        }
        remove(pin)
    }

    private fun syncPins(
        server: String,
        friendships: List<FriendshipSummary>,
        pendingRequests: List<FriendRequest>,
        friends: MutableList<FriendEntry>,
        dropped: MutableList<FriendPin>
    ) {
        for (pin in pins.all().filter { it.serverUrl == server }) {
            val friendship = friendships.firstOrNull { it.peer.personId == pin.personId }
                ?: friendships.firstOrNull { it.peer.fingerprint == pin.fingerprint }
            if (friendship == null) {
                val waiting = pin.state == FriendPin.State.PROVISIONAL &&
                    pendingRequests.any {
                        it.direction == FriendRequest.Direction.OUTGOING && it.peer.identityId == pin.personId
                    }
                if (waiting) {
                    friends.add(FriendEntry(pin, FriendEntry.Status.WAITING))
                } else {
                    // Declined, cancelled, expired, or the friendship's tombstone is gone.
                    pins.remove(server, pin.personId)
                    sas.removeRequester(server, pin.fingerprint)
                    dropped.add(pin)
                }
                continue
            }
            if (PinDecision.of(pin, friendship.peer.fingerprint) == PinDecision.CHANGED) {
                friends.add(FriendEntry(pin, FriendEntry.Status.KEY_CHANGED, friendship.peer.fingerprint))
                continue
            }
            var current = pin
            if (pin.state == FriendPin.State.PROVISIONAL && friendship.active) {
                current = pin.copy(state = FriendPin.State.PINNED)
            }
            if (current.friendshipId != friendship.friendshipId || current.personId != friendship.peer.personId) {
                pins.remove(server, pin.personId)
                current = current.copy(friendshipId = friendship.friendshipId, personId = friendship.peer.personId)
            }
            if (current != pin) pins.put(current)
            friends.add(FriendEntry(current, if (friendship.active) FriendEntry.Status.ACTIVE else FriendEntry.Status.ENDED))
        }
    }

    /**
     * Accepts [incoming] and pins the requester's keys, the ones that went into
     * the emojis. [verified] says the user's answer was that the emojis (or the
     * safety numbers) match.
     *
     * @throws FriendsException with [FriendsError.PEER_KEY_CHANGED] if this
     *   person is a friend already with other keys.
     */
    suspend fun accept(incoming: IncomingRequest, verified: Boolean): FriendPin {
        val peer = incoming.request.peer
        if (incoming.sas == SasCheck.Conflict) throw FriendsException(FriendsError.SAS_CONFLICT)
        if (incoming.sas == SasCheck.Reflection) throw FriendsException(FriendsError.SAS_REFLECTION)
        if (incoming.fingerprint != peer.fingerprint) throw FriendsException(FriendsError.FINGERPRINT_MISMATCH)
        val existing = pins.find(incoming.serverUrl, peer.identityId)
        if (PinDecision.of(existing, incoming.fingerprint) == PinDecision.CHANGED) {
            throw FriendsException(FriendsError.PEER_KEY_CHANGED)
        }
        val accepted = identity.withSession(incoming.serverUrl) {
            api.acceptFriendRequest(incoming.serverUrl, it, incoming.request.requestId)
        }
        val answered = accepted.peer
        if (FriendCrypto.fingerprintOfEncoded(answered.x25519PublicKey, answered.ed25519PublicKey) != incoming.fingerprint) {
            throw FriendsException(FriendsError.PEER_KEY_CHANGED)
        }
        val pin = FriendPin(
            serverUrl = incoming.serverUrl,
            personId = peer.identityId,
            x25519PublicKey = peer.x25519PublicKey,
            ed25519PublicKey = peer.ed25519PublicKey,
            fingerprint = incoming.fingerprint,
            displayName = peer.displayName,
            pinnedAt = now(),
            state = FriendPin.State.PINNED,
            friendshipId = accepted.friendshipId,
            verified = verified,
            emojiIndices = (incoming.sas as? SasCheck.Emojis)?.indices,
            digitsReason = (incoming.sas as? SasCheck.Digits)?.reason
        )
        pins.put(pin)
        return pin
    }

    suspend fun decline(incoming: IncomingRequest) {
        identity.withSession(incoming.serverUrl) { api.declineFriendRequest(incoming.serverUrl, it, incoming.request.requestId) }
    }

    /** Withdraws a request this device sent and forgets the provisional pin. */
    suspend fun cancel(outgoing: OutgoingRequest) {
        identity.withSession(outgoing.serverUrl) {
            api.cancelFriendRequest(outgoing.serverUrl, it, outgoing.request.requestId)
        }
        pins.remove(outgoing.serverUrl, outgoing.request.peer.identityId)
        sas.removeRequester(outgoing.serverUrl, outgoing.fingerprint)
    }

    /**
     * Pins a friendship this device has no pin for, from the keys the server
     * reports for its root, after the user compared the fingerprint.
     *
     * @throws FriendsException with [FriendsError.IDENTITY_NOT_FOUND] if the friendship has no root device, and
     *   [FriendsError.FINGERPRINT_MISMATCH] if its keys are not the ones the server listed.
     */
    suspend fun pin(unpinned: UnpinnedFriendship, verified: Boolean): FriendPin {
        val detail = identity.withSession(unpinned.serverUrl) {
            api.getFriendship(unpinned.serverUrl, it, unpinned.friendship.friendshipId)
        }
        return pinRoot(unpinned.serverUrl, detail, verified, unpinned.friendship.peer.fingerprint)
    }

    /**
     * Accepts the keys the server reports now for a friend whose key changed
     * (an explicit action after comparing fingerprints in person, section
     * 5.5), replacing the pin. [newFingerprint] is the one the user compared
     * ([FriendEntry.newFingerprint]); the keys must match it.
     */
    suspend fun repin(pin: FriendPin, newFingerprint: String): FriendPin {
        val friendshipId = pin.friendshipId ?: throw FriendsException(FriendsError.FRIENDSHIP_NOT_FOUND)
        val detail = identity.withSession(pin.serverUrl) { api.getFriendship(pin.serverUrl, it, friendshipId) }
        val repinned = pinRoot(pin.serverUrl, detail, verified = true, expectedFingerprint = newFingerprint, mcp = pin.mcp)
        if (repinned.personId != pin.personId) pins.remove(pin.serverUrl, pin.personId)
        return repinned
    }

    /** [expectedFingerprint] is what the user compared, if any: the keys must match it. */
    private fun pinRoot(
        server: String,
        detail: FriendshipDetail,
        verified: Boolean,
        expectedFingerprint: String? = null,
        mcp: Boolean = false
    ): FriendPin {
        val root = detail.root ?: throw FriendsException(FriendsError.IDENTITY_NOT_FOUND)
        val fingerprint = FriendCrypto.fingerprintOfEncoded(root.x25519PublicKey, root.ed25519PublicKey)
            ?: throw FriendsException(FriendsError.INVALID_PUBLIC_KEY)
        if (expectedFingerprint != null && expectedFingerprint != fingerprint) {
            throw FriendsException(FriendsError.FINGERPRINT_MISMATCH)
        }
        val existing = pins.find(server, detail.personId)
        val pin = FriendPin(
            serverUrl = server,
            personId = detail.personId,
            x25519PublicKey = root.x25519PublicKey,
            ed25519PublicKey = root.ed25519PublicKey,
            fingerprint = fingerprint,
            displayName = detail.displayName,
            pinnedAt = now(),
            state = FriendPin.State.PINNED,
            friendshipId = detail.friendshipId,
            verified = verified,
            mcp = mcp,
            localName = existing?.localName,
            notifyEntries = existing?.notifyEntries ?: true
        )
        pins.put(pin)
        return pin
    }

    /** Gives [pin] a name on this device only; a blank name goes back to the friend's own. */
    fun rename(pin: FriendPin, name: String) {
        val label = name.trim().take(MAX_NAME).takeIf { it.isNotEmpty() && it != pin.displayName }
        pins.put(pin.copy(localName = label))
    }

    /** Turns the notification about entries [pin] records on or off. */
    fun setNotifyEntries(pin: FriendPin, notify: Boolean) {
        pins.put(pin.copy(notifyEntries = notify))
    }

    /** Records whether the user says [pin] is an MCP server. */
    fun setMcp(pin: FriendPin, mcp: Boolean) {
        pins.put(pin.copy(mcp = mcp))
    }

    /** Whether the emojis of [pin] can still appear: the friend has not revealed its value yet. */
    fun awaitsEmojis(pin: FriendPin): Boolean =
        pin.emojiIndices == null && sas.requester(pin.serverUrl, pin.fingerprint) != null

    /** Records that the user compared (or no longer vouches for) the fingerprint of [pin]. */
    fun setVerified(pin: FriendPin, verified: Boolean) {
        pins.put(pin.copy(verified = verified))
    }

    /**
     * Ends the friendship (if there is one) and forgets the pin. What the friend
     * already decrypted stays with them, see section 7.1 of the spec.
     */
    suspend fun remove(pin: FriendPin) {
        val friendshipId = pin.friendshipId
        if (friendshipId != null) {
            try {
                identity.withSession(pin.serverUrl) { api.deleteFriendship(pin.serverUrl, it, friendshipId) }
            } catch (e: SharingApiException) {
                // Already gone on the server (ended by the friend): only the pin is left to remove.
                if (e.status != 404 && e.status != 410) throw e
            }
        }
        pins.remove(pin.serverUrl, pin.personId)
        sas.removeRequester(pin.serverUrl, pin.fingerprint)
        friendshipId?.let { onRemoved(pin.serverUrl, it) }
    }

    /**
     * The user's answer "they don't match" for a friend or a sent request: ends
     * it and drops the pin and the stored values. Returns how often this person
     * did not match; from the second time on, they should meet in person.
     */
    suspend fun mismatch(pin: FriendPin, outgoing: OutgoingRequest? = null): Int {
        sas.addMismatch(pin.fingerprint)
        if (pin.friendshipId == null && outgoing != null) cancel(outgoing) else remove(pin)
        return sas.mismatches(pin.fingerprint)
    }

    /** The same answer to an incoming request: declines it. */
    suspend fun mismatch(incoming: IncomingRequest): Int {
        sas.addMismatch(incoming.fingerprint)
        decline(incoming)
        return sas.mismatches(incoming.fingerprint)
    }

    /** Forgets all pins and the values of the emoji check, e.g. together with the identity. */
    fun clear() {
        pins.clear()
        sas.clear()
    }

    private fun canonical(serverUrl: String): String =
        FriendCrypto.canonicalServerUrl(serverUrl) ?: throw IllegalArgumentException("Invalid server URL")

    private companion object {
        const val MAX_NAME = 40
        const val KEEP_CODES_MILLIS = 15 * 24 * 60 * 60 * 1000L
    }
}
