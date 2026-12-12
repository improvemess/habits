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
package org.isoron.uhabits.sharing

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.sharing.DigitsReason
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Navigation
import org.isoron.uhabits.sharing.ui.Tone
import org.isoron.uhabits.sharing.ui.margins

/**
 * Makes sure that a friend is who they seem to be (#345): both compare seven
 * emojis, or the safety numbers if the emoji check is not possible. "Checked"
 * is only ever set by the answer given here.
 */
class CompareActivity : FriendsScreenActivity() {

    private lateinit var server: String
    private lateinit var personId: String
    private var polling: Job? = null
    private var answered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        server = intent.getStringExtra(EXTRA_SERVER).orEmpty()
        personId = intent.getStringExtra(EXTRA_PERSON).orEmpty()
    }

    override fun onResume() {
        super.onResume()
        if (!answered) render()
        pin()?.let { FriendsNotifications.cancel(this, it.fingerprint) }
    }

    override fun onPause() {
        polling?.cancel()
        super.onPause()
    }

    /** By person, or by the keys if the server's id of an accepted request is another one. */
    private var fingerprint: String? = null

    private fun pin(): FriendPin? {
        val pins = component.friendConnections.pins().filter { it.serverUrl == server }
        return (pins.firstOrNull { it.personId == personId } ?: pins.firstOrNull { it.fingerprint == fingerprint })
            ?.also { fingerprint = it.fingerprint }
    }

    private fun render() {
        val pin = pin()
        if (pin == null) {
            finish()
            return
        }
        val name = friendName(pin)
        val grid = pin.emojiIndices?.let { sasEmojiGrid(ui, it) }
        when {
            grid != null -> emojis(pin, name, grid)
            component.friendConnections.awaitsEmojis(pin) && pin.digitsReason == null -> waiting(name)
            else -> numbers(pin, name)
        }
    }

    private fun emojis(pin: FriendPin, name: String, grid: View) {
        polling?.cancel()
        val question = ui.paragraph(getString(R.string.friends_emoji_question, name))
        question.margins(left = 4, right = 4)
        val hint = ui.paragraph(getString(R.string.friends_emoji_hint), muted = true)
        hint.margins(left = 4, right = 4)
        answerScreen(pin, listOf(question, ui.card(grid), hint, details(pin)), getString(R.string.friends_compare_emojis), true)
    }

    private fun numbers(pin: FriendPin, name: String) {
        polling?.cancel()
        val reason = when (pin.digitsReason) {
            null, DigitsReason.NOT_OFFERED -> getString(R.string.friends_digits_not_offered)
            DigitsReason.NOT_REVEALED -> getString(R.string.friends_digits_not_revealed)
            else -> getString(R.string.friends_digits_other_side, name)
        }
        val numbers = ui.column(
            safetyNumber(ui, R.string.fc_their_fingerprint, pin.fingerprint),
            safetyNumber(ui, R.string.fc_your_fingerprint, component.friendConnections.ownFingerprint())
        )
        numbers.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(4))
        val question = ui.paragraph(getString(R.string.friends_compare_question, name))
        question.margins(left = 4, right = 4)
        answerScreen(
            pin,
            listOf(ui.banner(Tone.INFO, null, reason), question, ui.card(numbers)),
            getString(R.string.friends_compare_numbers),
            false
        )
    }

    private fun details(pin: FriendPin) = ui.details(
        getString(R.string.friends_details),
        safetyNumber(ui, R.string.fc_their_fingerprint, pin.fingerprint),
        safetyNumber(ui, R.string.fc_your_fingerprint, component.friendConnections.ownFingerprint())
    )

    private fun answerScreen(pin: FriendPin, body: List<View>, title: String, emojis: Boolean) {
        val match = ui.button(getString(R.string.friends_they_match)) {
            val current = pin() ?: pin
            component.friendConnections.setVerified(current, true)
            done(current)
        }
        val differ = ui.button(getString(R.string.friends_they_differ), ButtonKind.DESTRUCTIVE) { mismatch(pin, emojis) }
        val later = ui.button(getString(R.string.inbox_later), ButtonKind.TEXT) { finish() }
        show(body = body, footerViews = listOf(match, differ, later), title = title, navigation = Navigation.CLOSE)
    }

    /** After "They match": what follows, which is sharing a habit with the friend. */
    private fun done(pin: FriendPin) {
        answered = true
        polling?.cancel()
        val name = friendName(pin)
        val friendshipId = pin.friendshipId
        val accepted = pin.state == FriendPin.State.PINNED && friendshipId != null
        val habits = component.habitList.filter { !it.isArchived }
        val text = mutableListOf(
            getString(if (accepted) R.string.friends_done_checked else R.string.friends_done_pending, name)
        )
        if (accepted && habits.isEmpty()) text.add(getString(R.string.friends_done_no_habits))
        val footer = mutableListOf<View>()
        if (accepted) {
            footer.add(
                if (habits.isEmpty()) {
                    ui.button(getString(R.string.friends_create_habit)) { openHabitList() }
                } else {
                    ui.button(getString(R.string.friends_share_with, name)) { pickHabit(habits) }
                }
            )
        }
        val kind = if (footer.isEmpty()) ButtonKind.PRIMARY else ButtonKind.TEXT
        footer.add(ui.button(getString(R.string.friends_done), kind) { finish() })
        show(
            body = listOf(
                ui.hero(
                    "🎉",
                    if (accepted) getString(R.string.friends_done_title, name) else getString(R.string.fc_verified),
                    text.joinToString(" ")
                )
            ),
            footerViews = footer,
            navigation = Navigation.CLOSE
        )
    }

    private fun openHabitList() {
        startActivity(Intent(this, ListHabitsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    private fun pickHabit(habits: List<Habit>) {
        val rows = habits.map { habit ->
            ui.row(habit.name, tail = ui.chevron()) {
                startActivity(Intent(this, ShareHabitActivity::class.java).setData(Uri.parse(habit.uriString)))
                finish()
            }
        }
        sheet(getString(R.string.friends_pick_habit), ui.column(*rows.toTypedArray()))
    }

    /** The friend has to open the app first; asks the server now and then while this screen is open. */
    private fun waiting(name: String) {
        show(
            body = listOf(
                ui.waiting(getString(R.string.friends_waiting_for, name), getString(R.string.friends_waiting_emojis, name))
            ),
            footerViews = listOf(ui.button(getString(R.string.inbox_later), ButtonKind.TEXT) { finish() }),
            title = getString(R.string.friends_compare_emojis),
            navigation = Navigation.CLOSE
        )
        if (polling?.isActive == true) return
        polling = scope.launch {
            while (isActive) {
                val overview = component.refreshFriends(this@CompareActivity)
                val failed = overview.mismatched.firstOrNull { it.fingerprint == fingerprint }
                if (failed != null) {
                    // Explained right here.
                    FriendsStatus(this@CompareActivity).warnings -= friendName(failed)
                    notAdded(friendName(failed), listOf(getString(R.string.friends_sas_failed, friendName(failed))))
                    break
                }
                val pin = pin()
                if (pin == null || pin.emojiIndices != null || pin.digitsReason != null) {
                    polling = null
                    render()
                    break
                }
                delay(POLL_MILLIS)
            }
        }
    }

    /** "They don't match": ends the connection and explains why. */
    private fun mismatch(stale: FriendPin, emojis: Boolean) {
        val pin = pin() ?: stale
        val friends = component.friendConnections
        val name = friendName(pin)
        val shared = FriendsStatus(this).sharedByFriendship.orEmpty()[pin.friendshipId].orEmpty()
            .mapNotNull { component.habitList.getByUUID(it)?.name }
        answered = true
        friends.setVerified(pin, false)
        show(
            body = listOf(ui.waiting(getString(R.string.friends_loading_step))),
            title = getString(R.string.friends_compare_emojis),
            navigation = Navigation.CLOSE
        )
        scope.launch {
            try {
                val outgoing = if (pin.friendshipId == null) {
                    component.refreshFriends(this@CompareActivity).outgoing.firstOrNull { it.serverUrl == server && it.fingerprint == pin.fingerprint }
                } else {
                    null
                }
                val count = friends.mismatch(pin, outgoing)
                val notes = mutableListOf(
                    getString(if (emojis) R.string.friends_mismatch_emojis else R.string.friends_mismatch),
                    if (shared.isEmpty()) {
                        getString(R.string.friends_nothing_was_shared)
                    } else {
                        getString(R.string.friends_mismatch_shared, shared.joinToString())
                    }
                )
                if (count > 1) notes.add(getString(R.string.friends_mismatch_meet))
                notAdded(name, notes)
            } catch (e: SharingApiException) {
                answered = false
                render()
                sheet(getString(R.string.friends_error_title), ui.paragraph(friendScreenError(e, server)))
            }
        }
    }

    private fun notAdded(name: String, notes: List<String>) {
        answered = true
        show(
            body = listOf(ui.hero("✋", getString(R.string.friends_not_added, name), notes.joinToString(" "))),
            footerViews = listOf(
                ui.button(getString(R.string.friends_try_again)) {
                    startActivity(Intent(this, FriendConnectionsActivity::class.java))
                    finish()
                },
                ui.button(getString(R.string.friends_done), ButtonKind.TEXT) { finish() }
            ),
            navigation = Navigation.CLOSE
        )
    }

    companion object {
        private const val EXTRA_SERVER = "server"
        private const val EXTRA_PERSON = "person"
        private const val POLL_MILLIS = 4_000L

        fun intent(context: Context, server: String, personId: String): Intent =
            Intent(context, CompareActivity::class.java)
                .putExtra(EXTRA_SERVER, server)
                .putExtra(EXTRA_PERSON, personId)
    }
}
