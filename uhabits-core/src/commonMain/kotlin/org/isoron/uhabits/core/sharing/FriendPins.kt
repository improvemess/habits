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
 * A friend's public keys as this device pinned them (trust on first use,
 * section 5.5 of `docs/link-less-sharing.md`). The keys are those of the
 * friend's **root** identity; a different key later is never accepted
 * silently.
 */
data class FriendPin(
    val serverUrl: String,
    /** The person's id on [serverUrl]; for the root identity it equals the identity id. */
    val personId: String,
    val x25519PublicKey: String,
    val ed25519PublicKey: String,
    /** Canonical fingerprint, computed by this device from the keys. */
    val fingerprint: String,
    val displayName: String?,
    val pinnedAt: Long,
    val state: State,
    /** Null until the friendship exists. */
    val friendshipId: String?,
    /** The user compared the fingerprint with the friend in person. */
    val verified: Boolean,
    /**
     * The friend is an MCP server (an AI assistant such as Claude acting as a
     * friend). It can read the habits shared with it while a request of its
     * user is processed, so the app says so. Chosen by the user; a friends link
     * with `kind=mcp` only preselects it.
     */
    val mcp: Boolean = false,
    /** The name the user gave this friend on this device; [displayName] is what the friend chose. */
    val localName: String? = null,
    /** The seven indices of the emoji check with this friend, see [EmojiVerification]; null if there was none. */
    val emojiIndices: List<Int>? = null,
    /** Why there are no [emojiIndices]; null while the check can still happen. */
    val digitsReason: DigitsReason? = null,
    /** Whether an entry this friend records is announced by a notification (#373). */
    val notifyEntries: Boolean = true
) {
    /** The name to show: the user's own label first, else what the friend chose; null without either. */
    val shownName: String? get() = localName?.takeIf { it.isNotBlank() } ?: displayName?.takeIf { it.isNotBlank() }

    enum class State(val value: String) {
        /** A request was sent; the issuer's keys are pinned for now and dropped if the request fails. */
        PROVISIONAL("provisional"),
        PINNED("pinned");

        companion object {
            fun of(value: String): State = entries.firstOrNull { it.value == value } ?: PINNED
        }
    }
}

/** What to do with keys seen for a person, given the pin this device has for them (section 5.5 of the spec). */
enum class PinDecision {
    /** No pin yet: pin after the user compared the fingerprint. */
    NEW,

    /** The pinned keys are the keys seen. */
    SAME,

    /** Other keys than the pinned ones: never accepted silently. */
    CHANGED;

    companion object {
        /** [fingerprint] is the canonical fingerprint computed from the keys that were seen. */
        fun of(existing: FriendPin?, fingerprint: String): PinDecision = when {
            existing == null -> NEW
            existing.fingerprint == fingerprint -> SAME
            else -> CHANGED
        }
    }
}

/**
 * Where [FriendPin]s are kept. A friendship belongs to the identity of this
 * device, so implementations keep pins outside of backups, like
 * [IdentityKeyStorage] and [IdentityRegistrations].
 */
interface FriendPinStore {
    fun all(): List<FriendPin>
    fun find(serverUrl: String, personId: String): FriendPin?
    fun put(pin: FriendPin)
    fun remove(serverUrl: String, personId: String)

    /** The name this person chose to show to friends; null if none was chosen yet. */
    var ownDisplayName: String?

    /** Forgets everything, e.g. when the identity is deleted. */
    fun clear()
}
