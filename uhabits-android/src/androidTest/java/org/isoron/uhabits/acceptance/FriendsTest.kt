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
package org.isoron.uhabits.acceptance

import android.content.Context
import android.content.Intent
import android.widget.Button
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.action.ViewActions.typeText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.hamcrest.CoreMatchers.allOf
import org.hamcrest.CoreMatchers.startsWith
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getToday
import org.isoron.uhabits.BaseUserInterfaceTest
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.acceptance.steps.CommonSteps.clickText
import org.isoron.uhabits.acceptance.steps.CommonSteps.launchApp
import org.isoron.uhabits.acceptance.steps.CommonSteps.verifyDisplaysText
import org.isoron.uhabits.core.events.HabitEvent
import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendStore
import org.isoron.uhabits.core.sharing.InboundWrite
import org.isoron.uhabits.core.sharing.Redemption
import org.isoron.uhabits.core.sharing.ShareKey
import org.isoron.uhabits.core.sharing.SharedHabitMetadata
import org.isoron.uhabits.intents.IntentFactory
import org.isoron.uhabits.sharing.CompareActivity
import org.isoron.uhabits.sharing.FriendConnectionsActivity
import org.isoron.uhabits.sharing.FriendsActivity
import org.isoron.uhabits.sharing.FriendsStatus
import org.isoron.uhabits.sharing.ShareHabitActivity
import org.isoron.uhabits.sharing.SharedPreferencesFriendPins
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
@LargeTest
class FriendsTest : BaseUserInterfaceTest() {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store by lazy {
        FriendStore((context.applicationContext as HabitsApplication).component.db)
    }
    private val component by lazy { (context.applicationContext as HabitsApplication).component }
    private val pins by lazy { SharedPreferencesFriendPins(context) }

    @After
    fun removeFriendData() {
        store.findAll().forEach { store.delete(it.id) }
        pins.clear()
        component.inboundWriteStore.clear()
        FriendsStatus(context).clear()
    }

    @Test
    fun shouldShowWhoseHabitItIs() {
        pin("Alice", "friendship-alice")
        pin("Bob", "friendship-bob")
        follow("share-alice", "friendship-alice")
        follow("share-bob", "friendship-bob")
        follow("share-link", null)

        startActivity(FriendsActivity::class.java)

        verifyDisplaysText("Alice")
        verifyDisplaysText("Bob")
        verifyDisplaysText("From an old invite link ($HOST)")
    }

    @Test
    fun shouldOpenTheFriendAndTheirHabit() {
        pin("Alice", "friendship-alice")
        follow("share-alice", "friendship-alice")
        startActivity(FriendsActivity::class.java)

        clickText("Alice")
        verifyDisplaysText("Alice shares with you")
        verifyDisplaysText("Name on this phone")

        clickText("Running")
        verifyDisplaysText("From Alice · read only")
        verifyDisplaysText("Stop following")
    }

    @Test
    fun shouldRecordAnEntryInAFriendsHabit() {
        pin("Alice", "friendship-alice")
        follow("share-alice", "friendship-alice", canWrite = true)
        startActivity(FriendsActivity::class.java)
        clickText("Alice")
        clickText("Running")
        verifyDisplaysText("From Alice · you can record")

        clickText("Done")

        verifyDisplaysText("Your entry is kept and sent later.")
        verifyDisplaysText("Remove my entry")
    }

    @Test
    fun shouldReachTheFriendsScreenFromTheHabitList() {
        launchApp()

        onView(withContentDescription("Friends")).perform(click())

        verifyDisplaysText("No friends yet")
        verifyDisplaysText("Add a friend")
    }

    @Test
    fun shouldSwitchBetweenTheListAndFriendsTabs() {
        launchApp()
        onView(withId(R.id.tabFriends)).perform(click())
        verifyDisplaysText("Add a friend")

        onView(withId(R.id.tabList)).perform(click())

        onView(withId(R.id.tabFriends)).check(matches(isDisplayed()))
        onView(withContentDescription("Add habit")).check(matches(isDisplayed()))
    }

    /** The tab bar stays where it is when switching tabs, so the layout does not jump (see #517). */
    @Test
    fun shouldKeepTheTabBarInPlaceWhenSwitchingTabs() {
        launchApp()
        val onList = tabBarBounds()
        onView(withId(R.id.tabFriends)).perform(click())
        verifyDisplaysText("Add a friend")
        val onFriends = tabBarBounds()
        assertEquals(onList.toList(), onFriends.toList())

        onView(withId(R.id.tabList)).perform(click())
        onView(withContentDescription("Add habit")).check(matches(isDisplayed()))
        assertEquals(onList.toList(), tabBarBounds().toList())
    }

    /** Top and height of the "List" tab, as a stand-in for the position of the whole tab bar. */
    private fun tabBarBounds(): IntArray {
        var bounds = IntArray(2)
        onView(withId(R.id.tabList)).check { view, _ ->
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            bounds = intArrayOf(location[1], view.height)
        }
        return bounds
    }

    @Test
    fun shouldCheckAFriendByTheEmojis() {
        pin("Alice", "friendship-alice", listOf(0, 17, 52, 24, 57, 20, 47))

        context.startActivity(
            CompareActivity.intent(context, SERVER, "Alice").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )

        verifyDisplaysText("Does Alice see the same, in the same order?")
        onView(withContentDescription("1 of 7: Dog")).check(matches(isDisplayed()))

        clickText("They match")

        assertTrue(pins.find(SERVER, "Alice")!!.verified)
        verifyDisplaysText("You and Alice are friends")
    }

    @Test
    fun shouldOfferToShowOrScanACode() {
        startActivity(FriendConnectionsActivity::class.java)

        verifyDisplaysText("Show my code")
        verifyDisplaysText("Scan a code")
        onView(withContentDescription("Paste a friend link")).perform(typeText("hello"), closeSoftKeyboard())
        clickText("Continue")

        verifyDisplaysText("This is not a valid friends link or friend code.")
    }

    @Test
    fun shouldShareAHabitInOneStep() {
        shareHabit()
        verifyDisplaysText("Add a friend first")

        component.preferences.sharingServerUrl = SERVER
        pin("Alice", "friendship-alice")
        shareHabit()

        verifyDisplaysText("Who can see it?")
        verifyDisplaysText("From today")
        onView(withContentDescription("Share with Alice")).perform(click())
        // "Share" is the title of the screen as well.
        onView(allOf(withText("Share"), isAssignableFrom(Button::class.java))).check(matches(isEnabled()))
    }

    @Test
    fun shouldAllowAFriendToRecordEntries() {
        ServerSocket(0, 0, InetAddress.getByName("127.0.0.1")).use { socket ->
            val server = "http://127.0.0.1:${socket.localPort}"
            thread { answerDiscovery(socket) }
            component.preferences.sharingServerUrl = server
            pin("Alice", "friendship-alice", serverUrl = server)
            shareHabit()

            onView(withContentDescription("Share with Alice")).perform(click())
            assertTrue(device.wait(Until.hasObject(By.desc("Alice can record entries").enabled(true)), 10_000))
            onView(withContentDescription("Alice can record entries")).perform(scrollTo(), click())
            verifyDisplaysText("Let Alice record entries?")
            clickText("Allow anyway")

            verifyDisplaysText("Today and yesterday")
            onView(withContentDescription("One day more")).perform(scrollTo(), click())
            verifyDisplaysText("The last 3 days")
        }
    }

    @Test
    fun shouldShowOnTheHabitScreenWhetherItIsShared() {
        component.preferences.sharingServerUrl = SERVER
        pin("Alice", "friendship-alice")
        context.startActivity(
            IntentFactory().startShowHabitActivity(context, component.habitList.getByPosition(0).id!!)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )

        verifyDisplaysText("Not shared")
        clickText("Not shared")
        verifyDisplaysText("Who can see it?")
    }

    @Test
    fun shouldShowWhoRecordedAnEntryAndUndoIt() {
        pin("Alice", "friendship-alice")
        val habit = component.habitList.getByPosition(0)
        habit.originalEntries.add(Entry(getToday(), Entry.YES_MANUAL))
        habit.recompute()
        record(habit)
        context.startActivity(
            IntentFactory().startShowHabitActivity(context, habit.id!!).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )

        verifyDisplaysText("Recorded by friends")
        verifyDisplaysText("Today: done")
        onView(withText(startsWith("Recorded by Alice, "))).check(matches(isDisplayed()))

        clickText("Undo")

        assertTrue(device.wait(Until.gone(By.text("Today: done")), 10_000))
        assertEquals(Entry.UNKNOWN, habit.originalEntries.get(getToday()).value)
    }

    @Test
    fun shouldTurnOffTheNotificationAboutEntriesOfAFriend() {
        pin("Alice", "friendship-alice")
        startActivity(FriendsActivity::class.java)
        clickText("Alice")

        onView(withContentDescription("Tell me about entries from Alice")).perform(scrollTo(), click())

        assertFalse(pins.find(SERVER, "Alice")!!.notifyEntries)
    }

    private fun record(habit: Habit) = component.inboundWriteStore.insert(
        InboundWrite(
            requestId = "request-1",
            shareId = "share-mine",
            habitUuid = habit.uuid!!,
            friendshipId = "friendship-alice",
            senderIdentityId = "Alice",
            date = getToday(),
            prevValue = Entry.UNKNOWN,
            prevTime = null,
            newValue = Entry.YES_MANUAL,
            newTime = null,
            status = InboundWrite.Status.APPLIED,
            reason = null,
            createdAt = 0,
            receivedAt = 0,
            appliedAt = 0
        )
    )

    /** A sharing server that only says what it can do, until [socket] is closed. */
    private fun answerDiscovery(socket: ServerSocket) {
        val body = """{"apiVersions":["v1"],"version":"test","features":["writes-v1"]}"""
        while (true) {
            try {
                socket.accept().use { client ->
                    val request = client.getInputStream().bufferedReader()
                    while (!request.readLine().isNullOrEmpty()) Unit
                    client.getOutputStream().write(
                        (
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" +
                                "Content-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                            ).toByteArray()
                    )
                }
            } catch (e: IOException) {
                if (socket.isClosed) return
            }
        }
    }

    private fun shareHabit() = context.startActivity(
        ShareHabitActivity.intent(context, component.habitList.getByPosition(0))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    )

    private fun pin(
        name: String,
        friendshipId: String,
        emojis: List<Int>? = null,
        serverUrl: String = SERVER
    ) = pins.put(
        FriendPin(
            serverUrl = serverUrl,
            personId = name,
            x25519PublicKey = "x",
            ed25519PublicKey = "ed",
            fingerprint = "1",
            displayName = name,
            pinnedAt = 0,
            state = FriendPin.State.PINNED,
            friendshipId = friendshipId,
            verified = false,
            emojiIndices = emojis
        )
    )

    private fun follow(shareId: String, friendshipId: String?, canWrite: Boolean = false) {
        val share = store.insert(
            SERVER,
            Redemption(shareId, "reader", "token", "active"),
            ShareKey.generate(),
            createdAt = 0,
            friendshipId = friendshipId
        )
        store.update(
            share.id,
            share.status,
            1,
            SharedHabitMetadata(
                name = "Running",
                description = "",
                category = "",
                color = 3,
                frequencyNumerator = 1,
                frequencyDenominator = 1,
                habitType = HabitEvent.Type.YES_NO,
                unit = "",
                target = null,
                targetType = null,
                historyStart = LocalDate(2015, 1, 1)
            ),
            canWrite = canWrite
        )
    }

    private companion object {
        const val HOST = "habits.invalid"
        const val SERVER = "https://$HOST"
    }
}
