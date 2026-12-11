package org.isoron.uhabits.core.database.migrations

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.io.format
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.querySingle
import org.isoron.platform.io.run
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Migration 53: key revision and friendship of a followed habit (link-less sharing, see #327). */
class Version53Test : BaseUnitTest() {

    private suspend fun migrate(db: Database, version: Int) {
        db.migrateTo(version) { v ->
            val path = "migrations/${format("%02d.sql", v)}"
            fileOpener.openResourceFile(path).lines().joinToString("\n")
        }
    }

    @Test
    fun testFollowedHabitsKeepTheirDataAndStartAtRevisionOne() = runTest {
        val db = openDatabaseResource("/databases/022.db")
        migrate(db, 52)
        db.run(
            "insert into FriendShares(server_url, share_id, share_key, reader_id, reader_token, created_at) " +
                "values ('https://s', 'abc', 'k', 'r', 't', 1)"
        )
        migrate(db, 53)
        assertEquals(1, db.querySingle("select key_revision from FriendShares") { it.getInt(0) })
        assertNull(db.querySingle("select friendship_id from FriendShares") { it.getTextOrNull(0) })
        assertEquals("t", db.querySingle("select reader_token from FriendShares") { it.getText(0) })
        db.close()
    }
}
