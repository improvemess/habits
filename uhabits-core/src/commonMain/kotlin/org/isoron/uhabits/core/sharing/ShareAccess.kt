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

import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit

/** A friend a share could not be renewed for; the friend can be given the key again with a new grant. */
data class RenewalFailure(val friendshipId: String, val name: String?, val error: FriendsError?)

/** The outcome of [ShareAccess.renewKey]. */
data class KeyRenewal(
    val keyRevision: Int,
    /** Names of the friends who got a grant for the new key (some may be unnamed). */
    val regranted: List<String?>,
    val failed: List<RenewalFailure>,
    /** People who joined with an invite link of an older version: they cannot get the new key and stay locked out. */
    val linkReadersLeft: Int
)

/**
 * Takes access away from friends (section 7 of `docs/link-less-sharing.md`).
 *
 * [revokeFriend] stops **new data** for one friend. It cannot take back what
 * the friend already decrypted, and the friend keeps the old share key. Only
 * [renewKey] excludes for real: it moves the share to a new key, uploads
 * everything again and gives the new key to the friends who remain.
 */
class ShareAccess(
    private val store: ShareStore,
    private val api: SharingApi,
    private val grants: GrantService,
    private val pins: FriendPinStore,
    private val tokens: DeviceTokenSource,
    private val writers: ShareWriterStore,
    private val now: () -> Long,
    private val metadataSource: ShareMetadataSource = ShareMetadataSource.PLAIN,
    private val onOutboxChanged: () -> Unit = {}
) {
    /** Revokes the reader tokens of [friendshipId] for [share] and deletes their pending grants and write permission. Harmless to repeat. */
    suspend fun revokeFriend(share: Share, friendshipId: String) {
        tokens.withToken(share.serverUrl) { api.removeFriendAccess(share.serverUrl, it, share.shareId, friendshipId) }
        writers.remove(share.serverUrl, share.shareId, friendshipId)
    }

    /**
     * Moves [share] to a new key: seals the master data with it, tells the
     * server (which deletes all entries), queues every entry for upload with the
     * new key and sends grants of the new revision to every friend who still
     * has access. Revoke friends **first**: the friends found on the server
     * afterwards are the ones who remain.
     *
     * The new key is stored before the server is asked, so that no upload can
     * be sealed with the old one; if the server refuses, the old key is back.
     *
     * @throws SharingApiException if the server refuses the rotation, e.g. `key_revision_conflict`.
     */
    suspend fun renewKey(habit: Habit, share: Share): KeyRenewal {
        val remaining = tokens.withToken(share.serverUrl) { api.listReaders(share.serverUrl, it, share.shareId) }
        val waiting = grants.pending(share)
        val friendshipIds = (remaining.mapNotNull { it.friendshipId } + waiting.map { it.friendshipId }).distinct()
        val linkReaders = remaining.count { it.friendshipId == null }

        val newKey = ShareKey.generate()
        val revision = share.keyRevision + 1
        val metadata = metadataSource.metadataOf(habit, share.historyStart)
        val sealed = SharePayloads.sealMetadata(newKey, share.shareId, metadata)
        store.rotateKey(share.id, newKey, revision)
        try {
            tokens.withToken(share.serverUrl) { api.rotateKey(share.serverUrl, it, share.shareId, revision, sealed) }
        } catch (e: Exception) {
            store.rotateKey(share.id, share.key, share.keyRevision)
            throw e
        }

        val time = now()
        // The rotation deleted every entry on the server: send them all again, sealed with the new key.
        for (entry in habit.originalEntries.getKnown()) {
            if (entry.date < share.historyStart || entry.value == Entry.UNKNOWN) continue
            store.enqueue(OutboxItem(share.id, OutboxItem.Kind.ENTRY, entry.date, time))
        }
        // Also the days that only carry a joint result
        for (date in store.jointDays(share.id).keys) {
            store.enqueue(OutboxItem(share.id, OutboxItem.Kind.ENTRY, date, time))
        }
        onOutboxChanged()

        val renewed = requireNotNull(store.findById(share.id))
        val server = FriendCrypto.canonicalServerUrl(share.serverUrl)
        val regranted = mutableListOf<String?>()
        val failed = mutableListOf<RenewalFailure>()
        for (friendshipId in friendshipIds) {
            val pin = pins.all().firstOrNull {
                it.friendshipId == friendshipId && it.serverUrl == server && it.state == FriendPin.State.PINNED
            }
            if (pin == null) {
                failed.add(RenewalFailure(friendshipId, null, FriendsError.FRIENDSHIP_NOT_FOUND))
                continue
            }
            try {
                grants.shareWithFriend(renewed, pin, revision)
                regranted.add(pin.displayName)
            } catch (e: FriendsException) {
                failed.add(RenewalFailure(friendshipId, pin.displayName, e.error))
            } catch (e: SharingApiException) {
                failed.add(RenewalFailure(friendshipId, pin.displayName, e.friendsError))
            }
        }
        return KeyRenewal(revision, regranted, failed, linkReaders)
    }
}
