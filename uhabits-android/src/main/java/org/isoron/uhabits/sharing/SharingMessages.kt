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
package org.isoron.uhabits.sharing

import android.content.Context
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendsError
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.ServerCheck
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.core.sharing.SharingApiException.Kind
import java.net.URI

/** Host of a server URL for messages, or the URL itself if it has none. */
fun sharingHost(url: String): String = try {
    URI(url).host ?: url
} catch (e: Exception) {
    url
}

/**
 * What went wrong talking to [server], for the user, with the technical
 * cause in a second line (#97). The cause never contains tokens, see
 * [SharingApiException.detail].
 */
fun Context.sharingErrorMessage(e: SharingApiException, server: String): String {
    val host = sharingHost(server)
    val message = when (e.kind) {
        Kind.HTTP -> getString(R.string.share_error_failed, e.message)
        Kind.DNS -> getString(R.string.share_error_dns, host)
        Kind.TLS -> getString(R.string.share_error_tls, host)
        Kind.TIMEOUT -> getString(R.string.share_error_timeout, host)
        Kind.CONNECTION -> getString(R.string.share_error_unreachable)
        Kind.INVALID_RESPONSE -> getString(R.string.share_error_invalid_response, host)
        Kind.INVALID_URL -> getString(R.string.share_error_invalid_server)
    }
    val detail = e.detail ?: return message
    return message + "\n" + getString(R.string.share_error_detail, detail)
}

/** Message for a failed [ServerCheck]; null for [ServerCheck.Ok]. */
fun Context.serverCheckMessage(check: ServerCheck, server: String): String? = when (check) {
    is ServerCheck.Ok -> null
    ServerCheck.InvalidUrl -> getString(R.string.share_error_invalid_server)
    is ServerCheck.Unreachable -> sharingErrorMessage(check.error, server)
    is ServerCheck.Incompatible -> {
        val message = getString(R.string.share_error_incompatible, sharingHost(server))
        val detail = check.error?.let { it.detail ?: it.message }
        if (detail == null) message else message + "\n" + getString(R.string.share_error_detail, detail)
    }
}

/** What went wrong when sharing with a friend, or null for a code without a message of its own. */
fun Context.friendsErrorMessage(error: FriendsError?): String? = when (error) {
    FriendsError.PEER_KEY_CHANGED -> getString(R.string.share_friend_key_changed)
    FriendsError.KEY_REVISION_CONFLICT -> getString(R.string.share_friend_revision)
    FriendsError.OWNER_NOT_BOUND -> getString(R.string.share_friend_owner)
    FriendsError.SHARE_ENDED, FriendsError.SHARE_NOT_FOUND -> getString(R.string.share_friend_ended)
    FriendsError.FRIENDSHIP_ENDED, FriendsError.FRIENDSHIP_NOT_FOUND -> getString(R.string.fc_error_friendship_ended)
    FriendsError.IDENTITY_EXPIRED -> getString(R.string.fc_error_identity_expired)
    FriendsError.RATE_LIMITED -> getString(R.string.fc_error_rate_limited)
    else -> null
}

/** The name of a friend as the user knows them. */
fun Context.friendName(pin: FriendPin): String =
    pin.shownName ?: getString(if (pin.mcp) R.string.friends_ai_assistant else R.string.fc_unnamed)

fun Context.friendName(name: String?): String = name?.takeIf { it.isNotBlank() } ?: getString(R.string.fc_unnamed)

/** Message for a failed step on the friends screens, for [server]. */
fun Context.friendScreenError(e: Exception, server: String): String = when (e) {
    is FriendsException -> when (e.error) {
        FriendsError.FINGERPRINT_MISMATCH -> getString(R.string.fc_error_fingerprint_mismatch)
        FriendsError.PEER_KEY_CHANGED -> getString(R.string.fc_error_key_changed)
        FriendsError.INVALID_PUBLIC_KEY -> getString(R.string.fc_error_invalid_key)
        FriendsError.FRIEND_LINK_VERSION_UNSUPPORTED -> getString(R.string.fc_link_version)
        FriendsError.SAS_DOWNGRADED -> getString(R.string.fc_error_sas_downgraded)
        FriendsError.SAS_CONFLICT -> getString(R.string.friends_conflict)
        FriendsError.SAS_REFLECTION -> getString(R.string.friends_reflection)
        else -> getString(R.string.fc_link_invalid)
    }
    is SharingApiException -> when (e.friendsError) {
        FriendsError.FRIEND_CODE_NOT_FOUND -> getString(R.string.fc_error_code_not_found)
        FriendsError.FRIEND_CODE_EXPIRED -> getString(R.string.fc_error_code_expired)
        FriendsError.FRIEND_CODE_USED -> getString(R.string.fc_error_code_used)
        FriendsError.CANNOT_BEFRIEND_SELF -> getString(R.string.fc_error_self)
        FriendsError.ALREADY_FRIENDS -> getString(R.string.fc_error_already_friends)
        FriendsError.FRIEND_LIMIT_REACHED -> getString(R.string.fc_error_friend_limit)
        FriendsError.RATE_LIMITED -> getString(R.string.fc_error_rate_limited)
        FriendsError.FRIEND_REQUEST_NOT_PENDING,
        FriendsError.FRIEND_REQUEST_EXPIRED,
        FriendsError.FRIEND_REQUEST_NOT_FOUND -> getString(R.string.fc_error_request_gone)
        FriendsError.FRIENDSHIP_ENDED -> getString(R.string.fc_error_friendship_ended)
        FriendsError.IDENTITY_EXPIRED -> getString(R.string.fc_error_identity_expired)
        FriendsError.GRANT_EXPIRED -> getString(R.string.inbox_error_expired)
        FriendsError.GRANT_ALREADY_REDEEMED -> getString(R.string.inbox_error_redeemed)
        FriendsError.GRANT_NOT_FOUND -> getString(R.string.inbox_error_not_found)
        FriendsError.KEY_ROTATED -> getString(R.string.inbox_error_rotated)
        FriendsError.SHARE_ENDED -> getString(R.string.share_friend_ended)
        else ->
            if (e.status == 404 && e.code == null) {
                getString(R.string.fc_server_unsupported)
            } else {
                sharingErrorMessage(e, server)
            }
    }
    else -> e.message ?: e.toString()
}
