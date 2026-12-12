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

import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.io.Logging
import kotlin.time.Instant

/**
 * The sending side of recording entries in a friend's habit (section 17 of
 * `docs/link-less-sharing.md`): keeps the requests in [store], sends them and
 * reads the owner's answers. [sync] is meant to run in the background, on app
 * start and every 15 minutes while [hasPending]; every call is safe to repeat.
 *
 * A request is sealed and signed when it is sent, so one that the server
 * dropped, e.g. at a key rotation, goes out again with the same id and the
 * current key. An answer counts only if it is signed by a device that chains
 * to the pinned root of the owner.
 *
 * @param now epoch millis.
 * @param onQueued called after a new request, to schedule [sync].
 */
class WriteSender(
    private val store: OutboundWriteStore,
    private val friendStore: FriendStore,
    private val identity: IdentityService,
    private val friendships: FriendshipsApi,
    private val writes: WritesApi,
    private val sharingApi: SharingApi,
    private val pins: FriendPinStore,
    logging: Logging,
    private val now: () -> Long,
    private val onQueued: () -> Unit = {}
) {
    enum class Result { DONE, RETRY }

    private val logger = logging.getLogger("WriteSender")

    /**
     * Queues an entry for [share]; it survives restarts and is sent until it
     * expires. The caller offers only what the kind of the habit allows.
     *
     * @throws IllegalArgumentException if this device may not write to [share],
     *   or for a request that breaks a rule of [WriteRequest].
     */
    fun submit(
        share: FriendShare,
        date: LocalDate,
        op: WriteRequest.Op,
        entry: SharedEntry,
        timeOfDay: Int? = null
    ): OutboundWrite {
        require(share.canWrite && share.status == FriendShare.Status.ACTIVE) { "not allowed to write" }
        val createdAt = now()
        val write = OutboundWrite(
            requestId = randomUuidV4(),
            serverUrl = share.serverUrl,
            shareId = share.shareId,
            date = date,
            op = op,
            entry = entry,
            timeOfDay = timeOfDay,
            createdAt = createdAt,
            expiresAt = createdAt + WriteRequest.MAX_LIFETIME.inWholeMilliseconds
        )
        toRequest(write, share.keyRevision) // validates
        store.insert(write)
        onQueued()
        return write
    }

    /** Whether there is a request without an answer. */
    fun hasPending(): Boolean = store.findAll().any { it.isPending }

    /**
     * Sends what the server does not have and fetches the answers. An applied
     * request is looked at again until it expires, as the owner can undo it.
     */
    suspend fun sync(): Result {
        var result = Result.DONE
        val open = store.findAll().filter {
            it.isPending || (it.status == WriteAck.Status.APPLIED && now() <= it.expiresAt)
        }
        for ((server, onServer) in open.groupBy { it.serverUrl }) {
            try {
                if (!sharingApi.discover(server).supportsWrites) continue
            } catch (e: SharingApiException) {
                if (e.isTemporary) result = Result.RETRY
                continue
            }
            for ((shareId, ofShare) in onServer.groupBy { it.shareId }) {
                val share = friendStore.find(server, shareId) ?: continue
                try {
                    syncShare(share, ofShare)
                } catch (e: SharingApiException) {
                    logger.info("Writing to $shareId failed: ${e.status} ${e.message}")
                    if (e.isTemporary) result = Result.RETRY
                } catch (e: FriendsException) {
                    logger.error("Writing to $shareId failed: ${e.error}")
                }
            }
        }
        expire()
        return result
    }

    private suspend fun syncShare(share: FriendShare, open: List<OutboundWrite>) {
        val server = share.serverUrl
        val sent = identity.withSession(server) { writes.listSentWriteRequests(server, it, share.shareId) }
            .associateBy { it.requestId }
        for (write in open) {
            val onServer = sent[write.requestId]
            if (onServer != null) store.markSubmitted(write.requestId, now())
            val ack = onServer?.ack
            when {
                ack != null -> read(share, write, ack)
                !write.isPending -> {}
                now() > write.expiresAt -> store.setResult(write.requestId, WriteAck.Status.EXPIRED)
                onServer == null -> send(share, write)
            }
        }
    }

    private suspend fun send(share: FriendShare, write: OutboundWrite) {
        val owner = pinOf(share) ?: return
        val server = share.serverUrl
        val keys = identity.identityKeys()
        val payload = WritePayloads.sealRequest(share.key, toRequest(write, share.keyRevision))
        val message = FriendCrypto.writeSignatureMessage(
            server,
            share.shareId,
            share.keyRevision,
            keys.fingerprint,
            owner.fingerprint,
            write.requestId,
            payload
        )
        val upload = WriteRequestUpload(write.requestId, share.keyRevision, payload, keys.sign(message))
        try {
            identity.withSession(server) { writes.submitWriteRequest(server, it, share.shareId, upload) }
            store.markSubmitted(write.requestId, now())
        } catch (e: SharingApiException) {
            when {
                e.isTemporary || e.isUnauthorized -> throw e
                // Waits for the grant with the new key.
                e.friendsError == FriendsError.KEY_ROTATED -> {}
                e.friendsError == FriendsError.WRITE_NOT_ALLOWED ->
                    store.setResult(write.requestId, WriteAck.Status.REJECTED, WriteAck.Reason.NOT_ALLOWED)
                else -> {
                    logger.error("Request for ${share.shareId} refused: ${e.status} ${e.message}")
                    store.setResult(write.requestId, WriteAck.Status.REJECTED, WriteAck.Reason.OTHER)
                }
            }
        }
    }

    /** Stores the answer [sealed] to [write], if it really is the owner's. */
    private suspend fun read(share: FriendShare, write: OutboundWrite, sealed: SealedWriteAck) {
        val owner = pinOf(share) ?: return
        val friendshipId = owner.friendshipId ?: return
        val server = share.serverUrl
        val detail = identity.withSession(server) { friendships.getFriendship(server, it, friendshipId) }
        val signer = FriendTrust.trustedDevices(server, detail, owner)[sealed.signerIdentityId] ?: return
        val signerFingerprint = FriendCrypto.fingerprintOfEncoded(signer.x25519PublicKey, signer.ed25519PublicKey)
            ?: return
        val message = FriendCrypto.writeAckSignatureMessage(
            server,
            share.shareId,
            sealed.keyRevision,
            signerFingerprint,
            identity.fingerprint(),
            write.requestId,
            sealed.payload
        )
        if (!FriendCrypto.verify(signer.ed25519PublicKey, message, sealed.signature)) return
        val ack = try {
            WritePayloads.openAck(share.key, share.shareId, sealed.keyRevision, write.requestId, sealed.payload)
        } catch (e: ShareDecryptionException) {
            // Sealed with a newer key than this device has: read again after the grant.
            return
        } catch (e: SharePayloadException) {
            logger.error("Cannot read the answer for ${share.shareId}: ${e.message}")
            return
        }
        store.setResult(write.requestId, ack.status, ack.reason, ack.appliedValue)
    }

    /**
     * Gives up on requests that never reached the server in time. One that did
     * may have been answered, so it waits another lifetime for the answer.
     */
    private fun expire() {
        val grace = WriteRequest.MAX_LIFETIME.inWholeMilliseconds
        for (write in store.findAll().filter { it.isPending }) {
            val deadline = if (write.submittedAt == null) write.expiresAt else write.expiresAt + grace
            if (now() > deadline) store.setResult(write.requestId, WriteAck.Status.EXPIRED)
        }
    }

    private fun pinOf(share: FriendShare): FriendPin? =
        share.friendIn(pins.all())?.takeIf { it.state == FriendPin.State.PINNED }

    private fun toRequest(write: OutboundWrite, keyRevision: Int) = WriteRequest(
        requestId = write.requestId,
        shareId = write.shareId,
        keyRevision = keyRevision,
        date = write.date,
        op = write.op,
        entry = write.entry,
        createdAt = Instant.fromEpochMilliseconds(write.createdAt),
        expiresAt = Instant.fromEpochMilliseconds(write.expiresAt),
        timeOfDay = write.timeOfDay
    )
}
