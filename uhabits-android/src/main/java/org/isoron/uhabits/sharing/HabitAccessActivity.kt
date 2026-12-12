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

import android.content.ContentUris
import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import android.util.Log
import android.view.View
import androidx.appcompat.widget.SwitchCompat
import kotlinx.coroutines.launch
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.KeyRenewal
import org.isoron.uhabits.core.sharing.RenewalFailure
import org.isoron.uhabits.core.sharing.Share
import org.isoron.uhabits.core.sharing.ShareWriter
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Navigation
import org.isoron.uhabits.sharing.ui.Tone
import org.isoron.uhabits.sharing.ui.margins
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * "Who can see this habit" (#351): the friends who have it, stop sharing with
 * one (with the key change as an explained option) or with everybody, and what
 * that did, in plain words; also who may record entries (#371). Opened with the
 * habit's URI as data.
 */
class HabitAccessActivity : FriendsScreenActivity() {

    /** One person with access: a friend, or somebody who joined with a former invite link. */
    private data class Person(
        val name: String,
        val friendshipId: String?,
        val readerIds: List<String>,
        val since: String?,
        val pin: FriendPin?
    )

    private sealed class State {
        data object Listing : State()
        data class Working(val text: String) : State()

        /** After "stop sharing" with [name]. */
        data class Removed(val name: String, val keyChange: KeyChange) : State()
    }

    private sealed class KeyChange {
        data object NotAsked : KeyChange()
        data class Done(val missed: List<RenewalFailure>, val others: Int, val links: Int) : KeyChange()
        data class Failed(val reason: String) : KeyChange()
    }

    private lateinit var habit: Habit
    private var state: State = State.Listing
    private var people: List<Person>? = null
    private var error: String? = null
    private var offline = false
    private var loading = false

    /** The server can relay entries of friends; without this, nobody can be allowed to record. */
    private var writes = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val found = intent.data?.let { component.habitList.getById(ContentUris.parseId(it)) }
        if (found == null) {
            finish()
            return
        }
        habit = found
        useColorsOf(habit)
    }

    override fun onResume() {
        super.onResume()
        if (::habit.isInitialized && state == State.Listing) load()
    }

    private fun share(): Share? = component.sharingService.sharesOf(habit).firstOrNull()

    private fun load() {
        val current = share()
        if (current == null) {
            people = emptyList()
            render()
            return
        }
        loading = true
        error = null
        render()
        scope.launch {
            try {
                val found = fetch(current)
                writes = try {
                    component.writeAccess.isSupported(current.serverUrl)
                } catch (e: SharingApiException) {
                    // The list is worth showing also without this answer.
                    writes
                }
                people = found
                habit.uuid?.let { uuid ->
                    FriendsStatus(this@HabitAccessActivity)
                        .setAudience(uuid, found.mapNotNull { it.friendshipId }.toSet(), found.isEmpty())
                }
                offline = false
            } catch (e: SharingApiException) {
                Log.w("HabitAccessActivity", "Loading who can see it failed", e)
                offline = e.isTemporary
                if (!e.isTemporary) error = message(e, current.serverUrl)
            }
            loading = false
            render()
        }
    }

    /** Readers, and friends whose phone has not fetched the habit yet; one entry per friend. */
    private suspend fun fetch(share: Share): List<Person> {
        val readers = component.sharingService.readers(share)
        val pending = component.grantService.pending(share)
        val pins = component.friendConnections.pins().filter { it.friendshipId != null }.associateBy { it.friendshipId }
        val friends = (readers.mapNotNull { it.friendshipId } + pending.map { it.friendshipId }).distinct().map { id ->
            val own = readers.filter { it.friendshipId == id }
            val pin = pins[id]
            Person(
                pin?.let { friendName(it) }
                    ?: own.firstNotNullOfOrNull { it.displayName }
                    ?: getString(R.string.share_unnamed_friend),
                id,
                own.map { it.readerId },
                (own.mapNotNull { it.createdAt } + pending.filter { it.friendshipId == id }.map { it.createdAt }).minOrNull(),
                pin
            )
        }
        val links = readers.filter { it.friendshipId == null }.map {
            Person(it.displayName ?: getString(R.string.share_unnamed_friend), null, listOf(it.readerId), it.createdAt, null)
        }
        return friends + links
    }

    private fun render() {
        when (val current = state) {
            State.Listing -> renderList()
            is State.Working -> show(
                body = listOf(ui.waiting(current.text)),
                navigation = Navigation.CLOSE
            )
            is State.Removed -> renderRemoved(current)
        }
    }

    private fun renderList() {
        val body = mutableListOf<View>()
        val pill = ui.pill(habit.name)
        pill.margins(left = 4, bottom = 12)
        body.add(pill)
        if (offline) {
            body.add(
                ui.banner(Tone.WARN, getString(R.string.friends_no_connection), getString(R.string.share_access_offline))
            )
        }
        error?.let {
            body.add(
                ui.banner(Tone.DANGER, getString(R.string.friends_error_title), it, getString(R.string.friends_try_again)) {
                    load()
                }
            )
        }
        val known = people
        val footer = mutableListOf<View>()
        when {
            known == null && loading -> body.add(ui.skeleton(2))
            known != null && known.isEmpty() ->
                body.add(ui.hero("🔒", getString(R.string.share_only_you), getString(R.string.share_only_you_text)))
            known != null -> {
                body.add(ui.card(*known.map { entry(it) }.toTypedArray()))
                if (writes && known.any { canRecord(it) }) body.add(ui.note(getString(R.string.write_note)))
            }
        }
        val nobody = known != null && known.isEmpty()
        footer.add(
            ui.button(
                getString(if (nobody) R.string.share_start else R.string.share_with_someone),
                if (nobody) ButtonKind.PRIMARY else ButtonKind.SECONDARY
            ) { startActivity(Intent(this, ShareHabitActivity::class.java).setData(intent.data)) }
        )
        val current = share()
        if (current != null && !nobody) {
            val stopAll = ui.button(getString(R.string.share_stop_all), ButtonKind.TEXT) { confirmStopAll(current) }
            footer.add(stopAll)
        }
        if (current != null) {
            body.add(
                ui.details(
                    getString(R.string.friends_details),
                    ui.note(getString(R.string.share_server, sharingHost(current.serverUrl)))
                )
            )
        }
        show(body = body, footerViews = footer, title = getString(R.string.share_access_title))
    }

    /** Only friends whose key is pinned here can sign entries. */
    private fun canRecord(person: Person) = person.friendshipId != null && person.pin?.state == FriendPin.State.PINNED

    /** The friend and, below, what they may record. */
    private fun entry(person: Person): View {
        val current = share()
        val friendshipId = person.friendshipId
        val pin = person.pin
        if (!writes || current == null || friendshipId == null || pin == null || !canRecord(person)) return row(person)
        val rows = recordingRows(
            person.name,
            component.writeAccess.find(current, friendshipId)?.maxDaysBack,
            !offline,
            onSwitch = { toggle, on -> setRecording(current, person.name, pin, toggle, on) },
            onDays = {
                component.writeAccess.setMaxDaysBack(current, friendshipId, it)
                render()
            }
        )
        return ui.column(row(person), *rows.toTypedArray())
    }

    private fun setRecording(current: Share, name: String, pin: FriendPin, toggle: SwitchCompat, on: Boolean) {
        val friendshipId = pin.friendshipId ?: return
        val allow = {
            change(current, getString(R.string.write_not_allowed_title, name)) {
                component.writeAccess.allow(current, pin, ShareWriter.DEFAULT_DAYS_BACK)
            }
        }
        if (!on) {
            toggle.isEnabled = false
            change(current, getString(R.string.write_server_not_told_title, name)) {
                component.writeAccess.forbid(current, friendshipId)
            }
        } else if (pin.verified) {
            toggle.isEnabled = false
            allow()
        } else {
            // The switch stays off until the user has decided.
            render()
            confirmRecording(pin) { allow() }
        }
    }

    private fun change(current: Share, failure: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                render()
            } catch (e: SharingApiException) {
                Log.w("HabitAccessActivity", "Changing who may record failed", e)
                render()
                sheet(failure, ui.paragraph(message(e, current.serverUrl)))
            }
        }
    }

    private fun row(person: Person): View {
        val stop = ui.rowButton(getString(R.string.share_stop), ButtonKind.TEXT) { ask(person) }
        stop.contentDescription = getString(R.string.share_stop_with, person.name)
        stop.isEnabled = !offline
        return ui.row(
            person.name,
            sublabel = person.since?.let { since(it) },
            lead = ui.avatar(
                person.name,
                person.pin?.fingerprint ?: person.friendshipId ?: person.readerIds.first(),
                person.pin?.mcp == true
            ),
            tail = stop
        )
    }

    private fun since(iso: String): String? = try {
        val time = Instant.parse(iso).toEpochMilli()
        val date = DateUtils.formatDateTime(this, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
        getString(R.string.share_since, date)
    } catch (e: DateTimeParseException) {
        null
    }

    /** One question: what stops, what stays, and whether to change the key as well (#328). */
    private fun ask(person: Person) {
        val current = share() ?: return
        var changeKey = false
        val option = ui.switch(false, getString(R.string.share_change_key)) { changeKey = it }
        val row = ui.row(
            getString(R.string.share_change_key),
            sublabel = getString(R.string.share_change_key_note, person.name),
            tail = option,
            onClick = { option.toggle() }
        )
        row.background = ui.rounded(ui.color(R.attr.editorBackground), 16)
        lateinit var dialog: com.google.android.material.bottomsheet.BottomSheetDialog
        val stop = ui.button(getString(R.string.share_stop), ButtonKind.DESTRUCTIVE) {
            dialog.dismiss()
            remove(current, person, changeKey)
        }
        stop.margins(top = 12)
        val cancel = ui.button(getString(android.R.string.cancel), ButtonKind.TEXT) { dialog.dismiss() }
        cancel.margins(top = 8)
        dialog = sheet(
            getString(R.string.share_stop_with_title, person.name),
            ui.paragraph(getString(R.string.share_stop_gets_nothing, person.name)),
            ui.paragraph(getString(R.string.friends_remove_note, person.name), muted = true),
            row,
            stop,
            cancel
        )
    }

    private fun remove(current: Share, person: Person, changeKey: Boolean) {
        state = State.Working(getString(if (changeKey) R.string.share_changing_key else R.string.friends_loading_step))
        render()
        scope.launch {
            try {
                if (person.friendshipId != null) {
                    component.shareAccess.revokeFriend(current, person.friendshipId)
                } else {
                    person.readerIds.forEach { component.sharingService.removeReader(current, it) }
                }
            } catch (e: SharingApiException) {
                state = State.Listing
                load()
                sheet(
                    getString(R.string.share_still_has_access, person.name),
                    ui.paragraph(message(e, current.serverUrl))
                )
                return@launch
            }
            state = State.Removed(person.name, if (changeKey) changeKey(current) else KeyChange.NotAsked)
            render()
        }
    }

    /** Everybody who is left is found on the server after the revocation. */
    private suspend fun changeKey(current: Share): KeyChange = try {
        val renewal: KeyRenewal = component.shareAccess.renewKey(habit, share() ?: current)
        KeyChange.Done(renewal.failed, renewal.regranted.size, renewal.linkReadersLeft)
    } catch (e: SharingApiException) {
        Log.w("HabitAccessActivity", "Changing the key failed", e)
        KeyChange.Failed(message(e, current.serverUrl))
    } catch (e: FriendsException) {
        KeyChange.Failed(friendsErrorMessage(e.error) ?: e.error.code)
    }

    private fun renderRemoved(removed: State.Removed) {
        val name = removed.name
        val body = mutableListOf<View>()
        val text = mutableListOf(getString(R.string.friends_remove_note, name))
        when (val change = removed.keyChange) {
            KeyChange.NotAsked -> Unit
            is KeyChange.Failed -> body.add(
                ui.banner(
                    Tone.DANGER,
                    getString(R.string.share_key_not_changed, name),
                    change.reason,
                    getString(R.string.friends_try_again)
                ) { retryKey(name) }
            )
            is KeyChange.Done -> {
                text.add(getString(if (change.others > 0) R.string.share_key_changed_others else R.string.share_key_changed))
                if (change.missed.isNotEmpty()) {
                    val names = joinNames(change.missed.map { it.name ?: getString(R.string.fc_unnamed) })
                    body.add(
                        ui.banner(
                            Tone.DANGER,
                            getString(R.string.share_key_missed_title, name, names),
                            getString(R.string.share_key_missed_text, names),
                            getString(R.string.share_send_again, names)
                        ) { sendAgain(removed, change) }
                    )
                }
                if (change.links > 0) {
                    body.add(ui.banner(Tone.INFO, null, getString(R.string.share_key_links_left)))
                }
            }
        }
        body.add(ui.hero("🔒", getString(R.string.share_no_new_entries, name), text.joinToString(" ")))
        show(
            body = body,
            footerViews = listOf(
                ui.button(getString(R.string.friends_done)) {
                    state = State.Listing
                    people = null
                    load()
                }
            ),
            navigation = Navigation.CLOSE
        )
    }

    private fun retryKey(name: String) {
        val current = share() ?: return
        state = State.Working(getString(R.string.share_changing_key))
        render()
        scope.launch {
            state = State.Removed(name, changeKey(current))
            render()
        }
    }

    /** Gives the new key to the friends who did not get it. */
    private fun sendAgain(removed: State.Removed, change: KeyChange.Done) {
        val current = share() ?: return
        state = State.Working(getString(R.string.share_sharing))
        render()
        scope.launch {
            val pins = component.friendConnections.pins()
            val missed = change.missed.filter { failure ->
                val pin = pins.firstOrNull { it.friendshipId == failure.friendshipId } ?: return@filter true
                try {
                    component.grantService.shareWithFriend(current, pin, current.keyRevision)
                    false
                } catch (e: SharingApiException) {
                    true
                } catch (e: FriendsException) {
                    true
                }
            }
            val reached = change.missed.size - missed.size
            state = removed.copy(keyChange = change.copy(missed = missed, others = change.others + reached))
            render()
        }
    }

    private fun confirmStopAll(current: Share) {
        confirmSheet(
            getString(R.string.share_stop_all_title),
            getString(R.string.share_stop_all_message),
            getString(R.string.share_stop_all_note),
            getString(R.string.share_stop)
        ) {
            component.sharingService.stopSharing(current)
            habit.uuid?.let { FriendsStatus(this).setAudience(it, emptySet(), nobody = false) }
            people = emptyList()
            offline = false
            error = null
            render()
        }
    }

    private fun message(e: SharingApiException, server: String): String =
        friendsErrorMessage(e.friendsError) ?: sharingErrorMessage(e, server)
}
