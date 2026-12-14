package org.isoron.uhabits.core.io

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.io.UserFile
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.querySingle
import org.isoron.platform.io.run
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.DATABASE_VERSION
import org.isoron.uhabits.core.sharing.InboundWriteStore
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.OwnerIdentityStore
import org.isoron.uhabits.core.sharing.ShareStore
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Imports of backups with several habit lists (see #290). JVM only, see [LoopDBImporterOwnerIdentityTest].
 */
class LoopDBImporterListsTest : BaseUnitTest() {
    private lateinit var uuid: String

    @Test
    fun testBackupKeepsListsAndAssignments() = runTest {
        importBackup(version = DATABASE_VERSION) { db, habitId ->
            db.run("insert into habit_lists(id, name, position) values (7, 'Work', 1)")
            db.run("insert into habit_lists(id, name, position) values (8, 'Empty', 2)")
            db.run("update Habits set list_id = 7 where id = $habitId")
        }
        val lists = habitList.collections
        assertEquals(setOf("Habits", "Work", "Empty"), lists.getAll().map { it.name }.toSet())
        assertEquals(lists.getByName("Work")!!.id, habitList.getByUUID(uuid)!!.listId)
    }

    @Test
    fun testOldBackupLandsInTheDefaultList() = runTest {
        importBackup(version = 51) { _, _ -> }
        val habit = habitList.getByUUID(uuid)!!
        assertEquals("Habits", habitList.collections.getById(habit.listId)!!.name)
    }

    @Test
    fun testImportReusesExistingListByName() = runTest {
        val existing = habitList.collections.getOrCreate("work")!!
        importBackup(version = DATABASE_VERSION) { db, habitId ->
            db.run("insert into habit_lists(id, name, position) values (7, 'Work', 1)")
            db.run("update Habits set list_id = 7 where id = $habitId")
        }
        assertEquals(existing.id, habitList.getByUUID(uuid)!!.listId)
        assertEquals(2, habitList.collections.getAll().size)
    }

    private suspend fun importBackup(version: Int, prepare: (Database, Long) -> Unit) {
        val userFile: UserFile = copyResourceToTempFile("loop.db")
        val db = databaseOpener().open(userFile.pathString)
        db.migrateTo(version) { TestDatabaseHelper.loadMigrationSQL(it) }
        val habitId = db.querySingle("SELECT id FROM Habits ORDER BY id LIMIT 1") { it.getLong(0) }!!
        uuid = db.querySingle("SELECT uuid FROM Habits WHERE id = $habitId") { it.getText(0) }!!
        prepare(db, habitId)
        db.close()

        val importer = LoopDBImporter(
            habitList,
            modelFactory,
            databaseOpener(),
            commandRunner,
            StandardLogging(),
            fileOpener,
            OwnerIdentityStore(buildMemoryDatabase()),
            ShareStore(buildMemoryDatabase()),
            InboundWriteStore(buildMemoryDatabase()),
            JointHabitStore(buildMemoryDatabase())
        )
        importer.importHabitsFromFile(userFile)
        userFile.delete()
    }
}
