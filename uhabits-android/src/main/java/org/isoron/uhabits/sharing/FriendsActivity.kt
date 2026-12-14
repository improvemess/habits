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

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.common.views.BottomTabs
import org.isoron.uhabits.core.sharing.FriendEntry
import org.isoron.uhabits.core.sharing.FriendOverview
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendShare
import org.isoron.uhabits.core.sharing.FriendsError
import org.isoron.uhabits.core.sharing.InboxSync
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.core.sharing.SharingServers
import org.isoron.uhabits.core.sharing.SuspiciousGrant
import org.isoron.uhabits.core.sharing.friendIn
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Tone

/**
 * The one screen about friends (#346): what waits for an answer at the top,
 * then one card per friend with the habits they share with me and the ones I
 * share with them, then habits from former invite links.
 */
class FriendsActivity : FriendsScreenActivity() {

    private var overview: FriendOverview? = null
    private var inbox: InboxSync? = null
    private var loading = false
    private var loaded = false
    private lateinit var status: FriendsStatus
    private lateinit var rows: FriendHabitRows

    override val onPullToRefresh: (() -> Unit) = { refresh() }

    override val bottomTab = BottomTabs.Tab.FRIENDS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = FriendsStatus(this)
        rows = FriendHabitRows(this, component.preferences)
        render()
    }

    override fun onResume() {
        super.onResume()
        // A friend can send grants as soon as there is a friendship, so poll the inbox from now on.
        if (component.friendConnections.pins().any { it.state == FriendPin.State.PINNED }) {
            ShareSyncWork.schedulePeriodicFriendsSync(this)
        }
        render()
        refresh()
    }

    private fun refresh() {
        if (loading) return
        loading = true
        render()
        scope.launch {
            try {
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("FriendsActivity", "Refreshing failed", e)
            }
            loading = false
            loaded = true
            setRefreshing(false)
            render()
        }
    }

    private suspend fun load() {
        // Grants first: a rotated key replaces a stale habit before it is read.
        val found = component.grantInbox.sync()
        inbox = found
        if (found.received.isNotEmpty()) {
            val count = found.received.size
            Toast.makeText(this, resources.getQuantityString(R.plurals.inbox_received, count, count), Toast.LENGTH_LONG).show()
        }
        component.friendsService.sync()
        component.connectJointHabits(applicationContext)
        val friends = component.friendConnections
        val result = component.refreshFriends(this@FriendsActivity, listOfNotNull(registeredServer()))
        overview = result
        result.dropped.forEach {
            Toast.makeText(this, getString(R.string.fc_dropped, friendName(it)), Toast.LENGTH_LONG).show()
        }
        status.waiting = result.incoming.size + result.unpinned.size + found.pending.size +
            component.friendsService.heldShares().size
        status.sharedByFriendship = component.sharedByMe.load(status.sharedByFriendship.orEmpty())
    }

    /** The server of the settings, if this device has an identity there, so that opening the screen registers nothing. */
    private fun registeredServer(): String? =
        SharingServers.normalize(component.preferences.sharingServerUrl, BuildConfig.DEBUG)
            ?.takeIf { component.identityService.registration(it) != null }

    private val errors: Map<String, SharingApiException>
        get() = overview?.errors.orEmpty() + inbox?.errors.orEmpty()

    private val offline: Boolean get() = errors.values.any { it.isTemporary }

    // Screen

    private fun render() {
        val pins = component.friendConnections.pins()
        val shares = component.friendsService.friendShares()
        val body = mutableListOf<View>()
        messages(body)
        val waiting = waiting()
        val cards = friendCards(pins, shares)
        if (waiting.isNotEmpty()) {
            body.add(ui.section(getString(R.string.friends_section_waiting)))
            body.addAll(waiting)
        }
        if (cards.isNotEmpty()) {
            body.add(ui.section(getString(R.string.friends)))
            body.addAll(cards)
        }
        if (waiting.isEmpty() && cards.isEmpty()) {
            if (loading && !loaded && registeredServer() != null) {
                body.add(ui.skeleton(SKELETON_CARDS))
            } else {
                body.add(ui.hero("🤝", getString(R.string.friends_empty_title), getString(R.string.friends_empty)))
            }
        }
        val add = ui.button(getString(R.string.fc_add_friend)) {
            startActivity(Intent(this, FriendConnectionsActivity::class.java))
        }
        add.isEnabled = !offline
        show(
            body = body,
            footerViews = listOf(add),
            title = getString(R.string.friends),
            action = ownNameButton()
        )
    }

    private fun messages(body: MutableList<View>) {
        for (name in status.warnings) {
            body.add(
                ui.banner(Tone.DANGER, null, getString(R.string.friends_sas_failed, name), getString(android.R.string.ok)) {
                    status.warnings -= name
                    render()
                }
            )
        }
        val failed = errors.entries.firstOrNull() ?: return
        if (offline) {
            body.add(ui.banner(Tone.WARN, getString(R.string.friends_no_connection), getString(R.string.friends_no_connection_text)))
        } else {
            body.add(
                ui.banner(
                    Tone.DANGER,
                    getString(R.string.friends_error_title),
                    friendScreenError(failed.value, failed.key),
                    getString(R.string.friends_try_again)
                ) { refresh() }
            )
        }
    }

    private fun waiting(): List<View> {
        val views = mutableListOf<View>()
        fun add(name: String, id: String, label: String, onClick: () -> Unit) {
            val look = ui.rowButton(getString(R.string.friends_look), onClick = onClick)
            look.isEnabled = !offline
            look.contentDescription = getString(R.string.friends_look_at, name)
            views.add(ui.card(ui.row(name, sublabel = label, lead = ui.avatar(name, id), tail = look, bold = true)))
        }
        for (request in overview?.incoming.orEmpty()) {
            val name = friendName(request.request.peer.displayName)
            add(name, request.fingerprint, getString(R.string.friends_wants_to_be_friend)) {
                startActivity(RequestActivity.incoming(this, request.serverUrl, request.request.requestId))
            }
        }
        for (grant in inbox?.pending.orEmpty()) {
            val name = friendName(grant.friend)
            add(name, grant.friend.fingerprint, getString(R.string.friends_wants_to_share)) {
                startActivity(OfferActivity.intent(this, grant.serverUrl, grant.item.grantId))
            }
        }
        for (share in component.friendsService.heldShares()) {
            val friend = share.friendIn(component.friendConnections.pins()) ?: continue
            val name = friendName(friend)
            add(name, friend.fingerprint, getString(R.string.friends_wants_to_share)) {
                startActivity(OfferActivity.intent(this, share.id))
            }
        }
        for (item in overview?.unpinned.orEmpty()) {
            val name = friendName(item.friendship.peer.displayName)
            add(name, item.friendship.peer.fingerprint, getString(R.string.fc_unpinned)) {
                startActivity(RequestActivity.unpinned(this, item.serverUrl, item.friendship.friendshipId))
            }
        }
        for (grant in inbox?.suspicious.orEmpty()) {
            views.add(
                ui.banner(
                    Tone.WARN,
                    null,
                    getString(R.string.inbox_suspicious, grantProblem(grant.reason)),
                    getString(R.string.inbox_discard)
                ) { discard(grant) }
            )
        }
        return views
    }

    private fun friendCards(pins: List<FriendPin>, shares: List<FriendShare>): List<View> {
        val views = mutableListOf<View>()
        val entries = overview?.friends.orEmpty().associateBy { it.pin.serverUrl to it.pin.personId }
        for (pin in pins) {
            val entry = entries[pin.serverUrl to pin.personId]
            val waiting = entry?.status == FriendEntry.Status.WAITING ||
                (entry == null && pin.state == FriendPin.State.PROVISIONAL)
            views.add(if (waiting) waitingCard(pin) else friendCard(pin, entry, shares.filter { it.friendIn(pins) == pin }))
        }
        val old = shares.filter { it.friendshipId == null }
        if (old.isNotEmpty()) {
            views.add(habitsCard(getString(R.string.friends_from_invite_link, hosts(old)), old, getString(R.string.friends_invite_link_hint)))
        }
        val unknown = shares.filter { it.friendshipId != null && it.friendIn(pins) == null }
        if (unknown.isNotEmpty()) {
            views.add(habitsCard(getString(R.string.friends_unknown_friend, hosts(unknown)), unknown, null))
        }
        return views
    }

    private fun hosts(shares: List<FriendShare>) = shares.map { sharingHost(it.serverUrl) }.distinct().joinToString()

    private fun waitingCard(pin: FriendPin): View {
        val name = friendName(pin)
        val cancel = ui.rowButton(getString(android.R.string.cancel), ButtonKind.TEXT) { cancel(pin) }
        cancel.isEnabled = !offline
        cancel.contentDescription = getString(R.string.fc_cancel_request) + ": " + name
        val header =
            ui.row(name, sublabel = getString(R.string.friends_not_accepted_yet), lead = avatar(pin), tail = cancel, bold = true)
        if (pin.emojiIndices == null) return ui.card(header)
        val compare = ui.row(getString(R.string.friends_compare_emojis), tail = ui.chevron()) {
            startActivity(CompareActivity.intent(this, pin.serverUrl, pin.personId))
        }
        return ui.card(header, compare)
    }

    private fun avatar(pin: FriendPin) = ui.avatar(friendName(pin), pin.fingerprint, pin.mcp)

    private fun friendCard(pin: FriendPin, entry: FriendEntry?, shares: List<FriendShare>): View {
        val name = friendName(pin)
        val header = ui.row(name, lead = avatar(pin), tail = friendChip(ui, pin, entry?.status), bold = true) {
            startActivity(FriendActivity.intent(this, pin.serverUrl, pin.personId))
        }
        val children = mutableListOf<View>(header)
        if (shares.isNotEmpty()) children.add(habits(shares))
        sharedLine(pin, name)?.let { children.add(rows.statusLine(it)) }
        return ui.card(*children.toTypedArray())
    }

    private fun habitsCard(title: String, shares: List<FriendShare>, note: String?): View {
        val header = ui.text(title, 12f, R.attr.editorMuted, bold = true)
        header.setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(8))
        val children = mutableListOf(header, habits(shares))
        note?.let { children.add(rows.statusLine(it)) }
        return ui.card(*children.toTypedArray())
    }

    private fun habits(shares: List<FriendShare>): View {
        val column = ui.column()
        val habits = shares.map { it to component.friendsService.habitOf(it) }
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
        return column
    }

    /** "You share: Running", or that nothing is shared; null while the app does not know. */
    private fun sharedLine(pin: FriendPin, name: String): String? {
        val shared = status.sharedByFriendship ?: return null
        val habits = shared[pin.friendshipId].orEmpty()
            .mapNotNull { component.habitList.getByUUID(it)?.name }
        return if (habits.isEmpty()) {
            getString(R.string.friends_you_share_nothing, name)
        } else {
            getString(R.string.friends_you_share, habits.sorted().joinToString())
        }
    }

    private fun ownNameButton(): View {
        val name = component.friendConnections.ownDisplayName
        val avatar = ui.avatar(name ?: "?", "")
        avatar.layoutParams = FrameLayout.LayoutParams(ui.dp(40), ui.dp(40), android.view.Gravity.CENTER)
        val button = FrameLayout(this)
        button.addView(avatar)
        button.layoutParams = LinearLayout.LayoutParams(ui.dp(48), ui.dp(48))
        button.contentDescription = getString(R.string.friends_your_name)
        button.isFocusable = true
        button.setOnClickListener { editOwnName(component.friendConnections) { render() } }
        return button
    }

    private fun cancel(pin: FriendPin) {
        val friends = component.friendConnections
        val outgoing = overview?.outgoing?.firstOrNull {
            it.serverUrl == pin.serverUrl && it.request.peer.identityId == pin.personId
        }
        act(pin.serverUrl) {
            if (outgoing != null) friends.cancel(outgoing) else friends.remove(pin)
        }
    }

    private fun discard(grant: SuspiciousGrant) {
        act(grant.serverUrl) { component.grantInbox.discard(grant.serverUrl, grant.item) }
    }

    /** Runs [block] on [server], then loads again; an error is shown in a sheet. */
    private fun act(server: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
                refresh()
            } catch (e: SharingApiException) {
                sheet(getString(R.string.friends_error_title), ui.paragraph(friendScreenError(e, server)))
            }
        }
    }

    private fun grantProblem(reason: FriendsError): String = when (reason) {
        FriendsError.GRANT_SENDER_UNVERIFIED -> getString(R.string.inbox_problem_sender)
        FriendsError.PEER_KEY_CHANGED -> getString(R.string.share_friend_key_changed)
        FriendsError.FRIENDSHIP_NOT_FOUND -> getString(R.string.inbox_problem_unknown_friend)
        FriendsError.FRIENDSHIP_ENDED -> getString(R.string.fc_error_friendship_ended)
        FriendsError.GRANT_UNSEAL_FAILED -> getString(R.string.inbox_problem_unseal)
        else -> getString(R.string.inbox_problem_invalid)
    }

    private companion object {
        const val SKELETON_CARDS = 3
    }
}
