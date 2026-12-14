/*
 * Copyright (C) 2016-2026 Álinson Santos Xavier <git@axavier.org>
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
package org.isoron.uhabits.acceptance

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.openActionBarOverflowOrOptionsMenu
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.action.ViewActions.typeText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import kotlinx.coroutines.runBlocking
import org.hamcrest.CoreMatchers.not
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.acceptance.steps.CommonSteps.clickText
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDisplaysText
import org.isoron.uhabits.activities.habits.edit.EditHabitActivity
import org.isoron.uhabits.core.events.HabitEvent
import org.isoron.uhabits.core.models.CheatDayOverrides
import org.isoron.uhabits.core.models.CustomCheatDays
import org.isoron.uhabits.core.models.HabitType
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendStore
import org.isoron.uhabits.core.sharing.JointHabit
import org.isoron.uhabits.core.sharing.JointMetadata
import org.isoron.uhabits.core.sharing.JointMetadataMember
import org.isoron.uhabits.core.sharing.Redemption
import org.isoron.uhabits.core.sharing.ShareKey
import org.isoron.uhabits.core.sharing.SharedHabitMetadata
import org.isoron.uhabits.sharing.FriendsStatus
import org.isoron.uhabits.sharing.JointHabitActivity
import org.isoron.uhabits.sharing.OfferActivity
import org.isoron.uhabits.sharing.SharedPreferencesFriendPins
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Creating, joining (#443), leaving (#446) and managing the members (#447) of a joint habit. The sharing
 * server cannot be reached.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class JointHabitTest : BaseUserInterfaceTest() {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val component by lazy { (context.applicationContext as HabitsApplication).component }
    private val store by lazy { FriendStore(component.db) }
    private val pins by lazy { SharedPreferencesFriendPins(context) }

    @After
    fun removeJointData() {
        component.jointHabitStore.clear()
        store.findAll().forEach { store.delete(it.id) }
        pins.clear()
        FriendsStatus(context).clear()
    }

    @Test
    fun shouldCreateAJointHabitWithAFriend() {
        component.preferences.sharingServerUrl = SERVER
        pinAlice()
        context.startActivity(
            Intent(context, EditHabitActivity::class.java)
                .putExtra("habitType", HabitType.YES_NO.value)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        onView(withId(R.id.nameInput)).perform(typeText("Walk"), closeSoftKeyboard())

        onView(withId(R.id.togetherPicker)).perform(scrollTo(), click())
        clickText("Alice")
        onView(withText(android.R.string.ok)).perform(click())
        onView(withId(R.id.togetherPicker)).check(matches(withText("Alice")))
        onView(withId(R.id.buttonSave)).perform(click())
        verifyDisplaysText("Alice is not checked yet")
        onView(withText("Share anyway")).perform(click())

        val joint = waitFor { component.jointHabitStore.findAll().singleOrNull() }
        assertNotNull(component.habitList.getByUUID(joint.habitUuid))
        waitFor { component.jointHabitStore.members(joint.jointId).takeIf { it.size == 2 } }

        // The habit screen says how the members are doing
        context.startActivity(
            component.intentFactory.startShowHabitActivity(context, component.habitList.getByUUID(joint.habitUuid)!!.id!!)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        // The hidden sharing row has the same text, so ask the card itself
        onView(withId(R.id.togetherTitle)).check(matches(withText("Together with Alice")))
        verifyDisplaysText("Today")
        verifyDisplaysText("Not counting yet")
    }

    @Test
    fun shouldJoinAJointHabitFromTheInvitation() {
        pinAlice()
        val shareId = invitation()
        context.startActivity(
            OfferActivity.intent(context, shareId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        verifyDisplaysText("Alice invites you to do “Steps” together")
        verifyDisplaysText("Just follow")

        clickText("Do it together")

        verifyDisplaysText("Members")
        verifyDisplaysText("You do not count yet")
        verifyDisplaysText("Alice")
        val joint = component.jointHabitStore.findAll().single()
        assertEquals("Steps", component.habitList.getByUUID(joint.habitUuid)!!.name)
    }

    @Test
    fun shouldLeaveAJointHabitAndContinueAlone() {
        pinAlice()
        context.startActivity(
            OfferActivity.intent(context, invitation())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        clickText("Do it together")
        verifyDisplaysText("Members")
        val joint = component.jointHabitStore.findAll().single()
        val habits = component.habitList.size()

        clickText("Leave this habit")
        verifyDisplaysText("Continue alone")
        verifyDisplaysText("Just leave")
        // "Continue alone" is preselected
        clickText("Leave")

        val frozen = component.habitList.getByUUID(joint.habitUuid)!!
        waitFor { frozen.takeIf { it.isArchived } }
        assertEquals(JointHabit.State.ENDED, component.jointHabitStore.findByHabit(joint.habitUuid)!!.state)
        assertEquals(habits + 1, component.habitList.size())
        val copy = component.habitList.single { it.name == "Steps" && it.uuid != joint.habitUuid }
        assertFalse(component.jointGroups.isJoint(copy))

        // The copy opens: a habit of its own, without the card of a joint habit
        waitFor {
            runCatching { onView(withId(R.id.togetherCard)).check(matches(not(isDisplayed()))) }.getOrNull()
        }

        // The archived habit still says who it was done with
        context.startActivity(
            component.intentFactory.startShowHabitActivity(context, frozen.id!!)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        onView(withId(R.id.togetherTitle)).check(matches(withText("Together with Alice")))
    }

    @Test
    fun shouldSetAMemberDormantAndLeaveByArchiving() {
        pinAlice()
        context.startActivity(
            OfferActivity.intent(context, invitation())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        clickText("Do it together")
        verifyDisplaysText("Members")
        val joint = component.jointHabitStore.findAll().single()
        fun alice() = component.jointHabitStore.members(joint.jointId).single { it.fingerprint == ALICE }

        clickText("Alice")
        clickText("Set dormant")
        waitFor { alice().dormantSince }
        clickText("Alice")
        clickText("Count again")
        waitFor { alice().takeIf { it.dormantSince == null } }

        val habit = component.habitList.getByUUID(joint.habitUuid)!!
        context.startActivity(
            component.intentFactory.startShowHabitActivity(context, habit.id!!)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        openActionBarOverflowOrOptionsMenu(context)
        onView(withText(R.string.archive)).perform(click())
        verifyDisplaysText("Leave and archive?")
        onView(withText("Just leave")).perform(click())

        waitFor { habit.takeIf { it.isArchived } }
        assertEquals(JointHabit.State.ENDED, component.jointHabitStore.findByHabit(joint.habitUuid)!!.state)
    }

    @Test
    fun shouldRemoveAMemberAsTheCreator() {
        pinAlice()
        val habit = component.modelFactory.buildHabit().apply { name = "Walk" }
        component.habitList.add(habit)
        runBlocking { component.jointGroups.create(habit, pins.all(), SERVER) }
        context.startActivity(
            JointHabitActivity.intent(context, habit)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )

        clickText("Alice")
        clickText("Remove from this habit")
        verifyDisplaysText("Remove Alice?")
        onView(withText("Remove")).perform(click())

        val joint = component.jointHabitStore.findAll().single()
        waitFor { component.jointHabitStore.members(joint.jointId).single { it.fingerprint == ALICE }.leftOn }
    }

    private fun <T : Any> waitFor(value: () -> T?): T {
        val end = System.currentTimeMillis() + 10_000
        while (true) {
            value()?.let { return it }
            check(System.currentTimeMillis() < end) { "timed out" }
            Thread.sleep(100)
        }
    }

    private fun pinAlice() = pins.put(
        FriendPin(
            serverUrl = SERVER,
            personId = "Alice",
            x25519PublicKey = "x",
            ed25519PublicKey = "ed",
            fingerprint = ALICE,
            displayName = "Alice",
            pinnedAt = 0,
            state = FriendPin.State.PINNED,
            friendshipId = "friendship-alice",
            verified = false
        )
    )

    /** A followed habit of Alice that invites the user; returns its id. */
    private fun invitation(): Long {
        val share = store.insert(
            SERVER,
            Redemption("share-alice", "reader", "token", "active"),
            ShareKey.generate(),
            createdAt = 0,
            friendshipId = "friendship-alice"
        )
        val since = getToday()
        val joint = JointMetadata(
            id = "joint-1",
            since = since,
            createdBy = ALICE,
            rev = 1,
            updatedAt = 1,
            by = ALICE,
            cheatDays = CheatDayOverrides().changedFrom(LocalDate(0), CustomCheatDays(1, 7)).encode(),
            dueDays = "",
            weeklyPlan = "",
            streakUnit = -1,
            firstWeekday = 2,
            members = listOf(
                JointMetadataMember(ALICE, SERVER, since = since),
                JointMetadataMember(component.identityService.fingerprint(), SERVER)
            )
        )
        store.update(
            share.id,
            share.status,
            1,
            SharedHabitMetadata(
                name = "Steps",
                description = "",
                category = "",
                color = 3,
                frequencyNumerator = 1,
                frequencyDenominator = 1,
                habitType = HabitEvent.Type.YES_NO,
                unit = "",
                target = null,
                targetType = null,
                historyStart = since,
                joint = joint
            ),
            canWrite = false
        )
        return share.id
    }

    private companion object {
        const val SERVER = "https://habits.invalid"
        const val ALICE = "1"
    }
}
