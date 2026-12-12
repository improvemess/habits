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

/** An entry as uploaded to the server: plain date and timestamp, sealed data. */
data class EntryUpload(
    val date: LocalDate,
    /** Sealed [SharedEntry], see [SharePayloads.sealEntry]. */
    val data: String,
    /** Epoch millis of the change on the device; the server keeps the latest. */
    val updatedAt: Long,
    val deviceId: String
)

/**
 * What `/.well-known/improvemess-habits-server` says about a server.
 *
 * @property features Optional features, e.g. [FEATURE_FRIENDS] (sharing with friends without a link).
 *   Servers that predate them omit the list.
 */
data class ServerInfo(val apiVersions: List<String>, val version: String, val features: List<String> = emptyList()) {
    val supportsFriends: Boolean get() = FEATURE_FRIENDS in features

    /** Whether friends can record entries, see [WritesApi]. */
    val supportsWrites: Boolean get() = FEATURE_WRITES in features

    companion object {
        const val FEATURE_FRIENDS = "friends-v1"
        const val FEATURE_WRITES = "writes-v1"
    }
}

/**
 * A person who can read a share: a friend who redeemed a grant, see [friendshipId],
 * or somebody who joined with an invite link of an older version of the app.
 */
data class Reader(
    val readerId: String,
    val displayName: String?,
    val lastSeenAt: String,
    /** The friendship a grant reader belongs to; null for an invite link. */
    val friendshipId: String? = null,
    /** The key revision the reader's token was issued for; null if the server does not say. */
    val keyRevision: Int? = null,
    /** Since when this reader has access, as ISO 8601; null if the server does not say. */
    val createdAt: String? = null
)

/** What the server answers to a key rotation. */
data class KeyRotated(val keyRevision: Int, val revision: Long)

/** A read-only subscription to one share, as a redeemed grant yields it. */
data class Redemption(val shareId: String, val readerId: String, val readerToken: String, val status: String)

/** An entry as a reader receives it: plain date and revision, sealed data. */
data class ReadEntry(val date: LocalDate, val data: String, val revision: Long)

/** What a reader receives for a share; [meta] is null once the share has ended. */
data class ShareContent(
    val status: String,
    val meta: String?,
    val entries: List<ReadEntry>,
    val revision: Long,
    /** `read`, and `write` if this device may record entries; empty on servers without writes. */
    val permissions: List<String> = emptyList()
)

/**
 * The calls of the sharing server (uhabits-server, API v1) that the owner's
 * devices need to keep shares up to date. Implemented per platform.
 *
 * @throws SharingApiException on any failure.
 */
interface SharingApi {
    /** Reads `/.well-known/uhabits-server`; needs no token. */
    suspend fun discover(serverUrl: String): ServerInfo

    /** Creates the owner; succeeds if it already exists with the same secret. */
    suspend fun createOwner(serverUrl: String, identity: OwnerIdentity)

    /** Registers this device and returns its device token. */
    suspend fun registerDevice(serverUrl: String, identity: OwnerIdentity, deviceId: String): String

    /** Creates a share with the sealed [meta] and returns its id. */
    suspend fun createShare(serverUrl: String, deviceToken: String, meta: String): String

    suspend fun putMeta(serverUrl: String, deviceToken: String, shareId: String, meta: String)

    /** At most [MAX_ENTRIES_PER_REQUEST] entries per call. */
    suspend fun putEntries(serverUrl: String, deviceToken: String, shareId: String, entries: List<EntryUpload>)

    suspend fun endShare(serverUrl: String, deviceToken: String, shareId: String)

    suspend fun heartbeat(serverUrl: String, deviceToken: String)

    suspend fun listReaders(serverUrl: String, deviceToken: String, shareId: String): List<Reader>

    suspend fun removeReader(serverUrl: String, deviceToken: String, shareId: String, readerId: String)

    /**
     * Revokes every reader token of the friend of [friendshipId] for the share and deletes the
     * pending grants. Stops new data; the friend keeps what they already decrypted and the key.
     */
    suspend fun removeFriendAccess(serverUrl: String, deviceToken: String, shareId: String, friendshipId: String)

    /**
     * Starts key revision [keyRevision] (the current one plus one) with the sealed [meta] of the
     * new key. The server deletes all entries; every reader of an older revision is stale.
     */
    suspend fun rotateKey(serverUrl: String, deviceToken: String, shareId: String, keyRevision: Int, meta: String): KeyRotated

    // Friends (readers)

    /** Reads a share; only entries changed after revision [since] are returned. */
    suspend fun readShare(serverUrl: String, readerToken: String, shareId: String, since: Long): ShareContent

    /** Stops following the share of [readerToken]. */
    suspend fun leaveShare(serverUrl: String, readerToken: String)

    companion object {
        const val MAX_ENTRIES_PER_REQUEST = 500
    }
}

/**
 * @property status HTTP status, or null if the server could not be reached.
 * @property kind What went wrong, so that the user sees more than "unreachable" (#97).
 */
class SharingApiException(
    val status: Int?,
    message: String,
    cause: Throwable? = null,
    val kind: Kind = if (status != null) Kind.HTTP else Kind.CONNECTION,
    /** The machine-readable `code` of the server's error answer, if it sent one. */
    val code: String? = null
) : Exception(message, cause) {

    enum class Kind {
        /** The server answered with an error status, see [status]. */
        HTTP,

        /** The host name could not be resolved (no network, VPN, Private DNS). */
        DNS,

        /** No secure connection: certificate, date and time, or a captive portal. */
        TLS,

        /** The server did not answer in time. */
        TIMEOUT,

        /** Any other failure to connect or to transfer the request. */
        CONNECTION,

        /** The server answered 2xx, but not with what API v1 describes. */
        INVALID_RESPONSE,

        /** The server URL cannot be turned into a request URL. */
        INVALID_URL
    }

    /**
     * The technical cause for the user, e.g. `UnknownHostException: Unable to
     * resolve host "example.com"`, or null for [Kind.HTTP] errors. Never
     * contains tokens: response excerpts are dropped and token-like words
     * are shortened.
     */
    val detail: String?
        get() {
            val first = cause ?: return null
            var root: Throwable = first
            repeat(MAX_CAUSES) { root = root.cause ?: return@repeat }
            return if (root === first) describe(first) else "${describe(first)} (caused by ${describe(root)})"
        }

    /** [code] as a known [FriendsError], or null. */
    val friendsError: FriendsError? get() = FriendsError.of(code)

    /** Worth trying again later: no connection, server error or rate limit. */
    val isTemporary: Boolean get() = status == null || status >= 500 || status == 429 || status == 408

    val isUnauthorized: Boolean get() = status == 401

    /** The share no longer exists on the server. */
    val isShareGone: Boolean get() = status == 404 || status == 410

    private companion object {
        const val MAX_CAUSES = 10
        const val MAX_MESSAGE = 200
        private val TOKEN = Regex("\\b(dt|rt)_[A-Za-z0-9_-]+")

        fun describe(t: Throwable): String {
            val name = t::class.simpleName ?: "Exception"
            val message = t.message
                // kotlinx.serialization appends an excerpt of the response, which may hold a token.
                ?.substringBefore("JSON input:")
                ?.replace(TOKEN, "$1_…")
                ?.trim()
                ?.take(MAX_MESSAGE)
            return if (message.isNullOrEmpty()) name else "$name: $message"
        }
    }
}

/**
 * Device tokens per server. Implementations must keep them outside the
 * database and outside backups: a token belongs to one device.
 */
interface DeviceTokenStore {
    fun get(serverUrl: String): String?
    fun put(serverUrl: String, token: String)
    fun remove(serverUrl: String)
}
