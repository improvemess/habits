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

/** Migration 56: write permissions and incoming writes of friends (see #369). */
class Version56Test : BaseUnitTest() {

    private suspend fun migrate(db: Database, version: Int) {
        db.migrateTo(version) { v ->
            val path = "migrations/${format("%02d.sql", v)}"
            fileOpener.openResourceFile(path).lines().joinToString("\n")
        }
    }

    @Test
    fun testCreatesEmptyTablesWithReadOnlyDefaults() = runTest {
        val db = openDatabaseResource("/databases/022.db")
        migrate(db, 56)
        assertEquals(0, db.querySingle("select count(*) from ShareWriters") { it.getInt(0) })
        assertEquals(0, db.querySingle("select count(*) from InboundWrites") { it.getInt(0) })
        db.run(
            "insert into ShareWriters(share, server_url, friendship_id, person_id, granted_at) " +
                "values ('s1', 'https://s', 'f', 'p', 1)"
        )
        assertEquals(2, db.querySingle("select max_days_back from ShareWriters") { it.getInt(0) })
        db.close()
    }
}
