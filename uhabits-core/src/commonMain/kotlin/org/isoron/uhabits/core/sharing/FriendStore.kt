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

/** A friend's habit this device follows, read-only. */
data class FriendShare(
    val id: Long,
    val serverUrl: String,
    val shareId: String,
    val key: ShareKey,
    val readerId: String,
    /** Read-only token; part of backups, so a restored device keeps following. */
    val readerToken: String,
    val status: Status,
    /** Last revision received; the next sync asks for changes after it. */
    val revision: Long,
    /** Null until the first sync received the metadata. */
    val metadata: SharedHabitMetadata?,
    /** The key revision of [key] (link-less sharing); invite links always carried revision 1. */
    val keyRevision: Int = 1,
    /** The friendship the share came through, null for an invite link. */
    val friendshipId: String? = null,
    /**
     * The server lets this device record entries (`permissions`, section 17.6 of
     * `docs/link-less-sharing.md`). As of the last read, so only meaningful while
     * [status] is [Status.ACTIVE]; the owner's device decides about every entry.
     */
    val canWrite: Boolean = false,
    /** When the habit was last read from the server successfully (epoch millis), null before that. */
    val syncedAt: Long? = null
) {
    enum class Status(val value: String) {
        ACTIVE("active"),

        /** The owner has not been seen for a while. */
        INACTIVE("inactive"),

        /** The owner stopped sharing. */
        ENDED("ended"),

        /** The owner removed this device from the share. */
        REMOVED("removed"),

        /** The owner renewed the key (section 7.3 of `docs/link-less-sharing.md`); a new grant is needed. */
        STALE("stale"),

        /**
         * Fetched to see whether it belongs to a joint habit, which it does
         * not: it waits for the user to accept or decline it, see [GrantInbox].
         */
        HELD("held");

        companion object {
            fun of(value: String) = entries.firstOrNull { it.value == value } ?: ACTIVE
        }
    }
}

/**
 * The pinned friend this habit came from, matched by server and friendship.
 * Null for a habit received by a former invite link (no friendship) and for a
 * friendship this device has no pin of (removed, or a restored backup).
 */
fun FriendShare.friendIn(pins: List<FriendPin>): FriendPin? {
    val friendship = friendshipId ?: return null
    return pins.firstOrNull { it.serverUrl == serverUrl && it.friendshipId == friendship }
}

/**
 * Friends' habits in the `FriendShares` and `FriendEntries` tables. They are
 * kept apart from the own habits and entries on purpose: they can never be
 * checked off, exported as one's own or mixed into one's statistics.
 */
class FriendStore(private val db: Database) {

    fun insert(
        serverUrl: String,
        redemption: Redemption,
        key: ShareKey,
        createdAt: Long,
        keyRevision: Int = 1,
        friendshipId: String? = null
    ): FriendShare {
        db.run(
            "INSERT OR REPLACE INTO FriendShares(server_url, share_id, share_key, reader_id, reader_token, " +
                "status, revision, created_at, key_revision, friendship_id) VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?, ?)"
        ) {
            bindText(1, serverUrl)
            bindText(2, redemption.shareId)
            bindText(3, key.encode())
            bindText(4, redemption.readerId)
            bindText(5, redemption.readerToken)
            bindText(6, FriendShare.Status.of(redemption.status).value)
            bindLong(7, createdAt)
            bindInt(8, keyRevision)
            if (friendshipId == null) bindNull(9) else bindText(9, friendshipId)
        }
        return find(serverUrl, redemption.shareId)!!
    }

    /**
     * Replaces key, reader token and revision of a followed habit by those of
     * a new grant (a rotated key or a re-grant, see section 6.1 and 7.3 of
     * `docs/link-less-sharing.md`). Everything received so far is dropped:
     * after a rotation the server deleted its entries too, so the next sync
     * starts from the beginning.
     */
    fun replaceGrant(id: Long, redemption: GrantRedemption, key: ShareKey, friendshipId: String) {
        db.run("DELETE FROM FriendEntries WHERE friend_share = ?") { bindLong(1, id) }
        db.run(
            "UPDATE FriendShares SET share_key = ?, reader_id = ?, reader_token = ?, status = ?, revision = 0, " +
                "key_revision = ?, friendship_id = ?, synced_at = NULL WHERE id = ?"
        ) {
            bindText(1, key.encode())
            bindText(2, redemption.readerId)
            bindText(3, redemption.readerToken)
            bindText(4, FriendShare.Status.of(redemption.status).value)
            bindInt(5, redemption.keyRevision)
            bindText(6, friendshipId)
            bindLong(7, id)
        }
    }

    fun find(serverUrl: String, shareId: String): FriendShare? =
        query("WHERE server_url = ? AND share_id = ?") {
            bindText(1, serverUrl)
            bindText(2, shareId)
        }.firstOrNull()

    fun findById(id: Long): FriendShare? = query("WHERE id = ?") { bindLong(1, id) }.firstOrNull()

    fun findAll(): List<FriendShare> = query("") {}

    fun update(id: Long, status: FriendShare.Status, revision: Long, metadata: SharedHabitMetadata?, canWrite: Boolean) {
        db.run("UPDATE FriendShares SET status = ?, revision = ?, meta = ?, can_write = ? WHERE id = ?") {
            bindText(1, status.value)
            bindLong(2, revision)
            if (metadata == null) bindNull(3) else bindText(3, SharePayloads.encodeMetadata(metadata))
            bindInt(4, if (canWrite) 1 else 0)
            bindLong(5, id)
        }
    }

    /** Records a successful read at [at] (epoch millis). */
    fun markSynced(id: Long, at: Long) {
        db.run("UPDATE FriendShares SET synced_at = ? WHERE id = ?") {
            bindLong(1, at)
            bindLong(2, id)
        }
    }

    fun setStatus(id: Long, status: FriendShare.Status) {
        db.run("UPDATE FriendShares SET status = ? WHERE id = ?") {
            bindText(1, status.value)
            bindLong(2, id)
        }
    }

    /** Forgets a followed habit, with what this device wanted to record in it. */
    fun delete(id: Long) {
        findById(id)?.let { OutboundWriteStore(db).deleteShare(it.serverUrl, it.shareId) }
        db.run("DELETE FROM FriendEntries WHERE friend_share = ?") { bindLong(1, id) }
        db.run("DELETE FROM FriendShares WHERE id = ?") { bindLong(1, id) }
    }

    /** Forgets every followed habit that came through [friendshipId], e.g. after the friend was removed. */
    fun deleteFriendship(serverUrl: String, friendshipId: String) {
        findAll().filter { it.serverUrl == serverUrl && it.friendshipId == friendshipId }.forEach { delete(it.id) }
    }

    /** Forgets all followed habits and their entries, e.g. when all data is deleted. */
    fun clear() {
        db.run("DELETE FROM FriendEntries")
        db.run("DELETE FROM FriendShares")
    }

    /** Stores the value of a day as in [org.isoron.uhabits.core.models.Entry.value]; UNKNOWN removes it. */
    fun setEntry(friendShare: Long, date: LocalDate, value: Int?) {
        if (value == null) {
            db.run("DELETE FROM FriendEntries WHERE friend_share = ? AND timestamp = ?") {
                bindLong(1, friendShare)
                bindLong(2, date.unixTime)
            }
        } else {
            db.run("INSERT OR REPLACE INTO FriendEntries(friend_share, timestamp, value) VALUES (?, ?, ?)") {
                bindLong(1, friendShare)
                bindLong(2, date.unixTime)
                bindInt(3, value)
            }
        }
    }

    fun entries(friendShare: Long): Map<LocalDate, Int> {
        val stmt = db.prepareStatement("SELECT timestamp, value FROM FriendEntries WHERE friend_share = ?")
        stmt.bindLong(1, friendShare)
        val result = mutableMapOf<LocalDate, Int>()
        while (stmt.step() == StepResult.ROW) {
            result[LocalDate.fromUnixTime(stmt.getLong(0))] = stmt.getInt(1)
        }
        stmt.finalize()
        return result
    }

    private fun query(where: String, bind: PreparedStatement.() -> Unit): List<FriendShare> {
        val stmt = db.prepareStatement(
            "SELECT id, server_url, share_id, share_key, reader_id, reader_token, status, revision, meta, key_revision, " +
                "friendship_id, can_write, synced_at " +
                "FROM FriendShares $where ORDER BY id"
        )
        stmt.bind()
        val result = mutableListOf<FriendShare>()
        while (stmt.step() == StepResult.ROW) {
            val key = ShareKey.decodeOrNull(stmt.getText(3)) ?: continue
            val meta = stmt.getTextOrNull(8)?.let {
                try {
                    SharePayloads.decodeMetadata(it)
                } catch (e: SharePayloadException) {
                    null
                }
            }
            result.add(
                FriendShare(
                    id = stmt.getLong(0),
                    serverUrl = stmt.getText(1),
                    shareId = stmt.getText(2),
                    key = key,
                    readerId = stmt.getText(4),
                    readerToken = stmt.getText(5),
                    status = FriendShare.Status.of(stmt.getText(6)),
                    revision = stmt.getLong(7),
                    metadata = meta,
                    keyRevision = stmt.getInt(9),
                    friendshipId = stmt.getTextOrNull(10),
                    canWrite = stmt.getInt(11) != 0,
                    syncedAt = stmt.getLongOrNull(12)
                )
            )
        }
        stmt.finalize()
        return result
    }
}
