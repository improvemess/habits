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

/** Migration 54: key revision of an own share (key rotation, see #328). */
class Version54Test : BaseUnitTest() {

    private suspend fun migrate(db: Database, version: Int) {
        db.migrateTo(version) { v ->
            val path = "migrations/${format("%02d.sql", v)}"
            fileOpener.openResourceFile(path).lines().joinToString("\n")
        }
    }

    @Test
    fun testExistingSharesStartAtRevisionOne() = runTest {
        val db = openDatabaseResource("/databases/022.db")
        migrate(db, 53)
        db.run(
            "insert into Shares(share_id, habit_uuid, server_url, share_key, history_start, created_at) " +
                "values ('s1', 'h1', 'https://s', 'k', 0, 1)"
        )
        migrate(db, 54)
        assertEquals(1, db.querySingle("select key_revision from Shares") { it.getInt(0) })
        db.close()
    }
}
