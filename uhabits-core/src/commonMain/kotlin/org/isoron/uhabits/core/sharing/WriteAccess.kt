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

/**
 * Allows and forbids friends to record entries in a share (section 17.1 of
 * `docs/link-less-sharing.md`). The `ShareWriters` table of this device is what
 * counts; the permission on the server only keeps others from submitting.
 */
class WriteAccess(
    private val writers: ShareWriterStore,
    private val sharing: SharingApi,
    private val api: WritesApi,
    private val tokens: DeviceTokenSource,
    private val onAllowed: () -> Unit = {},
    private val now: () -> Long
) {
    /** Whether the server can relay entries (`writes-v1`). Needs a connection. */
    suspend fun isSupported(serverUrl: String): Boolean = sharing.discover(serverUrl).supportsWrites

    /** The permission of the friend for [share]; null means read-only. */
    fun find(share: Share, friendshipId: String): ShareWriter? =
        writers.find(share.serverUrl, share.shareId, friendshipId)

    /**
     * Lets [friend] record entries, [maxDaysBack] days including today. Nothing
     * is stored if the server refuses.
     *
     * @throws SharingApiException if the server cannot be reached or refuses.
     */
    suspend fun allow(share: Share, friend: FriendPin, maxDaysBack: Int = ShareWriter.DEFAULT_DAYS_BACK) {
        val friendshipId = requireNotNull(friend.friendshipId) { "not a friend yet" }
        tokens.withToken(share.serverUrl) { api.allowWrite(share.serverUrl, it, share.shareId, friendshipId) }
        writers.put(
            ShareWriter(share.serverUrl, share.shareId, friendshipId, friend.personId, now(), days(maxDaysBack))
        )
        onAllowed()
    }

    /** Changes how far back an allowed friend may write; only this device knows the number. */
    fun setMaxDaysBack(share: Share, friendshipId: String, maxDaysBack: Int) {
        val writer = find(share, friendshipId) ?: return
        writers.put(writer.copy(maxDaysBack = days(maxDaysBack)))
    }

    /**
     * Makes the friend read-only again. The local permission is removed first,
     * so that nothing is accepted any more even if the server cannot be told.
     *
     * @throws SharingApiException if the server cannot be reached or refuses.
     */
    suspend fun forbid(share: Share, friendshipId: String) {
        writers.remove(share.serverUrl, share.shareId, friendshipId)
        tokens.withToken(share.serverUrl) { api.forbidWrite(share.serverUrl, it, share.shareId, friendshipId) }
    }

    private fun days(value: Int): Int = value.coerceIn(ShareWriter.DEFAULT_DAYS_BACK, ShareWriter.MAX_DAYS_BACK)
}
