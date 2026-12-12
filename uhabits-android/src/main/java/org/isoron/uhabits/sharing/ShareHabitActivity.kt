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
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.sharing.FriendCrypto
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.ServerCheck
import org.isoron.uhabits.core.sharing.Share
import org.isoron.uhabits.core.sharing.ShareWriter
import org.isoron.uhabits.core.sharing.SharedHistory
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.core.sharing.SharingServers
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Navigation
import org.isoron.uhabits.sharing.ui.Tone
import org.isoron.uhabits.sharing.ui.margins

/**
 * Shares one habit with friends in one step (#350): a switch per friend, the
 * history, one button. The share on the server and the grants are made while
 * a spinner shows, also if the screen is left. A selected friend can also be
 * allowed to record entries (#371).
 *
 * Opened with the habit's URI as data.
 */
class ShareHabitActivity : FriendsScreenActivity() {

    private sealed class State {
        data object Loading : State()
        data object Form : State()
        data object Sharing : State()
        data class Done(
            val reached: List<String>,
            val failed: List<Failure>,
            val skipped: List<String>,
            /** Friends who got the habit, but could not be allowed to record entries. */
            val readOnly: List<String>
        ) : State()
    }

    private data class Failure(val friend: FriendPin, val reason: String)

    private lateinit var habit: Habit
    private var state: State = State.Loading
    private var message: String? = null
    private var share: Share? = null

    /** Friendship ids that have the habit already. */
    private var having = emptySet<String>()
    private val selected = mutableSetOf<String>()
    private var wholeHistory = false

    /** How far back, per friendship id, the selected friends will be allowed to record. */
    private val recording = mutableMapOf<String, Int>()

    /** Whether the server can relay entries of friends; null while that is not known. */
    private var writes: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val found = intent.data?.let { component.habitList.getById(ContentUris.parseId(it)) }
        if (found == null) {
            finish()
            return
        }
        habit = found
        useColorsOf(habit)
        intent.getStringExtra(EXTRA_FRIENDSHIP)?.let { selected.add(it) }
        savedInstanceState?.let {
            selected.addAll(it.getStringArray(STATE_SELECTED).orEmpty())
            wholeHistory = it.getBoolean(STATE_HISTORY)
            val days = it.getIntArray(STATE_RECORDING_DAYS) ?: IntArray(0)
            it.getStringArray(STATE_RECORDING).orEmpty().zip(days.toList()).toMap(recording)
        }
    }

    override fun onResume() {
        super.onResume()
        // Also after adding a friend from here.
        if (::habit.isInitialized && (state == State.Loading || state == State.Form)) load()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArray(STATE_SELECTED, selected.toTypedArray())
        outState.putBoolean(STATE_HISTORY, wholeHistory)
        outState.putStringArray(STATE_RECORDING, recording.keys.toTypedArray())
        outState.putIntArray(STATE_RECORDING_DAYS, recording.values.toIntArray())
    }

    private fun load() {
        render()
        scope.launch {
            share = component.sharingService.sharesOf(habit).firstOrNull()
            share?.let { current ->
                try {
                    having = (
                        component.sharingService.readers(current).mapNotNull { it.friendshipId } +
                            component.grantService.pending(current).map { it.friendshipId }
                        ).toSet()
                    message = null
                } catch (e: SharingApiException) {
                    message = errorMessage(e, current.serverUrl)
                }
            }
            state = State.Form
            render()
            // Afterwards, so that the screen does not wait for the server.
            checkWrites()
        }
    }

    private suspend fun checkWrites() {
        val server = server() ?: return
        writes = try {
            component.writeAccess.isSupported(server)
        } catch (e: SharingApiException) {
            // Without a connection the switches stay, but cannot be used.
            if (e.isTemporary) null else false
        }
        if (state == State.Form) render()
    }

    /** The server the habit is or will be shared on. */
    private fun server(): String? = FriendCrypto.canonicalServerUrl(
        share?.serverUrl ?: SharingServers.normalize(component.preferences.sharingServerUrl, BuildConfig.DEBUG)
            ?: component.preferences.sharingServerUrl
    )

    private fun friends(): List<FriendPin> = component.friendConnections.pins()
        .filter { it.state == FriendPin.State.PINNED && it.friendshipId != null }
        .sortedWith(compareBy<FriendPin> { it.mcp }.thenBy { friendName(it).lowercase() })

    /** The friends that are switched on and can be given the habit. */
    private fun chosen(): List<FriendPin> {
        val server = server()
        return friends().filter { it.friendshipId in selected && it.friendshipId !in having && it.serverUrl == server }
    }

    private fun render() {
        when (val current = state) {
            State.Loading -> screen(listOf(ui.skeleton(2)), emptyList())
            State.Form -> renderForm()
            State.Sharing -> screen(listOf(ui.waiting(getString(R.string.share_sharing))), emptyList())
            is State.Done -> renderDone(current)
        }
    }

    private fun screen(body: List<View>, footer: List<View>, title: Boolean = true) = show(
        body = body,
        footerViews = footer,
        title = if (title) getString(R.string.share_title) else null,
        navigation = Navigation.CLOSE
    )

    private fun renderForm() {
        val friends = friends()
        if (friends.isEmpty()) {
            screen(
                listOf(
                    ui.hero("🤝", getString(R.string.share_empty_title), getString(R.string.share_empty_text, habit.name))
                ),
                listOf(ui.button(getString(R.string.fc_add_friend)) { addFriend() })
            )
            return
        }
        val server = server()
        val body = mutableListOf<View>()
        val pill = ui.pill(habit.name)
        pill.margins(left = 4, bottom = 12)
        body.add(pill)
        message?.let {
            body.add(
                ui.banner(Tone.DANGER, getString(R.string.share_not_shared), it, getString(R.string.friends_try_again)) {
                    message = null
                    state = State.Loading
                    load()
                }
            )
        }
        body.add(ui.section(getString(R.string.share_who)))
        val rows = friends.map { friendEntry(it, it.serverUrl == server) }.toMutableList()
        rows.add(
            ui.row(
                getString(R.string.share_add_friend_row),
                lead = ui.text("+", 22f, R.attr.editorMuted, center = true).apply {
                    layoutParams = android.widget.LinearLayout.LayoutParams(ui.dp(40), ui.dp(40))
                    gravity = android.view.Gravity.CENTER
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            ) { addFriend() }
        )
        body.add(ui.card(*rows.toTypedArray()))
        // The history of an existing share is fixed.
        if (share == null) {
            body.add(ui.section(getString(R.string.share_how_much)))
            body.add(
                ui.card(
                    ui.radioRow(
                        getString(R.string.share_from_today),
                        getString(R.string.share_from_today_note),
                        !wholeHistory
                    ) {
                        wholeHistory = false
                        render()
                    },
                    ui.radioRow(
                        getString(R.string.share_whole_history),
                        getString(R.string.share_whole_history_note),
                        wholeHistory
                    ) {
                        wholeHistory = true
                        render()
                    }
                )
            )
        }
        body.add(ui.note(getString(if (writes == true) R.string.share_note_writes else R.string.share_note)))
        if (chosen().any { it.mcp }) {
            body.add(ui.banner(Tone.AI, getString(R.string.share_ai_title), getString(R.string.share_ai_text)))
        }
        val button = ui.button(getString(R.string.share_start)) { confirm() }
        button.isEnabled = chosen().isNotEmpty()
        screen(body, listOf(button))
    }

    /** The friend and, once selected, what they will be allowed to record. */
    private fun friendEntry(friend: FriendPin, sameServer: Boolean): View {
        val row = friendRow(friend, sameServer)
        val id = friend.friendshipId.orEmpty()
        if (writes == false || !sameServer || id in having || id !in selected) return row
        val rows = recordingRows(
            friendName(friend),
            recording[id],
            writes == true,
            onSwitch = { _, on -> setRecording(friend, on) },
            onDays = {
                recording[id] = it
                render()
            }
        )
        return ui.column(row, *rows.toTypedArray())
    }

    private fun setRecording(friend: FriendPin, on: Boolean) {
        val id = friend.friendshipId.orEmpty()
        val allow = {
            recording[id] = ShareWriter.DEFAULT_DAYS_BACK
            render()
        }
        if (!on) {
            recording.remove(id)
            render()
        } else if (friend.verified) {
            allow()
        } else {
            // The switch stays off until the user has decided.
            render()
            confirmRecording(friend) { allow() }
        }
    }

    private fun friendRow(friend: FriendPin, sameServer: Boolean): View {
        val id = friend.friendshipId.orEmpty()
        val name = friendName(friend)
        val has = id in having
        val note = getString(
            when {
                has -> R.string.share_has_it
                !sameServer -> R.string.share_other_server
                friend.mcp -> R.string.share_ai_note
                friend.verified -> R.string.fc_verified
                else -> R.string.share_not_checked_yet
            }
        )
        val toggle = ui.switch(has || sameServer && id in selected, getString(R.string.share_with_name, name)) {
            if (it) selected.add(id) else selected.remove(id)
            render()
        }
        val enabled = !has && sameServer
        toggle.isEnabled = enabled
        return ui.row(
            name,
            sublabel = note,
            lead = ui.avatar(name, friend.fingerprint, friend.mcp),
            tail = toggle,
            onClick = if (enabled) ({ toggle.toggle() }) else null
        )
    }

    private fun addFriend() = startActivity(Intent(this, FriendConnectionsActivity::class.java))

    /** Sharing with a friend who was not checked needs an explicit yes first (section 3.8 of the spec). */
    private fun confirm() {
        val friends = chosen()
        val unchecked = friends.filter { !it.verified }.map { friendName(it) }
        if (unchecked.isEmpty()) {
            share(friends)
            return
        }
        val names = joinNames(unchecked)
        confirmSheet(
            if (unchecked.size == 1) {
                getString(R.string.share_unchecked_title, names)
            } else {
                getString(R.string.share_unchecked_many_title)
            },
            getString(R.string.share_unchecked_message, names),
            null,
            getString(R.string.share_unchecked_confirm)
        ) { share(friends) }
    }

    /** Creates the share if needed and gives its key to [friends], one by one. */
    private fun share(friends: List<FriendPin>) {
        state = State.Sharing
        message = null
        render()
        val history = if (wholeHistory) SharedHistory.ALL else SharedHistory.FROM_TODAY
        val allowed = recording.toMap()
        val preference = component.preferences.sharingServerUrl
        // Not the scope of the screen: leaving it must not stop half way.
        background.launch {
            var server = share?.serverUrl ?: preference
            try {
                val current = share ?: run {
                    val check = component.sharingService.checkServer(preference, allowInsecure = BuildConfig.DEBUG)
                    if (check !is ServerCheck.Ok) {
                        failed(serverCheckMessage(check, preference).orEmpty())
                        return@launch
                    }
                    server = check.serverUrl
                    component.sharingService.share(habit, server, history)
                }
                share = current
                val reached = mutableListOf<String>()
                val failed = mutableListOf<Failure>()
                val skipped = mutableListOf<String>()
                val readOnly = mutableListOf<String>()
                for (friend in friends) {
                    try {
                        val sent = component.grantService.shareWithFriend(current, friend, current.keyRevision)
                        if (sent.skippedDevices > 0) skipped.add(friendName(friend))
                        reached.add(friendName(friend))
                        having = having + friend.friendshipId.orEmpty()
                        allowed[friend.friendshipId.orEmpty()]?.let { days ->
                            try {
                                component.writeAccess.allow(current, friend, days)
                            } catch (e: SharingApiException) {
                                Log.w("ShareHabitActivity", "Allowing to record failed", e)
                                readOnly.add(friendName(friend))
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("ShareHabitActivity", "Sharing with a friend failed", e)
                        failed.add(Failure(friend, errorMessage(e, current.serverUrl)))
                    }
                }
                habit.uuid?.let {
                    FriendsStatus(applicationContext).setAudience(it, having, having.isEmpty() && reached.isEmpty())
                }
                finished(State.Done(reached, failed, skipped, readOnly))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ShareHabitActivity", "Sharing failed", e)
                failed(errorMessage(e, server))
            }
        }
    }

    private fun finished(done: State.Done) {
        state = done
        if (!isDestroyed) {
            render()
        } else if (done.failed.isNotEmpty()) {
            tell(getString(R.string.share_failed_toast, habit.name, joinNames(done.failed.map { friendName(it.friend) })))
        }
    }

    private fun failed(reason: String) {
        message = reason
        state = State.Form
        if (isDestroyed) tell(getString(R.string.share_failed_toast, habit.name, reason)) else render()
    }

    private fun tell(text: String) = Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()

    private fun errorMessage(e: Exception, server: String): String = when (e) {
        is SharingApiException -> friendsErrorMessage(e.friendsError) ?: sharingErrorMessage(e, server)
        is FriendsException -> friendsErrorMessage(e.error) ?: e.error.code
        // E.g. the friend lives on another server than the share.
        is IllegalArgumentException -> getString(R.string.share_friend_other_server)
        else -> e.message ?: e.toString()
    }

    private fun renderDone(done: State.Done) {
        val body = mutableListOf<View>()
        val footer = mutableListOf<View>()
        val reached = joinNames(done.reached)
        val success = resources.getQuantityString(R.plurals.share_done_title, done.reached.size, reached, habit.name)
        if (done.failed.isEmpty()) {
            body.add(ui.hero("✅", success, getString(R.string.share_done_text)))
        } else {
            val missing = joinNames(done.failed.map { friendName(it.friend) })
            val reasons = done.failed.map { it.reason }.distinct().joinToString(" ")
            body.add(
                ui.banner(
                    Tone.DANGER,
                    resources.getQuantityString(R.plurals.share_partial_title, done.failed.size, missing),
                    reasons,
                    getString(R.string.share_retry, missing)
                ) { share(done.failed.map { it.friend }) }
            )
            if (done.reached.isNotEmpty()) body.add(ui.paragraph(success))
        }
        if (done.readOnly.isNotEmpty()) {
            val names = joinNames(done.readOnly)
            body.add(
                ui.banner(
                    Tone.DANGER,
                    getString(R.string.write_not_allowed_title, names),
                    getString(R.string.write_not_allowed_later)
                )
            )
        }
        if (done.skipped.isNotEmpty()) {
            body.add(ui.note(getString(R.string.share_phone_skipped, joinNames(done.skipped)), center = true))
        }
        footer.add(
            ui.button(
                getString(R.string.friends_done),
                if (done.failed.isEmpty()) ButtonKind.PRIMARY else ButtonKind.TEXT
            ) {
                startActivity(Intent(this, HabitAccessActivity::class.java).setData(intent.data))
                finish()
            }
        )
        screen(body, footer, title = false)
    }

    companion object {
        private const val EXTRA_FRIENDSHIP = "friendship"
        private const val STATE_SELECTED = "selected"
        private const val STATE_HISTORY = "history"
        private const val STATE_RECORDING = "recording"
        private const val STATE_RECORDING_DAYS = "recording-days"

        /** Lives as long as the process, so that a started sharing is finished. */
        private val background = MainScope()

        /** With the switch of the friend of [friendshipId] already on. */
        fun intent(context: Context, habit: Habit, friendshipId: String? = null): Intent =
            Intent(context, ShareHabitActivity::class.java)
                .setData(Uri.parse(habit.uriString))
                .putExtra(EXTRA_FRIENDSHIP, friendshipId)
    }
}
