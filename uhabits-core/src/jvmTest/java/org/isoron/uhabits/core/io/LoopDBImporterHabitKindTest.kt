/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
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
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.models.NumericalHabitType
import org.isoron.uhabits.core.sharing.InboundWriteStore
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.OwnerIdentityStore
import org.isoron.uhabits.core.sharing.ShareStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Backups keep the habit kind "time of day" and its target (see #165); other kinds are unaffected. */
class LoopDBImporterHabitKindTest : BaseUnitTest() {

    @Test
    fun testBackupKeepsTimeOfDayHabit() = runTest {
        val uuid = importBackup("type = 2, target_type = 1, target_value = 420.0")
        val habit = habitList.getByUUID(uuid)!!
        assertEquals(HabitType.TIME_OF_DAY, habit.type)
        assertEquals(NumericalHabitType.AT_MOST, habit.targetType)
        assertEquals(420.0, habit.targetValue)
        assertTrue(habit.isTimeOfDay)
    }

    @Test
    fun testOlderBackupHasNoTimeOfDayHabits() = runTest {
        importBackup(null)
        assertTrue(habitList.size() > 0)
        assertTrue(habitList.none { it.isTimeOfDay })
    }

    private suspend fun importBackup(set: String?): String {
        val userFile: UserFile = copyResourceToTempFile("loop.db")
        val db = databaseOpener().open(userFile.pathString)
        db.migrateTo(DATABASE_VERSION) { TestDatabaseHelper.loadMigrationSQL(it) }
        val id = db.querySingle("SELECT id FROM Habits ORDER BY id LIMIT 1") { it.getLong(0) }!!
        val uuid = db.querySingle("SELECT uuid FROM Habits WHERE id = $id") { it.getText(0) }!!
        if (set != null) db.run("UPDATE Habits SET $set WHERE id = $id")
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
        assertNotNull(habitList.getByUUID(uuid))
        return uuid
    }
}
