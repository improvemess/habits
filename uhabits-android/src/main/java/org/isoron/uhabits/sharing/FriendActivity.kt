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
import android.os.Bundle
import android.util.Log
import android.view.View
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.sharing.FriendEntry
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.core.sharing.friendIn
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Tone
import org.isoron.uhabits.sharing.ui.margins

/**
 * One friend (#346): what each side shares, the name on this phone, the check
 * of their keys and removing them.
 */
class FriendActivity : FriendsScreenActivity() {

    private lateinit var server: String
    private lateinit var personId: String
    private lateinit var status: FriendsStatus
    private lateinit var rows: FriendHabitRows
    private var entry: FriendEntry? = null
    private var error: Exception? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        server = intent.getStringExtra(EXTRA_SERVER).orEmpty()
        personId = intent.getStringExtra(EXTRA_PERSON).orEmpty()
        status = FriendsStatus(this)
        rows = FriendHabitRows(this, component.preferences)
    }

    override fun onResume() {
        super.onResume()
        if (render()) refresh()
    }

    private fun pin(): FriendPin? = component.friendConnections.pins()
        .firstOrNull { it.serverUrl == server && it.personId == personId }

    private fun refresh() {
        scope.launch {
            try {
                val overview = component.refreshFriends(this@FriendActivity)
                // A friendship made final gets the person id of the server.
                entry = overview.friends.firstOrNull { it.pin.serverUrl == server && it.pin.personId == personId }
                error = overview.errors[server]
                status.sharedByFriendship = component.sharedByMe.load(status.sharedByFriendship.orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("FriendActivity", "Refreshing failed", e)
            }
            render()
        }
    }

    /** Returns false, and leaves the screen, if the friend is gone. */
    private fun render(): Boolean {
        val pin = pin()
        if (pin == null) {
            finish()
            return false
        }
        val name = friendName(pin)
        val body = mutableListOf<View>()
        val chip = friendChip(ui, pin, entry?.status)
        chip.margins(left = 4, bottom = 12)
        body.add(chip)
        messages(body)
        if (entry?.status == FriendEntry.Status.KEY_CHANGED) keyChanged(body, pin)
        if (pin.mcp) body.add(ui.banner(Tone.AI, getString(R.string.friends_ai_title), getString(R.string.fc_mcp_explanation)))
        shares(body, pin, name)
        body.add(
            ui.card(
                ui.row(
                    name,
                    label = getString(R.string.friends_name_on_this_phone),
                    tail = ui.text(getString(R.string.friends_edit), 15f, R.attr.editorMuted).apply {
                        layoutParams = android.widget.LinearLayout.LayoutParams(-2, -2)
                    }
                ) { rename(pin) },
                ui.row(getString(compareTitle(pin)), label = getString(R.string.friends_check), tail = ui.chevron()) {
                    startActivity(CompareActivity.intent(this, server, personId))
                },
                notifyRow(pin, name)
            )
        )
        body.add(
            ui.details(
                getString(R.string.friends_details),
                safetyNumber(ui, R.string.fc_their_fingerprint, pin.fingerprint),
                safetyNumber(ui, R.string.fc_your_fingerprint, component.friendConnections.ownFingerprint())
            )
        )
        val remove = ui.button(getString(R.string.fc_remove), ButtonKind.DESTRUCTIVE) { confirmRemove(pin) }
        body.add(remove)
        show(body = body, title = name)
        return true
    }

    /** "Tell me about entries" (#373). */
    private fun notifyRow(pin: FriendPin, name: String): View {
        val toggle = ui.switch(pin.notifyEntries, getString(R.string.write_notify_name, name)) {
            component.friendConnections.setNotifyEntries(pin, it)
            // The other rows hold the pin as well and would write the old choice back.
            render()
        }
        return ui.row(
            getString(R.string.write_notify),
            sublabel = getString(R.string.write_notify_note, name),
            tail = toggle
        ) { toggle.toggle() }
    }

    private fun compareTitle(pin: FriendPin) =
        if (pin.emojiIndices != null || component.friendConnections.awaitsEmojis(pin)) {
            R.string.friends_compare_emojis
        } else {
            R.string.friends_compare_numbers
        }

    private fun messages(body: MutableList<View>) {
        val failed = error ?: return
        if (failed is SharingApiException && failed.isTemporary) {
            body.add(ui.banner(Tone.WARN, getString(R.string.friends_no_connection), getString(R.string.friends_no_connection_text)))
        } else {
            body.add(
                ui.banner(
                    Tone.DANGER,
                    getString(R.string.friends_error_title),
                    friendScreenError(failed, server),
                    getString(R.string.friends_try_again)
                ) {
                    error = null
                    render()
                    refresh()
                }
            )
        }
    }

    private fun keyChanged(body: MutableList<View>, pin: FriendPin) {
        val newFingerprint = entry?.newFingerprint ?: return
        body.add(ui.banner(Tone.DANGER, getString(R.string.fc_key_changed_title), getString(R.string.fc_status_changed)))
        body.add(safetyNumber(ui, R.string.fc_old_fingerprint, pin.fingerprint))
        body.add(safetyNumber(ui, R.string.fc_new_fingerprint, newFingerprint))
        val repin = ui.button(getString(R.string.fc_repin), ButtonKind.TEXT) {
            confirmSheet(
                getString(R.string.fc_repin_title),
                getString(R.string.fc_repin_message),
                null,
                getString(R.string.fc_repin)
            ) { act { component.friendConnections.repin(pin, newFingerprint) } }
        }
        repin.margins(bottom = 12)
        body.add(repin)
    }

    private fun shares(body: MutableList<View>, pin: FriendPin, name: String) {
        val pins = component.friendConnections.pins()
        val theirs = component.friendsService.friendShares().filter { it.friendIn(pins) == pin }
        val mine = status.sharedByFriendship.orEmpty()[pin.friendshipId].orEmpty()
            .mapNotNull { component.habitList.getByUUID(it) }
            .sortedBy { it.name }
        if (theirs.isEmpty() && mine.isEmpty()) {
            body.add(ui.textCard(getString(R.string.friends_nothing_shared, name)))
            return
        }
        if (theirs.isNotEmpty()) {
            body.add(ui.section(getString(R.string.friends_shares_with_you, name)))
            body.add(theirCard(theirs.map { it to component.friendsService.habitOf(it) }))
        }
        if (mine.isNotEmpty()) {
            body.add(ui.section(getString(R.string.friends_you_share_with, name)))
            body.add(ui.card(*mine.map { myRow(it) }.toTypedArray()))
        }
    }

    private fun theirCard(habits: List<Pair<org.isoron.uhabits.core.sharing.FriendShare, Habit?>>): View {
        val column = ui.column()
        if (habits.any { it.second != null }) column.addView(rows.days())
        for ((share, habit) in habits) {
            if (habit == null) {
                rows.status(share, loaded = false)?.let { column.addView(rows.statusLine(it)) }
                continue
            }
            column.addView(
                ui.tappable(rows.row(share, habit), habit.name) {
                    startActivity(FriendHabitActivity.intent(this, share.id))
                }
            )
            jointNote(this, component, share)?.let { column.addView(rows.statusLine(it)) }
            rows.status(share, loaded = true)?.let { column.addView(rows.statusLine(it)) }
        }
        column.setPadding(0, 0, 0, ui.dp(4))
        return ui.card(column)
    }

    private fun myRow(habit: Habit): View = ui.row(habit.name, tail = ui.chevron()) {
        startActivity(sharingIntent(this, habit))
    }

    private fun rename(pin: FriendPin) {
        nameSheet(
            getString(R.string.friends_name_on_this_phone),
            getString(R.string.friends_rename_message),
            friendName(pin),
            allowEmpty = true
        ) {
            component.friendConnections.rename(pin, it)
            entry = entry?.copy(pin = pin() ?: pin)
            render()
        }
    }

    private fun confirmRemove(pin: FriendPin) {
        val name = friendName(pin)
        confirmSheet(
            getString(R.string.fc_remove_title, name),
            getString(R.string.friends_remove_message),
            getString(R.string.friends_remove_note, name),
            getString(R.string.fc_remove)
        ) { act { component.friendConnections.remove(pin) } }
    }

    private fun act(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                entry = null
                if (render()) refresh()
            } catch (e: SharingApiException) {
                sheet(getString(R.string.friends_error_title), ui.paragraph(friendScreenError(e, server)))
            } catch (e: FriendsException) {
                sheet(getString(R.string.friends_error_title), ui.paragraph(friendScreenError(e, server)))
            }
        }
    }

    companion object {
        private const val EXTRA_SERVER = "server"
        private const val EXTRA_PERSON = "person"

        fun intent(context: Context, server: String, personId: String): Intent =
            Intent(context, FriendActivity::class.java)
                .putExtra(EXTRA_SERVER, server)
                .putExtra(EXTRA_PERSON, personId)
    }
}
