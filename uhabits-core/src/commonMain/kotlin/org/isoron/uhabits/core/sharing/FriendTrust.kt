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

/** Which devices of a friend this device trusts, see section 3.6 and 5.5 of `docs/link-less-sharing.md`. */
internal object FriendTrust {
    /**
     * The devices of the friend whose keys chain to the pinned root: the root
     * itself and every device endorsed by a trusted device, checked with keys
     * and fingerprints computed here. Expired devices still count as
     * endorsers, because their endorsements stay valid.
     *
     * @throws FriendsException with [FriendsError.PEER_KEY_CHANGED] if the root is not the pinned one.
     */
    fun trustedDevices(server: String, detail: FriendshipDetail, friend: FriendPin): Map<String, FriendDevice> {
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
}
