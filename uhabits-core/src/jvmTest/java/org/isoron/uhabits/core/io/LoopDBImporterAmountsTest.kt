package org.isoron.uhabits.core.io

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.io.UserFile
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.querySingle
import org.isoron.platform.io.run
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.DATABASE_VERSION
import org.isoron.uhabits.core.models.Amount
import org.isoron.uhabits.core.sharing.InboundWriteStore
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.OwnerIdentityStore
import org.isoron.uhabits.core.sharing.ShareStore
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Backups keep the single timed amounts of a day (issue #161); backups without them import the day
 * total as it was, with no list of amounts.
 */
class LoopDBImporterAmountsTest : BaseUnitTest() {
    private val date = LocalDate(9000)

    @Test
    fun testTimedAmountsAreImportedInOrder() = runTest {
        val uuid = importBackup(withAmounts = true)
        val entry = habitList.getByUUID(uuid)!!.originalEntries.get(date)
        assertEquals(1000, entry.value)
        assertEquals(listOf(Amount(250, 550), Amount(500, null), Amount(250, 1085)), entry.amounts)
    }

    @Test
    fun testBackupWithoutAmountsKeepsTheDayTotal() = runTest {
        val uuid = importBackup(withAmounts = false)
        val entry = habitList.getByUUID(uuid)!!.originalEntries.get(date)
        assertEquals(1000, entry.value)
        assertEquals(emptyList(), entry.amounts)
    }

    @Test
    fun testImportingTheSameBackupTwiceDoesNotDuplicateAmounts() = runTest {
        val userFile = writeBackup(withAmounts = true)
        val uuid = importBackup(userFile)
        importBackup(userFile)
        assertEquals(3, habitList.getByUUID(uuid)!!.originalEntries.get(date).amounts.size)
    }

    private suspend fun writeBackup(withAmounts: Boolean): UserFile {
        val userFile: UserFile = copyResourceToTempFile("loop.db")
        val db = databaseOpener().open(userFile.pathString)
        db.migrateTo(DATABASE_VERSION) { TestDatabaseHelper.loadMigrationSQL(it) }
        val habitId = db.querySingle("SELECT id FROM Habits ORDER BY id LIMIT 1") { it.getLong(0) }!!
        db.run("DELETE FROM Repetitions WHERE habit = $habitId")
        db.run("DELETE FROM EntryAmounts WHERE habit = $habitId")
        db.run(
            "INSERT INTO Repetitions(habit, timestamp, value, notes, time_of_day) " +
                "VALUES ($habitId, ${date.unixTime}, 1000, '', 1085)"
        )
        if (withAmounts) {
            for ((value, time) in listOf(250 to "550", 500 to "NULL", 250 to "1085")) {
                db.run(
                    "INSERT INTO EntryAmounts(habit, timestamp, value, time_of_day) " +
                        "VALUES ($habitId, ${date.unixTime}, $value, $time)"
                )
            }
        }
        db.close()
        return userFile
    }

    private suspend fun importBackup(withAmounts: Boolean): String {
        val userFile = writeBackup(withAmounts)
        return importBackup(userFile)
    }

    private suspend fun importBackup(userFile: UserFile): String {
        val db = databaseOpener().open(userFile.pathString)
        val uuid = db.querySingle("SELECT uuid FROM Habits ORDER BY id LIMIT 1") { it.getText(0) }!!
        db.close()
        LoopDBImporter(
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
        ).importHabitsFromFile(userFile)
        return uuid
    }
}
