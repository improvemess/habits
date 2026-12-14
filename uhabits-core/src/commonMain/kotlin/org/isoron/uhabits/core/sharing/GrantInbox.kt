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

/** A grant in the inbox whose sender this device verified. */
data class IncomingGrant(
    val serverUrl: String,
    val item: InboxItem,
    /** The friend the grant came from, as pinned on this device. */
    val friend: FriendPin,
    /** The followed habit this grant replaces the key of (a rotation or re-grant), null for a new share. */
    val existing: FriendShare?
) {
    val isUpdate: Boolean get() = existing != null
}

/** A grant that cannot be traced to a pinned friend; [reason] says why. The user may discard it. */
data class SuspiciousGrant(val serverUrl: String, val item: InboxItem, val reason: FriendsError)

/** What one run of [GrantInbox.sync] found. */
data class InboxSync(
    /** New shares that wait for the user's confirmation. */
    val pending: List<IncomingGrant>,
    val suspicious: List<SuspiciousGrant>,
    /** Followed habits that were added or renewed without asking (a new key from a friend already followed). */
    val received: List<FriendShare>,
    /** Servers that could not be reached or refused, keyed by server URL. */
    val errors: Map<String, SharingApiException>
) {
    val isEmpty: Boolean get() = pending.isEmpty() && suspicious.isEmpty() && received.isEmpty() && errors.isEmpty()
}

/**
 * The recipient side of link-less sharing (section 6.2 and 6.3 of
 * `docs/link-less-sharing.md`): fetches the inbox of this device, checks that
 * every grant comes from a pinned friend, and turns a confirmed grant into a
 * followed habit.
 *
 * Order per grant, as the specification demands: verify the sender's
 * signature from the pinned keys first, unseal only then, redeem only after
 * that, and store key and reader token before the habit counts as added. A
 * grant that does not verify is never unsealed or redeemed.
 *
 * A grant for a *new* share needs the user's confirmation ([accept] or
 * [discard]). A grant for a share this device follows already, from the same
 * friend, is a re-grant or a rotated key and is taken over without asking.
 *
 * The same is true for the habit of a pinned friend in a joint habit this
 * device created or joined (see [JointSync.jointIdsAwaiting]). What a share is
 * about is only known after redeeming it: a grant of such a member is redeemed
 * at once, and if it turns out to be another habit it is held
 * ([FriendShare.Status.HELD]) until the user accepts or declines it.
 */
class GrantInbox(
    private val identity: IdentityService,
    private val friendships: FriendshipsApi,
    private val inbox: InboxApi,
    private val pins: FriendPinStore,
    private val store: FriendStore,
    private val friends: FriendsService,
    /** Joint habits that wait for the habit of a friend, see [JointSync.jointIdsAwaiting]. */
    private val awaitedJoints: (FriendPin) -> Set<String> = { emptySet() },
    private val now: () -> Long
) {
    private sealed class Check {
        data class Verified(val friend: FriendPin) : Check()
        data class Suspicious(val reason: FriendsError) : Check()
    }

    /** Servers where this device has a pinned friendship, i.e. where a grant can arrive. */
    fun servers(): List<String> =
        pins.all().filter { it.state == FriendPin.State.PINNED && it.friendshipId != null }.map { it.serverUrl }.distinct()

    /**
     * Fetches the inbox of every server with a friend and sorts it: new shares
     * to confirm, grants that do not verify, and updates taken over at once.
     * One unreachable server does not stop the others.
     */
    suspend fun sync(): InboxSync {
        val pending = mutableListOf<IncomingGrant>()
        val suspicious = mutableListOf<SuspiciousGrant>()
        val received = mutableListOf<FriendShare>()
        val errors = linkedMapOf<String, SharingApiException>()
        releaseHeld(received)
        for (server in servers()) {
            try {
                val items = identity.withSession(server) { inbox.listInbox(server, it) }
                val details = mutableMapOf<String, FriendshipDetail?>()
                for (item in items) {
                    when (val check = verify(server, item, details)) {
                        is Check.Suspicious -> suspicious.add(SuspiciousGrant(server, item, check.reason))
                        is Check.Verified -> {
                            val existing = store.find(server, item.shareId)
                            if (existing == null && awaitedJoints(check.friend).isNotEmpty()) {
                                takeOverJoint(IncomingGrant(server, item, check.friend, null), received, suspicious)
                            } else if (existing == null || existing.friendshipId?.let { it != item.friendshipId } == true) {
                                pending.add(IncomingGrant(server, item, check.friend, null))
                            } else if (item.keyRevision < existing.keyRevision) {
                                discardQuietly(server, item)
                            } else {
                                try {
                                    received.add(accept(IncomingGrant(server, item, check.friend, existing)))
                                } catch (e: FriendsException) {
                                    suspicious.add(SuspiciousGrant(server, item, e.error))
                                } catch (e: SharingApiException) {
                                    // A grant the server no longer has (rotated again, ended): nothing to do.
                                    if (e.isTemporary) throw e
                                }
                            }
                        }
                    }
                }
            } catch (e: SharingApiException) {
                errors[server] = e
            }
        }
        return InboxSync(pending, suspicious, received, errors)
    }

    /**
     * Redeems the grant of a member of a joint habit; anything else than their
     * habit of that joint habit is held for the user to decide.
     */
    private suspend fun takeOverJoint(
        grant: IncomingGrant,
        received: MutableList<FriendShare>,
        suspicious: MutableList<SuspiciousGrant>
    ) {
        val awaited = awaitedJoints(grant.friend)
        val share = try {
            accept(grant)
        } catch (e: FriendsException) {
            suspicious.add(SuspiciousGrant(grant.serverUrl, grant.item, e.error))
            return
        } catch (e: SharingApiException) {
            if (e.isTemporary) throw e
            return
        }
        if (share.metadata?.joint?.id in awaited) {
            received.add(share)
        } else {
            store.setStatus(share.id, FriendShare.Status.HELD)
        }
    }

    /** Held habits that turn out to be awaited, e.g. because they could not be read at first. */
    private suspend fun releaseHeld(received: MutableList<FriendShare>) {
        for (share in friends.heldShares()) {
            val pin = share.friendIn(pins.all()) ?: continue
            val joint = share.metadata?.joint?.id ?: continue
            if (joint in awaitedJoints(pin)) {
                friends.confirm(share)
                friends.refresh(share.copy(status = FriendShare.Status.ACTIVE))
                received.add(share)
            }
        }
    }

    /**
     * Unseals and redeems [grant] and stores the habit, after the user
     * confirmed it. [grant] must come from [sync].
     *
     * @throws FriendsException with [FriendsError.GRANT_UNSEAL_FAILED] if the grant is not sealed to this device.
     * @throws SharingApiException if the server refuses, e.g. `grant_expired`, `key_rotated`, `share_ended`.
     */
    suspend fun accept(grant: IncomingGrant): FriendShare {
        val item = grant.item
        val server = grant.serverUrl
        val key = try {
            FriendCrypto.openGrant(item.grant, item.shareId, item.keyRevision, identity.identityKeys())
        } catch (e: GrantUnsealException) {
            throw FriendsException(FriendsError.GRANT_UNSEAL_FAILED)
        }
        val redemption = identity.withSession(server) {
            inbox.redeemGrant(server, it, item.grantId, pins.ownDisplayName)
        }
        if (redemption.shareId != item.shareId) throw FriendsException(FriendsError.GRANT_INVALID)
        val existing = store.find(server, item.shareId)
        val followed = if (existing != null) {
            store.replaceGrant(existing.id, redemption, key, item.friendshipId)
            // A new key does not decide for the user.
            if (existing.status == FriendShare.Status.HELD) store.setStatus(existing.id, FriendShare.Status.HELD)
            existing.id
        } else {
            store.insert(
                server,
                Redemption(redemption.shareId, redemption.readerId, redemption.readerToken, redemption.status),
                key,
                now(),
                redemption.keyRevision,
                item.friendshipId
            ).id
        }
        friends.refresh(requireNotNull(store.findById(followed)))
        return requireNotNull(store.findById(followed))
    }

    /** Deletes a grant the user does not want, or a suspicious one; the sender is not told. */
    suspend fun discard(serverUrl: String, item: InboxItem) {
        identity.withSession(serverUrl) { inbox.discardGrant(serverUrl, it, item.grantId) }
    }

    private suspend fun discardQuietly(server: String, item: InboxItem) {
        try {
            discard(server, item)
        } catch (e: SharingApiException) {
            // It stays in the inbox and is looked at again next time.
        }
    }

    /** Checks that [item] is signed by a trusted device of the pinned friend it names. */
    private suspend fun verify(
        server: String,
        item: InboxItem,
        details: MutableMap<String, FriendshipDetail?>
    ): Check {
        val friend = pins.all().firstOrNull {
            it.serverUrl == server && it.state == FriendPin.State.PINNED && it.friendshipId == item.friendshipId
        } ?: return Check.Suspicious(FriendsError.FRIENDSHIP_NOT_FOUND)
        if (!FriendCrypto.isGrantShape(item.grant)) return Check.Suspicious(FriendsError.GRANT_INVALID)
        val detail = details.getOrPut(item.friendshipId) {
            try {
                identity.withSession(server) { friendships.getFriendship(server, it, item.friendshipId) }
            } catch (e: SharingApiException) {
                if (e.isTemporary) throw e
                null
            }
        } ?: return Check.Suspicious(FriendsError.FRIENDSHIP_NOT_FOUND)
        if (!detail.active) return Check.Suspicious(FriendsError.FRIENDSHIP_ENDED)
        val trusted = try {
            FriendTrust.trustedDevices(server, detail, friend)
        } catch (e: FriendsException) {
            return Check.Suspicious(e.error)
        }
        val sender = trusted[item.senderIdentityId] ?: return Check.Suspicious(FriendsError.GRANT_SENDER_UNVERIFIED)
        val senderFingerprint = FriendCrypto.fingerprintOfEncoded(sender.x25519PublicKey, sender.ed25519PublicKey)
            ?: return Check.Suspicious(FriendsError.GRANT_SENDER_UNVERIFIED)
        val message = FriendCrypto.grantSignatureMessage(
            server,
            item.shareId,
            item.keyRevision,
            senderFingerprint,
            identity.fingerprint(),
            item.grant
        )
        return if (FriendCrypto.verify(sender.ed25519PublicKey, message, item.senderSignature)) {
            Check.Verified(friend)
        } else {
            Check.Suspicious(FriendsError.GRANT_SENDER_UNVERIFIED)
        }
    }
}
