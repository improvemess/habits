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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FriendShareTest {
    private val server = "https://h.example"

    private fun share(friendshipId: String?) = FriendShare(
        id = 1,
        serverUrl = server,
        shareId = "share",
        key = ShareKey.generate(),
        readerId = "reader",
        readerToken = "token",
        status = FriendShare.Status.ACTIVE,
        revision = 0,
        metadata = null,
        friendshipId = friendshipId
    )

    private fun pin(name: String, friendshipId: String, serverUrl: String = server) = FriendPin(
        serverUrl = serverUrl,
        personId = name,
        x25519PublicKey = "x",
        ed25519PublicKey = "ed",
        fingerprint = "1",
        displayName = name,
        pinnedAt = 0,
        state = FriendPin.State.PINNED,
        friendshipId = friendshipId,
        verified = false
    )

    @Test
    fun findsTheFriendOfTheFriendship() {
        val pins = listOf(pin("alice", "f1"), pin("bob", "f2"))
        assertEquals("bob", share("f2").friendIn(pins)?.displayName)
    }

    @Test
    fun doesNotMixUpServers() {
        assertNull(share("f1").friendIn(listOf(pin("alice", "f1", "https://other.example"))))
    }

    @Test
    fun hasNoFriendWithoutFriendshipOrPin() {
        assertNull(share(null).friendIn(listOf(pin("alice", "f1"))))
        assertNull(share("gone").friendIn(listOf(pin("alice", "f1"))))
    }
}
