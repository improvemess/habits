/*
 * Copyright (C) 2016-2021 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <http://www.gnu.org/licenses/>.
 */

package org.isoron.uhabits.core.io

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.io.UserFile
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.querySingle
import org.isoron.platform.io.run
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.DATABASE_VERSION
import org.isoron.uhabits.core.database.HabitData
import org.isoron.uhabits.core.database.HabitRepository
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.HealthConnectDataType
import org.isoron.uhabits.core.sharing.InboundWriteStore
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.OwnerIdentityStore
import org.isoron.uhabits.core.sharing.ShareStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes

/**
 * The Health Connect link (#234) through the database backup, see #237: every record type
 * round-trips, a backup from before the link existed (database version 44) imports with the
 * habit filled in manually, and a backup from a newer app version with a record type this
 * version does not know yet imports as manual instead of failing. The combined round trip of
 * all habit settings is [LoopDBImporterRoundTripTest]. JVM only, see
 * [LoopDBImporterOwnerIdentityTest].
 */
class LoopDBImporterHealthConnectTest : BaseUnitTest() {

    @Test
    fun testEveryRecordTypeRoundTrips() = runTest(timeout = 5.minutes) {
        for (type in HealthConnectDataType.entries) {
            val uuid = "uuid-${type.id}"
            importBackup(writeBackup(uuid, type.id))
            assertEquals(type, habitList.getByUUID(uuid)!!.healthConnectDataType)
        }
    }

    @Test
    fun testUnlinkedHabitStaysManual() = runTest {
        importBackup(writeBackup("uuid-manual", null))
        assertNull(habitList.getByUUID("uuid-manual")!!.healthConnectDataType)
    }

    @Test
    fun testBackupFromBeforeTheLinkImportsAsManual() = runTest {
        val userFile = copyResourceToTempFile("loop.db")
        val db = databaseOpener().open(userFile.pathString)
        db.migrateTo(44) { TestDatabaseHelper.loadMigrationSQL(it) }
        db.run("DELETE FROM Repetitions")
        db.run("DELETE FROM Habits")
        db.run(
            "INSERT INTO Habits(name, color, position, type, uuid, unit, target_value, target_type, freq_num, freq_den) " +
                "VALUES ('Walk', 1, 0, ${HabitType.NUMERICAL.value}, 'uuid-old', 'steps', 8000, 0, 1, 1)"
        )
        val columns = db.querySingle("SELECT COUNT(*) FROM pragma_table_info('Habits') WHERE name = 'health_connect_data_type'") {
            it.getIntOrNull(0)
        }
        assertEquals(0, columns)
        db.close()

        importBackup(userFile)

        val habit = habitList.getByUUID("uuid-old")!!
        assertEquals("Walk", habit.name)
        assertEquals(HabitType.NUMERICAL, habit.type)
        assertNull(habit.healthConnectDataType)
    }

    @Test
    fun testUnknownRecordTypeFromANewerVersionImportsAsManual() = runTest {
        importBackup(writeBackup("uuid-future", "heart_rate"))
        val habit = habitList.getByUUID("uuid-future")!!
        assertEquals("Walk", habit.name)
        assertNull(habit.healthConnectDataType)
    }

    private suspend fun writeBackup(uuid: String, healthConnectDataType: String?): UserFile {
        val userFile = copyResourceToTempFile("loop.db")
        val db = databaseOpener().open(userFile.pathString)
        db.migrateTo(DATABASE_VERSION) { TestDatabaseHelper.loadMigrationSQL(it) }
        db.run("DELETE FROM Repetitions")
        db.run("DELETE FROM Habits")
        db.run("DELETE FROM categories")
        HabitRepository(db).insert(
            HabitData(
                name = "Walk",
                uuid = uuid,
                type = HabitType.NUMERICAL.value,
                unit = "steps",
                targetValue = 8000.0,
                position = 0,
                healthConnectDataType = healthConnectDataType
            )
        )
        db.close()
        return userFile
    }

    private suspend fun importBackup(userFile: UserFile) {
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
    }
}
