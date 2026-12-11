package org.isoron.uhabits.core.database.migrations

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.io.format
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.querySingle
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Migration 52: several habit lists, all existing habits in the default one (see #290). */
class Version52Test : BaseUnitTest() {

    private suspend fun migrate(db: Database, version: Int) {
        db.migrateTo(version) { v ->
            val path = "migrations/${format("%02d.sql", v)}"
            fileOpener.openResourceFile(path).lines().joinToString("\n")
        }
    }

    @Test
    fun testExistingHabitsEndUpInTheDefaultList() = runTest {
        val db = openDatabaseResource("/databases/022.db")
        migrate(db, 51)
        val habits = db.querySingle("select count(*) from Habits") { it.getInt(0) }
        migrate(db, 52)
        assertEquals(1, db.querySingle("select count(*) from habit_lists") { it.getInt(0) })
        assertEquals("Habits", db.querySingle("select name from habit_lists where id = 1") { it.getText(0) })
        assertEquals(habits, db.querySingle("select count(*) from Habits where list_id = 1") { it.getInt(0) })
        db.close()
    }
}
