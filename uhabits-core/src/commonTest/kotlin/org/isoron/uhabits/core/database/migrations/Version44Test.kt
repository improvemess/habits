package org.isoron.uhabits.core.database.migrations

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.io.format
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.query
import org.isoron.platform.io.run
import org.isoron.uhabits.core.BaseUnitTest
import kotlin.test.Test
import kotlin.test.assertEquals

class Version44Test : BaseUnitTest() {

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
    fun testStringCategoriesBecomeCategoriesInAlphabeticalOrder() = dbTest {
        migrateTo(43)
        db.run("delete from Habits")
        db.run("insert into Habits(id, name, color, position, category) values (1, 'a', 1, 0, 'Work')")
        db.run("insert into Habits(id, name, color, position, category) values (2, 'b', 1, 1, 'home')")
        db.run("insert into Habits(id, name, color, position, category) values (3, 'c', 1, 2, ' Work ')")
        db.run("insert into Habits(id, name, color, position, category) values (4, 'd', 1, 3, '')")
        migrateTo(44)

        val categories = mutableListOf<Triple<String, Int, Int>>()
        db.query("select name, position, collapsed from categories order by position") { stmt ->
            categories.add(Triple(stmt.getText(0), stmt.getInt(1), stmt.getInt(2)))
        }
        assertEquals(listOf(Triple("home", 0, 0), Triple("Work", 1, 0)), categories)

        val links = mutableListOf<Pair<Int, String>>()
        db.query(
            "select hc.habit, c.name from habit_categories hc join categories c on c.id = hc.category order by hc.habit"
        ) { stmt -> links.add(Pair(stmt.getInt(0), stmt.getText(1))) }
        assertEquals(listOf(Pair(1, "Work"), Pair(2, "home"), Pair(3, "Work")), links)
    }
}
