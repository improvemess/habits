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
import org.isoron.uhabits.core.database.CategoryRepository
import org.isoron.uhabits.core.models.OtherCategory
import org.isoron.uhabits.core.sharing.InboundWriteStore
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.OwnerIdentityStore
import org.isoron.uhabits.core.sharing.ShareStore
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Imports of backups with categories (see #196). JVM only, see [LoopDBImporterOwnerIdentityTest].
 */
class LoopDBImporterCategoriesTest : BaseUnitTest() {
    private lateinit var uuid: String

    @Test
    fun testBackupWithSeveralCategoriesKeepsThemInOrder() = runTest {
        importBackup(version = DATABASE_VERSION) { db, habitId ->
            db.run("insert into categories(id, name, position) values (101, 'Sport', 0)")
            db.run("insert into categories(id, name, position) values (102, 'Morning', 1)")
            db.run("insert into habit_categories(habit, category, position) values ($habitId, 102, 0)")
            db.run("insert into habit_categories(habit, category, position) values ($habitId, 101, 1)")
        }
        val habit = habitList.getByUUID(uuid)!!
        assertEquals(listOf("Morning", "Sport"), habit.categories.map { it.name })
        assertEquals(setOf("Morning", "Sport"), habitList.categories.getAll().map { it.name }.toSet())
    }

    @Test
    fun testOldBackupWithSingleStringCategoryIsImportedUnchanged() = runTest {
        importBackup(version = 43) { db, habitId ->
            db.run("update Habits set category = 'Fitness' where id = $habitId")
        }
        assertEquals(listOf("Fitness"), habitList.getByUUID(uuid)!!.categories.map { it.name })
    }

    @Test
    fun testImportReusesExistingCategoryByName() = runTest {
        val existing = habitList.categories.getOrCreate("fitness")!!
        importBackup(version = 43) { db, habitId ->
            db.run("update Habits set category = 'Fitness' where id = $habitId")
        }
        assertEquals(listOf(existing), habitList.getByUUID(uuid)!!.categories)
        assertEquals(1, habitList.categories.getAll().size)
    }

    @Test
    fun testBackupWithoutCategoriesImportsFine() = runTest {
        importBackup(version = DATABASE_VERSION) { _, _ -> }
        assertEquals(emptyList(), habitList.getByUUID(uuid)!!.categories)
    }

    @Test
    fun testOtherCategoryNameAndPositionRoundTrip() = runTest {
        importBackup(version = DATABASE_VERSION) { db, _ ->
            CategoryRepository(db).updateOther(OtherCategory("Misc", 2))
        }
        assertEquals(OtherCategory("Misc", 2), habitList.categories.getOther())
    }

    @Test
    fun testBackupFromBeforeTheOtherCategoryKeepsTheDefaults() = runTest {
        importBackup(version = 66) { _, _ -> }
        assertEquals(OtherCategory(), habitList.categories.getOther())
    }

    @Test
    fun testImportKeepsTheOtherCategoryOfAUsedApp() = runTest {
        habitList.categories.updateOther(OtherCategory("Mine", 1))
        importBackup(version = DATABASE_VERSION) { db, _ ->
            CategoryRepository(db).updateOther(OtherCategory("Misc", 2))
        }
        assertEquals(OtherCategory("Mine", 1), habitList.categories.getOther())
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
