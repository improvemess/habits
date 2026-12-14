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
package org.isoron.uhabits.core.database.migrations

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.format
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.query
import org.isoron.platform.io.querySingle
import org.isoron.platform.io.run
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.DATABASE_VERSION
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** JVM only, like the other database file tests (the browser run of the shared test database breaks when many files are opened). Migrations 34 (friend shares), 35 (streak unit) and 39 (time of day), and the whole chain up to now (see #175). */
class MigrationChainTest : BaseUnitTest() {

    private suspend fun loadMigration(v: Int) =
        fileOpener.openResourceFile("migrations/${format("%02d.sql", v)}").lines().joinToString("\n")

    @Test
    fun testVersion34CreatesFriendTables() = runTest {
        val db = openDatabaseResource("/databases/022.db")
        db.migrateTo(34) { loadMigration(it) }
        db.run(
            "insert into FriendShares(server_url, share_id, share_key, reader_id, reader_token, created_at) " +
                "values ('https://s', 'abc', 'k', 'r', 't', 1)"
        )
        db.run("insert into FriendEntries(friend_share, timestamp, value) values (1, 100, 2)")
        val status = db.querySingle("select status from FriendShares") { it.getText(0) }
        val revision = db.querySingle("select revision from FriendShares") { it.getInt(0) }
        assertEquals("active", status)
        assertEquals(0, revision)
    }

    @Test
    fun testVersion35GivesExistingHabitsTheAutomaticStreakUnit() = runTest {
        val db = openDatabaseResource("/databases/022.db")
        db.migrateTo(34) { loadMigration(it) }
        db.migrateTo(35) { loadMigration(it) }
        val units = mutableListOf<Int>()
        db.query("select streak_unit from Habits") { units.add(it.getInt(0)) }
        assertTrue(units.isNotEmpty())
        assertTrue(units.all { it == -1 })
    }

    @Test
    fun testVersion39AddsEmptyTimeOfDayToExistingEntries() = runTest {
        val db = openDatabaseResource("/databases/022.db")
        db.migrateTo(38) { loadMigration(it) }
        val before = db.querySingle("select count(*) from Repetitions") { it.getInt(0) }!!
        db.migrateTo(39) { loadMigration(it) }
        val after = db.querySingle("select count(*) from Repetitions") { it.getInt(0) }!!
        val withTime = db.querySingle("select count(*) from Repetitions where time_of_day is not null") {
            it.getInt(0)
        }
        assertTrue(before > 0)
        assertEquals(before, after)
        assertEquals(0, withTime)
    }

    @Test
    fun testVersion55SendsTheMetadataOfActiveSharesAgain() = runTest {
        val db = openDatabaseResource("/databases/022.db")
        db.migrateTo(54) { loadMigration(it) }
        for ((shareId, ended) in listOf("active" to 0, "ended" to 1)) {
            db.run(
                "insert into Shares(share_id, habit_uuid, server_url, share_key, history_start, ended, created_at) " +
                    "values ('$shareId', 'h', 'https://s', 'k', 0, $ended, 1)"
            )
        }
        db.migrateTo(55) { loadMigration(it) }
        val queued = mutableListOf<String>()
        db.query("select share_id, kind from ShareOutbox join Shares on Shares.id = share") {
            queued.add("${it.getText(0)} ${it.getText(1)}")
        }
        assertEquals(listOf("active META"), queued)
        db.close()
    }

    @Test
    fun testVersion60AddsJointTablesAndUnsyncedFriendShares() = runTest {
        val db = openDatabaseResource("/databases/022.db")
        db.migrateTo(59) { loadMigration(it) }
        db.run(
            "insert into FriendShares(server_url, share_id, share_key, reader_id, reader_token, created_at) " +
                "values ('https://s', 'abc', 'k', 'r', 't', 1)"
        )
        db.migrateTo(60) { loadMigration(it) }
        assertEquals(1, db.querySingle("select count(*) from FriendShares where synced_at is null") { it.getInt(0) })
        assertEquals(0, db.querySingle("select count(*) from JointHabits") { it.getInt(0) })
        assertEquals(0, db.querySingle("select count(*) from JointMembers") { it.getInt(0) })
        db.close()
    }

    /** A backup of every version from 22 on is brought to the current version without losing habits or entries. */
    @Test
    fun testEveryVersionMigratesToCurrentWithoutLosingData() = runTest {
        val reference = openDatabaseResource("/databases/022.db")
        val habits = reference.querySingle("select count(*) from Habits") { it.getInt(0) }!!
        val entries = reference.querySingle("select count(*) from Repetitions") { it.getInt(0) }!!
        reference.close()
        assertTrue(habits > 0 && entries > 0)
        for (start in 22 until DATABASE_VERSION) {
            val db = openDatabaseResource("/databases/022.db")
            db.migrateTo(start) { loadMigration(it) }
            db.migrateTo(DATABASE_VERSION) { loadMigration(it) }
            val h = db.querySingle("select count(*) from Habits") { it.getInt(0) }
            val e = db.querySingle("select count(*) from Repetitions") { it.getInt(0) }
            assertEquals(habits, h, "habits after migrating via $start")
            assertEquals(entries, e, "entries after migrating via $start")
            db.close()
        }
    }
}
