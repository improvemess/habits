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

/** One sealed grant for one device of the recipient, see section 9.4 of `docs/link-less-sharing.md`. */
data class GrantUpload(
    /** The recipient device. */
    val identityId: String,
    /** The `g1.` string, see [FriendCrypto.sealGrant]. */
    val grant: String,
    /** The sharer's signature, see [FriendCrypto.grantSignatureMessage]. */
    val signature: String
)

data class UploadedGrant(val grantId: String, val identityId: String, val expiresAt: String)

/** A grant waiting in a friend's inbox, as the owner sees it (no ciphertext). */
data class PendingGrant(
    val grantId: String,
    val friendshipId: String,
    val identityId: String,
    val keyRevision: Int,
    val createdAt: String,
    val expiresAt: String
)

/**
 * The owner side of grants on habits-server: upload sealed key grants for a
 * friend's devices and list the pending ones. Receiving grants (inbox and
 * redeem) is a separate concern. Implemented per platform; the contract is
 * `docs/link-less-sharing.md` (grants and inbox, #28 of habits-server).
 *
 * @throws SharingApiException on any failure; [SharingApiException.friendsError] has the server's code.
 */
interface GrantsApi {
    /**
     * Uploads up to 10 grants of [shareId] at [keyRevision] for the devices of
     * the friend of [friendshipId]. A grant replaces a pending one of the same
     * share and device. [senderIdentityId] is the signing device of the sharer.
     */
    suspend fun uploadGrants(
        serverUrl: String,
        deviceToken: String,
        friendshipId: String,
        shareId: String,
        keyRevision: Int,
        senderIdentityId: String,
        grants: List<GrantUpload>
    ): List<UploadedGrant>

    suspend fun listShareGrants(serverUrl: String, deviceToken: String, shareId: String): List<PendingGrant>
}

/** Device tokens of the owner for a sharing server, see [ServerSessions]. */
interface DeviceTokenSource {
    /** Runs [block] with a device token for [server]. */
    suspend fun <T> withToken(server: String, block: suspend (String) -> T): T
}
