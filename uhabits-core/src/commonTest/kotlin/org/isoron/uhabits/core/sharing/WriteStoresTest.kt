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
package org.isoron.uhabits.core.sharing

import kotlinx.coroutines.test.runTest
import org.isoron.platform.io.Database
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [ShareWriterStore] and [InboundWriteStore]. */
class WriteStoresTest {
    private val day = LocalDate(2026, 11, 24)

    private val databases = mutableListOf<Database>()

    private suspend fun database() = TestDatabaseHelper.createEmptyDatabase().also { databases.add(it) }

    // sql.js keeps every open database in one WebAssembly heap; close them, or later tests run out of memory.
    @AfterTest
    fun closeDatabases() {
        databases.forEach { it.close() }
    }

    private fun writer(shareId: String = "s1", friendship: String = "f1", server: String = "https://a") =
        ShareWriter(server, shareId, friendship, "p-$friendship", 1000)

    private fun write(requestId: String, createdAt: Long = 1, date: LocalDate = day) = InboundWrite(
        requestId = requestId,
        shareId = "s1",
        habitUuid = "h1",
        friendshipId = "f1",
        senderIdentityId = "i1",
        date = date,
        prevValue = null,
        prevTime = null,
        newValue = 2,
        newTime = 840,
        status = InboundWrite.Status.APPLIED,
        reason = null,
        createdAt = createdAt,
        receivedAt = createdAt + 1,
        appliedAt = createdAt + 2
    )

    @Test
    fun testPutReplacesThePermissionOfTheSameFriend() = runTest {
        val store = ShareWriterStore(database())
        store.put(writer())
        store.put(writer().copy(maxDaysBack = 7))
        assertEquals(listOf(writer().copy(maxDaysBack = 7)), store.findAll())
        assertEquals(writer().copy(maxDaysBack = 7), store.find("https://a", "s1", "f1"))
        assertNull(store.find("https://b", "s1", "f1"))
    }

    @Test
    fun testRemovingPermissions() = runTest {
        val store = ShareWriterStore(database())
        store.put(writer("s1", "f1"))
        store.put(writer("s1", "f2"))
        store.put(writer("s2", "f1"))
        store.put(writer("s2", "f2"))
        store.put(writer("s3", "f3"))
        store.remove("https://a", "s1", "f1")
        assertEquals(listOf(writer("s1", "f2")), store.findByShare("https://a", "s1"))
        store.removeShare("https://a", "s1")
        assertTrue(store.findByShare("https://a", "s1").isEmpty())
        store.removeFriendship("https://a", "f2")
        assertEquals(listOf(writer("s2", "f1"), writer("s3", "f3")), store.findAll())
        store.clear()
        assertTrue(store.findAll().isEmpty())
    }

    @Test
    fun testARequestIdIsStoredOnce() = runTest {
        val store = InboundWriteStore(database())
        val first = write("r1")
        store.insert(first)
        store.insert(first.copy(status = InboundWrite.Status.REJECTED, reason = "again"))
        assertEquals(first, store.find("r1"))
        assertEquals(listOf(first), store.findAll())
        assertNull(store.find("r2"))
    }

    @Test
    fun testFindByDayReturnsTheOldestFirst() = runTest {
        val store = InboundWriteStore(database())
        store.insert(write("r2", createdAt = 20))
        store.insert(write("r1", createdAt = 10))
        store.insert(write("r3", createdAt = 5, date = day.minus(1)))
        assertEquals(listOf("r1", "r2"), store.findByDay("h1", day).map { it.requestId })
        assertTrue(store.findByDay("h2", day).isEmpty())
    }

    @Test
    fun testCountAppliedSince() = runTest {
        val store = InboundWriteStore(database())
        store.insert(write("r1", createdAt = 10))
        store.insert(write("r2", createdAt = 20))
        store.insert(write("r3", createdAt = 30).copy(status = InboundWrite.Status.CONFLICT, appliedAt = null))
        store.markUndone("r2", 40)
        assertEquals(2, store.countAppliedSince("f1", 0))
        assertEquals(1, store.countAppliedSince("f1", 13))
        assertEquals(0, store.countAppliedSince("f2", 0))
    }

    @Test
    fun testUndoingNeedsANewAcknowledgement() = runTest {
        val store = InboundWriteStore(database())
        store.insert(write("r1"))
        assertEquals(listOf("r1"), store.findUnacknowledged().map { it.requestId })
        store.markAcknowledged("r1", 50)
        assertTrue(store.findUnacknowledged().isEmpty())
        store.markUndone("r1", 60)
        assertEquals(
            listOf(write("r1").copy(status = InboundWrite.Status.UNDONE, undoneAt = 60)),
            store.findUnacknowledged()
        )
        store.clear()
        assertTrue(store.findAll().isEmpty())
    }
}
