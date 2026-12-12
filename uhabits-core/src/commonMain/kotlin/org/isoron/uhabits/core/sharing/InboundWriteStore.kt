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

import org.isoron.platform.io.Database
import org.isoron.platform.io.PreparedStatement
import org.isoron.platform.io.StepResult
import org.isoron.platform.io.begin
import org.isoron.platform.io.commit
import org.isoron.platform.io.run
import org.isoron.platform.time.LocalDate

/** A write request of a friend and what became of it. */
data class InboundWrite(
    /** Chosen by the sender; a request is only ever handled once. */
    val requestId: String,
    /** Id assigned by the server, see [Share.shareId]. */
    val shareId: String,
    /** Kept here so that the history stays attributable after the share is gone. */
    val habitUuid: String,
    val friendshipId: String,
    val senderIdentityId: String,
    val date: LocalDate,
    /** The day before the request, as in [org.isoron.uhabits.core.models.Entry.value]. */
    val prevValue: Int?,
    /** Minutes since midnight, as in [org.isoron.uhabits.core.models.Entry.timeOfDay]. */
    val prevTime: Int?,
    val newValue: Int?,
    val newTime: Int?,
    val status: Status,
    val reason: String?,
    /** When the sender created the request (epoch millis, like the other times). */
    val createdAt: Long,
    val receivedAt: Long,
    val appliedAt: Long? = null,
    val undoneAt: Long? = null,
    /** When the server accepted the acknowledgement of [status]; null while it still has to be sent. */
    val ackedAt: Long? = null,
    /** Id assigned by the server, needed to answer (again). */
    val writeRequestId: String? = null,
    /** Fingerprint of the verified device that sent the request, signed into the answer. */
    val senderFingerprint: String? = null,
    val op: WriteRequest.Op? = null
) {
    /** The values are those of the acknowledgement. */
    enum class Status(val value: String) {
        APPLIED("applied"),
        REJECTED("rejected"),
        CONFLICT("conflict"),
        SUPERSEDED("superseded"),
        EXPIRED("expired"),
        UNDONE("undone");

        companion object {
            fun of(value: String): Status? = entries.firstOrNull { it.value == value }
        }
    }
}

/**
 * The history of incoming write requests, in the `InboundWrites` table. It is
 * part of database backups and imported again as history.
 */
class InboundWriteStore(private val db: Database) {

    /** Runs [block] in one database transaction, so that an entry and its history are stored together. */
    fun <T> transaction(block: () -> T): T {
        db.begin()
        var success = false
        try {
            val result = block()
            db.commit()
            success = true
            return result
        } finally {
            if (!success) db.run("ROLLBACK")
        }
    }

    /** Stores [write], unless its request id is known already. */
    fun insert(write: InboundWrite) {
        db.run(
            "INSERT OR IGNORE INTO InboundWrites(request_id, share, habit_uuid, friendship_id, sender_identity_id, " +
                "date, prev_value, prev_time, new_value, new_time, status, reason, created_at, received_at, " +
                "applied_at, undone_at, acked_at, write_request_id, sender_fingerprint, op) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
        ) {
            bindText(1, write.requestId)
            bindText(2, write.shareId)
            bindText(3, write.habitUuid)
            bindText(4, write.friendshipId)
            bindText(5, write.senderIdentityId)
            bindLong(6, write.date.unixTime)
            bindNullableInt(7, write.prevValue)
            bindNullableInt(8, write.prevTime)
            bindNullableInt(9, write.newValue)
            bindNullableInt(10, write.newTime)
            bindText(11, write.status.value)
            bindNullableText(12, write.reason)
            bindLong(13, write.createdAt)
            bindLong(14, write.receivedAt)
            bindNullableLong(15, write.appliedAt)
            bindNullableLong(16, write.undoneAt)
            bindNullableLong(17, write.ackedAt)
            bindNullableText(18, write.writeRequestId)
            bindNullableText(19, write.senderFingerprint)
            bindNullableText(20, write.op?.code)
        }
    }

    fun find(requestId: String): InboundWrite? =
        query("WHERE request_id = ?") { bindText(1, requestId) }.firstOrNull()

    /** All requests for one day of a habit, the oldest first. */
    fun findByDay(habitUuid: String, date: LocalDate): List<InboundWrite> =
        query("WHERE habit_uuid = ? AND date = ?") {
            bindText(1, habitUuid)
            bindLong(2, date.unixTime)
        }

    /** All requests for a habit, the oldest first. */
    fun findByHabit(habitUuid: String): List<InboundWrite> =
        query("WHERE habit_uuid = ?") { bindText(1, habitUuid) }

    /** The whole history, the oldest first. */
    fun findAll(): List<InboundWrite> = query("") {}

    /** Requests whose current status the server does not know yet. */
    fun findUnacknowledged(): List<InboundWrite> = query("WHERE acked_at IS NULL") {}

    /** How many requests of a friend were applied since [since], including those undone later. */
    fun countAppliedSince(friendshipId: String, since: Long): Int =
        query("WHERE friendship_id = ? AND applied_at >= ?") {
            bindText(1, friendshipId)
            bindLong(2, since)
        }.size

    /** The new status has to be acknowledged again. */
    fun markUndone(requestId: String, undoneAt: Long) {
        db.run("UPDATE InboundWrites SET status = ?, undone_at = ?, acked_at = NULL WHERE request_id = ?") {
            bindText(1, InboundWrite.Status.UNDONE.value)
            bindLong(2, undoneAt)
            bindText(3, requestId)
        }
    }

    fun markAcknowledged(requestId: String, ackedAt: Long) {
        db.run("UPDATE InboundWrites SET acked_at = ? WHERE request_id = ?") {
            bindLong(1, ackedAt)
            bindText(2, requestId)
        }
    }

    fun clear() {
        db.run("DELETE FROM InboundWrites")
    }

    private fun PreparedStatement.bindNullableInt(index: Int, value: Int?) {
        if (value == null) bindNull(index) else bindInt(index, value)
    }

    private fun PreparedStatement.bindNullableLong(index: Int, value: Long?) {
        if (value == null) bindNull(index) else bindLong(index, value)
    }

    private fun PreparedStatement.bindNullableText(index: Int, value: String?) {
        if (value == null) bindNull(index) else bindText(index, value)
    }

    private fun query(where: String, bind: PreparedStatement.() -> Unit): List<InboundWrite> {
        val stmt = db.prepareStatement(
            "SELECT request_id, share, habit_uuid, friendship_id, sender_identity_id, date, prev_value, prev_time, " +
                "new_value, new_time, status, reason, created_at, received_at, applied_at, undone_at, acked_at, " +
                "write_request_id, sender_fingerprint, op FROM InboundWrites $where ORDER BY created_at, request_id"
        )
        stmt.bind()
        val result = mutableListOf<InboundWrite>()
        while (stmt.step() == StepResult.ROW) {
            val status = InboundWrite.Status.of(stmt.getText(10)) ?: continue
            result.add(
                InboundWrite(
                    requestId = stmt.getText(0),
                    shareId = stmt.getText(1),
                    habitUuid = stmt.getText(2),
                    friendshipId = stmt.getText(3),
                    senderIdentityId = stmt.getText(4),
                    date = LocalDate.fromUnixTime(stmt.getLong(5)),
                    prevValue = stmt.getIntOrNull(6),
                    prevTime = stmt.getIntOrNull(7),
                    newValue = stmt.getIntOrNull(8),
                    newTime = stmt.getIntOrNull(9),
                    status = status,
                    reason = stmt.getTextOrNull(11),
                    createdAt = stmt.getLong(12),
                    receivedAt = stmt.getLong(13),
                    appliedAt = stmt.getLongOrNull(14),
                    undoneAt = stmt.getLongOrNull(15),
                    ackedAt = stmt.getLongOrNull(16),
                    writeRequestId = stmt.getTextOrNull(17),
                    senderFingerprint = stmt.getTextOrNull(18),
                    op = stmt.getTextOrNull(19)?.let { code -> WriteRequest.Op.entries.firstOrNull { it.code == code } }
                )
            )
        }
        stmt.finalize()
        return result
    }
}
