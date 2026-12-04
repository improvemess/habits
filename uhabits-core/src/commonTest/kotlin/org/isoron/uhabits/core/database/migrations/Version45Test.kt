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

/** Migration 45: Health Connect link for a habit (see #234, part of the epic #239). */
class Version45Test : BaseUnitTest() {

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
    fun testExistingHabitsGetNoHealthConnectLink() = dbTest {
        migrateTo(44)
        db.run("delete from Habits")
        db.run("insert into Habits(id, name, color, position) values (1, 'Walk', 1, 0)")
        migrateTo(45)

        val value = db.querySingle("select health_connect_data_type from Habits where id = 1") {
            it.getTextOrNull(0)
        }
        assertNull(value)
        db.close()
    }

    @Test
    fun testColumnCanBeSetAndReadBack() = dbTest {
        migrateTo(45)
        db.run("delete from Habits")
        db.run(
            "insert into Habits(id, name, color, position, health_connect_data_type) " +
                "values (1, 'Walk', 1, 0, 'steps')"
        )
        val value = db.querySingle("select health_connect_data_type from Habits where id = 1") {
            it.getTextOrNull(0)
        }
        assertEquals("steps", value)
        db.close()
    }
}
