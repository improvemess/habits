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

/** Migration 47: per-habit option to hide the streak (see #227). */
class Version47Test : BaseUnitTest() {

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
    fun testExistingHabitsKeepTheirStreak() = dbTest {
        migrateTo(46)
        db.run("delete from Habits")
        db.run("insert into Habits(id, name, color, position) values (1, 'Walk', 1, 0)")
        migrateTo(47)

        val value = db.querySingle("select show_streak from Habits where id = 1") { it.getInt(0) }
        assertEquals(1, value)
        db.close()
    }

    @Test
    fun testColumnCanBeSetAndReadBack() = dbTest {
        migrateTo(47)
        db.run("delete from Habits")
        db.run("insert into Habits(id, name, color, position, show_streak) values (1, 'Walk', 1, 0, 0)")
        val value = db.querySingle("select show_streak from Habits where id = 1") { it.getInt(0) }
        assertEquals(0, value)
        db.close()
    }
}
