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
import org.isoron.platform.io.run
import org.isoron.platform.time.LocalDate

/** An entry this device wants to record in a friend's habit, and what became of it. */
data class OutboundWrite(
    /** Reused for every retry, see [WriteRequest.requestId]. */
    val requestId: String,
    val serverUrl: String,
    val shareId: String,
    /** A calendar day of the owner. */
    val date: LocalDate,
    val op: WriteRequest.Op,
    val entry: SharedEntry,
    /** Minutes since midnight at which the habit was done. */
    val timeOfDay: Int?,
    /** Epoch millis, like the other times. */
    val createdAt: Long,
    val expiresAt: Long,
    /** When the server was first known to have the request; null while it still has to be sent. */
    val submittedAt: Long? = null,
    /** Null while there is no answer. [WriteAck.Status.EXPIRED] also means that none came in time. */
    val status: WriteAck.Status? = null,
    /** Set for [WriteAck.Status.REJECTED]. */
    val reason: WriteAck.Reason? = null,
    /** The value of the day after an applied `VALUE` request, if the owner told. */
    val appliedValue: Double? = null
) {
    val isPending: Boolean get() = status == null
}

/**
 * This device's write requests, in the `OutboundWrites` table. They belong to
 * the identity of this device: part of database backups, but never imported.
 */
class OutboundWriteStore(private val db: Database) {

    fun insert(write: OutboundWrite) {
        db.run(
            "INSERT INTO OutboundWrites(request_id, server_url, share, date, op, state, value, time_of_day, " +
                "created_at, expires_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
        ) {
            bindText(1, write.requestId)
            bindText(2, write.serverUrl)
            bindText(3, write.shareId)
            bindLong(4, write.date.unixTime)
            bindText(5, write.op.code)
            bindText(6, write.entry.state.name)
            val value = write.entry.value
            if (value == null) bindNull(7) else bindReal(7, value)
            val timeOfDay = write.timeOfDay
            if (timeOfDay == null) bindNull(8) else bindInt(8, timeOfDay)
            bindLong(9, write.createdAt)
            bindLong(10, write.expiresAt)
        }
    }

    fun find(requestId: String): OutboundWrite? =
        query("WHERE request_id = ?") { bindText(1, requestId) }.firstOrNull()

    /** The requests for one followed habit, the oldest first. */
    fun findByShare(serverUrl: String, shareId: String): List<OutboundWrite> =
        query("WHERE server_url = ? AND share = ?") {
            bindText(1, serverUrl)
            bindText(2, shareId)
        }

    /** All requests, the oldest first. */
    fun findAll(): List<OutboundWrite> = query("") {}

    /** Keeps the time of the first call. */
    fun markSubmitted(requestId: String, submittedAt: Long) {
        db.run("UPDATE OutboundWrites SET submitted_at = ? WHERE request_id = ? AND submitted_at IS NULL") {
            bindLong(1, submittedAt)
            bindText(2, requestId)
        }
    }

    /** Stores the outcome. `undone` is final (section 17.5 of the spec). */
    fun setResult(requestId: String, status: WriteAck.Status, reason: WriteAck.Reason? = null, appliedValue: Double? = null) {
        db.run(
            "UPDATE OutboundWrites SET status = ?, reason = ?, applied_value = ? " +
                "WHERE request_id = ? AND (status IS NULL OR status != 'undone')"
        ) {
            bindText(1, status.code)
            if (reason == null) bindNull(2) else bindText(2, reason.code)
            if (appliedValue == null) bindNull(3) else bindReal(3, appliedValue)
            bindText(4, requestId)
        }
    }

    fun deleteShare(serverUrl: String, shareId: String) {
        db.run("DELETE FROM OutboundWrites WHERE server_url = ? AND share = ?") {
            bindText(1, serverUrl)
            bindText(2, shareId)
        }
    }

    fun clear() {
        db.run("DELETE FROM OutboundWrites")
    }

    private fun query(where: String, bind: PreparedStatement.() -> Unit): List<OutboundWrite> {
        val stmt = db.prepareStatement(
            "SELECT request_id, server_url, share, date, op, state, value, time_of_day, created_at, expires_at, " +
                "submitted_at, status, reason, applied_value FROM OutboundWrites $where ORDER BY created_at, request_id"
        )
        stmt.bind()
        val result = mutableListOf<OutboundWrite>()
        while (stmt.step() == StepResult.ROW) {
            result.add(
                OutboundWrite(
                    requestId = stmt.getText(0),
                    serverUrl = stmt.getText(1),
                    shareId = stmt.getText(2),
                    date = LocalDate.fromUnixTime(stmt.getLong(3)),
                    op = WriteRequest.Op.entries.first { it.code == stmt.getText(4) },
                    entry = SharedEntry(SharedEntry.State.valueOf(stmt.getText(5)), stmt.getRealOrNull(6)),
                    timeOfDay = stmt.getIntOrNull(7),
                    createdAt = stmt.getLong(8),
                    expiresAt = stmt.getLong(9),
                    submittedAt = stmt.getLongOrNull(10),
                    status = stmt.getTextOrNull(11)?.let { code -> WriteAck.Status.entries.firstOrNull { it.code == code } },
                    reason = stmt.getTextOrNull(12)?.let { code -> WriteAck.Reason.entries.firstOrNull { it.code == code } },
                    appliedValue = stmt.getRealOrNull(13)
                )
            )
        }
        stmt.finalize()
        return result
    }
}
