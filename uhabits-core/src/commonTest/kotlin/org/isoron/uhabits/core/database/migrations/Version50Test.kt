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

/** Migration 50: cheat day level per habit (see #228). */
class Version50Test : BaseUnitTest() {

    private lateinit var db: Database

    private suspend fun migrateTo(version: Int) {
        db.migrateTo(version) { v ->
            val path = "migrations/${format("%02d.sql", v)}"
            fileOpener.openResourceFile(path).lines().joinToString("\n")
        }
    }

    private fun dbTest(block: suspend () -> Unit) = runTest {
        db = openDatabaseResource("/databases/022.db")
        block()
    }

    @Test
    fun testExistingHabitsFollowTheGlobalLevel() = dbTest {
        migrateTo(49)
        db.run("delete from Habits")
        db.run("insert into Habits(id, name, color, position) values (1, 'Walk', 1, 0)")
        migrateTo(50)

        val value = db.querySingle("select cheat_day_levels from Habits where id = 1") { it.getText(0) }
        assertEquals("", value)
        db.close()
    }

    @Test
    fun testColumnCanBeSetAndReadBack() = dbTest {
        migrateTo(50)
        db.run("delete from Habits")
        db.run("insert into Habits(id, name, color, position, cheat_day_levels) values (1, 'Walk', 1, 0, '9000:0')")
        val value = db.querySingle("select cheat_day_levels from Habits where id = 1") { it.getText(0) }
        assertEquals("9000:0", value)
        db.close()
    }
}
