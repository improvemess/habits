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
import kotlinx.coroutines.launch
import org.isoron.uhabits.R
import org.isoron.uhabits.core.sharing.FriendPin
import org.isoron.uhabits.core.sharing.FriendShare
import org.isoron.uhabits.core.sharing.FriendsError
import org.isoron.uhabits.core.sharing.FriendsException
import org.isoron.uhabits.core.sharing.IncomingGrant
import org.isoron.uhabits.core.sharing.SharingApiException
import org.isoron.uhabits.core.sharing.friendIn
import org.isoron.uhabits.sharing.ui.ButtonKind
import org.isoron.uhabits.sharing.ui.FriendsScreenActivity
import org.isoron.uhabits.sharing.ui.Navigation
import org.isoron.uhabits.sharing.ui.Tone

/**
 * A habit a friend offers: who it is from and what accepting means. Nothing is
 * added silently. An invitation into a joint habit is followed by the choice
 * between doing it together and just following.
 */
class OfferActivity : FriendsScreenActivity() {

    private lateinit var server: String
    private lateinit var grantId: String
    private var grant: IncomingGrant? = null

    /** The followed habit, once it was fetched: a held one, or the one just accepted; 0 before. */
    private var shareId = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        server = intent.getStringExtra(EXTRA_SERVER).orEmpty()
        grantId = intent.getStringExtra(EXTRA_GRANT).orEmpty()
        shareId = savedInstanceState?.getLong(EXTRA_SHARE) ?: intent.getLongExtra(EXTRA_SHARE, 0)
        if (shareId != 0L) renderShare() else load()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(EXTRA_SHARE, shareId)
    }

    private fun load() {
        showWaiting(getString(R.string.friends_loading_step))
        scope.launch {
            val inbox = component.grantInbox.sync()
            grant = inbox.pending.firstOrNull { it.serverUrl == server && it.item.grantId == grantId }
            val error = inbox.errors[server]
            if (grant == null && error != null) failed(error) else render()
        }
    }

    private fun screen(body: List<View>, footer: List<View>) = show(
        body = body,
        footerViews = footer,
        title = getString(R.string.friends_new_habit),
        navigation = Navigation.CLOSE
    )

    private fun showWaiting(text: String) = screen(listOf(ui.waiting(text)), emptyList())

    private fun failed(e: Exception) {
        screen(
            listOf(ui.banner(Tone.DANGER, getString(R.string.friends_error_title), friendScreenError(e, server))),
            listOf(ui.button(getString(R.string.friends_try_again)) { load() })
        )
    }

    private fun render() {
        val found = grant
        if (found == null) {
            gone()
            return
        }
        offer(found.friend, { accept(found) }, { decline(found) })
    }

    private fun gone() = screen(
        listOf(ui.hero("📭", getString(R.string.friends_offer_gone_title), getString(R.string.friends_offer_gone))),
        listOf(ui.button(getString(R.string.friends_back_to_friends)) { finish() })
    )

    private fun offer(friend: FriendPin, onAccept: () -> Unit, onDecline: () -> Unit) {
        val name = friendName(friend)
        screen(
            listOf(
                ui.card(
                    ui.row(
                        getString(R.string.inbox_new_share, name),
                        lead = ui.avatar(name, friend.fingerprint, friend.mcp),
                        tail = friendChip(ui, friend)
                    ),
                    ui.text(getString(R.string.friends_offer_explanation, name), 15f, R.attr.editorMuted).apply {
                        setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12))
                    }
                )
            ),
            listOf(
                ui.button(getString(R.string.fc_accept)) { onAccept() },
                ui.button(getString(R.string.fc_decline), ButtonKind.TEXT) { onDecline() }
            )
        )
    }

    private fun share(): FriendShare? =
        (component.friendsService.friendShares() + component.friendsService.heldShares())
            .firstOrNull { it.id == shareId }

    /** The fetched habit: still to be accepted, or the choice of an invitation into a joint habit. */
    private fun renderShare() {
        val share = share()
        val friend = share?.friendIn(component.friendConnections.pins())
        if (share == null || friend == null) {
            gone()
            return
        }
        if (share.status == FriendShare.Status.HELD) {
            offer(friend, { acceptHeld(share) }, { declineHeld(share) })
            return
        }
        val invitation = component.jointGroups.invitationIn(share.metadata)
        if (invitation == null) {
            finish()
            return
        }
        val name = friendName(friend)
        val habitName = share.metadata!!.name
        val missing = component.jointGroups.missingFriends(invitation, share.serverUrl)
            .map { it.name ?: getString(R.string.joint_unknown_person) }
        val body = mutableListOf<View>(
            ui.card(
                ui.row(
                    getString(R.string.joint_offer_title, name, habitName),
                    lead = ui.avatar(name, friend.fingerprint),
                    tail = friendChip(ui, friend)
                ),
                ui.text(getString(R.string.joint_offer_text), 15f, R.attr.editorMuted).apply {
                    setPadding(ui.dp(18), ui.dp(12), ui.dp(18), ui.dp(12))
                }
            )
        )
        if (missing.isNotEmpty()) {
            body.add(ui.banner(Tone.WARN, null, getString(R.string.joint_offer_missing, joinNames(missing))))
        }
        screen(
            body,
            listOf(
                ui.button(getString(R.string.joint_do_together)) { doItTogether(share) },
                ui.button(getString(R.string.joint_just_follow), ButtonKind.TEXT) { finish() }
            )
        )
    }

    /** The habit arrived: ask how to take it if it is an invitation, else done. */
    private fun accepted(share: FriendShare) {
        ShareSyncWork.scheduleFriendsSync(this)
        if (component.jointGroups.invitationIn(share.metadata) == null) {
            finish()
            return
        }
        shareId = share.id
        renderShare()
    }

    private fun acceptHeld(share: FriendShare) {
        component.friendsService.confirm(share)
        accepted(share.copy(status = FriendShare.Status.ACTIVE))
    }

    private fun declineHeld(share: FriendShare) {
        showWaiting(getString(R.string.friends_declining))
        scope.launch {
            component.friendsService.leave(share)
            finish()
        }
    }

    private fun doItTogether(share: FriendShare) {
        showWaiting(getString(R.string.joint_joining))
        joinJointHabit(share) { renderShare() }
    }

    private fun accept(found: IncomingGrant) {
        showWaiting(getString(R.string.friends_getting_habit))
        scope.launch {
            try {
                accepted(component.grantInbox.accept(found))
            } catch (e: FriendsException) {
                // Sealed to somebody else or malformed: it can never work, so it is removed from the inbox.
                if (e.error == FriendsError.GRANT_UNSEAL_FAILED || e.error == FriendsError.GRANT_INVALID) discardQuietly(found)
                failed(e)
            } catch (e: SharingApiException) {
                failed(e)
            }
        }
    }

    private fun decline(found: IncomingGrant) {
        showWaiting(getString(R.string.friends_declining))
        scope.launch {
            try {
                component.grantInbox.discard(found.serverUrl, found.item)
                finish()
            } catch (e: SharingApiException) {
                failed(e)
            }
        }
    }

    private suspend fun discardQuietly(found: IncomingGrant) {
        try {
            component.grantInbox.discard(found.serverUrl, found.item)
        } catch (e: SharingApiException) {
            Log.w("OfferActivity", "Could not discard a grant: ${e.status}")
        }
    }

    companion object {
        private const val EXTRA_SERVER = "server"
        private const val EXTRA_GRANT = "grant"
        private const val EXTRA_SHARE = "share"

        fun intent(context: Context, server: String, grantId: String): Intent =
            Intent(context, OfferActivity::class.java)
                .putExtra(EXTRA_SERVER, server)
                .putExtra(EXTRA_GRANT, grantId)

        /** For a habit that was fetched already, see [FriendShare.Status.HELD]. */
        fun intent(context: Context, shareId: Long): Intent =
            Intent(context, OfferActivity::class.java).putExtra(EXTRA_SHARE, shareId)
    }
}
