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
import org.isoron.platform.io.TestDatabaseHelper
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.BaseUnitTest
import org.isoron.uhabits.core.models.Dormancy
import org.isoron.uhabits.core.models.Membership
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JointHabitStoreTest : BaseUnitTest() {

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

    private suspend fun filledStore(): JointHabitStore {
        val store = JointHabitStore(TestDatabaseHelper.createEmptyDatabase())
        store.put(joint)
        members.forEach { store.putMember(it) }
        return store
    }

    @Test
    fun testARetiredJointHabitMakesRoomForANewOne() = runTest {
        val store = filledStore()
        store.retire(joint.habitUuid)
        val retired = store.findByHabit(joint.habitUuid)!!
        assertNull(store.findByJointId(joint.jointId))
        assertEquals(joint.jointId, retired.sharedId)
        assertEquals(members.map { it.copy(jointId = retired.jointId) }, store.members(retired.jointId))
        assertTrue(store.members(joint.jointId).isEmpty())
    }

    @Test
    fun testRoundTripAndReplace() = runTest {
        val store = filledStore()
        assertEquals(joint, store.findByHabit("h1"))
        assertEquals(joint, store.findByJointId("j1"))
        assertEquals(members, store.members("j1"))

        val ended = joint.copy(state = JointHabit.State.ENDED, ownShareId = null)
        store.put(ended)
        val removed = members[1].copy(state = JointMember.State.REMOVED)
        store.putMember(removed)
        assertEquals(listOf(ended), store.findAll())
        assertEquals(listOf(members[0], removed), store.members("j1"))
    }

    @Test
    fun testDeleteAndClearRemoveMembers() = runTest {
        val store = filledStore()
        store.delete("h1")
        assertNull(store.findByHabit("h1"))
        assertTrue(store.members("j1").isEmpty())

        val other = filledStore()
        other.clear()
        assertTrue(other.findAll().isEmpty())
        assertTrue(other.members("j1").isEmpty())
    }
}
