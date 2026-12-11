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

/** The outcome of [GrantService.shareWithFriend]. */
data class GrantsSent(
    val grants: List<UploadedGrant>,
    /** Active devices of the friend that were left out because their endorsement does not verify from the pinned key. */
    val skippedDevices: Int
)

/**
 * Shares a habit with a friend without an invite link (section 6.1 of
 * `docs/link-less-sharing.md`): the share key is sealed to the X25519 key of
 * each verified device of the friend, signed with this device's identity and
 * uploaded as a grant. habits-server never sees the key.
 *
 * Only devices whose keys chain to the **pinned** root key of the friend get a
 * grant; a friend whose key changed gets nothing (section 5.5).
 */
class GrantService(
    private val identity: IdentityService,
    private val friendships: FriendshipsApi,
    private val grants: GrantsApi,
    private val tokens: DeviceTokenSource
) {
    private val boundServers = mutableSetOf<String>()

    private class Recipient(val identityId: String, val x25519PublicKey: ByteArray, val fingerprint: String)

    /**
     * Seals the key of [share] at [keyRevision] to every verified, active
     * device of [friend] and uploads the grants. Sharing again with the same
     * friend replaces grants that are still pending.
     *
     * @throws FriendsException with [FriendsError.FRIENDSHIP_NOT_FOUND] if [friend] has no confirmed
     *   friendship, [FriendsError.FRIENDSHIP_ENDED] if it ended, [FriendsError.PEER_KEY_CHANGED] if the
     *   server reports other keys than the pinned ones and [FriendsError.IDENTITY_EXPIRED] if no verified
     *   active device is left.
     * @throws IllegalArgumentException if friend and share are on different servers.
     * @throws SharingApiException if the server refuses, e.g. `key_revision_conflict`, `share_ended`.
     */
    suspend fun shareWithFriend(share: Share, friend: FriendPin, keyRevision: Int = INITIAL_KEY_REVISION): GrantsSent {
        val server = FriendCrypto.canonicalServerUrl(share.serverUrl) ?: throw IllegalArgumentException("Invalid server URL")
        require(friend.serverUrl == server) { "The friend and the share are on different servers" }
        val friendshipId = friend.friendshipId
        if (friend.state != FriendPin.State.PINNED || friendshipId == null) {
            throw FriendsException(FriendsError.FRIENDSHIP_NOT_FOUND)
        }
        val detail = identity.withSession(server) { friendships.getFriendship(server, it, friendshipId) }
        if (!detail.active) throw FriendsException(FriendsError.FRIENDSHIP_ENDED)
        val trusted = trustedDevices(server, detail, friend)
        val recipients = detail.devices.filter { it.active && it.identityId in trusted }
            .mapNotNull { device ->
                val key = FriendCrypto.decodePublicKeyOrNull(device.x25519PublicKey) ?: return@mapNotNull null
                val fingerprint = FriendCrypto.fingerprintOfEncoded(device.x25519PublicKey, device.ed25519PublicKey)
                    ?: return@mapNotNull null
                Recipient(device.identityId, key, fingerprint)
            }
        if (recipients.isEmpty()) throw FriendsException(FriendsError.IDENTITY_EXPIRED)
        val skipped = detail.devices.count { it.active && it.identityId !in trusted }

        val sender = identity.ensureRegistered(server)
        bindOwner(share.serverUrl, server)
        val keys = identity.identityKeys()
        val uploads = recipients.map { recipient ->
            val grant = FriendCrypto.sealGrant(
                share.key,
                share.shareId,
                keyRevision,
                recipient.x25519PublicKey,
                recipient.fingerprint
            )
            val message = FriendCrypto.grantSignatureMessage(
                server,
                share.shareId,
                keyRevision,
                keys.fingerprint,
                recipient.fingerprint,
                grant
            )
            GrantUpload(recipient.identityId, grant, keys.sign(message))
        }
        val uploaded = tokens.withToken(share.serverUrl) { token ->
            uploads.chunked(MAX_GRANTS_PER_REQUEST).flatMap {
                grants.uploadGrants(share.serverUrl, token, friendshipId, share.shareId, keyRevision, sender.identityId, it)
            }
        }
        return GrantsSent(uploaded, skipped)
    }

    /** Grants of [share] that wait for the friends' devices to fetch them. */
    suspend fun pending(share: Share): List<PendingGrant> =
        tokens.withToken(share.serverUrl) { grants.listShareGrants(share.serverUrl, it, share.shareId) }

    /**
     * The devices of the friend whose keys chain to the pinned root: the root
     * itself and every device endorsed by a trusted device (section 3.6),
     * checked with keys and fingerprints computed here. Expired devices still
     * count as endorsers, because their endorsements stay valid.
     */
    private fun trustedDevices(server: String, detail: FriendshipDetail, friend: FriendPin): Map<String, FriendDevice> {
        val root = detail.root ?: throw FriendsException(FriendsError.IDENTITY_NOT_FOUND)
        val rootFingerprint = FriendCrypto.fingerprintOfEncoded(root.x25519PublicKey, root.ed25519PublicKey)
            ?: throw FriendsException(FriendsError.INVALID_PUBLIC_KEY)
        if (PinDecision.of(friend, rootFingerprint) != PinDecision.SAME) throw FriendsException(FriendsError.PEER_KEY_CHANGED)
        val trusted = linkedMapOf(root.identityId to root)
        var changed = true
        while (changed) {
            changed = false
            for (device in detail.devices) {
                if (device.identityId in trusted) continue
                val endorsement = device.endorsement ?: continue
                val endorser = trusted[endorsement.endorserIdentityId] ?: continue
                val endorserFingerprint = FriendCrypto.fingerprintOfEncoded(endorser.x25519PublicKey, endorser.ed25519PublicKey)
                    ?: continue
                val fingerprint = FriendCrypto.fingerprintOfEncoded(device.x25519PublicKey, device.ed25519PublicKey) ?: continue
                val message = FriendCrypto.endorsementMessage(server, endorserFingerprint, fingerprint)
                if (FriendCrypto.verify(endorser.ed25519PublicKey, message, endorsement.signature)) {
                    trusted[device.identityId] = device
                    changed = true
                }
            }
        }
        return trusted
    }

    /** Joins this device's identity to the owner of the share, once per server and run; the server accepts it again. */
    private suspend fun bindOwner(shareServer: String, canonicalServer: String) {
        if (canonicalServer in boundServers) return
        tokens.withToken(shareServer) { identity.bindOwner(canonicalServer, it) }
        boundServers.add(canonicalServer)
    }

    companion object {
        /**
         * Every share starts at key revision 1. Key rotation (habits-server#29)
         * is not implemented in the app yet; the server answers
         * `key_revision_conflict` if the share has moved on.
         */
        const val INITIAL_KEY_REVISION = 1
        const val MAX_GRANTS_PER_REQUEST = 10
    }
}
