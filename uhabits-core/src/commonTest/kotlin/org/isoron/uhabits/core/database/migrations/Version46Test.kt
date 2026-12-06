package org.isoron.uhabits.core.database.migrations

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.format
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.query
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Version46Test : BaseUnitTest() {

    private suspend fun loadMigration(v: Int) =
        fileOpener.openResourceFile("migrations/${format("%02d.sql", v)}").lines().joinToString("\n")

    @Test
    fun testExistingHabitsDoNotTrackProgression() = runTest {
        val db = openDatabaseResource("/databases/022.db")
        try {
            db.migrateTo(46) { loadMigration(it) }
            var count = 0
            db.query("select track_progression from Habits") { stmt ->
                count++
                assertEquals(0, stmt.getInt(0))
            }
            assertTrue(count > 0)
        } finally {
            // sql.js keeps every open database in one WebAssembly heap (see ShareStoreTest)
            db.close()
        }
    }
}
