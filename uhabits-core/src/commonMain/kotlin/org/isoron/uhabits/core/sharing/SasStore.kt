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
 * What the creator of a friend code keeps for the emoji check: its value
 * `rI` behind the [commitment], and the one request it was revealed to.
 */
data class SasIssuerRecord(
    val serverUrl: String,
    val code: String,
    val ownFingerprint: String,
    val issuerNonce: String,
    val commitment: String,
    val createdAt: Long,
    /** The lock, set once: the only requester this value is ever used for. */
    val lockedFingerprint: String? = null,
    val lockedNonce: String? = null
)

/** What the sender of a request keeps until the friend revealed its value. */
data class SasRequesterRecord(
    val serverUrl: String,
    /** Fingerprint of the issuer's keys as resolved and pinned. */
    val issuerFingerprint: String,
    val code: String,
    val commitment: String,
    val requesterNonce: String
)

/**
 * Where the values of the emoji check are kept (section 3.8). They belong to
 * the identity of this device: implementations keep them outside of backups and
 * write them **durably** before the methods return.
 */
interface SasStore {
    fun issuers(): List<SasIssuerRecord>
    fun putIssuer(record: SasIssuerRecord)
    fun removeIssuer(commitment: String)

    /**
     * Atomically locks the record of [commitment] to the requester, unless it is
     * locked already, and returns the stored record with whatever lock it has
     * now; null if this device has no such record.
     *
     * @throws IllegalStateException if the lock cannot be stored: then nothing may be revealed.
     */
    fun lockOnce(commitment: String, requesterFingerprint: String, requesterNonce: String): SasIssuerRecord?

    fun requester(serverUrl: String, issuerFingerprint: String): SasRequesterRecord?
    fun putRequester(record: SasRequesterRecord)
    fun removeRequester(serverUrl: String, issuerFingerprint: String)

    /** Whether [serverUrl] ever kept a commitment, so that dropping it now is worth a warning. */
    fun hasOffered(serverUrl: String): Boolean
    fun setOffered(serverUrl: String)

    /** How often the emojis of this person did not match. */
    fun mismatches(fingerprint: String): Int
    fun addMismatch(fingerprint: String)

    /** Forgets everything, e.g. when the identity is deleted. */
    fun clear()
}

/** Why the safety numbers are compared instead of emojis. Never happens silently. */
enum class DigitsReason(val code: String) {
    /** The friend's app or the server does not offer the emoji check. */
    NOT_OFFERED("not-offered"),

    /** The request came without the emoji check: an older app, or the server removed it. */
    NO_VERIFICATION("no-verification"),

    /** The request lacks the friend's random value. */
    NO_REQUESTER_VALUE("no-requester-value"),

    /** The request belongs to a code this device did not create (or another device of this person). */
    UNKNOWN_COMMITMENT("unknown-commitment"),

    /** The request was accepted, but the value was never revealed: the emoji check did not happen. */
    NOT_REVEALED("not-revealed");

    companion object {
        fun of(code: String?): DigitsReason? = entries.firstOrNull { it.code == code }
    }
}

/** The state of the emoji check of one incoming request. */
sealed class SasCheck {
    /** Both sides can compare the emojis of [indices]. */
    data class Emojis(val indices: List<Int>) : SasCheck()

    data class Digits(val reason: DigitsReason) : SasCheck()

    /** `sas_conflict`: the commitment was used for other keys or another value. Do not accept. */
    data object Conflict : SasCheck()

    /** `sas_reflection`: the request uses this device's own keys. Do not accept. */
    data object Reflection : SasCheck()

    /** The value could not be revealed yet (no connection, or it could not be stored); try again. */
    data object NotReady : SasCheck()
}
