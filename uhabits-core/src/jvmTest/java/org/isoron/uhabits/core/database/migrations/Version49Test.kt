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

/** Migration 49: weekly plan, a different target per weekday (see #157). */
class Version49Test : BaseUnitTest() {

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
    fun testExistingHabitsGetNoPlan() = dbTest {
        migrateTo(49)
        db.run("delete from Habits")
        db.run("insert into Habits(id, name, color, position) values (1, 'Walk', 1, 0)")
        migrateTo(49)

        val value = db.querySingle("select weekly_plan from Habits where id = 1") { it.getText(0) }
        assertEquals("", value)
        db.close()
    }

    @Test
    fun testColumnCanBeSetAndReadBack() = dbTest {
        migrateTo(49)
        db.run("delete from Habits")
        db.run(
            "insert into Habits(id, name, color, position, weekly_plan) " +
                "values (1, 'Walk', 1, 0, '5000:|5.0|5.0|5.0|5.0|5.0|10.0')"
        )
        val value = db.querySingle("select weekly_plan from Habits where id = 1") { it.getText(0) }
        assertEquals("5000:|5.0|5.0|5.0|5.0|5.0|10.0", value)
        db.close()
    }
}
