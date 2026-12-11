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

/** A grant waiting in this device's inbox, as the server delivers it (section 9.4 of `docs/link-less-sharing.md`). */
data class InboxItem(
    val grantId: String,
    val friendshipId: String,
    val shareId: String,
    val keyRevision: Int,
    /** The `g1.` string, see [FriendCrypto.openGrant]. */
    val grant: String,
    val senderIdentityId: String,
    /** The sender's signature, see [FriendCrypto.grantSignatureMessage]. */
    val senderSignature: String,
    val createdAt: String,
    val expiresAt: String
)

/** The reader token a redeemed grant yields; shown by the server only once. */
data class GrantRedemption(
    val shareId: String,
    val readerId: String,
    val readerToken: String,
    val keyRevision: Int,
    val status: String
)

/**
 * The recipient side of grants on habits-server: the inbox of this device.
 * Every call needs an identity session, see [IdentityService.withSession].
 * Implemented per platform.
 *
 * @throws SharingApiException on any failure; [SharingApiException.friendsError] has the server's code.
 */
interface InboxApi {
    /** Grants addressed to this device that were not redeemed, oldest first, at most 200. */
    suspend fun listInbox(serverUrl: String, sessionToken: String): List<InboxItem>

    /** Single use: deletes the grant on the server and returns the reader token. */
    suspend fun redeemGrant(
        serverUrl: String,
        sessionToken: String,
        grantId: String,
        displayName: String?
    ): GrantRedemption

    /** Deletes a grant this device cannot verify or does not want. Nothing is revealed to the sender. */
    suspend fun discardGrant(serverUrl: String, sessionToken: String, grantId: String)
}
