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
 * The error codes of link-less sharing: the `code` of habits-server answers and
 * the client-side conditions, with the same strings (docs/link-less-sharing.md
 * of habits-server, section 10). Codes are stable API; the server's messages
 * are not, so the app shows its own text per code.
 */
enum class FriendsError(val code: String) {
    // Server answers
    INVITE_NOT_FOUND("invite_not_found"),
    INVITE_ALREADY_REDEEMED("invite_already_redeemed"),
    INVITE_EXPIRED("invite_expired"),
    SHARE_ENDED("share_ended"),
    INVALID_PUBLIC_KEY("invalid_public_key"),
    ENDORSEMENT_INVALID("endorsement_invalid"),
    GRANT_INVALID("grant_invalid"),
    SIGNATURE_INVALID("signature_invalid"),
    SESSION_EXPIRED("session_expired"),
    ACCESS_REVOKED("access_revoked"),
    READER_EXPIRED("reader_expired"),
    IDENTITY_NOT_FOUND("identity_not_found"),
    CHALLENGE_NOT_FOUND("challenge_not_found"),
    FRIEND_CODE_NOT_FOUND("friend_code_not_found"),
    FRIEND_REQUEST_NOT_FOUND("friend_request_not_found"),
    FRIENDSHIP_NOT_FOUND("friendship_not_found"),
    GRANT_NOT_FOUND("grant_not_found"),
    SHARE_NOT_FOUND("share_not_found"),
    IDENTITY_EXISTS("identity_exists"),
    IDENTITY_LIMIT_REACHED("identity_limit_reached"),
    OWNER_NOT_BOUND("owner_not_bound"),
    CANNOT_BEFRIEND_SELF("cannot_befriend_self"),
    ALREADY_FRIENDS("already_friends"),
    FRIEND_LIMIT_REACHED("friend_limit_reached"),
    FRIEND_REQUEST_NOT_PENDING("friend_request_not_pending"),
    KEY_REVISION_CONFLICT("key_revision_conflict"),
    KEY_ROTATED("key_rotated"),
    IDENTITY_EXPIRED("identity_expired"),
    CHALLENGE_EXPIRED("challenge_expired"),
    FRIEND_CODE_EXPIRED("friend_code_expired"),
    FRIEND_CODE_USED("friend_code_used"),
    FRIEND_REQUEST_EXPIRED("friend_request_expired"),
    FRIENDSHIP_ENDED("friendship_ended"),
    GRANT_ALREADY_REDEEMED("grant_already_redeemed"),
    GRANT_EXPIRED("grant_expired"),
    RATE_LIMITED("rate_limited"),
    SAS_ALREADY_REVEALED("sas_already_revealed"),
    SAS_UNAVAILABLE("sas_unavailable"),
    WRITE_NOT_ALLOWED("write_not_allowed"),
    WRITE_REQUEST_NOT_FOUND("write_request_not_found"),
    REQUEST_ID_CONFLICT("request_id_conflict"),
    WRITE_ALREADY_ACKED("write_already_acked"),

    // Client-side conditions
    FINGERPRINT_MISMATCH("fingerprint_mismatch"),
    PEER_KEY_CHANGED("peer_key_changed"),
    GRANT_UNSEAL_FAILED("grant_unseal_failed"),
    GRANT_SENDER_UNVERIFIED("grant_sender_unverified"),
    FRIEND_LINK_INVALID("friend_link_invalid"),
    FRIEND_LINK_VERSION_UNSUPPORTED("friend_link_version_unsupported"),

    /** The link or the response lost the emoji check on the way. */
    SAS_DOWNGRADED("sas_downgraded"),
    SAS_COMMITMENT_MISMATCH("sas_commitment_mismatch"),
    SAS_CONFLICT("sas_conflict"),
    SAS_REFLECTION("sas_reflection");

    companion object {
        /** The error for [code], or null for a missing or unknown code. */
        fun of(code: String?): FriendsError? = entries.firstOrNull { it.code == code }
    }
}

/** Thrown for the client-side conditions of [FriendsError] that no server answer reports. */
class FriendsException(val error: FriendsError, message: String = error.code) : Exception(message)
