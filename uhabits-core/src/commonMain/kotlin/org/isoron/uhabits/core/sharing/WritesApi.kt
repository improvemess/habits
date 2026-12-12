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

/** A sealed and signed write request as submitted, see [WritePayloads] and [FriendCrypto.writeSignatureMessage]. */
data class WriteRequestUpload(
    val requestId: String,
    val keyRevision: Int,
    val payload: String,
    val signature: String
)

/** The owner's answer as the sender receives it. Trust it only after verifying [signature]. */
data class SealedWriteAck(
    val keyRevision: Int,
    val signerIdentityId: String,
    val payload: String,
    val signature: String,
    val ackedAt: String
)

/** A request of the caller as the server stores it; [ack] is null while it is pending. */
data class SentWriteRequest(
    val writeRequestId: String,
    val requestId: String,
    val shareId: String,
    val keyRevision: Int,
    val payload: String,
    val signature: String,
    /** Server time, as ISO 8601. */
    val createdAt: String,
    val ack: SealedWriteAck?
)

/** A request waiting for the owner's decision. Nothing in it is verified yet. */
data class PendingWriteRequest(
    val writeRequestId: String,
    val requestId: String,
    val shareId: String,
    val friendshipId: String,
    val senderIdentityId: String,
    val keyRevision: Int,
    val payload: String,
    val signature: String,
    /** Server time, as ISO 8601. */
    val createdAt: String
)

/** A sealed and signed answer, see [WritePayloads] and [FriendCrypto.writeAckSignatureMessage]. */
data class WriteAckUpload(
    val signerIdentityId: String,
    /** The current key revision, with which [payload] is sealed. */
    val keyRevision: Int,
    val payload: String,
    val signature: String
)

/**
 * The write permission and write request calls of habits-server (feature
 * `writes-v1`, see [ServerInfo.supportsWrites]; `docs/link-less-sharing.md`,
 * section 17). Implemented per platform. The server only relays: the owner's
 * device decides.
 *
 * @throws SharingApiException on any failure; [SharingApiException.friendsError] has the server's code.
 */
interface WritesApi {
    /** Lets the friend of [friendshipId] submit write requests for the share; repeating it is harmless. */
    suspend fun allowWrite(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String)

    /** Forbids it again and drops the friend's pending requests; also fine if it was not allowed. */
    suspend fun forbidWrite(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String)

    /** Submits a request. Repeating a request id returns the stored request and changes nothing. */
    suspend fun submitWriteRequest(
        serverUrl: String,
        sessionToken: String,
        shareId: String,
        request: WriteRequestUpload
    ): SentWriteRequest

    /** The caller's own requests of the share with their answers. */
    suspend fun listSentWriteRequests(serverUrl: String, sessionToken: String, shareId: String): List<SentWriteRequest>

    /** The pending requests of all shares of the owner, oldest first, at most 200. */
    suspend fun listPendingWriteRequests(serverUrl: String, deviceToken: String): List<PendingWriteRequest>

    /** Answers a request. The first answer wins; only its signer may replace it (for `undone`). */
    suspend fun acknowledgeWriteRequest(
        serverUrl: String,
        deviceToken: String,
        writeRequestId: String,
        ack: WriteAckUpload
    )
}
