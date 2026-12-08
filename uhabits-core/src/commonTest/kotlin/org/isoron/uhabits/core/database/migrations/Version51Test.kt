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

/** Migration 51: several timed amounts per habit and day (see #161). */
class Version51Test : BaseUnitTest() {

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
    fun testExistingEntriesKeepTheirTotalAndHaveNoAmounts() = dbTest {
        migrateTo(50)
        val before = db.querySingle("select count(*) from Repetitions") { it.getInt(0) }
        migrateTo(51)
        assertEquals(before, db.querySingle("select count(*) from Repetitions") { it.getInt(0) })
        assertEquals(0, db.querySingle("select count(*) from EntryAmounts") { it.getInt(0) })
        db.close()
    }

    @Test
    fun testAmountsCanBeStoredWithAndWithoutTime() = dbTest {
        migrateTo(51)
        db.run("delete from Habits")
        db.run("insert into Habits(id, name, color, position) values (1, 'Water', 1, 0)")
        db.run("insert into EntryAmounts(habit, timestamp, value, time_of_day) values (1, 9000, 250, 550)")
        db.run("insert into EntryAmounts(habit, timestamp, value) values (1, 9000, 500)")
        val untimed = db.querySingle("select count(*) from EntryAmounts where time_of_day is null") { it.getInt(0) }
        assertEquals(1, untimed)
        db.close()
    }
}
