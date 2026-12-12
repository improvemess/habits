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

/** A friend who may record entries in one of the owner's shares. */
data class ShareWriter(
    val serverUrl: String,
    /** Id assigned by the server, see [Share.shareId]. */
    val shareId: String,
    val friendshipId: String,
    /** The friend's id on [serverUrl], see [FriendPin.personId]. */
    val personId: String,
    val grantedAt: Long,
    /** Number of days the friend may write, today included: 2 means today and yesterday. */
    val maxDaysBack: Int = DEFAULT_DAYS_BACK
) {
    companion object {
        const val DEFAULT_DAYS_BACK = 2
        const val MAX_DAYS_BACK = 7
    }
}

/**
 * The write permissions, in the `ShareWriters` table. No row means read-only.
 *
 * They are part of a database backup, but never imported: they refer to pins
 * and identity keys that are not in the backup, and write access has to be
 * given again on purpose.
 */
class ShareWriterStore(private val db: Database) {

    /** Adds the permission, or replaces the one of the same share and friendship. */
    fun put(writer: ShareWriter) {
        db.run(
            "INSERT OR REPLACE INTO ShareWriters(share, server_url, friendship_id, person_id, granted_at, max_days_back) " +
                "VALUES (?, ?, ?, ?, ?, ?)"
        ) {
            bindText(1, writer.shareId)
            bindText(2, writer.serverUrl)
            bindText(3, writer.friendshipId)
            bindText(4, writer.personId)
            bindLong(5, writer.grantedAt)
            bindInt(6, writer.maxDaysBack)
        }
    }

    fun find(serverUrl: String, shareId: String, friendshipId: String): ShareWriter? =
        query("WHERE server_url = ? AND share = ? AND friendship_id = ?") {
            bindText(1, serverUrl)
            bindText(2, shareId)
            bindText(3, friendshipId)
        }.firstOrNull()

    fun findByShare(serverUrl: String, shareId: String): List<ShareWriter> =
        query("WHERE server_url = ? AND share = ?") {
            bindText(1, serverUrl)
            bindText(2, shareId)
        }

    fun findAll(): List<ShareWriter> = query("") {}

    fun remove(serverUrl: String, shareId: String, friendshipId: String) {
        db.run("DELETE FROM ShareWriters WHERE server_url = ? AND share = ? AND friendship_id = ?") {
            bindText(1, serverUrl)
            bindText(2, shareId)
            bindText(3, friendshipId)
        }
    }

    /** E.g. once the share has ended. */
    fun removeShare(serverUrl: String, shareId: String) {
        db.run("DELETE FROM ShareWriters WHERE server_url = ? AND share = ?") {
            bindText(1, serverUrl)
            bindText(2, shareId)
        }
    }

    /** E.g. once the friend was removed. [serverUrl] may be written differently than the one of the share. */
    fun removeFriendship(serverUrl: String, friendshipId: String) {
        val server = FriendCrypto.canonicalServerUrl(serverUrl)
        findAll()
            .filter { it.friendshipId == friendshipId && FriendCrypto.canonicalServerUrl(it.serverUrl) == server }
            .forEach { remove(it.serverUrl, it.shareId, it.friendshipId) }
    }

    fun clear() {
        db.run("DELETE FROM ShareWriters")
    }

    private fun query(where: String, bind: PreparedStatement.() -> Unit): List<ShareWriter> {
        val stmt = db.prepareStatement(
            "SELECT server_url, share, friendship_id, person_id, granted_at, max_days_back FROM ShareWriters " +
                "$where ORDER BY server_url, share, granted_at"
        )
        stmt.bind()
        val result = mutableListOf<ShareWriter>()
        while (stmt.step() == StepResult.ROW) {
            result.add(
                ShareWriter(
                    serverUrl = stmt.getText(0),
                    shareId = stmt.getText(1),
                    friendshipId = stmt.getText(2),
                    personId = stmt.getText(3),
                    grantedAt = stmt.getLong(4),
                    maxDaysBack = stmt.getInt(5)
                )
            )
        }
        stmt.finalize()
        return result
    }
}
