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

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.isoron.platform.time.LocalDate
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * What a friend wants to record (section 17.3 of the spec). The constructor
 * enforces the rules that do not depend on the kind of the habit; those that
 * do are for the owner to check.
 */
data class WriteRequest(
    /** Lowercase UUID v4, drawn once per intended write and reused for every retry. */
    val requestId: String,
    val shareId: String,
    val keyRevision: Int,
    /** A calendar day of the owner. */
    val date: LocalDate,
    val op: Op,
    /** State and value; there is no `SKIP`. */
    val entry: SharedEntry,
    val createdAt: Instant,
    val expiresAt: Instant,
    /** Minutes since midnight at which the habit was done. */
    val timeOfDay: Int? = null
) {
    enum class Op(val code: String) {
        SET("set"),
        ADD("add")
    }

    init {
        require(isUuidV4(requestId)) { "invalid request id" }
        require(entry.state != SharedEntry.State.SKIP) { "a skip cannot be written" }
        require(entry.value == null || entry.value in 0.0..MAX_VALUE) { "value out of range" }
        require(op != Op.ADD || (entry.value != null && entry.value > 0)) { "add needs a positive value" }
        require(timeOfDay == null || timeOfDay in 0..MAX_TIME_OF_DAY) { "time of day out of range" }
        require(
            timeOfDay == null || entry.state == SharedEntry.State.YES || entry.state == SharedEntry.State.VALUE
        ) { "time of day only with YES or VALUE" }
        require(createdAt < expiresAt && expiresAt <= createdAt + MAX_LIFETIME) { "invalid lifetime" }
    }

    companion object {
        const val MAX_VALUE = 1_000_000.0
        private const val MAX_TIME_OF_DAY = 24 * 60 - 1
        val MAX_LIFETIME = 7.days
    }
}

/** The owner's answer to a [WriteRequest] (section 17.5 of the spec). */
data class WriteAck(
    val requestId: String,
    val status: Status,
    /** Set exactly for [Status.REJECTED]. */
    val reason: Reason? = null,
    /** For an applied `VALUE` request: the value of the day afterwards. */
    val appliedValue: Double? = null
) {
    enum class Status(val code: String) {
        APPLIED("applied"),
        REJECTED("rejected"),
        CONFLICT("conflict"),
        SUPERSEDED("superseded"),
        EXPIRED("expired"),
        UNDONE("undone")
    }

    enum class Reason(val code: String) {
        KEY_ROTATED("key_rotated"),
        INVALID("invalid"),
        NOT_ALLOWED("not_allowed"),
        HABIT_ARCHIVED("habit_archived"),
        DATE("date"),
        LIMIT_REACHED("limit_reached"),

        /** A code this version does not know. */
        OTHER("other")
    }

    init {
        require((status == Status.REJECTED) == (reason != null)) { "reason is set exactly for rejected" }
        require(appliedValue == null || status == Status.APPLIED) { "appliedValue only with applied" }
    }
}

/**
 * The plaintexts of write requests and acknowledgements and their sealing with
 * the share key. Sealing alone proves nothing about the author, as every
 * reader has the key: always verify the signature too, see
 * [FriendCrypto.writeSignatureMessage] and [FriendCrypto.writeAckSignatureMessage].
 */
object WritePayloads {
    const val VERSION = 1

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    fun encodeRequest(request: WriteRequest): String = json.encodeToString(
        RequestV1.serializer(),
        RequestV1(
            v = VERSION,
            requestId = request.requestId,
            shareId = request.shareId,
            keyRevision = request.keyRevision,
            date = request.date.toCSVString(),
            op = request.op.code,
            state = request.entry.state.name,
            value = request.entry.value,
            timeOfDay = request.timeOfDay,
            createdAt = request.createdAt.toString(),
            expiresAt = request.expiresAt.toString()
        )
    )

    /** @throws SharePayloadException if [encoded] is not a valid write request of [VERSION]. */
    fun decodeRequest(encoded: String): WriteRequest = decoding {
        val r = json.decodeFromString(RequestV1.serializer(), encoded)
        checkVersion(r.v)
        WriteRequest(
            requestId = r.requestId,
            shareId = r.shareId,
            keyRevision = r.keyRevision,
            date = SharePayloads.parseDate(r.date),
            op = WriteRequest.Op.entries.first { it.code == r.op },
            entry = SharedEntry(SharedEntry.State.valueOf(r.state), r.value),
            createdAt = Instant.parse(r.createdAt),
            expiresAt = Instant.parse(r.expiresAt),
            timeOfDay = r.timeOfDay
        )
    }

    fun encodeAck(ack: WriteAck): String = json.encodeToString(
        AckV1.serializer(),
        AckV1(VERSION, ack.requestId, ack.status.code, ack.reason?.code, ack.appliedValue)
    )

    /** @throws SharePayloadException if [encoded] is not a valid acknowledgement of [VERSION]. */
    fun decodeAck(encoded: String): WriteAck = decoding {
        val a = json.decodeFromString(AckV1.serializer(), encoded)
        checkVersion(a.v)
        WriteAck(
            requestId = a.requestId,
            status = WriteAck.Status.entries.first { it.code == a.status },
            reason = a.reason?.let { code ->
                WriteAck.Reason.entries.firstOrNull { it.code == code } ?: WriteAck.Reason.OTHER
            },
            appliedValue = a.appliedValue
        )
    }

    suspend fun sealRequest(key: ShareKey, request: WriteRequest): String = ShareCipher.sealText(
        key,
        encodeRequest(request),
        ShareContext.write(request.shareId, request.keyRevision, request.requestId)
    )

    /**
     * Opens a request. [shareId], [keyRevision] and [requestId] are the values
     * outside the ciphertext, which the plaintext must repeat.
     *
     * @throws ShareDecryptionException or [SharePayloadException].
     */
    suspend fun openRequest(
        key: ShareKey,
        shareId: String,
        keyRevision: Int,
        requestId: String,
        sealed: String
    ): WriteRequest {
        val context = ShareContext.write(shareId, keyRevision, requestId)
        val request = decodeRequest(ShareCipher.openText(key, sealed, context))
        if (request.shareId != shareId || request.keyRevision != keyRevision || request.requestId != requestId) {
            throw SharePayloadException("The request does not match its envelope")
        }
        return request
    }

    /** [keyRevision] is the current one, that of [key]; it may be newer than that of the request. */
    suspend fun sealAck(key: ShareKey, shareId: String, keyRevision: Int, ack: WriteAck): String =
        ShareCipher.sealText(key, encodeAck(ack), ShareContext.writeAck(shareId, keyRevision, ack.requestId))

    /**
     * Opens the acknowledgement of the request [requestId].
     *
     * @throws ShareDecryptionException or [SharePayloadException].
     */
    suspend fun openAck(
        key: ShareKey,
        shareId: String,
        keyRevision: Int,
        requestId: String,
        sealed: String
    ): WriteAck {
        val context = ShareContext.writeAck(shareId, keyRevision, requestId)
        val ack = decodeAck(ShareCipher.openText(key, sealed, context))
        if (ack.requestId != requestId) throw SharePayloadException("The answer is for another request")
        return ack
    }

    private fun checkVersion(v: Int) {
        if (v != VERSION) throw SharePayloadException("Unsupported payload version $v")
    }

    private inline fun <T> decoding(block: () -> T): T = try {
        block()
    } catch (e: SharePayloadException) {
        throw e
    } catch (e: SerializationException) {
        throw SharePayloadException("Malformed payload", e)
    } catch (e: IllegalArgumentException) {
        throw SharePayloadException("Invalid payload: ${e.message}", e)
    } catch (e: NoSuchElementException) {
        throw SharePayloadException("Unknown code", e)
    }

    @Serializable
    private data class RequestV1(
        val v: Int,
        val requestId: String,
        val shareId: String,
        val keyRevision: Int,
        val date: String,
        val op: String,
        val state: String,
        val value: Double? = null,
        val timeOfDay: Int? = null,
        val createdAt: String,
        val expiresAt: String
    )

    @Serializable
    private data class AckV1(
        val v: Int,
        val requestId: String,
        val status: String,
        val reason: String? = null,
        val appliedValue: Double? = null
    )
}
