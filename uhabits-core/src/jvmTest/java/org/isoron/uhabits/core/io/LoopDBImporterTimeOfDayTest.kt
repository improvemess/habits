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
import org.isoron.uhabits.core.sharing.InboundWriteStore
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.OwnerIdentityStore
import org.isoron.uhabits.core.sharing.ShareStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Backups keep the time of day of an entry (issue #160); backups without it import with no time.
 */
class LoopDBImporterTimeOfDayTest : BaseUnitTest() {
    private val date = LocalDate(9000)

    @Test
    fun testTimeOfDayIsImported() = runTest {
        val uuid = importBackup(time = "495")
        assertEquals(495, habitList.getByUUID(uuid)!!.originalEntries.get(date).timeOfDay)
    }

    @Test
    fun testBackupWithoutTimeImportsWithNull() = runTest {
        val uuid = importBackup(time = "NULL")
        val entry = habitList.getByUUID(uuid)!!.originalEntries.get(date)
        assertEquals(2, entry.value)
        assertNull(entry.timeOfDay)
    }

    @Test
    fun testTimeAfterMidnightPastTwentyFourHoursKeepsItsValue() = runTest {
        // 00:30 of an extended day is stored as 24:30 = 1470 minutes (see #173)
        val uuid = importBackup(time = "NULL", value = 1_470_000)
        assertEquals(1_470_000, habitList.getByUUID(uuid)!!.originalEntries.get(date).value)
    }

    private suspend fun importBackup(time: String, value: Int = 2): String {
        val userFile: UserFile = copyResourceToTempFile("loop.db")
        val db = databaseOpener().open(userFile.pathString)
        db.migrateTo(DATABASE_VERSION) { TestDatabaseHelper.loadMigrationSQL(it) }
        val habitId = db.querySingle("SELECT id FROM Habits ORDER BY id LIMIT 1") { it.getLong(0) }!!
        val uuid = db.querySingle("SELECT uuid FROM Habits WHERE id = $habitId") { it.getText(0) }!!
        db.run("DELETE FROM Repetitions WHERE habit = $habitId")
        db.run(
            "INSERT INTO Repetitions(habit, timestamp, value, notes, time_of_day) " +
                "VALUES ($habitId, ${date.unixTime}, $value, '', $time)"
        )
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
        userFile.delete()
        return uuid
    }
}
