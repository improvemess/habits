/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.core.io

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.io.UserFile
import org.isoron.platform.io.migrateTo
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.DATABASE_VERSION
import org.isoron.uhabits.core.models.Dormancy
import org.isoron.uhabits.core.models.Membership
import org.isoron.uhabits.core.sharing.InboundWrite
import org.isoron.uhabits.core.sharing.InboundWriteStore
import org.isoron.uhabits.core.sharing.JointHabit
import org.isoron.uhabits.core.sharing.JointHabitStore
import org.isoron.uhabits.core.sharing.JointMember
import org.isoron.uhabits.core.sharing.OutboundWrite
import org.isoron.uhabits.core.sharing.OutboundWriteStore
import org.isoron.uhabits.core.sharing.OwnerIdentity
import org.isoron.uhabits.core.sharing.OwnerIdentityStore
import org.isoron.uhabits.core.sharing.ShareStore
import org.isoron.uhabits.core.sharing.ShareWriter
import org.isoron.uhabits.core.sharing.ShareWriterStore
import org.isoron.uhabits.core.sharing.SharedEntry
import org.isoron.uhabits.core.sharing.WriteRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Backups with write permissions and incoming writes (see #369). JVM only, like the other database file tests. */
class LoopDBImporterWritesTest : BaseUnitTest() {

    private lateinit var localDb: Database

    private val joint = JointHabit(
        habitUuid = "h1",
        jointId = "j1",
        ownShareId = "s1",
        state = JointHabit.State.ACTIVE,
        since = LocalDate(2026, 11, 24),
        configRevision = 3,
        configUpdatedAt = 100,
        configBy = "fp2",
        createdBy = "fp1",
        settings = "{\"name\":\"Steps\"}",
        deletePending = true
    )

    private val members = listOf(
        JointMember(
            jointId = "j1",
            fingerprint = "fp1",
            serverUrl = "https://a",
            friendshipId = "f1",
            friendShareId = "s2",
            state = JointMember.State.LEFT,
            countsSince = LocalDate(2026, 11, 25),
            leftOn = LocalDate(2026, 11, 28),
            dormancies = listOf(
                Dormancy(LocalDate(2026, 11, 25), LocalDate(2026, 11, 26), 5, "fp2"),
                Dormancy(LocalDate(2026, 11, 27), changedAt = 7, changedBy = "fp1")
            ),
            granted = true,
            earlier = listOf(
                Membership(LocalDate(2026, 11, 1), LocalDate(2026, 11, 3)),
                Membership(LocalDate(2026, 11, 10), null)
            )
        ),
        JointMember(
            jointId = "j1",
            fingerprint = "fp2",
            serverUrl = "https://b",
            friendshipId = null,
            friendShareId = null,
            state = JointMember.State.INVITED
        )
    )

    private val applied = InboundWrite(
        requestId = "r1",
        shareId = "s1",
        habitUuid = "h1",
        friendshipId = "f1",
        senderIdentityId = "i1",
        date = LocalDate(2026, 11, 24),
        prevValue = -1,
        prevTime = null,
        newValue = 2,
        newTime = 840,
        status = InboundWrite.Status.APPLIED,
        reason = null,
        createdAt = 10,
        receivedAt = 11,
        appliedAt = 12,
        ackedAt = 13,
        writeRequestId = "w1",
        senderFingerprint = "fingerprint",
        op = WriteRequest.Op.ADD
    )

    private val undone = applied.copy(
        requestId = "r2",
        prevValue = 1000,
        prevTime = 480,
        newValue = 3000,
        status = InboundWrite.Status.UNDONE,
        reason = "by owner",
        createdAt = 20,
        undoneAt = 21,
        ackedAt = null
    )

    @Test
    fun testTheHistoryOfWritesSurvivesARoundTrip() = runTest {
        localDb = buildMemoryDatabase()
        importBackup(DATABASE_VERSION) { db ->
            InboundWriteStore(db).insert(applied)
            InboundWriteStore(db).insert(undone)
        }
        assertEquals(listOf(applied, undone), InboundWriteStore(localDb).findAll())
    }

    @Test
    fun testKnownRequestsAreSkipped() = runTest {
        localDb = buildMemoryDatabase()
        InboundWriteStore(localDb).insert(undone.copy(requestId = "r1", createdAt = 10))
        importBackup(DATABASE_VERSION) { db -> InboundWriteStore(db).insert(applied) }
        assertEquals(
            listOf(undone.copy(requestId = "r1", createdAt = 10)),
            InboundWriteStore(localDb).findAll()
        )
    }

    @Test
    fun testWritePermissionsAreNotImported() = runTest {
        localDb = buildMemoryDatabase()
        importBackup(DATABASE_VERSION) { db ->
            ShareWriterStore(db).put(ShareWriter("https://a", "s1", "f1", "p1", 1))
        }
        assertTrue(ShareWriterStore(localDb).findAll().isEmpty())
    }

    @Test
    fun testOwnPendingRequestsAreNotImported() = runTest {
        localDb = buildMemoryDatabase()
        importBackup(DATABASE_VERSION) { db ->
            OutboundWriteStore(db).insert(
                OutboundWrite(
                    requestId = "r3",
                    serverUrl = "https://a",
                    shareId = "s1",
                    date = applied.date,
                    op = WriteRequest.Op.SET,
                    entry = SharedEntry(SharedEntry.State.YES),
                    timeOfDay = null,
                    createdAt = 1,
                    expiresAt = 2
                )
            )
        }
        assertTrue(OutboundWriteStore(localDb).findAll().isEmpty())
    }

    @Test
    fun testJointHabitsAreImportedTogetherWithShares() = runTest {
        localDb = buildMemoryDatabase()
        importBackup(DATABASE_VERSION) { db ->
            OwnerIdentityStore(db).save(OwnerIdentity.generate())
            putJoint(db)
        }
        val store = JointHabitStore(localDb)
        assertEquals(listOf(joint), store.findAll())
        assertEquals(members, store.members("j1"))
    }

    @Test
    fun testJointHabitsAreNotImportedWithoutIdentity() = runTest {
        localDb = buildMemoryDatabase()
        importBackup(DATABASE_VERSION) { db -> putJoint(db) }
        assertTrue(JointHabitStore(localDb).findAll().isEmpty())
    }

    @Test
    fun testLocalJointHabitIsKept() = runTest {
        localDb = buildMemoryDatabase()
        val local = joint.copy(configRevision = 4)
        JointHabitStore(localDb).put(local)
        importBackup(DATABASE_VERSION) { db ->
            OwnerIdentityStore(db).save(OwnerIdentity.generate())
            putJoint(db)
        }
        assertEquals(listOf(local), JointHabitStore(localDb).findAll())
        assertTrue(JointHabitStore(localDb).members("j1").isEmpty())
    }

    private fun putJoint(db: Database) {
        val store = JointHabitStore(db)
        store.put(joint)
        members.forEach { store.putMember(it) }
    }

    @Test
    fun testBackupFromBeforeWritesStillImports() = runTest {
        localDb = buildMemoryDatabase()
        importBackup(54) {}
        assertTrue(InboundWriteStore(localDb).findAll().isEmpty())
        assertTrue(JointHabitStore(localDb).findAll().isEmpty())
        assertTrue(habitList.size() > 0)
    }

    /** Migrates a copy of loop.db to [version], lets [prepare] change it, imports it. */
    private suspend fun importBackup(version: Int, prepare: (Database) -> Unit) {
        val userFile: UserFile = copyResourceToTempFile("loop.db")
        val db = databaseOpener().open(userFile.pathString)
        db.migrateTo(version) { TestDatabaseHelper.loadMigrationSQL(it) }
        prepare(db)
        db.close()

        LoopDBImporter(
            habitList,
            modelFactory,
            databaseOpener(),
            commandRunner,
            StandardLogging(),
            fileOpener,
            OwnerIdentityStore(localDb),
            ShareStore(localDb),
            InboundWriteStore(localDb),
            JointHabitStore(localDb)
        ).importHabitsFromFile(userFile)
        userFile.delete()
    }
}
